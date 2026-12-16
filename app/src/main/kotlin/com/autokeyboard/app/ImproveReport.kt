package com.autokeyboard.app

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.Process
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.edit
import com.autokeyboard.engine.AiError
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext

// No free-form values can enter the report. Never persist exception messages,
// provider IDs, editor package names, prompts, text, responses or clipboard data.
internal enum class Step {
    TAP, PREPARING, PROVIDER, RECEIVING, PREVIEW, NO_EDITOR, NO_RANGE, EDITOR_CHANGED,
    SELECTION_CHANGED, RESTARTED, INPUT_ENDED, WINDOW_CLOSED, SERVICE_ENDED, CANCELLED,
    CONFIGURATION, CREDENTIALS, HTTP_402, HTTP_403, RATE_LIMIT, NETWORK, TIMEOUT, INVALID_OUTPUT, MODEL_ERROR,
    GENERATION_ERROR, INTERRUPTED, CRASH, NATIVE_CRASH, LOW_MEMORY, ANR, SYSTEM_EXIT
}

internal fun failureStep(error: Exception): Step {
    if (error !is AiError) return Step.GENERATION_ERROR
    when (error.failure?.code) {
        401 -> return Step.CREDENTIALS
        402 -> return Step.HTTP_402
        403 -> return Step.HTTP_403
        429 -> return Step.RATE_LIMIT
    }
    val reason = error.explanation
    return when {
        reason.startsWith("No available model") -> Step.CONFIGURATION
        reason.contains("credentials") || reason.contains("API key") -> Step.CREDENTIALS
        reason.contains("rate limited") -> Step.RATE_LIMIT
        reason.contains("timed out") -> Step.TIMEOUT
        reason.startsWith("Cannot reach") -> Step.NETWORK
        reason.contains("alternatives") || reason.contains("malformed") -> Step.INVALID_OUTPUT
        else -> Step.MODEL_ERROR
    }
}

internal class ImproveReport(private val app: Context) {
    private val storage by lazy { app.getSharedPreferences("improve_test",Context.MODE_PRIVATE) }
    private var running = false
    val armed = MutableStateFlow(false)
    val steps by lazy {
        val saved=storage.getString("steps","").orEmpty().split(',').mapNotNull { code ->
            Step.entries.firstOrNull { it.name == code }
        }
        MutableStateFlow(saved)
    }

    @Synchronized fun arm() {
        clear()
        armed.value = true
    }
    @Synchronized fun clear() {
        armed.value = false
        running = false
        steps.value = emptyList()
        storage.edit { clear() }
    }
    @Synchronized fun begin() {
        if (!armed.value) return
        armed.value = false
        running = true
        storage.edit {
            putInt("pid", Process.myPid())
            putLong("started", System.currentTimeMillis())
        }
        record(Step.TAP)
    }
    @Synchronized fun record(step: Step) {
        if (!running || steps.value.lastOrNull() == step) return
        val next = steps.value.take(11) + step
        running = step in setOf(Step.TAP,Step.PREPARING,Step.PROVIDER,Step.RECEIVING)
        storage.edit {
            putString("steps", next.joinToString(",") { it.name })
            putBoolean("unfinished", running)
        }
        steps.value = next
    }

    // If the process stopped mid-test, use only Android's numeric exit reason.
    // Never open system traces or query another app's history.
    @Synchronized fun recover() {
        if (running || !storage.getBoolean("unfinished",false)) return
        val pid=storage.getInt("pid",0)
        val started=storage.getLong("started",Long.MAX_VALUE)
        val reason = if (Build.VERSION.SDK_INT >= 30 && pid > 0) runCatching {
            app.getSystemService(ActivityManager::class.java)
                .getHistoricalProcessExitReasons(app.packageName,pid,1)
                .firstOrNull { it.timestamp >= started }?.reason
        }.getOrNull() else null
        running=true
        record(when(reason) {
            ApplicationExitInfo.REASON_CRASH -> Step.CRASH
            ApplicationExitInfo.REASON_CRASH_NATIVE -> Step.NATIVE_CRASH
            ApplicationExitInfo.REASON_ANR -> Step.ANR
            ApplicationExitInfo.REASON_LOW_MEMORY -> Step.LOW_MEMORY
            null -> Step.INTERRUPTED
            else -> Step.SYSTEM_EXIT
        })
    }
}

internal fun formatReport(steps: List<Step>) =
    "TypeDot ${BuildConfig.VERSION_NAME} • Android API ${Build.VERSION.SDK_INT}\nImprove • " + steps.joinToString(" > ") { it.name }

@Composable internal fun DiagnosticPanel(report: ImproveReport, playground: () -> Unit) {
    val context=LocalContext.current
    val armed by report.armed.collectAsState()
    val steps by report.steps.collectAsState()
    var copied by remember(steps) { mutableStateOf(false) }
    LaunchedEffect(report) { withContext(Dispatchers.IO) { report.recover() } }
    Panel {
        Text("Improve test", style=MaterialTheme.typography.titleMedium)
        Note("Save status codes for one tap on Improve. No text, account details or keys are included. Nothing is sent automatically.")
        if (steps.isNotEmpty()) {
            val text=formatReport(steps)
            Text(text)
            Button({
                context.getSystemService(ClipboardManager::class.java)
                    .setPrimaryClip(ClipData.newPlainText("TypeDot diagnostics",text))
                copied=true
            }) { Text(if (copied) "Copied" else "Copy report") }
        }
        if (armed) {
            Note("Ready. Type a sample in Playground, tap Improve, then return here. Your usual AI settings apply.")
            Button(playground) { Text("Open Playground") }
        } else {
            Button({ report.arm() }) { Text(if (steps.isEmpty()) "Capture next Improve" else "Test again") }
        }
        if (armed || steps.isNotEmpty()) TextButton({ report.clear() }) { Text("Clear test") }
    }
}
