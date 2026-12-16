package com.autokeyboard.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import androidx.activity.compose.setContent
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import com.autokeyboard.engine.Answer
import com.autokeyboard.engine.Lexicon
import com.autokeyboard.engine.Request
import com.autokeyboard.engine.Preferences
import java.io.File
import java.time.Duration
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="w411dp-h891dp-night-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ComposeHostTest {
    private fun capture(view: View, name: String, height: ()->Int = { view.height }) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(150))
        assertTrue(view.width>0 && view.height>0)
        val image=Bitmap.createBitmap(view.width,height(),Bitmap.Config.ARGB_8888)
        view.draw(Canvas(image))
        val destination = File("build/reports/render/$name.png")
        checkNotNull(destination.parentFile).mkdirs()
        destination.outputStream().use { assertTrue(image.compress(Bitmap.CompressFormat.PNG,100,it)) }
        image.recycle()
    }

    @Test fun composeSurfaces() {
        val screen=Robolectric.buildActivity(MainActivity::class.java).setup()
        val imeController=Robolectric.buildService(AutoIme::class.java).create()
        try {
            val activity=screen.get()
            val root=activity.window.decorView
            val store=(activity.application as AutoApp).storage.get()
            for (i in 1..100) {
                if (store.ready.value) break
                Thread.sleep(10)
            }
            assertTrue(store.ready.value)
            capture(root,"welcome")
            val ime=imeController.get()
            ime.privateMode=false
            ime.words=Lexicon().suggest("Hel","English",emptyList())
            for (name in listOf("Dark","Light","Reference","Tools","Numbers","Hindi","OneHand","Review")) {
                val p=Preferences(theme=if(name=="Light") "Light" else "Dark", numbers=name=="Numbers",
                    language=if(name=="Hindi") "हिन्दी" else "English",
                    hand=if(name=="OneHand") "Right" else "Center")
                if (name=="Tools") ime.barOpen=true
                if (name=="Numbers") ime.barOpen=false
                ime.shift=if (name=="Reference") 1 else 0
                ime.words=if (name=="Reference" || name=="Hindi") emptyList() else Lexicon().suggest("Hel","English",emptyList())
                if (name=="Review") {
                    // Fixed example for the public UI gallery. No provider call or user content.
                    ime.panel="Writing"
                    ime.studio.request=Request("running late see you at 6")
                    ime.studio.result=Answer(listOf("I’m running late. See you at 6!", "Running late, see you at 6."),
                        "OpenRouter", "openrouter/free", 0)
                    ime.studio.compare=true
                }
                var h=0
                activity.setContent {
                    AutoTheme(p) {
                        androidx.compose.foundation.layout.Column(Modifier.onSizeChanged { h=it.height }) {
                            Keyboard(ime,p,emptyList())
                        }
                    }
                }
                capture(root,name) { h }
                if (name=="Review") {
                    assertTrue(h > 0 && h <= root.width)
                    continue
                }
                val expected = if (p.numbers) 555.75f else 473f
                assertEquals(name,root.width * expected/578, h.toFloat(), 2.5f)
            }
        } finally { imeController.destroy(); screen.pause().stop().destroy() }
    }
}
