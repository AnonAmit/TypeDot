package com.autokeyboard.engine

import org.junit.Assert.*
import org.junit.Test

class PromptCompatibilityTest {
    @Test fun literalMarkers() {
        val fields = listOf("input_text","selected_text","tone","language","app_context","persona","user_instruction")
        val template = fields.joinToString("") { "{{$it}}" }
        val expected = fields.joinToString("") { "the JSON field $it" }
        assertEquals(expected,expandPrompt(template))
        assertEquals("the JSON field tone {{unrecognized}} the JSON field tone",
            expandPrompt("{{tone}} {{unrecognized}} {{tone}}"))
        assertEquals("braces }{ {{tone} ₹",expandPrompt("braces }{ {{tone} ₹"))
    }

    @Test fun writingActionsWithOpenRouter() {
        val p = Preferences(mode="Cloud",primary="OpenRouter")
            .withConfig(ProviderConfig("OpenRouter","fixture",enabled=true))
        for (action in actions) {
            val req = Request("hello {{tone}}",action)
            val prepared = plan(req,p,emptyList())
            assertTrue(prepared.data.contains(req.text))
            assertFalse(prepared.system.contains(req.text))
            assertEquals("OpenRouter",Router().route(p,prepared,true).single().id)
        }
    }
}
