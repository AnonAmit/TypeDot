package com.autokeyboard.app

import android.content.*
import android.widget.EditText
import android.view.inputmethod.EditorInfo
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.autokeyboard.engine.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DeviceTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun onboardingAndSettings() {
        ui.onNodeWithText("01   Enable keyboard").assertExists()
        ui.onNodeWithText("02   Choose TypeDot").assertExists()
        listOf("Continue to app","Start typing").forEach {
            if (ui.onAllNodesWithText(it).fetchSemanticsNodes().isNotEmpty()) {
                ui.onNodeWithText(it).performScrollTo().performClick()
            }
        }
        ui.waitUntil(5000) { ui.onAllNodesWithText("Settings").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Settings").performClick()
        ui.onNodeWithText("Appearance").performScrollTo().performClick()
        ui.onNodeWithText("Dark").performClick()
        ui.onNodeWithText("Try keyboard").performScrollTo().performClick()
        ui.onNodeWithText("Draft").performTextInput("Hello दुनिया")
        ui.onNodeWithText("Hello दुनिया").assertExists()
    }

    @Test fun bindingAndStorage() {
        val service=context.packageManager.getServiceInfo(ComponentName(context,AutoIme::class.java),0)
        assertEquals(android.Manifest.permission.BIND_INPUT_METHOD,service.permission)
        val vault=Vault()
        val sealed=vault.seal("test","private fixture")
        assertEquals("private fixture",vault.open("test",sealed))
        assertTrue(runCatching { vault.open("other",sealed) }.isFailure)
        sealed[sealed.lastIndex]=0x7f.toByte().let { (sealed.last().toInt() xor it.toInt()).toByte() }
        assertTrue(runCatching { vault.open("test",sealed) }.isFailure)
    }

    @Test fun databaseUpgradeAndExpiry() = runBlocking {
        val dbName="migration-test.db"
        context.deleteDatabase(dbName)
        context.openOrCreateDatabase(dbName,Context.MODE_PRIVATE,null).use {
            it.execSQL("CREATE TABLE records (id TEXT NOT NULL PRIMARY KEY, data BLOB NOT NULL)")
            it.execSQL("INSERT INTO records VALUES ('old', X'01')")
            it.version=1
        }
        val db=Room.databaseBuilder(context,LibraryDb::class.java,dbName).addMigrations(LibraryDb.upgrade).build()
        try {
            val dao=db.records()
            assertEquals(0L,dao.watch().first().single().expiry)
            dao.put(listOf(Record("clip",byteArrayOf(2),5)))
            dao.expire(6)
            assertEquals("old",dao.watch().first().single().id)
        } finally { db.close(); context.deleteDatabase(dbName) }
    }
    @Test fun encryptedPreferencesRoundTrip() = runBlocking {
        val store=(context.applicationContext as AutoApp).storage.get()
        val before=store.prefs.first()
        try {
            store.change { it.copy(font=26,language="Hinglish") }
            val restored=withTimeout(5000) { store.prefs.first { it.font==26 && it.language=="Hinglish" } }
            assertEquals(26,restored.font)
        } finally { store.change { before } }
    }

    // Runs on Android's actual regex engine, independently of any provider account.
    @Test fun initializeWritingOnDevice() {
        val prefs=Preferences(primary="OpenRouter",mode="Cloud")
            .withConfig(ProviderConfig("OpenRouter","fixture",enabled=true))
        for (action in listOf("Improve","Rewrite","Grammar","Translate")) {
            val request=Request("please call",action,prompt="Natural Hinglish")
            val prepared=plan(request,prefs,emptyList())
            assertTrue(prepared.system.contains("the JSON field input_text"))
            assertFalse(prepared.system.contains(request.text))
            assertEquals("OpenRouter",Router().route(prefs,prepared,true).single().id)
        }
    }

    @Test fun realConnection() {
        ui.runOnUiThread {
            val input=EditText(ui.activity)
            input.setText("one two")
            input.setSelection(4,7)
            val connection=checkNotNull(input.onCreateInputConnection(EditorInfo()))
            val port=ConnectionPort(connection,1L,"fixture")
            val range=port.read()!!.target()!!
            assertTrue(port.replace(range,"तीन"))
            assertEquals("one तीन",input.text.toString())
            assertFalse(port.replace(range,"stale"))
            assertTrue(port.replace(range.reverse("तीन"),"two"))
            assertEquals("one two",input.text.toString())
        }
    }
}
