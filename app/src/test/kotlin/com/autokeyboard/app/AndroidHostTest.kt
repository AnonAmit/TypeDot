package com.autokeyboard.app

import android.content.Context
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.text.InputType
import androidx.room.Room
import com.autokeyboard.engine.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35])
class AndroidHostTest {
    @Config(sdk=[26,35])
    @Test fun nativeConnection() {
        val view=EditText(RuntimeEnvironment.getApplication())
        view.setText("one two")
        view.setSelection(4,7)
        val port=ConnectionPort(checkNotNull(view.onCreateInputConnection(EditorInfo())),10,"fixture")
        val range=checkNotNull(port.read()?.target())
        assertTrue(port.replace(range,"तीन"))
        assertEquals("one तीन",view.text.toString())
        assertFalse(port.replace(range,"stale"))
        assertTrue(port.replace(range.reverse("तीन"),"two"))
        view.setSelection(2)
        assertTrue(port.replace(port.read()!!.target()!!,"full line"))
        assertEquals("full line",view.text.toString())
    }

    @Config(sdk=[26,35])
    @Test fun imeLifecycle() {
        val controller=Robolectric.buildService(AutoIme::class.java).create()
        val ime=controller.get()
        try {
            val info=EditorInfo().apply { packageName="com.example"; inputType=InputType.TYPE_CLASS_TEXT }
            ime.onStartInput(info,false)
            assertFalse(ime.privateMode)
            assertNotNull(ime.onCreateInputView())
            ime.onStartInputView(info,false)
            ime.onFinishInputView(true)
            info.inputType=InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            ime.onStartInput(info,false)
            assertTrue(ime.privateMode)
            assertNull(ime.read())
            ime.onFinishInput()
        } finally { controller.destroy() }
    }

    @Test fun typingThroughService() {
        val controller=Robolectric.buildService(AutoIme::class.java).create()
        val ime=controller.get()
        try {
            val view=EditText(ime)
            val info=EditorInfo()
            val input=checkNotNull(view.onCreateInputConnection(info))
            info.packageName="com.example"
            info.inputType=InputType.TYPE_CLASS_TEXT
            val method=ime.onCreateInputMethodInterface()
            method.startInput(input,info)
            assertFalse(ime.swipe("hello"))
            assertEquals("",view.text.toString())
            ime.key("⇧")
            assertEquals(1,ime.shift)
            ime.key("A")
            assertEquals(0,ime.shift)
            ime.key("b")
            ime.key("Space")
            ime.key("🙂")
            assertEquals("Ab 🙂",view.text.toString())
            ime.key("⌫")
            assertEquals("Ab ",view.text.toString())
            ime.key("⇧"); ime.key("⇧")
            assertEquals(2,ime.shift)
            ime.key("Z")
            assertEquals("Ab Z",view.text.toString())
            ime.key("123")
            assertEquals(1,ime.layer)
            ime.key("9")
            ime.key("ABC")
            assertEquals(0,ime.layer)
            assertEquals("Ab Z9",view.text.toString())
            val selection=checkNotNull(ime.read()?.target())
            ime.write(selection,"Edited")
            assertEquals("Edited",view.text.toString())
            ime.undo()
            assertEquals("Ab Z9",view.text.toString())
        } finally { controller.destroy() }
    }

    @Test fun previewReplaceInsertAndRejectChangedSelection() {
        val controller = Robolectric.buildService(AutoIme::class.java).create()
        val ime = controller.get()
        try {
            val view = EditText(ime)
            view.setText("Please call")
            view.setSelection(7,11)
            val info = EditorInfo()
            val input = checkNotNull(view.onCreateInputConnection(info))
            info.packageName = "com.example"
            info.inputType = InputType.TYPE_CLASS_TEXT
            ime.onCreateInputMethodInterface().startInput(input,info)
            // Inject parsed options only at the preview boundary. No network or model is involved.
            fun preview() {
                ime.studio.target = checkNotNull(ime.read()?.target())
                ime.studio.result = Answer(listOf("write","email"),"fixture","test",0)
                ime.studio.position = 1
                ime.panel = "Writing"
            }
            preview()
            assertEquals("Please call",view.text.toString())
            ime.studio.apply(false)
            assertEquals("Please email",view.text.toString())
            assertNull(ime.studio.target)
            assertNull(ime.studio.result)
            ime.undo()
            assertEquals("Please call",view.text.toString())
            view.setSelection(7,11)
            preview()
            view.setSelection(0)
            ime.studio.apply(false)
            assertEquals("Please call",view.text.toString())
            view.setSelection(7,11)
            preview()
            ime.studio.apply(true)
            assertEquals("Please callemail",view.text.toString())
            ime.undo()
            assertEquals("Please call",view.text.toString())
        } finally { controller.destroy() }
    }

    @Test fun migrateRecords() = runBlocking {
        val ctx=RuntimeEnvironment.getApplication()
        val name="test.db"
        ctx.openOrCreateDatabase(name,Context.MODE_PRIVATE,null).use {
            it.execSQL("CREATE TABLE records (id TEXT NOT NULL PRIMARY KEY, data BLOB NOT NULL)")
            it.execSQL("INSERT INTO records VALUES ('old', X'01')")
            it.version=1
        }
        val db=Room.databaseBuilder(ctx,LibraryDb::class.java,name).addMigrations(LibraryDb.upgrade).build()
        try {
            val dao=db.records()
            assertEquals(0L,dao.watch().first().single().expiry)
            dao.put(listOf(Record("clip",byteArrayOf(2),5)))
            dao.expire(6)
            assertEquals("old",dao.watch().first().single().id)
        } finally { db.close(); ctx.deleteDatabase(name) }
    }
}
