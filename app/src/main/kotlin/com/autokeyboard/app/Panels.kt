package com.autokeyboard.app

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.unit.*
import com.autokeyboard.engine.*

@Composable fun Toolbar(ime: AutoIme, tools: List<String>, items: List<Item>) {
    val studio = ime.studio
    tools.forEach { tool ->
        val label = when(tool) {
            "Improve" -> "✦ Improve"
            "Tone" -> items.resolve(Kind.Tone,studio.currentTone)?.name ?: "Tone"
            else -> tool
        }
        Pill(label, tool=="Improve") {
            ime.notice = ""
            when(tool) {
                in actions -> studio.improve(tool)
                "Settings" -> ime.settings()
                else -> ime.panel = tool
            }
        }
    }
    items.filter { it.pinned && it.kind in listOf(Kind.Prompt,Kind.Persona,Kind.Template) }.forEach { item ->
        Pill("★ ${item.name}") {
            when(item.kind) {
                Kind.Prompt -> studio.improve(custom=item.id)
                Kind.Persona -> { studio.persona = item.id; ime.notice = item.name }
                else -> ime.commit(item.body)
            }
        }
    }
}

@Composable fun ExtraPanel(ime: AutoIme, p: Preferences, items: List<Item>) {
    val s = ime.studio
    val store = ime.store
    when (ime.panel) {
        "Writing" -> {
            val a = s.result
            if (a == null) {
                val failure=s.failure
                if (failure != null) {
                    Text(failure.title)
                    Note(failure.kind.help)
                    if (s.offerFree) Note("Try free once sends this draft to a free model selected by OpenRouter. Your default stays unchanged.")
                    Strip {
                        if (s.offerFree) Pill("Try free once",true) { s.retryFree() }
                        ErrorActions(failure)
                    }
                } else Note(s.status)
                Strip {
                    Pill(if (failure == null) "Cancel" else "Close") { ime.cancelPanel() }
                    Pill("AI settings") { ime.settings() }
                }
            } else {
                Note("${a.provider} / ${a.model}    ${s.position+1} of ${a.options.size}")
                if (s.compare) Note(s.request?.text.orEmpty())
                SelectionContainerText(a.options[s.position])
                Strip {
                    if (!s.supplied) Pill("Replace",true) { s.apply(false) }
                    Pill("Insert",s.supplied) { s.apply(true) }
                    Pill("‹") { s.position = (s.position+a.options.lastIndex)%a.options.size }
                    Pill("›") { s.position = (s.position+1)%a.options.size }
                    Pill("Compare",s.compare) { s.compare = !s.compare }
                    Pill("Copy") { s.copy(a.options[s.position]) }
                    Pill("Regenerate") { s.regenerate() }
                    Pill("Cancel") { ime.cancelPanel() }
                }
            }
        }
        "Tone","Persona","Prompts" -> {
            val kind = when(ime.panel) { "Tone" -> Kind.Tone; "Persona" -> Kind.Persona; else -> Kind.Prompt }
            if (p.suggestTone && kind == Kind.Tone) {
                val source = remember { ime.read()?.target()?.original }
                if (source != null) Note("Suggested   ·   ${detectTone(source)}")
            }
            items.library(kind).chunked(3).forEach { row ->
                Strip {
                    row.forEach { entry ->
                        Pill(entry.name,entry.id == when(kind) {
                            Kind.Tone -> s.currentTone; Kind.Persona -> s.currentPersona; else -> p.prompt
                        }) {
                            if (kind == Kind.Prompt) s.improve(custom=entry.id)
                            else {
                                if (kind == Kind.Tone) s.tone = entry.id else s.persona = entry.id
                                ime.cancelPanel()
                            }
                        }
                    }
                }
            }
        }
        "Tools" -> {
            actions.chunked(3).forEach { row ->
                Strip { row.forEach { action ->
                    Pill(action) {
                        if (action=="Custom instruction") {
                            val instruction = s.clip(false)
                            if (instruction!=null) { s.instruction = instruction; s.improve(action) }
                        } else s.improve(action)
                    }
                } }
            }
            Note("Custom instruction uses the current clipboard. Translate targets ${p.target}.")
            Label("Reply to selected or current text")
            Strip { replies.forEach { style ->
                Pill(style) {
                    if (style=="Custom") s.instruction = s.clip(false) ?: return@Pill
                    s.improve("Reply $style")
                }
            } }
            Pill("Reply to clipboard") { s.clip(false)?.let { s.improve("Reply",input=it) } }
        }
        "Profile" -> {
            Note("Current app   ·   ${ime.app}")
            Strip {
                Pill("App defaults") { s.clear(); ime.cancelPanel() }
                items.library(Kind.Contact).forEach { item ->
                    Pill(item.name,s.contact==item.id) { s.clear(); s.contact=item.id; ime.cancelPanel() }
                }
            }
            Choice("Context",contexts,s.context.ifBlank { s.profile?.get("Context").orEmpty().ifBlank { p.context } }) {
                s.context=it; ime.cancelPanel()
            }
        }
        "Clipboard","Templates" -> {
            val clips = ime.panel == "Clipboard"
            var query by remember { mutableStateOf("") }
            if (clips) {
                Strip {
                    Pill("Paste current") { s.clip(false)?.let { ime.commit(it); ime.cancelPanel() } }
                    if (p.history) Pill("Save current") { s.clip(true) }
                    Pill("Improve current") { s.clip(false)?.let { s.improve(input=it) } }
                }
                if (!p.history) Note("History is off. Enable it in Privacy to save clips manually.")
            }
            val content = items.library(if (clips) Kind.Clip else Kind.Template)
                .filter { !it.expired(p,System.currentTimeMillis()) }
            if (content.isNotEmpty()) {
                Query(ime,query) { query=it }
                content.filter { (it.name+it.category+it.body).contains(query,true) }.forEach { entry ->
                    Text(entry.body,maxLines=2)
                    Strip {
                        Pill("Insert") { ime.commit(entry.body); ime.cancelPanel() }
                        Pill("Improve") { s.improve(input=entry.body) }
                        Pill("Pin",entry.pinned) { store.save(entry.copy(pinned=!entry.pinned)) }
                        if (clips) {
                            Pill("Template") { store.save(Item(Kind.Template,entry.name,entry.body,"Saved")); ime.notice="Saved to Templates" }
                            Pill("Delete") { store.delete(entry) }
                        }
                    }
                }
            }
        }
        "Emoji" -> {
            var group by remember { mutableStateOf("Faces") }
            var query by remember { mutableStateOf("") }
            var favorite by remember { mutableStateOf(false) }
            Strip {
                (emojiGroups.keys + listOf("Recent","Favorites")).forEach { name ->
                    Pill(name,group==name) { group=name; query="" }
                }
                Pill("Edit favorites",favorite) { favorite=!favorite }
            }
            Query(ime,query) { query=it }
            val emojis = if (query.isNotEmpty()) emojiGroups.values.flatMap { it.entries }.filter {
                it.value.contains(query,true) }.map { it.key }
            else when(group) { "Recent" -> p.recent; "Favorites" -> p.favorites; else -> emojiGroups[group].orEmpty().keys.toList() }
            emojis.chunked(7).forEach { row ->
                Strip { row.forEach { emoji ->
                    Pill(emoji,favorite && emoji in p.favorites) {
                        if (favorite) store.update {
                            it.copy(favorites=if (emoji in it.favorites) it.favorites-emoji else it.favorites+emoji)
                        } else {
                            ime.commit(emoji)
                            if (p.learn) store.update { it.copy(recent=(listOf(emoji)+it.recent).distinct().take(24)) }
                        }
                    }
                } }
            }
            if (group=="Recent" && !p.learn) Note("Turn on local learning for recent emoji.")
        }
        "Voice" -> {
            Note(if (p.speechLocal) "On-device recognition" else "System recognition may send audio to its provider.")
            Strip {
                Pill("English") { s.listen("en-IN") }
                Pill("हिन्दी") { s.listen("hi-IN") }
                Pill("Hinglish") { s.listen("hi-IN") }
                Pill("Cancel") { ime.cancelPanel() }
            }
            Text(s.status,color=colors.primary)
            Note("Dictate once. Use Tools on the transcript for translation or a different tone. Mixed speech depends on your recognizer.")
        }
    }
}
@Composable private fun SelectionContainerText(value: String) {
    Box(Modifier.heightIn(max=100.dp).verticalScroll(rememberScrollState())) { Text(value) }
}
@Composable private fun Query(ime: AutoIme, query: String, set: (String)->Unit) {
    Strip {
        Pill(query.ifEmpty { "Search using selection" }) {
            set(if (query.isEmpty()) ime.read()?.target()?.original.orEmpty().take(80) else "")
        }
        if (query.isNotBlank()) Pill("Clear") { set("") }
    }
}
