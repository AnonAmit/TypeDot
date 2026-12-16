package com.autokeyboard.app

import android.app.Activity
import android.content.*
import android.os.Build
import android.os.Bundle
import androidx.activity.*
import androidx.activity.compose.setContent
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.autokeyboard.engine.*

// This is the single screenshot-enabled activity. It has no editable or user-
// supplied content. Validate the three identifiers again before rendering.
internal fun errorIntent(context: Context, failure: ServiceFailure) =
    Intent(context,ErrorActivity::class.java).apply {
        if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        putExtra("provider",failure.service)
        putExtra("code",failure.code)
        putExtra("kind",failure.kind.name)
    }

internal fun readFailure(intent: Intent): ServiceFailure? {
    val provider=intent.getStringExtra("provider")?.takeIf { it in providers } ?: return null
    val code=intent.getIntExtra("code",0).takeIf { it in 400..599 } ?: return null
    val kind=FailureKind.entries.find { it.name==intent.getStringExtra("kind") } ?: return null
    return ServiceFailure(provider,code,kind)
}

internal fun errorSummary(failure: ServiceFailure) =
    "TypeDot ${BuildConfig.VERSION_NAME} • Android API ${Build.VERSION.SDK_INT}\n${failure.title} • ${failure.kind.name}\n${failure.kind.help}"

@Composable internal fun ErrorActions(failure: ServiceFailure) {
    val context=LocalContext.current
    var copied by remember(failure) { mutableStateOf(false) }
    Pill(if (copied) "Copied" else "Copy error") {
        context.getSystemService(ClipboardManager::class.java).setPrimaryClip(
            ClipData.newPlainText("TypeDot error",errorSummary(failure)))
        copied=true
    }
    Pill("Screenshot") { context.startActivity(errorIntent(context,failure)) }
}

class ErrorActivity : ComponentActivity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val failure=readFailure(intent) ?: run { finish(); return }
        enableEdgeToEdge()
        setContent {
            AutoTheme(Preferences(theme="Dark")) {
                Surface(Modifier.fillMaxSize(),color=colors.background) {
                    Column(Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(22.dp),
                        verticalArrangement=Arrangement.spacedBy(18.dp)) {
                        Label("Error report")
                        Wordmark()
                        Panel {
                            Text(failure.title,style=MaterialTheme.typography.headlineSmall)
                            Text(failure.kind.help)
                            HorizontalDivider()
                            Note(failure.kind.name.replace('_',' '))
                            Note("Version ${BuildConfig.VERSION_NAME}   ·   Android API ${Build.VERSION.SDK_INT}")
                        }
                        Note("You can take a screenshot here. This report leaves out your draft, model, account information and API key.")
                        var copied by remember { mutableStateOf(false) }
                        Button({
                            getSystemService(ClipboardManager::class.java).setPrimaryClip(
                                ClipData.newPlainText("TypeDot error",errorSummary(failure)))
                            copied=true
                        },Modifier.fillMaxWidth()) { Text(if (copied) "Copied" else "Copy error") }
                        OutlinedButton({finish()},Modifier.fillMaxWidth()) { Text("Close",color=colors.onSurface) }
                    }
                }
            }
        }
    }
}
