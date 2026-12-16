package com.autokeyboard.engine

import kotlinx.serialization.json.*

const val FREE_ROUTER = "openrouter/free"

// Only fixed, locally authored error messages can be shown on the report screen.
// Provider error bodies may contain the user's prompt, key, or account information.
enum class FailureKind(val help: String) {
    CREDITS("OpenRouter couldn't cover this request. Check your credit balance and key limit. A negative balance can block free models too."),
    OUTPUT_BUDGET("This request costs more than the available budget. Lower Maximum output tokens or use a shorter draft."),
    BUSY_BUDGET("Other requests are using your available budget. Wait for them to finish and try again."),
    KEY_LIMIT("The API key reached its spending limit. Check the limit or wait for its reset."),
    WORKSPACE_LIMIT("The workspace reached its spending limit. Check with the administrator or wait for the reset."),
    ACCESS("Access was denied. Check account permissions, model availability and provider policies."),
    POLICY("A provider or workspace policy blocked this request. Review the applicable policy."),
    AUTH("Check your credentials. Use an active inference key for this provider."),
    NO_ROUTE("No matching chat endpoint. Refresh the model list and check the model and routing settings."),
    THROTTLED("The service is rate limited. Wait before retrying."),
    UNAVAILABLE("The service is unavailable. Try again later."),
    INVALID("The request was rejected. Verify the chat model ID and generation settings."),
    TIMEOUT("The provider timed out. Try again later."),
    OTHER("The provider rejected the request. Check the provider settings.")
}

data class ServiceFailure(val service: String, val code: Int, val kind: FailureKind) {
    init {
        require(service in providers && code in 400..599)
    }
    val title get() = "$service HTTP $code"
    val description get() = "$title · ${kind.help}"
}

internal fun providerError(id: String, status: Int, root: JsonElement?, waitMs: Long = 0): AiError {
    if (status !in 400..599 || id !in providers) return AiError("Unexpected provider response.")
    val error = (root as? JsonObject)?.get("error") as? JsonObject
    val metadata = error?.get("metadata") as? JsonObject
    val source = (metadata?.get("limit_source") as? JsonPrimitive)?.contentOrNull
    val reason = (metadata?.get("reason") as? JsonPrimitive)?.contentOrNull
    val message = (error?.get("message") as? JsonPrimitive)?.contentOrNull.orEmpty()
    val problem = when {
        id=="OpenRouter" && status in 402..403 && source=="openrouter_key_limit" -> FailureKind.KEY_LIMIT
        id=="OpenRouter" && status in 402..403 &&
            source in setOf("openrouter_guardrail_budget","openrouter_workspace_budget") -> FailureKind.WORKSPACE_LIMIT
        id=="OpenRouter" && status==402 && source=="openrouter_in_flight_budget" -> FailureKind.BUSY_BUDGET
        id=="OpenRouter" && status==402 && (reason=="weight_exceeds_budget" ||
            message.contains("max_tokens",true) || message.contains("can only afford",true)) -> FailureKind.OUTPUT_BUDGET
        id=="OpenRouter" && status==402 -> FailureKind.CREDITS
        id=="OpenRouter" && status==403 && (metadata?.containsKey("patterns")==true ||
            metadata?.containsKey("reasons")==true || message.contains("moderation",true) ||
            message.contains("request blocked",true)) -> FailureKind.POLICY
        status==401 -> FailureKind.AUTH
        status==403 -> FailureKind.ACCESS
        status==400 || status==422 -> FailureKind.INVALID
        status==404 -> FailureKind.NO_ROUTE
        status==408 -> FailureKind.TIMEOUT
        status==429 -> FailureKind.THROTTLED
        status>=500 -> FailureKind.UNAVAILABLE
        else -> FailureKind.OTHER
    }
    val failure=ServiceFailure(id,status,problem)
    return AiError(failure.description,status==429 || status==503,waitMs,failure)
}

// A deliberate one-shot retry is confined to the free route. Neither a persona
// override nor a configured backup can turn this into a paid request.
fun freeRetry(p: Preferences, input: Plan): Pair<Preferences,Plan> {
    val c=p.config("OpenRouter")
    if (!c.enabled || p.mode !in listOf("Cloud","Hybrid")) throw AiError("Enable OpenRouter and cloud writing first.")
    val only=c.copy(model=FREE_ROUTER, fallback=false,retries=0,stream=false,temperature=null)
    return p.copy(primary=only.id,configs=mapOf(only.id to only)) to
        input.copy(preferred=only.id,model=FREE_ROUTER,temperature=null,limit=null)
}
