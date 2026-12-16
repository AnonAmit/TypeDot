package com.autokeyboard.app

import android.content.res.Configuration
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// The app only reads its own window's IME inset. Do not request or store text
// from this field, take screenshots, or attempt to inspect another keyboard.
@Composable internal fun MatchHeight(store: Store) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val portrait = LocalConfiguration.current.orientation == Configuration.ORIENTATION_PORTRAIT
    val px = WindowInsets.ime.getBottom(density)
    val height = px / density.density
    val imm = remember(context) { context.getSystemService(InputMethodManager::class.java) }
    var message by remember { mutableStateOf("") }
    var stable by remember(px) { mutableStateOf(false) }
    LaunchedEffect(px) {
        if (px > 0) { delay(350); stable = true }
    }
    val scope = rememberCoroutineScope()
    var saving by remember { mutableStateOf(false) }
    Note("Use portrait mode with Gboard docked at full width. This measures its height, including the navigation area. No typing is needed.")
    OutlinedTextField("", {}, Modifier.fillMaxWidth(), singleLine=true,
        label={ Text("Tap to open the keyboard") })
    OutlinedButton({ imm.showInputMethodPicker() }) { Text("Choose Gboard") }
    val available = portrait && stable && height in 180f..520f
    Text(when {
        !portrait -> "Rotate your phone to portrait."
        px == 0 -> "Open the keyboard above."
        !stable -> "Measuring…"
        !available -> "Use a docked keyboard at its usual height."
        else -> "Visible keyboard height · $px px"
    })
    Button({
        val keyboard = Settings.Secure.getString(context.contentResolver,Settings.Secure.DEFAULT_INPUT_METHOD)
            ?.substringBefore('/')
        if (keyboard == context.packageName || keyboard.isNullOrBlank()) {
            message="Choose Gboard before saving the height."
        } else {
            saving=true
            scope.launch {
                try {
                    store.change { it.referenceSize().copy(matchedHeightDp=height) }
                    message="Height saved. Select TypeDot in the picker."
                    imm.showInputMethodPicker()
                } catch (cancel: kotlinx.coroutines.CancellationException) {
                    throw cancel
                } catch (_: Exception) {
                    message="Could not finish setup. Check the keyboard settings."
                } finally { saving=false }
            }
        }
    },enabled=available && !saving) { Text("Save height and switch back") }
    if (message.isNotBlank()) Note(message)
    Note("Saving restores the full-width four-row layout. AI and language settings stay as they are.")
}
