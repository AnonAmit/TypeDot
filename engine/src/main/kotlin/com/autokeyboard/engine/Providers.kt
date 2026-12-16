package com.autokeyboard.engine

import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.*
import kotlinx.serialization.json.*
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.ResponseBody
import retrofit2.*
import retrofit2.http.*

data class Generation(val text: String, val tokens: Long = 0)
data class Answer(val options: List<String>, val provider: String, val model: String, val tokens: Long)
data class Capabilities(val discovery: Boolean, val stream: Boolean, val offline: Boolean)
interface AIProvider {
    val id: String
    val capabilities: Capabilities
    suspend fun models(): List<String>
    suspend fun generate(plan: Plan, progress: (Int) -> Unit): Generation
}
private interface Api {
    // The Android CallbackExecutor uses the UI looper. Consume both streaming
    // bodies on the OkHttp dispatcher instead, until the response is closed.
    @SkipCallbackExecutor @Streaming @GET fun models(@Url url: String, @HeaderMap headers: Map<String,String>): Call<ResponseBody>
    @SkipCallbackExecutor @Streaming @POST fun infer(@Url url: String, @HeaderMap headers: Map<String,String>, @Body body: RequestBody): Call<ResponseBody>
}
private val client = OkHttpClient()

private fun JsonElement?.at(vararg path: String): JsonElement? {
    var node = this
    for (key in path) node = when (node) {
        is JsonObject -> node[key]
        is JsonArray -> node.getOrNull(key.toIntOrNull() ?: return null)
        else -> null
    }
    return node
}
private fun JsonElement?.value(vararg path: String) = (at(*path) as? JsonPrimitive)?.contentOrNull.orEmpty()
private fun JsonElement?.num(vararg path: String) = value(*path).toLongOrNull() ?: 0L
private fun parse(s: String): JsonElement = try { codec.parseToJsonElement(s) }
    catch (_: Exception) { throw AiError("Provider returned malformed JSON.") }

internal fun decode(id: String, root: JsonElement, streaming: Boolean): Generation {
    if (root.at("error") != null && root.at("error") !is JsonNull) {
        val status = root.value("error","code").toIntOrNull()
        if (status != null) throw providerError(id,status,root)
        throw AiError("Provider rejected generation.")
    }
    return when(id) {
        "Gemini" -> Generation((root.at("candidates","0","content","parts") as? JsonArray).orEmpty()
            .filter { it.value("thought") != "true" }.joinToString("") { it.value("text") },
            root.num("usageMetadata","totalTokenCount"))
        "Claude" -> Generation(if (streaming) root.value("delta","text") else
            (root.at("content") as? JsonArray).orEmpty().joinToString("") { it.value("text") },
            root.num("usage","input_tokens")+root.num("usage","output_tokens")+root.num("message","usage","input_tokens"))
        else -> Generation(root.value("choices","0",if(streaming) "delta" else "message","content"),
            root.num("usage","total_tokens"))
    }
}

