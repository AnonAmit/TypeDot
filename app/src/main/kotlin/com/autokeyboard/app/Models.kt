package com.autokeyboard.app

import android.app.ActivityManager
import android.content.Context
import android.net.*
import android.os.Build
import com.autokeyboard.engine.*
import com.google.ai.edge.litertlm.*
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.*
import java.security.MessageDigest
import javax.inject.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.*
import okhttp3.OkHttpClient
import okhttp3.Request.Builder

data class Model(val family: String, val file: String, val revision: String, val bytes: Long,
    val sha: String, val license: String) {
    val name get() = file.removeSuffix(".litertlm")
    val url get() = "https://huggingface.co/litert-community/$family/resolve/$revision/$file"
    val memory get() = (bytes*1.7).toLong() + 1_500_000_000
    val quant get() = if ("q8" in name) "8-bit" else "4-bit weights"
}

val catalogue = listOf(
    Model("Qwen3-0.6B", "Qwen3-0.6B_dynamic_wi4b32_afp32.litertlm",
        "8d42ab5f1db14cad987fac57aeb17d070f9e180d", 343490560L,
        "bf1aba9ce8d963124407353c6aa4cbf72eba78db21ae133de983eac672ce83e0", "apache-2.0"),
    Model("Qwen3-1.7B", "Qwen3-1.7B_dynamic_wi4b32_afp32.litertlm",
        "3e71fdc616e563401dead2e0992fbf39c79390f6", 977184032L,
        "2a72330b504a6596d53a2c00923c57173b10f1b83e6a541213ffec08d1fc5de8", "apache-2.0"),
    Model("Qwen2.5-1.5B-Instruct", "Qwen2.5-1.5B-Instruct_multi-prefill-seq_q8_ekv4096.litertlm",
        "60257f9f1d00ca1f24cc5ce3b829b4139be1ca2b", 1597922856L,
        "c4a9b7289365ab80fe599b844b77ad253eb3c53fb0e5d963d699146a6f01255e", "apache-2.0"),
    Model("DeepSeek-R1-Distill-Qwen-1.5B", "DeepSeek-R1-Distill-Qwen-1.5B_multi-prefill-seq_q8_ekv4096.litertlm",
        "1e4af2ff557cbb7b7ff12ff4b0a7a1fac1f126a5", 1833451520L,
        "69b35f01759eed765641ab4af589bbe98131fd2825662a086d9037409b8c1295", "mit"),
    Model("Phi-4-mini-instruct", "Phi-4-mini-instruct_multi-prefill-seq_q8_ekv4096.litertlm",
        "56afc01737f19f1b3fc9713be1f9cc859e4684b6", 3910090752L,
        "7764d4deb53800578307be33039476b38a6c370fff71bedb3c0552563e23ab02", "mit"),
)

