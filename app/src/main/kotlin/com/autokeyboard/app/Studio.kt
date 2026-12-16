package com.autokeyboard.app

import android.content.*
import android.content.pm.PackageManager
import android.os.*
import android.speech.*
import androidx.compose.runtime.*
import androidx.lifecycle.lifecycleScope
import com.autokeyboard.engine.*
import kotlinx.coroutines.*

class Studio(private val ime: AutoIme) {
    var target by mutableStateOf<Range?>(null)
    var result by mutableStateOf<Answer?>(null)
    var failure by mutableStateOf<ServiceFailure?>(null)
        private set
    private var freeOnly = false
    val offerFree get() = !freeOnly && failure?.service == "OpenRouter" &&
        failure?.kind in setOf(FailureKind.CREDITS,FailureKind.OUTPUT_BUDGET) &&
        ime.p.config("OpenRouter").let { it.enabled && it.model != FREE_ROUTER } && ime.p.mode!="Offline"
    var status by mutableStateOf("")
    var position by mutableIntStateOf(0)
    var compare by mutableStateOf(false)
    var tone by mutableStateOf("")
    var persona by mutableStateOf("")
    var contact by mutableStateOf("")
    var context by mutableStateOf("")
    var instruction by mutableStateOf("")
    var request by mutableStateOf<Request?>(null)
    var supplied by mutableStateOf(false)
    private var job: Job? = null
    private var recognizer: SpeechRecognizer? = null
    private var attempt = 0
    val profile get() = ime.entries.resolve(Kind.Contact,contact) ?: ime.entries.firstOrNull {
        it.kind==Kind.App && it.name == ime.app
    }
    val currentTone get() = tone.ifBlank { profile?.get("Tone").orEmpty().ifBlank { ime.p.tone } }
    val currentPersona get() = persona.ifBlank { profile?.get("Persona").orEmpty().ifBlank { ime.p.persona } }
    fun clear() {
        tone = ""; persona = ""; contact = ""; context = ""; instruction = ""
    }
    fun cancel() {
        attempt++
        job?.cancel()
        job = null
        recognizer?.cancel()
        recognizer?.destroy()
        recognizer = null
        freeOnly = false; failure = null
        result = null; target = null; request = null; position = 0; compare = false; status = ""
    }
    fun improve(action: String = "Improve", custom: String = "", input: String? = null) {
        if (ime.privateMode) return
        if (action == "Improve") ime.report.begin()
        val s = ime.read()
        if (s == null) { ime.report.record(Step.NO_EDITOR); ime.notice = "Editor does not expose an editable range."; return }
        val range = if (input != null) Range(s,s.right,s.right) else s.target()
        if (range == null) { ime.report.record(Step.NO_RANGE); ime.notice = "Choose a shorter, non-sensitive line or selection."; return }
        val r = Request(input ?: range.original,action,s.left != s.right && input==null,
            if (action == "Custom instruction" || action == "Reply Custom") instruction else "",
            tone,persona,custom,context,contact,ime.app)
        supplied = input != null
        generate(range,r)
    }
    fun regenerate() {
        val r = request ?: return
        target?.let { if (ime.read()==it.snapshot) generate(it,r,freeOnly) else changed() }
    }
    fun retryFree() {
        if (!offerFree || ime.privateMode) return
        val r=request ?: return
        val range=target ?: return
        if (ime.read()!=range.snapshot) { changed(); return }
        generate(range,r,true)
    }
    private fun changed() { ime.report.record(Step.EDITOR_CHANGED); ime.cancelPanel(); ime.notice = "Draft changed. Try again." }
    private fun generate(range: Range, r: Request, freeOnce: Boolean = false) {
        cancel()
        freeOnly = freeOnce
        val token = attempt
        target = range
        request = r
        ime.panel = "Writing"
        ime.notice = ""
        status = "Preparing…"
        ime.report.record(Step.PREPARING)
        job = ime.lifecycleScope.launch {
            try {
                val answer = ime.writer.generate(r,freeOnce) { name,n ->
                    if (token == attempt) {
                        ime.report.record(if (n==0) Step.PROVIDER else Step.RECEIVING)
                        status = "$name   ·   " + if (n==0) "Working…" else "$n characters"
                    }
                }
                if (token != attempt) return@launch
                if (ime.read()!=range.snapshot) { changed(); return@launch }
                result = answer
                ime.report.record(Step.PREVIEW)
                status = ""
            } catch (e: CancellationException) {
                if (token == attempt) { ime.report.record(Step.CANCELLED); status = "Cancelled" }
                throw e
            } catch (e: Exception) {
                if (token != attempt) return@launch
                failure = (e as? AiError)?.failure
                ime.report.record(failureStep(e))
                status = (e as? AiError)?.explanation ?: "Could not generate. Check AI settings."
            }
        }
    }
    fun apply(insert: Boolean) {
        val range = target ?: return
        val option = result?.options?.getOrNull(position) ?: return
        val at = range.snapshot.right
        // Disarm the selection listener before our own checked selection change.
        cancel()
        ime.panel = ""
        ime.write(if (insert) Range(range.snapshot,at,at) else range,option)
    }
    private val clipboard get() = ime.getSystemService(ClipboardManager::class.java)
    fun copy(text: String) {
        if (ime.privateMode) return
        val clip = ClipData.newPlainText("TypeDot",text)
        if (Build.VERSION.SDK_INT >= 33) clip.description.extras = PersistableBundle().apply {
            putBoolean(ClipDescription.EXTRA_IS_SENSITIVE,true)
        }
        clipboard.setPrimaryClip(clip)
        ime.notice = "Copied"
    }
    fun clip(save: Boolean): String? {
        if (ime.privateMode) return null
        val c = clipboard.primaryClip ?: return null
        if (c.itemCount == 0 || c.description.extras?.getBoolean("android.content.extra.IS_SENSITIVE") == true) {
            ime.notice = "Sensitive clipboard item"; return null
        }
        val text = c.getItemAt(0).text?.toString().orEmpty()
        if (text.isBlank() || text.length>4000 || Privacy.sensitive(text)) {
            ime.notice = "Clipboard unavailable or sensitive"; return null
        }
        if (save && ime.p.history) ime.store.save(Item(Kind.Clip,text.take(40),text))
        return text
    }
    fun listen(language: String) {
        if (ime.privateMode) return
        if (ime.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            ime.startActivity(Intent(ime,MainActivity::class.java).putExtra("voice",true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return
        }
        cancel()
        val token = attempt
        try {
            val local = ime.p.speechLocal
            recognizer = if (local && Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(ime))
                SpeechRecognizer.createOnDeviceSpeechRecognizer(ime)
            else if (!local && SpeechRecognizer.isRecognitionAvailable(ime)) SpeechRecognizer.createSpeechRecognizer(ime)
            else { status = "Selected speech service unavailable on this device."; return }
            recognizer!!.setRecognitionListener(object: RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {}
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() { if (token==attempt) status="Recognizing…" }
                override fun onPartialResults(partialResults: Bundle?) {}
                override fun onEvent(eventType: Int,params: Bundle?) {}
                override fun onError(error: Int) {
                    if (token==attempt) { cancel(); status="Speech unavailable ($error). Check language and permissions." }
                }
                override fun onResults(results: Bundle?) {
                    if (token!=attempt || ime.privateMode) return
                    val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                    ime.cancelPanel()
                    if (!text.isNullOrBlank()) ime.commit(text)
                }
            })
            status = "●  Listening…"
            recognizer!!.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE,language)
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE,local)
            })
        } catch (_: Exception) { cancel(); status = "Speech service failed to start." }
    }
}
