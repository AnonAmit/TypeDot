package com.autokeyboard.engine

import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.Assert.*
import org.junit.Test
import retrofit2.SkipCallbackExecutor
import retrofit2.http.Streaming

class StreamingTest {
    private val input = plan(Request("Sample message"),Preferences(),emptyList())

    // Retrofit only installs Android's main callback executor on a Dalvik VM.
    // Guard against accidentally relying on the desktop JVM default.
    @Test fun streamingMethodsSkipAndroidUiExecutor() {
        val methods = Class.forName("com.autokeyboard.engine.Api").declaredMethods
            .filter { it.isAnnotationPresent(Streaming::class.java) }
        assertEquals(setOf("models","infer"), methods.map { it.name }.toSet())
        methods.forEach { assertTrue(it.name, it.isAnnotationPresent(SkipCallbackExecutor::class.java)) }
    }

    @Test fun claudeAndGeminiStreams() = runBlocking {
        MockWebServer().use { server ->
            server.start()
            val callingThread = Thread.currentThread()
            var networkThread: Thread? = null
            val client = OkHttpClient.Builder().addInterceptor { chain ->
                networkThread = Thread.currentThread()
                chain.proceed(chain.request().newBuilder().url(server.url("/")).build())
            }.build()
            val responses = mapOf(
                "Claude" to listOf(
                    """{"type":"message_start","message":{"usage":{"input_tokens":4}}}""",
                    """{"type":"content_block_delta","delta":{"text":"Hi"}}""",
                    """{"type":"message_delta","usage":{"output_tokens":1}}"""
                ),
                "Gemini" to listOf(
                    """{"candidates":[{"content":{"parts":[{"thought":true,"text":"omit"},{"text":"Hi"}]}}],"usageMetadata":{"totalTokenCount":5}}"""
                )
            )
            for ((id, events) in responses) {
                val response = events.joinToString("") { "data: $it\n\n" }
                server.enqueue(MockResponse.Builder().addHeader("Content-Type","text/event-stream").body(response).build())
                val c = CloudProvider(ProviderConfig(id,"sample",stream=true),"fixture",client)
                val callbacks = mutableListOf<Thread>()
                val value = c.generate(input) { callbacks.add(Thread.currentThread()) }
                assertEquals(Generation("Hi",5),value)
                assertEquals(events.size,callbacks.size)
                assertNotSame(callingThread,networkThread)
                assertTrue(callbacks.all { it === networkThread })
            }
        }
    }

    @Test fun authenticationAndMalformedBodyDoNotLeakServerText() = runBlocking {
        MockWebServer().use { server ->
            server.start()
            val client = OkHttpClient.Builder().addInterceptor { chain ->
                chain.proceed(chain.request().newBuilder().url(server.url("/")).build())
            }.build()
            val c = CloudProvider(ProviderConfig("OpenAI","sample"),"fixture",client)
            for (code in listOf(401,403,200)) {
                server.enqueue(MockResponse.Builder().code(code).body("server-only detail").build())
                val error = runCatching { c.generate(input) {} }.exceptionOrNull() as AiError
                assertFalse(error.retryable)
                assertFalse(error.explanation.contains("server-only detail"))
                assertTrue(error.explanation.contains(when (code) { 200 -> "malformed"; 403 -> "Access was denied"; else -> "credentials" }))
            }
        }
    }
}