@Singleton class Models @Inject constructor(@ApplicationContext private val ctx: Context) {
    private val dir get() = File(ctx.noBackupFilesDir,"models").apply { mkdirs() }
    private val net by lazy { OkHttpClient.Builder().followSslRedirects(false).build() }
    private val lock = Mutex()
    private val downloads = Mutex()
    val state = MutableStateFlow("")
    val active = MutableStateFlow("")
    private var engine: Engine? = null
    @Volatile private var transfer: Job? = null
    @Volatile private var httpCall: okhttp3.Call? = null
    fun file(m: Model) = File(dir,m.file)
    fun partial(m: Model) = File(dir,m.file+".part")
    fun installed(m: Model) = file(m).length() == m.bytes
    fun available() = ActivityManager.MemoryInfo().also {
        ctx.getSystemService(ActivityManager::class.java).getMemoryInfo(it)
    }.availMem
    fun compatible(m: Model) = Build.SUPPORTED_ABIS.any { it in listOf("arm64-v8a","x86_64") } && available() >= m.memory
    fun stop() { transfer?.cancel(); httpCall?.cancel() }
    suspend fun install(m: Model, uri: Uri? = null) = withContext(Dispatchers.IO) {
        if (!downloads.tryLock()) throw AiError("Another transfer is running.")
        transfer = currentCoroutineContext().job
        try {
            val dest = partial(m)
            state.value = "Opening ${m.family}"
            if (uri != null) {
                ctx.contentResolver.openInputStream(uri)?.use { copy(it,dest,m,false) } ?: error("file")
            } else if (dest.length() != m.bytes) {
                val offset = dest.length()
                val req = Builder().url(m.url).header("Range","bytes=$offset-").build()
                val call = net.newCall(req)
                httpCall = call
                call.execute().use {
                    if (!it.isSuccessful) throw AiError("Download failed (HTTP ${it.code}). Try importing a matching file.")
                    val append = it.code == 206
                    if (append && it.header("Content-Range")?.startsWith("bytes $offset-") != true) throw AiError("Unexpected download range.")
                    copy(it.body.byteStream(),dest,m,append)
                }
            }
            state.value = "Checking SHA-256"
            val md = MessageDigest.getInstance("SHA-256")
            dest.inputStream().buffered().use {
                val buf = ByteArray(128*1024)
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val n = it.read(buf)
                    if (n < 0) break
                    md.update(buf,0,n)
                }
            }
            if (dest.length()!=m.bytes || md.digest().joinToString("") { "%02x".format(it) } != m.sha) {
                dest.delete()
                throw AiError("Integrity check failed. The file was discarded.")
            }
            if (!dest.renameTo(file(m))) throw AiError("Could not finish installation.")
            state.value = "Verified and installed ${m.family}"
        } catch (e: Exception) {
            state.value = if (transfer?.isCancelled == true) "Paused" else
                (e as? AiError)?.explanation ?: "Transfer failed. Check free space and connection."
        } finally { transfer = null; httpCall = null; downloads.unlock() }
    }
    private suspend fun copy(src: InputStream,dest: File,m: Model,append: Boolean) {
        var total = if (append) dest.length() else 0L
        val storage = ctx.getSystemService(android.os.storage.StorageManager::class.java)
        val space = storage.getAllocatableBytes(storage.getUuidForPath(dir))
        if (space < m.bytes-total) throw AiError("Not enough free storage.")
        FileOutputStream(dest,append).use { out ->
            val buf = ByteArray(128*1024)
            while (true) {
                currentCoroutineContext().ensureActive()
                val n = src.read(buf)
                if (n < 0) break
                total += n
                if (total > m.bytes) throw AiError("Wrong model size.")
                out.write(buf,0,n)
                state.value = "${m.family}   ${total*100/m.bytes}%"
            }
        }
    }
    private fun cache(m: Model) = File(ctx.cacheDir,"local-"+m.sha)
    private fun closeEngine() { engine?.close(); engine = null; active.value = "" }
    suspend fun unload() = withContext(Dispatchers.IO) { lock.withLock { closeEngine() } }
    suspend fun remove(m: Model) = withContext(Dispatchers.IO) {
        stop()
        downloads.withLock {
            lock.withLock {
                if (active.value == m.name) closeEngine()
                file(m).delete(); partial(m).delete(); cache(m).deleteRecursively()
                state.value = "Removed ${m.family}"
            }
        }
    }
    fun provider(c: ProviderConfig) = object: AIProvider {
        override val id = "Local"
        override val capabilities = Capabilities(true,true,true)
        override suspend fun models() = catalogue.filter(::installed).map { it.name }
        override suspend fun generate(plan: Plan, progress: (Int) -> Unit) = withContext(Dispatchers.IO) {
            lock.withLock {
                val m = catalogue.firstOrNull { it.name == c.model && installed(it) } ?: throw AiError("Install a matching model.")
                try {
                    if (active.value != m.name) {
                        closeEngine()
                        if (!compatible(m)) throw AiError("Requires a 64-bit device and more available memory.")
                        Engine.setNativeMinLogSeverity(LogSeverity.ERROR)
                        val loaded = Engine(EngineConfig(modelPath = file(m).absolutePath, backend = Backend.CPU(),
                            maxNumTokens = 4096, cacheDir = cache(m).apply { mkdirs() }.absolutePath))
                        try { loaded.initialize() } catch (e: Exception) { loaded.close(); throw e }
                        engine = loaded
                        active.value = m.name
                    }
                    currentCoroutineContext().ensureActive()
                    val config = ConversationConfig(enableResponseFormat=true,systemInstruction = Contents.of(plan.system),
                        samplerConfig = SamplerConfig(topK=32,topP=.92,temperature=c.temperature?.toDouble() ?: .6))
                    engine!!.createConversation(config).use { chat ->
                        val out = StringBuilder()
                        try {
                            chat.sendMessageAsync(plan.data, maxOutputToken=c.maxTokens,
                                thinkingConfig=ThinkingConfig(false),
                                responseFormat=ResponseFormat.json("""{"type":"array","items":{"type":"string"},"minItems":2,"maxItems":3}""")
                            ).collect {
                                out.append(it.toString())
                                if (out.length > 32000) throw AiError("Output too long.")
                                progress(out.length)
                            }
                        } finally { if (!currentCoroutineContext().isActive) chat.cancelProcess() }
                        Generation(out.toString())
                    }
                } catch (_: LinkageError) { throw AiError("This device cannot load the LiteRT runtime.") }
                catch (_: OutOfMemoryError) { closeEngine(); throw AiError("Insufficient memory. Choose a smaller model.") }
            }
        }
    }
}

@Singleton class Writer @Inject constructor(val store: Store, val models: Models) {
    private val router = Router()
    suspend fun generate(r: Request, freeOnce: Boolean = false, progress: (String,Int) -> Unit): Answer = withContext(Dispatchers.IO) {
        val p = store.prefs.value
        val input = plan(r,p,store.items.value)
        val cm = store.context.getSystemService(ConnectivityManager::class.java)
        val online = cm.getNetworkCapabilities(cm.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)==true
        val start = android.os.SystemClock.elapsedRealtime()
        val (settings, request) = if (freeOnce) freeRetry(p,input) else p to input
        val result = router.run(settings,request,online,{ config ->
            val fresh = store.prefs.value
            if (fresh.mode != p.mode || fresh.configs != p.configs) throw CancellationException()
            if (config.id=="Local") models.provider(config) else CloudProvider(config,store.key(config.id))
        }, progress)
        val ms = android.os.SystemClock.elapsedRealtime()-start
        store.update { it.copy(calls=it.calls+1,tokens=it.tokens+result.tokens,lastMs=ms) }
        result
    }
}
