package com.autokeyboard.app

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.unit.*
import androidx.lifecycle.viewModelScope
import com.autokeyboard.engine.*
import kotlinx.coroutines.*
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

@Composable fun ProviderScreen(id: String, vm: SettingsModel, p: Preferences) {
    val store = vm.store
    var c by remember(id) { mutableStateOf(p.config(id)) }
    var key by remember(id) { mutableStateOf("") }
    var primary by remember(id) { mutableStateOf(id==p.primary) }
    var message by remember(id) { mutableStateOf("") }
    var failure by remember(id) { mutableStateOf<ServiceFailure?>(null) }
    var choice by remember(id) { mutableStateOf("") }
    var listing by remember(id) { mutableStateOf(emptyList<String>()) }
    var saved by remember(id) { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(id) {
        try {
            saved = withContext(Dispatchers.IO) { store.key(id).isNotBlank() }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            saved = true
            message = "Saved credential unavailable. Forget it or enter a new key."
        }
    }
    fun submit(test: Boolean, forget: Boolean=false) {
        val config = c.copy(endpoint = c.endpoint.trim(), model = c.model.trim())
        if (id=="Custom" && !forget) {
            val url = config.endpoint.toHttpUrlOrNull()
            if (url==null || !url.isHttps || url.username.isNotEmpty() || url.password.isNotEmpty() ||
                url.query!=null || url.fragment!=null) { message="Enter an HTTPS base URL, including any API version path."; return }
        }
        busy = true
        failure = null
        choice = ""
        if (test || forget) listing = emptyList()
        scope.launch {
            try {
                val hasKey = withContext(Dispatchers.IO) {
                    store.configure(if (forget) config.copy(enabled=false) else config,if (forget) "" else key.takeIf { it.isNotBlank() })
                    if (primary && !forget) store.change { it.copy(primary=id) }
                    store.key(id).isNotBlank()
                }
                key = ""; saved = hasKey
                if (forget) c = c.copy(enabled=false)
                message = if (forget) "Key removed and provider disabled." else "Saved."
                if (test) {
                    message = if (id=="OpenRouter") "Checking key and model access…" else "Checking model list…"
                    val (note,ids) = withContext(Dispatchers.IO) {
                        val client=CloudProvider(config,store.key(id))
                        val status=if (id=="OpenRouter") client.checkOpenRouterKey() else "Connected."
                        status to client.models()
                    }
                    listing = ids
                    message = "$note ${listing.size} models listed. Choose a chat model and save."
                }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                failure = (e as? AiError)?.failure
                message = (e as? AiError)?.explanation ?: "Could not save or connect."
            }
            finally { busy=false }
        }
    }
    Text(id,fontSize=25.sp)
    if (id=="Custom") {
        Field("HTTPS base URL including version",c.endpoint) {
            c=c.copy(endpoint=it,enabled=false,fallback=false); key=""; listing=emptyList()
        }
        Note("Changing this URL clears the old key on save. Use only a service you trust.")
    } else Note(providers[id].orEmpty())
    Note("Enabling permits sending selected text, writing instructions and examples to $id when chosen. This can incur costs. The provider may retain requests.")
    Toggle("Allow processing by $id",c.enabled) { c=c.copy(enabled=it) }
    Toggle("Use as primary",primary) { primary=it }
    Note("Current mode   ·   ${p.mode}. Choose Hybrid or Cloud on the AI tab to use online writing.")
    Field(if (saved) "New API key (saved key hidden)" else "API key",key,secret=true) { key=it }
    Strip {
        Button({ submit(true) },enabled=!busy) { Text("Save & test connection") }
        if (saved) TextButton({ submit(false,true) },enabled=!busy) { Text("Forget key") }
    }
    Note(if (id=="OpenRouter") "Test checks your key, spending limits and available text models. No draft is sent."
        else "Connection test sends credentials to list models. No draft is included.")
    if (message.isNotBlank()) Text(message)
    failure?.let { issue -> Strip { ErrorActions(issue) } }
    Field("Model ID",c.model) { c=c.copy(model=it); choice="" }
    if (id=="OpenRouter") {
        Note("OpenRouter picks an available free model for each request. Limits and provider privacy policies still apply.")
        Strip {
            Pill("Select free router",c.model==FREE_ROUTER) {
                c=c.copy(model=FREE_ROUTER)
                choice="Selected openrouter/free. Tap Save provider to apply."
            }
            Button({ submit(false) },enabled=!busy) { Text("Save provider") }
        }
        if (choice.isNotEmpty()) Note(choice)
    }
    if (listing.isNotEmpty()) {
        var query by remember { mutableStateOf("") }
        Field("Filter models",query) { query=it }
        Choice("First 30 matches",listing.filter { it.contains(query,true) }.take(30),c.model) { c=c.copy(model=it); choice="" }
    }
    Toggle("Stream responses",c.stream) { c=c.copy(stream=it) }
    Toggle("Override temperature if supported",c.temperature!=null) { c=c.copy(temperature=if(it) .5f else null) }
    c.temperature?.let { Number("Temperature × 10",(it*10).toInt(),0..20) { v -> c=c.copy(temperature=v/10f) } }
    Number("Maximum output tokens",c.maxTokens,128..4096,128) { c=c.copy(maxTokens=it) }
    Number("Timeout · seconds",c.timeout,10..120,5) { c=c.copy(timeout=it) }
    Number("Retries for 429 and 503",c.retries,0..2) { c=c.copy(retries=it) }
    if (id!="OpenRouter") Button({ submit(false) },enabled=!busy) { Text("Save provider") }
}

@Composable fun ModelScreen(vm: SettingsModel,p: Preferences) {
    val models = vm.writer.models
    val state by models.state.collectAsState()
    val loaded by models.active.collectAsState()
    val scope = vm.viewModelScope
    var chosen by remember { mutableStateOf<Model?>(null) }
    var ask by remember { mutableStateOf<Model?>(null) }
    var test by remember { mutableStateOf<Job?>(null) }
    var result by remember { mutableStateOf("") }
    val pick = rememberLauncherForActivityResult(OpenDocument()) { uri ->
        val m=chosen
        if (m!=null && uri!=null) scope.launch { runCatching { models.install(m,uri) } }
    }
    Note("LiteRT-LM   /   CPU   ·   64-bit\nThese are experimental candidates. Match the exact file and license. Memory figures are estimates. Test on this device before use.")
    if (state.isNotBlank()) Text(state)
    if (result.isNotBlank()) Note(result)
    Strip {
        Pill("Pause transfer") { models.stop() }
        if (test?.isActive == true) Pill("Cancel test") { test?.cancel() }
        if (loaded.isNotEmpty()) Pill("Unload model") { scope.launch { models.unload() } }
    }
    catalogue.forEach { m ->
        Panel {
            Text(m.family,fontSize=19.sp)
            Note("${m.bytes/1_000_000} MB   ·   ${m.quant}   ·   ${m.license}\nEstimated free RAM ≥ ${m.memory/1_000_000} MB\n${m.file}")
            val ok = models.compatible(m) || m.name==loaded
            if (!ok) Note("Insufficient available RAM or unsupported CPU.")
            if (models.installed(m)) {
                val c = p.config("Local")
                Note(if (loaded==m.name) "Loaded" else "Installed")
                Strip {
                    Pill(if (c.model==m.name && c.enabled) "Active" else "Select", c.model==m.name && c.enabled) {
                        vm.store.update { it.withConfig(c.copy(model=m.name,enabled=true,timeout=120)).copy(primary="Local",mode="Offline") }
                    }
                    Pill("Test") {
                        if (test?.isActive!=true) test=scope.launch {
                            val start = android.os.SystemClock.elapsedRealtime()
                            result="Testing ${m.family}…"
                            result=try {
                                val sample = plan(Request("Thanks for helping me today."),Preferences(),emptyList())
                                val g=withTimeout(120000) { models.provider(c.copy(model=m.name)).generate(sample) { } }
                                val n=alternatives(g.text,sample.original).size
                                "$n alternatives in ${android.os.SystemClock.elapsedRealtime()-start} ms"
                            } catch (_: CancellationException) { "Test stopped or timed out." }
                            catch (e: Exception) { (e as? AiError)?.explanation ?: "Inference failed on this device." }
                        }
                    }
                    Pill("Delete") {
                        scope.launch {
                            models.remove(m)
                            if (c.model==m.name) vm.store.update { it.withConfig(c.copy(model="",enabled=false)) }
                        }
                    }
                }
            } else if (ask==m) {
                Note("Download ${m.bytes/1_000_000} MB from Hugging Face? SHA-256 will be verified before installation.")
                Strip {
                    Pill("Confirm",true) { ask=null; scope.launch { runCatching { models.install(m) } } }
                    Pill("Cancel") { ask=null }
                }
            } else {
                Strip {
                    Pill(if (models.partial(m).exists()) "Resume" else "Download") { ask=m }
                    Pill("Import file") { chosen=m; pick.launch(arrayOf("*/*")) }
                    if (models.partial(m).exists()) Pill("Discard") { scope.launch { models.remove(m) } }
                }
            }
        }
    }
}
