package com.autokeyboard.engine

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient

class PolicyTest {
    @Test fun insecureCustomDestinationsRejected() {
        listOf("http://example.org/v1","https://key@example.org/v1","https://example.org/v1?key=x","garbage")
            .forEach { url ->
                val adapter=CloudProvider(ProviderConfig(id="Custom",endpoint=url),"")
                assertThrows(AiError::class.java) { runBlocking { adapter.models() } }
            }
    }
    @Test fun discoveryAndRedirectGuard() = runBlocking {
        MockWebServer().use { server ->
            server.start()
            val onlyMock=OkHttpClient.Builder().addInterceptor { chain ->
                chain.proceed(chain.request().newBuilder().url(server.url("/models")).build())
            }.build()
            val c=CloudProvider(ProviderConfig("Gemini",timeout=4),"dummy",onlyMock)
            server.enqueue(MockResponse.Builder().body("""{"models":[{"name":"models/a","supportedGenerationMethods":["generateContent"]},{"name":"models/b","supportedGenerationMethods":["embedContent"]}]}""").build())
            assertEquals(listOf("a"),c.models())
            server.enqueue(MockResponse.Builder().code(302).addHeader("Location",server.url("/unexpected")).build())
            assertTrue(runCatching { c.models() }.exceptionOrNull() is AiError)
            assertEquals(2,server.requestCount)
        }
    }
    @Test fun priorityAndDefaultPolicy() {
        val default=Preferences()
        assertFalse(default.history || default.learn)
        val p=default.copy(mode="Hybrid",primary="OpenAI").withConfig(ProviderConfig("Custom","fallback",enabled=true,fallback=true,priority=8))
            .withConfig(ProviderConfig("Local","opt-in",enabled=true,fallback=true,priority=1))
        val plan=plan(Request("Can we meet?"),p,emptyList())
        assertTrue(plan.system.contains("question"))
        assertEquals(listOf("Local","Custom"),Router().route(p,plan,true).map { it.id })
        assertEquals(p,codec.decodeFromString<Preferences>(codec.encodeToString(p)))
    }
}
