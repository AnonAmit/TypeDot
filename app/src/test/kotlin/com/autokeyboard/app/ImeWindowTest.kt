package com.autokeyboard.app

import android.os.Binder
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.ExtractedText
import com.autokeyboard.engine.*
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response as HttpResponse
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import kotlinx.coroutines.runBlocking
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.text.InputType
import java.time.Duration
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[36],qualifiers="w411dp-h891dp-night-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ImeWindowTest {
    @Test fun chatWindow() = exerciseChat(false)
    @Test fun destroyWithActiveEditor() = exerciseChat(true)
    private fun exerciseChat(leaveOpen: Boolean) {
        val service = Robolectric.buildService(AutoIme::class.java).create()
        val ime = service.get()
        try {
            val editor = EditText(ime)
            editor.setText("hello there")
            editor.setSelection(editor.length())
            val info = EditorInfo()
            val connection = requireNotNull(editor.onCreateInputConnection(info))
            info.packageName = "com.example.chat"
            info.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_VARIATION_SHORT_MESSAGE
            val input = ime.onCreateInputMethodInterface()
            // Robolectric does not implement WindowContext display area attachment.
            ime.window.javaClass.getDeclaredMethod("setToken",android.os.IBinder::class.java)
                .apply { isAccessible = true }.invoke(ime.window,Binder())
            input.startInput(connection, info)
            ime.showWindow(true)
            val main=shadowOf(Looper.getMainLooper())
            main.idleFor(Duration.ofMillis(180))
            val decor = requireNotNull(ime.window.window).decorView
            assertTrue(decor.isAttachedToWindow)
            assertTrue(ime.isInputViewShown)
            assertTrue(decor.width > 0)
            fun findKeyboard(v: android.view.View): androidx.compose.ui.platform.ComposeView? {
                if (v is androidx.compose.ui.platform.ComposeView) return v
                if (v is android.view.ViewGroup) for (i in 0 until v.childCount) {
                    findKeyboard(v.getChildAt(i))?.let { return it }
                }
                return null
            }
            val keys = requireNotNull(findKeyboard(decor))
            assertTrue(keys.hasComposition)
            assertTrue(keys.height>0)
            if (!leaveOpen) {
                // Coordinates are relative to the 578 x 473 portrait keyboard.
                fun tap(x: Float,y: Float) {
                    val whenDown=SystemClock.uptimeMillis()
                    for (action in listOf(MotionEvent.ACTION_DOWN,MotionEvent.ACTION_UP)) {
                        val e=MotionEvent.obtain(whenDown,SystemClock.uptimeMillis(),action,
                            keys.width*x/578f,keys.width*y/578f,0)
                        try { keys.dispatchTouchEvent(e) } finally { e.recycle() }
                        main.idleFor(Duration.ofMillis(48))
                    }
                }
                val fullHeight = keys.height
                assertEquals("Docked IME height",keys.width*473f/578f,fullHeight.toFloat(),3f)
                tap(514f,436f)
                assertEquals("Android's globe area must never trigger Enter","hello there",editor.text.toString())
                assertEquals("",ime.panel)
                tap(318f,355f)
                assertEquals("hello there ",editor.text.toString())
                tap(531f,272f)
                assertEquals("hello there",editor.text.toString())
                tap(45f,355f)
                assertEquals(1,ime.layer)
                tap(45f,355f)
                assertEquals(0,ime.layer)
                tap(174f,355f)
                assertEquals("Emoji",ime.panel)
                ime.cancelPanel()
                main.idleFor(Duration.ofMillis(100))
                assertEquals(fullHeight, keys.height)
                val openBefore = ime.barOpen
                tap(30f,32f)
                assertEquals(!openBefore,ime.barOpen)
                tap(30f,32f)
                assertEquals(openBefore,ime.barOpen)
                assertEquals(fullHeight,keys.height)
            }
            ime.key("!")
            assertEquals("hello there!",editor.text.toString())
            // Exercise the same tap even if predictions arrive mid-gesture.
            if (leaveOpen) {
                ime.words = emptyList()
                main.idleFor(Duration.ofMillis(64))
            }
            val start=SystemClock.uptimeMillis()
            val scale=keys.resources.displayMetrics.density
            val x = 94*scale
            for (action in listOf(MotionEvent.ACTION_DOWN,MotionEvent.ACTION_UP)) {
                val event=MotionEvent.obtain(start,SystemClock.uptimeMillis(),action,x,23*scale,0)
                try { assertTrue(keys.dispatchTouchEvent(event)) } finally { event.recycle() }
                if (leaveOpen && action==MotionEvent.ACTION_DOWN) ime.words=listOf("Hello","Help")
                main.idleFor(Duration.ofMillis(32))
            }
            assertEquals("Writing",ime.panel)
            val request=checkNotNull(ime.studio.request)
            assertEquals("Improve",request.action)
            assertEquals("hello there!",request.text)
            // Default offline mode has no model. Wait for the expected error.
            for (i in 1..100) {
                if (ime.studio.status.startsWith("No available model")) break
                Thread.sleep(10)
                main.idleFor(Duration.ofMillis(10))
            }
            assertTrue(ime.studio.status,ime.studio.status.startsWith("No available model"))
            if (!leaveOpen) {
                // Pass the captured request through the real router, chat adapter
                // and parser with a local fixture. No connection leaves this test.
                val answer=routeOpenRouter(request)
                assertEquals("OpenRouter",answer.provider)
                assertEquals(2,answer.options.size)
                ime.studio.result=answer
                main.idleFor(Duration.ofMillis(100))
                assertEquals("hello there!",editor.text.toString())
                ime.studio.apply(false)
                assertEquals(answer.options.first(),editor.text.toString())
                ime.undo()
                assertEquals("hello there!",editor.text.toString())
            }
            ime.cancelPanel()
            ime.hideWindow()
            main.idleFor(Duration.ofMillis(50))
            input.restartInput(connection,info)
            ime.showWindow(true)
            main.idleFor(Duration.ofMillis(150))
            assertTrue(ime.isInputViewShown)
            if (!leaveOpen) ime.hideWindow()
        } finally { service.destroy() }
    }

    private fun routeOpenRouter(request: Request) = runBlocking {
        val prefs=Preferences(mode="Cloud",primary="OpenRouter")
            .withConfig(ProviderConfig("OpenRouter","fixture",enabled=true))
        val client=OkHttpClient.Builder().addInterceptor { chain ->
            val req=chain.request()
            check(req.url.toString()=="https://openrouter.ai/api/v1/chat/completions")
            check(req.header("Authorization")=="Bearer fixture")
            val response="""{"choices":[{"message":{"content":"[\"Hello there!\",\"Hi there!\"]"}}]}"""
            HttpResponse.Builder().request(req).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(response.toResponseBody("application/json".toMediaType())).build()
        }.build()
        Router().run(prefs,plan(request,prefs,emptyList()),true,{ CloudProvider(it,"fixture",client) })
    }

    @Test fun extractionFailureLeavesDraftUntouched() {
        val editor=EditText(org.robolectric.RuntimeEnvironment.getApplication())
        editor.setText("draft")
        val port=ConnectionPort(object: BaseInputConnection(editor,true) {
            override fun getExtractedText(request: ExtractedTextRequest?, flags: Int): ExtractedText? {
                throw IllegalStateException("Editor disconnected")
            }
        },1L,"test")
        assertNull(port.read())
        assertEquals("draft",editor.text.toString())
    }
}
