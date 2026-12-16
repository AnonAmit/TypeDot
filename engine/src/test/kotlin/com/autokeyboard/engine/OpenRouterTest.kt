package com.autokeyboard.engine

import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.Test
import org.junit.Assert.*

class OpenRouterTest {
    private val config=ProviderConfig("OpenRouter","paid",enabled=true,retries=2)
    private val settings=Preferences(primary=config.id,mode="Cloud").withConfig(config)
        .withConfig(ProviderConfig("OpenAI","second",enabled=true,fallback=true))
    private val draft=plan(Request("fixture"),settings,emptyList())

    private fun adapter(server: MockWebServer, config: ProviderConfig=this.config): CloudProvider {
        val local=OkHttpClient.Builder().addInterceptor { chain ->
            val r=chain.request()
            chain.proceed(r.newBuilder().url(server.url(r.url.encodedPath)).build())
        }.build()
        return CloudProvider(config,"Bearer test-only",local)
    }

    @Test fun statusAndPrivateModelList() = runBlocking {
        MockWebServer().use { server ->
            server.start()
            val api=adapter(server)
            server.enqueue(MockResponse.Builder().body("""{"data":{"label":"not-for-display","limit_remaining":0}}""").build())
            server.enqueue(MockResponse.Builder().body("""{"data":[{"id":"openrouter/free"}]}""").build())
            val summary=api.checkOpenRouterKey()
            assertTrue(summary.contains("exhausted"))
            assertFalse(summary.contains("not-for-display"))
            assertEquals(listOf(FREE_ROUTER),api.models())
            for (path in listOf("key","models/user")) {
                val request=server.takeRequest()
                assertEquals("/api/v1/$path",request.url.encodedPath)
                assertEquals("Bearer test-only",request.headers["Authorization"])
                assertEquals(0L,request.bodySize)
            }
        }
    }

    @Test fun billingAndPolicyErrorsDoNotReplayOrLeakText() = runBlocking {
        MockWebServer().use { server ->
            server.start()
            val api=adapter(server)
            val cases=listOf(
                Triple(402,"""{"limit_source":"openrouter_credits"}""",FailureKind.CREDITS),
                Triple(402,"""{"reason":"weight_exceeds_budget"}""",FailureKind.OUTPUT_BUDGET),
                Triple(402,"""{"limit_source":"openrouter_in_flight_budget"}""",FailureKind.BUSY_BUDGET),
                Triple(402,"""{"limit_source":"openrouter_key_limit"}""",FailureKind.KEY_LIMIT),
                Triple(403,"""{"limit_source":"openrouter_workspace_budget"}""",FailureKind.WORKSPACE_LIMIT),
                Triple(403,"""{"patterns":["secret-fixture"]}""",FailureKind.POLICY),
                Triple(403,"{}",FailureKind.ACCESS)
            )
            val router=Router()
            cases.forEachIndexed { i,(status,metadata,kind) ->
                val body="""{"error":{"message":"secret-fixture","code":$status,"metadata":$metadata}}"""
                server.enqueue(MockResponse.Builder().code(status).body(body).build())
                val failure=runCatching {
                    router.run(settings,draft,true,{check(it.id=="OpenRouter");api})
                }.exceptionOrNull() as AiError
                assertEquals(ServiceFailure("OpenRouter",status,kind),failure.failure)
                assertTrue(failure.explanation.contains("OpenRouter HTTP $status"))
                assertFalse(failure.explanation.contains("secret-fixture"))
                assertFalse(failure.retryable)
                assertEquals(i+1,server.requestCount)
            }
        }
    }

    @Test fun inBandAndUnstructuredErrors() = runBlocking {
        MockWebServer().use { server ->
            server.start()
            val client=adapter(server,config.copy(stream=true))
            val error="""{"error":{"code":402,"message":"reduce max_tokens secret-fixture"}}"""
            server.enqueue(MockResponse.Builder().addHeader("Content-Type","text/event-stream").body("data: $error\n\n").build())
            server.enqueue(MockResponse.Builder().code(402).body("<html>secret-fixture</html>").build())
            for (kind in listOf(FailureKind.OUTPUT_BUDGET,FailureKind.CREDITS)) {
                val ex=runCatching { client.generate(draft){} }.exceptionOrNull() as AiError
                assertEquals(kind,ex.failure?.kind)
                assertFalse(ex.explanation.contains("secret-fixture"))
            }
        }
    }

    @Test fun freeRetryIsSingleUseAndCannotUseBillingFallback() = runBlocking {
        MockWebServer().use { server ->
            server.start()
            val (one,task)=freeRetry(settings,draft.copy(preferred="OpenAI",model="paid",limit=2048))
            val target=Router().route(one,task,true).single()
            assertEquals("OpenRouter",target.id)
            assertEquals(FREE_ROUTER,target.model)
            assertEquals(0,target.retries)
            assertEquals("paid",settings.config("OpenRouter").model)
            assertTrue(Router().route(one,task,false).isEmpty())
            server.enqueue(MockResponse.Builder().body("""{"choices":[{"message":{"content":"[\"Hi!\",\"Hello!\"]"}}]}""").build())
            val answer=Router().run(one,task,true,{adapter(server,it)})
            assertEquals(2,answer.options.size)
            val request=server.takeRequest()
            assertEquals("/api/v1/chat/completions",request.url.encodedPath)
            assertTrue(request.body!!.utf8().contains("\"model\":\"openrouter/free\""))
            assertEquals(1,server.requestCount)
        }
    }
    @Test fun freeRetryRequiresConsent() {
        assertThrows(AiError::class.java) { freeRetry(settings.copy(mode="Offline"),draft) }
        assertThrows(AiError::class.java) { freeRetry(settings.withConfig(config.copy(enabled=false)),draft) }
    }
}