class CloudProvider(private val c: ProviderConfig, private val key: String,
    internal val transport: OkHttpClient = client) : AIProvider {
    override val id = c.id
    override val capabilities = Capabilities(true,true,false)
    private val base = (if(id == "Custom") c.endpoint else providers[id]).orEmpty().trimEnd('/') + "/"
    private val api: Api by lazy {
        val url = base.toHttpUrlOrNull()
        if (url == null || !url.isHttps ||
            url.username.isNotEmpty() || url.password.isNotEmpty() || url.query != null || url.fragment != null)
            throw AiError("Use an HTTPS base URL without credentials or query parameters.")
        Retrofit.Builder().baseUrl(url).client(transport.newBuilder()
            .followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false)
            .callTimeout(c.timeout.toLong(),TimeUnit.SECONDS)
            .readTimeout(c.timeout.toLong(),TimeUnit.SECONDS).build()).build().create(Api::class.java)
    }
    private fun headers(): Map<String,String> {
        if (key.isBlank() && id != "Custom") throw AiError("Add an API key for $id.")
        return when(id) {
            "OpenRouter" -> {
                val token=key.trim().let { if (it.startsWith("Bearer ",true)) it.drop(7).trim() else it }
                if (token.isEmpty() || token.any { it.code !in 33..126 }) throw AiError("Check the OpenRouter API key for spaces or extra characters.")
                mapOf("Authorization" to "Bearer $token")
            }
            "Gemini" -> mapOf("x-goog-api-key" to key)
            "Claude" -> mapOf("x-api-key" to key,"anthropic-version" to "2023-06-01")
            else -> if (key.isBlank()) emptyMap() else mapOf("Authorization" to "Bearer $key")
        }
    }
    private suspend fun <T> read(call: Call<ResponseBody>, handle: (ResponseBody) -> T): T =
        suspendCancellableCoroutine { cont ->
            cont.invokeOnCancellation { call.cancel() }
            call.enqueue(object: Callback<ResponseBody> {
                override fun onFailure(call: Call<ResponseBody>, t: Throwable) {
                    if (cont.isActive) cont.resumeWithException(AiError("Cannot reach $id. Check connection and timeout."))
                }
                override fun onResponse(call: Call<ResponseBody>, response: Response<ResponseBody>) {
                    val result = runCatching {
                        if (!response.isSuccessful) {
                            val body = response.errorBody()?.use { raw ->
                                if (id != "OpenRouter" || raw.source().request(65537)) null
                                else runCatching { codec.parseToJsonElement(raw.string()) }.getOrNull()
                            }
                            val retry = response.headers()["Retry-After"]?.toLongOrNull()?.coerceIn(0,3600) ?: 0
                            throw providerError(id,response.code(),body,retry*1000)
                        }
                        response.body()?.use(handle) ?: throw AiError("Empty provider response.")
                    }
                    if (cont.isActive) result.fold({ cont.resume(it) },{
                        cont.resumeWithException(it as? AiError ?: AiError("Could not read the $id response."))
                    })
                }
            })
        }
    private fun bounded(b: ResponseBody): String {
        if (b.source().request(2_000_001)) throw AiError("Provider response too large.")
        return b.string()
    }
    suspend fun checkOpenRouterKey(): String {
        require(id == "OpenRouter")
        return read(api.models("key",headers())) { body ->
            val data=parse(bounded(body)).at("data") as? JsonObject ?: throw AiError("Cannot confirm key status.")
            val free=data.at("free_model_daily_requests")
            val remaining=data.value("effective_budget","remaining_usd").toDoubleOrNull()
            val keyRemaining=data.value("limit_remaining").toDoubleOrNull()
            when {
                data.value("is_management_key")=="true" || data.value("is_provisioning_key")=="true" ->
                    throw AiError("This is a management key. Use an inference API key.")
                (keyRemaining != null && keyRemaining <= 0) || (remaining != null && remaining <= 0) ->
                    "The key or workspace budget is exhausted. Check its spending limit."
                free.num("limit")>0 && free.num("used")>=free.num("limit") ->
                    "The free daily allowance is exhausted. Wait for the next reset."
                else -> "Key accepted. Credit and model limits can still apply."
            }
        }
    }
    override suspend fun models(): List<String> = read(api.models(if (id=="OpenRouter") "models/user" else "models",headers())) { body ->
        val root = parse(bounded(body))
        val rows = (root.at(if (id=="Gemini") "models" else "data") ?: root) as? JsonArray
        rows.orEmpty().filter { id != "Gemini" || it.at("supportedGenerationMethods")
            ?.jsonArray?.contains(JsonPrimitive("generateContent")) == true }.mapNotNull {
            it.value(if (id=="Gemini") "name" else "id").removePrefix("models/").takeIf(String::isNotEmpty)
        }.distinct().ifEmpty { throw AiError("No models listed. Enter a model ID manually.") }
    }
    internal fun payload(plan: Plan): JsonObject = buildJsonObject {
        if (id == "Gemini") {
            fun parts(text: String) = buildJsonObject {
                putJsonArray("parts") { addJsonObject { put("text",text) } }
            }
            put("system_instruction", parts(plan.system))
            putJsonArray("contents") { add(parts(plan.data)) }
            putJsonObject("generationConfig") {
                put("maxOutputTokens",c.maxTokens)
                c.temperature?.let { put("temperature",it) }
            }
        } else {
            put("model",c.model)
            put(if (id == "OpenAI") "max_completion_tokens" else "max_tokens",c.maxTokens)
            put("stream",c.stream)
            c.temperature?.let { put("temperature",it) }
            if (id == "Claude") put("system",plan.system)
            putJsonArray("messages") {
                if (id != "Claude") addJsonObject { put("role","system"); put("content",plan.system) }
                addJsonObject { put("role","user"); put("content",plan.data) }
            }
        }
    }
    override suspend fun generate(plan: Plan, progress: (Int) -> Unit): Generation {
        val path = when(id) {
            "Gemini" -> {
                val model = c.model.removePrefix("models/")
                if (!Regex("[a-zA-Z0-9._-]+").matches(model)) throw AiError("Invalid Gemini model ID.")
                "models/$model:" + if (c.stream) "streamGenerateContent?alt=sse" else "generateContent"
            }
            "Claude" -> "messages"
            else -> "chat/completions"
        }
        val body = payload(plan).toString().toRequestBody("application/json".toMediaType())
        return read(api.infer(path,headers(),body)) { res ->
            if (!c.stream || res.contentType()?.subtype != "event-stream") decode(id,parse(bounded(res)),false)
            else {
                val text = StringBuilder()
                var tokens = 0L
                val src = res.source()
                var total = 0
                while (!src.exhausted()) {
                    val line = src.readUtf8LineStrict(131072)
                    total += line.length
                    if (total > 2_000_000) throw AiError("Stream too large.")
                    if (!line.startsWith("data:")) continue
                    val data = line.drop(5).trim()
                    if (data == "[DONE]") break
                    if (data.isEmpty()) continue
                    val piece = decode(id,parse(data),true)
                    text.append(piece.text)
                    tokens = if (id == "Claude") tokens + piece.tokens else maxOf(tokens,piece.tokens)
                    progress(text.length)
                }
                Generation(text.toString(),tokens)
            }
        }
    }
}

