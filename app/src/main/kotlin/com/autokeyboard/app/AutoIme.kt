package com.autokeyboard.app

import android.content.*
import android.icu.text.BreakIterator
import android.inputmethodservice.InputMethodService
import android.media.AudioManager
import android.os.SystemClock
import android.text.InputType
import android.view.*
import android.view.inputmethod.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.*
import androidx.lifecycle.*
import androidx.savedstate.*
import com.autokeyboard.engine.*
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.*
import java.util.Locale
import javax.inject.Inject

@AndroidEntryPoint class AutoIme : InputMethodService(), LifecycleOwner, ViewModelStoreOwner,
    SavedStateRegistryOwner, EditorPort {
    @Inject lateinit var store: Store
    @Inject lateinit var writer: Writer
    val studio = Studio(this)
    internal val report get() = (application as AutoApp).report
    private val registry = LifecycleRegistry(this)
    private val saved = SavedStateRegistryController.create(this)
    override val lifecycle get() = registry
    override val viewModelStore = ViewModelStore()
    override val savedStateRegistry get() = saved.savedStateRegistry
    val p get() = store.prefs.value
    val entries get() = store.items.value
    private var serial = 0L
    var privateMode by mutableStateOf(true)
    var app by mutableStateOf("")
    var panel by mutableStateOf("")
    var notice by mutableStateOf("")
    var shift by mutableIntStateOf(0)
    private var lastShift = -1000L
    private var lastSpace = 0L
    var layer by mutableIntStateOf(0)
    var selecting by mutableStateOf(false)
    var words by mutableStateOf(emptyList<String>())
    var alternatives by mutableStateOf(emptyList<String>())
    // Keep the full pill toolbar at rest. Suggestions share its height while
    // typing, and an explicit choice lasts for the current input session.
    private var toolbarChoice by mutableStateOf<Boolean?>(null)
    var barOpen: Boolean
        get() = toolbarChoice ?: words.isEmpty()
        set(value) { toolbarChoice = value }
    var enter by mutableStateOf("↵")
    private var lexicon = Lexicon()
    private var suggestJob: Job? = null
    private var previous by mutableStateOf<Pair<Range,String>?>(null)
    val canUndo get() = previous != null
    private val ic get() = currentInputConnection
    private val personal get() = entries.filter { it.kind == Kind.Word }.sortedByDescending { it.order }.map { it.name }
    override fun onCreate() {
        super.onCreate()
        saved.performRestore(null)
        registry.currentState = Lifecycle.State.CREATED
        lifecycleScope.launch {
            lexicon = withContext(Dispatchers.IO) { Lexicon(assets.open("en.txt").bufferedReader().use { it.readLines() }) }
            if (isInputViewShown) refresh()
        }
    }
    override fun onCreateInputView(): View {
        val imeWindow = requireNotNull(window.window)
        imeWindow.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        val decor = imeWindow.decorView
        decor.setViewTreeLifecycleOwner(this)
        decor.setViewTreeViewModelStoreOwner(this)
        decor.setViewTreeSavedStateRegistryOwner(this)
        return ComposeView(this).apply {
            setContent {
                val prefs by store.prefs.collectAsState()
                val items by store.items.collectAsState()
                AutoTheme(prefs) { Keyboard(this@AutoIme,prefs,items) }
            }
        }
    }
    override fun onEvaluateFullscreenMode() = false
    override fun onStartInput(info: EditorInfo?, restarting: Boolean) {
        super.onStartInput(info,restarting)
        report.record(Step.RESTARTED)
        reset()
        app = info?.packageName.orEmpty()
        privateMode = info == null || app.isBlank() || Privacy.privateField(info.inputType,info.imeOptions,
            "${info.hintText} ${info.fieldName} ${info.privateImeOptions}")
        val type = (info?.inputType ?: 0) and InputType.TYPE_MASK_CLASS
        layer = if (type == InputType.TYPE_CLASS_NUMBER || type == InputType.TYPE_CLASS_PHONE ||
            type == InputType.TYPE_CLASS_DATETIME) 1 else 0
        enter = when(action()) {
            2 -> "Go"; 3 -> "Find"; 4 -> "Send"; 5 -> "Next"; 6 -> "Done"; 7 -> "Prev"; else -> "↵"
        }
    }
    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info,restarting)
        registry.currentState = Lifecycle.State.RESUMED
        refresh()
    }
    override fun onWindowHidden() {
        report.record(Step.WINDOW_CLOSED)
        super.onWindowHidden()
    }
    override fun onFinishInputView(finishingInput: Boolean) {
        report.record(if (finishingInput) Step.INPUT_ENDED else Step.WINDOW_CLOSED)
        reset()
        registry.currentState = Lifecycle.State.CREATED
        super.onFinishInputView(finishingInput)
    }
    override fun onFinishInput() { report.record(Step.INPUT_ENDED); reset(); super.onFinishInput() }
    override fun onDestroy() {
        report.record(Step.SERVICE_ENDED)
        reset()
        // The framework may call onFinishInputView from super.onDestroy.
        // Let it finish the active editor before ending the Compose lifecycle.
        try {
            super.onDestroy()
        } finally {
            registry.currentState = Lifecycle.State.DESTROYED
            viewModelStore.clear()
            store.task { writer.models.unload() }
        }
    }
    private fun reset() {
        cancelPanel()
        studio.clear()
        serial++
        suggestJob?.cancel()
        shift = 0; selecting = false; words = emptyList(); panel = ""; notice = ""
        previous = null; alternatives = emptyList(); lastSpace = 0; lastShift = -1000L
        toolbarChoice = null
    }
    override fun onUpdateSelection(oldSelStart: Int, oldSelEnd: Int, newSelStart: Int, newSelEnd: Int,
        candidatesStart: Int, candidatesEnd: Int) {
        super.onUpdateSelection(oldSelStart,oldSelEnd,newSelStart,newSelEnd,candidatesStart,candidatesEnd)
        if (oldSelStart != newSelStart || oldSelEnd != newSelEnd) {
            if (studio.target != null) { report.record(Step.SELECTION_CHANGED); cancelPanel(); notice = "Selection changed. Try again." }
            refresh()
        }
    }
    private fun action(): Int {
        val flags = currentInputEditorInfo?.imeOptions ?: return 0
        return if (flags and EditorInfo.IME_FLAG_NO_ENTER_ACTION == 0) flags and EditorInfo.IME_MASK_ACTION else 0
    }
    override fun read(): Snapshot? {
        if (privateMode) return null
        return ConnectionPort(ic ?: return null,serial,app).read()
    }
    override fun select(start: Int, end: Int) = ic?.setSelection(start,end) == true
    override fun commit(value: String) = ic?.commitText(value,1) == true
    fun write(range: Range, value: String) {
        if (read() == range.snapshot && ic?.finishComposingText() == true && replace(range,value)) {
            previous = range.reverse(value) to range.original
            panel = ""; notice = ""
        } else notice = "Editor changed or unavailable. Try again."
    }
    fun undo() {
        val pair = previous ?: return
        previous = null
        write(pair.first,pair.second)
        previous = null
    }
    fun refresh() {
        suggestJob?.cancel()
        if (privateMode) { words = emptyList(); return }
        suggestJob = lifecycleScope.launch {
            delay(24)
            val prefix = ic?.getTextBeforeCursor(96,0)?.toString()
            if (prefix == null) { words = emptyList(); return@launch }
            if (shift != 2 && p.autoCaps && p.language != languages[2]) shift = if (prefix.isEmpty() ||
                prefix.endsWith("\n") || prefix.endsWith(". ") || prefix.endsWith("! ") ||
                prefix.endsWith("? ")) 1 else 0
            words = if (prefix.isEmpty() || !p.suggestions || Privacy.sensitive(prefix)) emptyList()
                else withContext(Dispatchers.Default) { lexicon.suggest(prefix,p.language,personal) }
        }
    }
    fun cancelPanel() { report.record(Step.CANCELLED); studio.cancel(); panel = ""; notice = "" }
    fun settings() = startActivity(Intent(this,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    fun feedback(view: View) {
        if (p.haptic) view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        if (p.sounds) getSystemService(AudioManager::class.java).playSoundEffect(AudioManager.FX_KEY_CLICK)
    }
    fun chooseWord(word: String) {
        val s = read() ?: return
        val part = wordTail(s.text.take(s.left))
        val emoji = word in emojiGroups.values.flatMap { it.keys }
        write(Range(s, if (emoji || s.left!=s.right) s.left else s.left-part.length, s.right), "$word ")
    }
    private fun space() {
        val now = SystemClock.uptimeMillis()
        val prefix = if (!privateMode) ic?.getTextBeforeCursor(96,0)?.toString().orEmpty() else ""
        val word = wordTail(prefix)
        if (p.period && now-lastSpace in 1..440 && prefix.endsWith(' ') &&
            prefix.getOrNull(prefix.length-2)?.isLetterOrDigit() == true) {
            val s = read()
            if (s != null && s.cursor == s.anchor && s.text.take(s.cursor).endsWith(" ")) {
                write(Range(s,s.cursor-1,s.cursor),". "); lastSpace = 0; return
            }
        }
        lastSpace = now
        if (word.isNotEmpty() && !Privacy.sensitive(prefix)) {
            val change = if (p.language == languages[3] && word.all { it.lowercaseChar() in 'a'..'z' })
                transliterate(word) else if (p.correct) lexicon.correction(word,personal) else null
            if (change != null) {
                val s = read()
                if (s != null && s.cursor == s.anchor && s.text.take(s.cursor).endsWith(word)) {
                    write(Range(s,s.cursor-word.length,s.cursor),"$change "); return
                }
            }
            if (p.learn && word.length in 3..22 && word.all { it.isLetter() } && !Privacy.sensitive(word)) {
                val found = entries.find { it.kind == Kind.Word && it.name.equals(word,true) }
                val entry = found ?: Item(Kind.Word,word,order = 0)
                store.save(entry.copy(order = entry.order+1))
            }
        }
        commit(" ")
    }
    private fun delete() {
        val conn = ic ?: return
        if (privateMode) { sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL); return }
        if (!conn.getSelectedText(0).isNullOrEmpty()) { commit(""); return }
        val before = conn.getTextBeforeCursor(128,0)?.toString()
        if (before.isNullOrEmpty()) { sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL); return }
        val length = before.length - BreakIterator.getCharacterInstance(Locale.ROOT).run {
            setText(before); last(); previous().coerceAtLeast(0)
        }
        conn.deleteSurroundingText(length,0)
    }
    private fun move(right: Boolean) {
        val s = read() ?: return
        val index = BreakIterator.getCharacterInstance(Locale.ROOT).run {
            setText(s.text); if (right) following(s.cursor) else preceding(s.cursor)
        }
        if (index >= 0) select(if (selecting) s.anchor else index,index)
    }
    fun swipe(path: String): Boolean {
        if (!p.swipe || privateMode) return false
        val match = lexicon.swipe(path) ?: return false
        val text = when (shift) {
            1 -> match.replaceFirstChar { it.uppercase() }
            2 -> match.uppercase()
            else -> match
        }
        if (!commit("$text ")) return false
        previous = null
        if (shift == 1) shift = 0
        return true
    }
    fun key(k: String) {
        if (ic == null) return
        alternatives = emptyList()
        notice = ""
        if (k != "Undo edit" && k != "⇧") previous = null
        if (k != "Space") lastSpace = 0
        if (k != "⇧") lastShift = -1000L
        when (k) {
            "⇧" -> {
                val now = SystemClock.uptimeMillis()
                shift = when { shift == 2 -> 0; now-lastShift < 350 -> 2; shift == 1 -> 0; else -> 1 }
                lastShift = now
            }
            "⌫" -> delete()
            "123" -> layer = 1
            "#+=" -> layer = 2
            "ABC" -> layer = 0
            "Space" -> space()
            "Enter" -> if (action() in 2..7) ic?.performEditorAction(action()) else sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER)
            "Language" -> {
                shift = 0
                store.update { it.copy(language = languages[(languages.indexOf(it.language)+1)%languages.size]) }
                layer = 0
            }
            "Picker" -> getSystemService(InputMethodManager::class.java).showInputMethodPicker()
            "←","→" -> move(k == "→")
            "Select" -> selecting = !selecting
            "All" -> ic?.performContextMenuAction(android.R.id.selectAll)
            "Undo","Redo" -> ic?.performContextMenuAction(if (k=="Undo") android.R.id.undo else android.R.id.redo)
            "Undo edit" -> undo()
            "Settings" -> settings()
            "Emoji","Edit" -> if (!privateMode) panel = k
            else -> { commit(k); if (shift == 1) shift = 0 }
        }
    }
}
