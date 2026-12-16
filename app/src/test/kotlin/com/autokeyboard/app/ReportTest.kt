package com.autokeyboard.app

import android.content.Intent
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.WindowManager
import com.autokeyboard.engine.*
import java.io.File
import java.time.Duration
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[36],qualifiers="w411dp-h891dp-night-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ReportTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val example=ServiceFailure("OpenRouter",402,FailureKind.CREDITS)

    @Test fun renamedAppKeepsItsInstallationIdentity() {
        val pm=app.packageManager
        assertEquals("com.autokeyboard.app",app.packageName)
        assertEquals("TypeDot",pm.getApplicationLabel(app.applicationInfo).toString())
        val launcher=pm.getActivityInfo(android.content.ComponentName(app, MainActivity::class.java),0)
        val ime=pm.getServiceInfo(android.content.ComponentName(app, AutoIme::class.java),0)
        assertEquals("TypeDot",launcher.loadLabel(pm).toString())
        assertEquals("TypeDot",ime.loadLabel(pm).toString())
        val prefix="TypeDot ${BuildConfig.VERSION_NAME} •"
        assertTrue(errorSummary(example).startsWith(prefix))
        assertTrue(formatReport(listOf(Step.TAP)).startsWith(prefix))
        val launcherIcon=app.getDrawable(launcher.iconResource) as android.graphics.drawable.AdaptiveIconDrawable
        assertNotNull(launcherIcon.monochrome)
        val icon=checkNotNull(launcherIcon.foreground)
        val image=Bitmap.createBitmap(324,324,Bitmap.Config.ARGB_8888)
        Canvas(image).apply {
            drawColor(android.graphics.Color.rgb(8,8,8))
            icon.setBounds(0,0,324,324)
            icon.draw(this)
        }
        assertEquals(android.graphics.Color.WHITE,image.getPixel(150,162))
        assertEquals(android.graphics.Color.rgb(255,51,51),image.getPixel(210,216))
        File("build/reports/render").mkdirs()
        File("build/reports/render/TypeDot.png").outputStream().use {
            assertTrue(image.compress(Bitmap.CompressFormat.PNG,100,it))
        }
        image.recycle()
    }

    @Test fun fixedCodesOnly() {
        val intent = errorIntent(app,example).putExtra("message","private-fixture")
        assertEquals(example,readFailure(intent))
        val text = errorSummary(checkNotNull(readFailure(intent)))
        assertTrue(text.contains("HTTP 402"))
        assertFalse(text.contains("private-fixture"))
        assertNull(readFailure(intent.putExtra("provider","private-fixture")))
        assertNull(readFailure(errorIntent(app,example).putExtra("kind","private-fixture")))
        assertNull(readFailure(Intent()))
    }

    @Test fun diagnosticsAreOptInAndCaptureOnlyOneAttempt() {
        val report=ImproveReport(app)
        report.clear()
        report.begin()
        report.record(Step.PROVIDER)
        assertTrue(report.steps.value.isEmpty())
        report.arm()
        report.begin()
        report.record(Step.PREPARING)
        report.record(Step.PROVIDER)
        report.record(failureStep(AiError("private-fixture",failure=example)))
        report.record(Step.WINDOW_CLOSED)
        report.begin()
        report.record(Step.PREVIEW)
        val restored=ImproveReport(app)
        restored.recover()
        assertEquals(listOf(Step.TAP,Step.PREPARING,Step.PROVIDER,Step.HTTP_402),restored.steps.value)
        assertFalse(formatReport(restored.steps.value).contains("private-fixture"))
        assertFalse(app.getSharedPreferences("improve_test",Context.MODE_PRIVATE).all.toString().contains("private-fixture"))
        restored.clear()
        assertTrue(ImproveReport(app).steps.value.isEmpty())
    }

    @Test fun interruptedCaptureSurvivesRestart() {
        ImproveReport(app).apply { arm(); begin(); record(Step.PREPARING) }
        val restored=ImproveReport(app)
        restored.recover()
        assertEquals(Step.INTERRUPTED,restored.steps.value.last())
        restored.clear()
    }

    @Test fun errorPageAllowsScreenshotAndRemainsPrivateToApp() {
        val controller=Robolectric.buildActivity(ErrorActivity::class.java,errorIntent(app,example)).setup()
        try {
            val activity=controller.get()
            assertFalse(app.packageManager.getActivityInfo(activity.componentName,0).exported)
            assertEquals(0,activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE)
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(200))
            val view=activity.window.decorView
            val image=Bitmap.createBitmap(view.width,view.height,Bitmap.Config.ARGB_8888)
            view.draw(Canvas(image))
            File("build/reports/render").mkdirs()
            File("build/reports/render/http402.png").outputStream().use {
                assertTrue(image.compress(Bitmap.CompressFormat.PNG,100,it))
            }
            image.recycle()
        } finally { controller.pause().stop().destroy() }
    }
}
