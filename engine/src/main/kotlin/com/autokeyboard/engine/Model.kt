package com.autokeyboard.engine

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.UUID

val codec = Json { ignoreUnknownKeys = true; encodeDefaults = true }
val languages = listOf("English", "Hinglish", "हिन्दी", "Roman → हिन्दी")
val contexts = listOf("General conversation", "Friends", "Family", "Romantic conversation",
    "Professional communication", "Business", "Customer support", "Social media", "Academic communication",
    "Email", "Job application", "Formal request", "Negotiation", "Apology")
val actions = listOf("Improve", "Grammar", "Spelling", "Rewrite", "Paraphrase", "Shorten", "Expand",
    "Simplify", "Summarize", "Translate", "Make more natural", "Make more polite", "Make more confident",
    "Make more persuasive", "Make more professional", "Add emojis", "Remove emojis", "Alternative replies",
    "Complete unfinished sentences", "Hindi to English", "English to Hindi", "Hinglish to English",
    "English to Hinglish", "Roman Hindi to Devanagari", "Custom instruction", "Suggest emojis")
val replies = listOf("Short", "Detailed", "Friendly", "Professional", "Romantic", "Funny", "Custom")
val toolbarItems = listOf("Improve", "Tone", "Tools", "Rewrite", "Grammar", "Translate", "Shorten",
    "Expand", "Persona", "Prompts", "Clipboard", "Emoji", "Voice", "Templates", "Edit", "Profile", "Settings")
val providers = linkedMapOf(
    "OpenAI" to "https://api.openai.com/v1/",
    "Gemini" to "https://generativelanguage.googleapis.com/v1beta/",
    "Claude" to "https://api.anthropic.com/v1/",
    "DeepSeek" to "https://api.deepseek.com/",
    "Groq" to "https://api.groq.com/openai/v1/",
    "OpenRouter" to "https://openrouter.ai/api/v1/",
    "Mistral" to "https://api.mistral.ai/v1/",
    "xAI" to "https://api.x.ai/v1/",
    "Together" to "https://api.together.xyz/v1/",
    "Cerebras" to "https://api.cerebras.ai/v1/",
    "Custom" to "", "Local" to ""
)

@Serializable
data class ProviderConfig(
    val id: String, val model: String = "", val enabled: Boolean = false, val fallback: Boolean = false,
    val endpoint: String = "", val temperature: Float? = null, val maxTokens: Int = 768,
    val timeout: Int = 45, val stream: Boolean = false, val priority: Int = 5, val retries: Int = 0
)
@Serializable
data class Preferences(
    val started: Boolean = false, val language: String = languages[0],
    val theme: String = "System", val accent: String = "Red", val height: Int = 50,
    val spacing: Int = 3, val width: Int = 100, val font: Int = 21, val numbers: Boolean = false,
    val borders: Boolean = false, val haptic: Boolean = true, val sounds: Boolean = false,
    val longPress: Int = 400, val repeatMs: Int = 65, val hand: String = "Center",
    val suggestions: Boolean = true, val toolbar: Boolean = true, val autoCaps: Boolean = true,
    val period: Boolean = true, val correct: Boolean = false, val learn: Boolean = false,
    val swipe: Boolean = false, val history: Boolean = false, val expireHours: Int = 1,
    val speechLocal: Boolean = true, val emojiLevel: Int = 1, val recent: List<String> = emptyList(),
    val favorites: List<String> = emptyList(), val tools: List<String> = toolbarItems,
    val tone: String = "Friendly", val persona: String = "", val prompt: String = "",
    val intensity: Int = 2, val suggestTone: Boolean = false, val target: String = "English",
    val context: String = contexts.first(), val primary: String = "Local", val mode: String = "Offline",
    val configs: Map<String, ProviderConfig> = emptyMap(),
    val calls: Long = 0, val tokens: Long = 0, val lastMs: Long = 0,
    val standardSize: Boolean = height == 50, val matchedHeightDp: Float = 0f,
    val extraBottom: Int = 0, val globeKey: Boolean = false,
) {
    fun config(id: String) = configs[id] ?: ProviderConfig(id, priority = providers.keys.indexOf(id) + 1)
    fun withConfig(c: ProviderConfig) = copy(configs = configs + (c.id to c))
}

enum class Kind(val label: String) {
    Tone("Tones"), Prompt("Prompts"), Persona("Personas"), Template("Templates"),
    App("App profiles"), Contact("Contact profiles"), Clip("Clipboard"), Word("Dictionary")
}

// One encrypted record format keeps library operations and profile references consistent.
@Serializable
data class Item(
    val kind: Kind, val name: String, val body: String = "", val category: String = "",
    val id: String = UUID.randomUUID().toString(), val pinned: Boolean = false,
    val fields: Map<String,String> = emptyMap(), val order: Int = 1000,
    val created: Long = System.currentTimeMillis()
) {
    operator fun get(key: String) = fields[key].orEmpty()
    fun expired(p: Preferences, now: Long) = kind == Kind.Clip && (!p.history ||
        (!pinned && now - created >= p.expireHours * 3600000L))
}

val builtins = buildList {
    fun addItems(kind: Kind, entries: Map<String, String>) = entries.entries.forEachIndexed { i, (name, body) ->
        add(Item(kind, name, body, if (kind == Kind.Template) name else "Presets", name, order = i))
    }
    addItems(Kind.Tone, linkedMapOf("Professional" to "Clear, polished, workplace appropriate",
        "Friendly" to "Warm and approachable", "Romantic / Flirty" to "Affectionate, playful, appropriate to the relationship",
        "Casual" to "Relaxed and conversational", "Formal" to "Respectful and structured",
        "Apology" to "Sincere, accountable, considerate", "Motivational" to "Encouraging and constructive",
        "Sarcastic" to "Witty and contextually appropriate", "Fun" to "Playful, humorous and expressive"))
    addItems(Kind.Persona, linkedMapOf("Professional Writer" to "Communicate succinctly with precise business vocabulary.",
        "Friendly Conversationalist" to "Use natural, warm everyday speech.",
        "Romantic Partner" to "Write affectionately and respect boundaries.",
        "Business Communicator" to "Lead with the main point and make next steps clear.",
        "Casual Hinglish" to "Use conversational Indian Hindi mixed naturally with English in Roman script.",
        "Confident Communicator" to "Be direct, assured and considerate.",
        "Academic Writer" to "Use measured, precise language. Do not invent citations."))
    addItems(Kind.Prompt, mapOf("Natural Hinglish" to "Rewrite {{input_text}} in natural conversational Hinglish. Avoid sounding robotic."))
    addItems(Kind.Template, linkedMapOf("Greetings" to "Hi! How are you doing?",
        "Professional email" to "Hello,\n\nI’m following up on our previous conversation.\n\nBest regards,",
        "Apologies" to "I’m sorry for the delay. Thank you for your patience.",
        "Thank you" to "Thank you for your help. I really appreciate it.",
        "Business" to "Could we arrange a time to discuss the next steps?",
        "Romantic" to "Thinking of you. Hope your day is going well ❤️",
        "Social media" to "What do you think? Share your thoughts below.",
        "Customer support" to "Thanks for reaching out. Could you share a little more detail?",
        "Quick reply" to "Got it, I’ll get back to you soon."))
}

fun List<Item>.library(kind: Kind) = (builtins + this).filter { it.kind == kind }.associateBy { it.id }
    .values.sortedWith(compareByDescending<Item> { it.pinned }.thenBy { it.order }.thenByDescending { it.created })

fun List<Item>.resolve(kind: Kind, id: String) = library(kind).find { it.id == id }