class Router(private val now: () -> Long = System::currentTimeMillis) {
    private val failures = java.util.concurrent.ConcurrentHashMap<String,Pair<Int,Long>>()
    fun route(p: Preferences, plan: Plan, online: Boolean): List<ProviderConfig> {
        val first = plan.preferred.ifEmpty { p.primary }
        return p.configs.values.filter {
            it.enabled && it.model.isNotBlank() && (it.id == first || it.fallback) &&
                (if (it.id=="Local") p.mode!="Cloud" else p.mode!="Offline" && online) &&
                (failures[it.id]?.second ?: 0) <= now()
        }.sortedWith(compareByDescending<ProviderConfig> { it.id == first }.thenBy { it.priority }).map {
            if (it.id != first) it else it.copy(model=plan.model.ifBlank { it.model },
                temperature=plan.temperature ?: it.temperature,maxTokens=plan.limit ?: it.maxTokens)
        }
    }
    suspend fun run(p: Preferences, plan: Plan, online: Boolean, provider: suspend (ProviderConfig) -> AIProvider,
        progress: (String,Int) -> Unit = { _,_ -> }): Answer {
        var last = AiError("No available model. Check connection, AI mode, consent and model settings.")
        for (c in route(p,plan,online)) {
            for (attempt in 0..c.retries.coerceIn(0,2)) {
                currentCoroutineContext().ensureActive()
                try {
                    progress(c.id,0)
                    val gen = withTimeoutOrNull(c.timeout * 1000L) {
                        provider(c).generate(plan) { progress(c.id,it) }
                    } ?: throw AiError("${c.id} timed out.")
                    val answer = Answer(alternatives(gen.text,plan.original),c.id,c.model,gen.tokens)
                    failures.remove(c.id)
                    return answer
                } catch (e: CancellationException) { throw e }
                catch (e: Exception) {
                    last = e as? AiError ?: AiError("Model unavailable. Check ${c.id} settings.")
                    // A policy denial or spending limit needs a user decision.
                    if (last.failure?.code in setOf(402,403)) throw last
                    if (last.retryable && attempt < c.retries && last.waitMs <= 10000) {
                        delay(maxOf(last.waitMs,500L shl attempt)); continue
                    }
                    val count = (failures[c.id]?.first ?: 0)+1
                    failures[c.id] = if (count >= 3) 0 to now()+60000 else count to now()+last.waitMs
                    break
                }
            }
        }
        throw last
    }
}
