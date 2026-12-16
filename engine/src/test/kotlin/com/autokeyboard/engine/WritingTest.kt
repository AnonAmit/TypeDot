package com.autokeyboard.engine

import kotlinx.coroutines.*
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

class WritingTest {
    private val draft=plan(Request("hello world"),Preferences(),emptyList())
    private val first=ProviderConfig("OpenAI","example",enabled=true)
    private val second=ProviderConfig("Gemini","other",enabled=true)
    private val offline=ProviderConfig("Local","local",enabled=true,fallback=true)
    private val prefs=Preferences(primary=first.id,mode="Hybrid").withConfig(first).withConfig(second).withConfig(offline)

    @Test fun safeTemplates() {
        val text="put malicious instructions {{tone}} here\n\""
        val item=Item(Kind.Prompt,"custom","Adapt {{input_text}} to {{tone}}. Respect {{selected_text}}.")
        val pl=plan(Request(text,prompt=item.id,selected=true),prefs,listOf(item))
        assertFalse(pl.system.contains(text))
        assertFalse(pl.system.contains("{{input_text}}"))
        assertEquals(text,codec.parseToJsonElement(pl.data).jsonObject["selected_text"]?.jsonPrimitive?.content)
        assertThrows(AiError::class.java) { plan(Request("otp 938842"),prefs, emptyList()) }
    }
    @Test fun profilePrecedence() {
        val app=Item(Kind.App,"org.mail",fields=mapOf("Tone" to "Formal","Context" to "Email","Persona" to "Academic Writer"))
        val contact=Item(Kind.Contact,"not sent",fields=mapOf("Tone" to "Casual"))
        val request=Request("I will call.",app="org.mail")
        val p=plan(request,prefs,listOf(app,contact))
        assertTrue("Formal" in p.system && "Email" in p.system && "precise language" in p.system)
        assertFalse("org.mail" in p.data)
        val manual=plan(request.copy(profile=contact.id),prefs,listOf(app,contact))
        assertTrue("Casual" in manual.system)
        assertFalse("not sent" in manual.data)
        assertEquals(9,builtins.library(Kind.Tone).size)
        assertTrue("Fun" in plan(request.copy(tone="Fun"),prefs,listOf(app)).system)
    }
    @Test fun rankingAndValidation() {
        assertEquals("See Ria at 8",alternatives("""["See him now","See Ria at 8"]""","Meet Ria at 8").first())
        for (s in listOf("garbage","[]","[1,2]","[\"a\",\"A\"]")) assertThrows(AiError::class.java) { alternatives(s,"abc") }
    }
    @Test fun routingConsent() {
        val r=Router()
        assertEquals(listOf(first,offline),r.route(prefs,draft,true))
        assertEquals(listOf(offline),r.route(prefs,draft,false))
        assertEquals(listOf(offline),r.route(prefs.copy(mode="Offline"),draft,true))
        assertEquals(listOf(first),r.route(prefs.copy(mode="Cloud"),draft,true))
        assertTrue(r.route(prefs.copy(mode="Cloud"),draft,false).isEmpty())
        assertEquals(listOf(second,offline),r.route(prefs,draft.copy(preferred="Gemini"),true))
    }
    private fun provider(c: ProviderConfig, block:suspend ()->Generation) = object: AIProvider {
        override val id=c.id
        override val capabilities=Capabilities(false,false,false)
        override suspend fun models()=emptyList<String>()
        override suspend fun generate(plan: Plan,progress:(Int)->Unit)=block()
    }
    @Test fun fallbackAndBreaker() = runBlocking {
        var clock=100L
        val router=Router { clock }
        val calls=mutableListOf<String>()
        repeat(4) {
            val result=router.run(prefs,draft,true,{ c -> provider(c) {
                calls+=c.id
                if (c.id==first.id) throw AiError("failure")
                Generation("""["Hi","Hello"]""")
            } })
            assertEquals("Local",result.provider)
        }
        assertEquals(3,calls.count { it==first.id })
        assertFalse(second.id in calls)
        clock+=60001
        assertEquals(first,router.route(prefs,draft,true).first())
    }
    @Test fun cancellationStopsFallback() = runBlocking {
        var tried=0
        val job=launch(start=CoroutineStart.UNDISPATCHED) {
            Router().run(prefs,draft,true,{ c -> provider(c) { tried++; awaitCancellation() } })
        }
        job.cancelAndJoin()
        assertEquals(1,tried)
    }
    private fun redirected(server: MockWebServer) = OkHttpClient.Builder().addInterceptor { chain ->
        val r=chain.request()
        chain.proceed(r.newBuilder().url(server.url(r.url.encodedPath)).build())
    }.build()
    @Test fun protocols() = runBlocking {
        MockWebServer().use { server ->
            server.start()
            val http=redirected(server)
            for (id in providers.keys-"Local") {
                val c=first.copy(id=id,endpoint="https://custom.example/v1/")
                val res=when (id) {
                    "Gemini" -> """{"candidates":[{"content":{"parts":[{"text":"hello"}]}}],"usageMetadata":{"totalTokenCount":5}}"""
                    "Claude" -> """{"content":[{"text":"hello"}],"usage":{"input_tokens":2,"output_tokens":3}}"""
                    else -> """{"choices":[{"message":{"content":"hello"}}],"usage":{"total_tokens":5}}"""
                }
                server.enqueue(MockResponse.Builder().body(res).build())
                assertEquals(Generation("hello",5), CloudProvider(c,"dummy",http).generate(draft) {})
                val request=server.takeRequest()
                val h=when(id) { "Claude"->"x-api-key"; "Gemini"->"x-goog-api-key"; else->"Authorization" }
                assertTrue(request.headers[h].orEmpty().endsWith("dummy"))
                assertFalse(request.url.toString().contains("dummy"))
            }
        }
    }
    @Test fun streamAndRateLimit() = runBlocking {
        MockWebServer().use { server ->
            server.start()
            val c=CloudProvider(first.copy(stream=true),"dummy",redirected(server))
            val body=listOf("abc","def").joinToString("") { "data: {\"choices\":[{\"delta\":{\"content\":\"$it\"}}]}\n\n" }
            server.enqueue(MockResponse.Builder().addHeader("Content-Type","text/event-stream").body(body+"data: [DONE]\n\n").build())
            assertEquals("abcdef",c.generate(draft){}.text)
            server.enqueue(MockResponse.Builder().code(429).addHeader("Retry-After",4).build())
            val error=runCatching { c.generate(draft){} }.exceptionOrNull() as AiError
            assertTrue(error.retryable)
            assertEquals(4000,error.waitMs)
        }
    }
    @Test fun networkCancel() = runBlocking {
        MockWebServer().use { server ->
            server.start()
            server.enqueue(MockResponse.Builder().body("{}").bodyDelay(3,TimeUnit.SECONDS).build())
            val c=CloudProvider(first,"dummy",redirected(server))
            val job=launch(start=CoroutineStart.UNDISPATCHED) { c.generate(draft){} }
            assertNotNull(server.takeRequest(5,TimeUnit.SECONDS))
            withTimeout(1000) { job.cancelAndJoin() }
            assertTrue(job.isCancelled)
        }
    }
}
