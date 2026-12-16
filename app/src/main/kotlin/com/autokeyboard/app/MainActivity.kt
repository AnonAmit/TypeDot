package com.autokeyboard.app

import android.content.*
import android.os.Bundle
import android.provider.Settings
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import androidx.activity.*
import androidx.activity.compose.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.lifecycle.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.autokeyboard.engine.*
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel class SettingsModel @Inject constructor(val store: Store, val writer: Writer) : ViewModel() {
    val prefs = store.prefs
    val library = store.items
}
@AndroidEntryPoint class MainActivity : ComponentActivity() {
    private val vm by viewModels<SettingsModel>()
    private var enabled by mutableStateOf(false)
    private var selected by mutableStateOf(false)
    private val imm get() = getSystemService(InputMethodManager::class.java)
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) checkKeyboard()
    }
    override fun onResume() {
        super.onResume()
        checkKeyboard()
    }
    private fun checkKeyboard() {
        enabled = imm.enabledInputMethodList.any { it.packageName == packageName }
        selected = Settings.Secure.getString(contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
            ?.substringBefore("/") == packageName
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        val shared = if (intent.action == Intent.ACTION_SEND)
            intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.take(4000)?.toString().orEmpty() else ""
        setContent {
            val p by vm.prefs.collectAsStateWithLifecycle()
            val ready by vm.store.ready.collectAsStateWithLifecycle()
            val items by vm.library.collectAsStateWithLifecycle()
            val error by vm.store.error.collectAsStateWithLifecycle()
            var page by rememberSaveable { mutableStateOf(if (intent.getBooleanExtra("voice", false)) "Voice" else if (shared.isEmpty()) "Home" else "Playground") }
            var draft by remember { mutableStateOf(shared) }
            val tabs = listOf("Home", "AI", "Library", "Settings")
            var tab by rememberSaveable { mutableStateOf("Home") }
            val go: (String) -> Unit = { page = it; if (it in tabs) tab = it }
            BackHandler(page != tab || tab != "Home") { go(if (page == tab) "Home" else tab) }
            AutoTheme(p) {
                Surface(Modifier.fillMaxSize(), color = colors.background) {
                    if (!ready) {
                        Box(Modifier.fillMaxSize().padding(horizontal = 36.dp), contentAlignment = Alignment.Center) {
                            Wordmark(height = 32)
                        }
                        return@Surface
                    }
                    Column(Modifier.safeDrawingPadding().imePadding(), horizontalAlignment = Alignment.CenterHorizontally) {
                        val setup = !p.started && page == "Home"
                        Column(Modifier.widthIn(max = 660.dp).fillMaxWidth().weight(1f)
                            .verticalScroll(key(page) { rememberScrollState() }).padding(D.gutter),
                            verticalArrangement = Arrangement.spacedBy(D.pad)) {
                            if (page != tab) Pill("‹  $tab") { go(tab) }
                            if (error.isNotBlank()) Note(error)
                            if (page == "Home" || page == "Setup") {
                                Label(if (setup) "Welcome" else "Type. Improve. Express.")
                                Wordmark(height = 34)
                                if (setup) {
                                    Text("Type. Improve. Express.", fontSize = 23.sp)
                                    Note("Type in English, Hindi or Hinglish. Improve a message in place and choose exactly what goes into your draft.")
                                    KeyRows(p,height=40f)
                                    Note("Android allows your chosen keyboard to read editable text. Cloud writing, learning and clipboard history are off initially. You can change them at any time.")
                                }
                                Panel {
                                    Link("01   Enable keyboard", if (enabled) "Enabled" else "Open Android input settings") {
                                        startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
                                    }
                                    Link("02   Choose TypeDot", if (selected) "Current keyboard" else "Open system picker") {
                                        imm.showInputMethodPicker()
                                    }
                                }
                                if (setup) Button({ vm.store.update { it.copy(started = true) } }, Modifier.fillMaxWidth()) {
                                    Text(if (selected) "Start typing" else "Continue to app", color = Color.Black)
                                } else if (page == "Home") {
                                    Panel {
                                        Label(p.mode + "  /  " + p.primary)
                                        Text(p.config(p.primary).model.ifBlank { "Choose a model" }, fontSize = 22.sp)
                                        Note("${items.resolve(Kind.Tone,p.tone)?.name.orEmpty()}  ·  ${items.resolve(Kind.Persona,p.persona)?.name ?: "No persona"}")
                                        Note("${p.calls} successful rewrites   ·   ${p.tokens} reported tokens")
                                        Pill("Manage AI") { go("AI") }
                                    }
                                    Panel { Label("Keyboard preview"); KeyRows(p) }
                                    Note("Offline models installed   ·   ${catalogue.count(vm.writer.models::installed)}")
                                    Link("Playground", "Try a draft and preview alternatives") { go("Playground") }
                                    Link("Privacy", "Learning ${if(p.learn) "on" else "off"}   ·   Clipboard ${if(p.history) "on" else "off"}") { go("Privacy") }
                                    Link("Keyboard", "Layout, height, sound and haptics") { go("Keyboard") }
                                }
                            } else {
                                Matrix(page.substringBefore("/"))
                                if (page == "Playground") {
                                    Note("Tap below to open the current keyboard. Select a phrase or leave the cursor in your message and tap Improve.")
                                    Field("Draft", draft, lines = 5) { draft = it }
                                    Pill("Clear") { draft = "" }
                                } else Screens(page, p, items, vm, go)
                            }
                        }
                        if (!setup) Row(Modifier.widthIn(max = 660.dp).fillMaxWidth().background(colors.surface)
                            .padding(vertical = 8.dp)) {
                            tabs.forEach { name ->
                                Column(Modifier.weight(1f).clickable { go(name) }.padding(vertical = 9.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally) {
                                    Box(Modifier.size(6.dp).background(if (tab == name) colors.primary else Color.Transparent,D.card))
                                    Text(name, color = if (tab == name) colors.onSurface else muted,
                                        fontWeight = FontWeight.Medium, fontSize = 14.sp)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

