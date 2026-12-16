package com.autokeyboard.engine

import com.google.ai.edge.litertlm.*
import kotlinx.coroutines.runBlocking
import org.junit.*

class LocalTest {
    @Test fun offlineRewrite() {
        val path = System.getenv("AUTOKEYBOARD_TEST_MODEL")
        Assume.assumeTrue("Supply an installed LiteRT-LM candidate for the opt-in CPU test", !path.isNullOrBlank())
        val plan = plan(Request("Thanks for helping me today."),Preferences(),emptyList())
        val start = System.nanoTime()
        Engine(EngineConfig(modelPath=path,backend=Backend.CPU(),maxNumTokens=4096)).use { engine ->
            engine.initialize()
            val config = ConversationConfig(enableResponseFormat=true,systemInstruction=Contents.of(plan.system),
                samplerConfig=SamplerConfig(topK=32,topP=.92,temperature=.6))
            engine.createConversation(config).use { chat ->
                val out = StringBuilder()
                runBlocking { chat.sendMessageAsync(plan.data, maxOutputToken=256,
                    thinkingConfig=ThinkingConfig(false),
                    responseFormat=ResponseFormat.json("""{"type":"array","items":{"type":"string"},"minItems":2,"maxItems":3}""")).collect { out.append(it.toString()) } }
                println("Test took ${(System.nanoTime()-start)/1_000_000} ms. Generated ${out.length} characters.")
                Assert.assertTrue(alternatives(out.toString(),plan.original).size in 2..3)
            }
        }
    }
}
