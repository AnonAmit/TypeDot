package com.autokeyboard.app

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.unit.*
import androidx.lifecycle.viewModelScope
import com.autokeyboard.engine.*
import kotlinx.coroutines.*

@Composable fun Screens(page: String, p: Preferences, items: List<Item>, vm: SettingsModel, go: (String) -> Unit) {
    val store = vm.store
    fun update(block: (Preferences)->Preferences) { store.update(block) }
    val models = vm.writer.models
    val context = LocalContext.current
    when (page) {
        "AI" -> {
            Panel {
                Label("Active provider")
                Text(p.primary, fontSize=28.sp)
                Note(p.config(p.primary).model.ifBlank { "No model selected" })
                Choice("Processing",listOf("Offline","Hybrid","Cloud"),p.mode) { mode -> update { it.copy(mode=mode) } }
                Note("Offline blocks cloud writing. Hybrid allows both. Each cloud service needs separate approval.")
            }
            Link("Local models","Download or import a verified LiteRT file") { go("Models") }
            Link("Fallback","Order and approve backup providers") { go("Fallback") }
            Label("Cloud providers")
            providers.keys.filter { it!="Local" }.forEach { id ->
                val c = p.config(id)
                Link(id,if (c.enabled) c.model.ifBlank { "Select model" } else "Off") { go("Provider/$id") }
            }
        }
        "Models" -> ModelScreen(vm,p)
        "Fallback" -> {
            Note("Only enabled providers you approve here can receive a request after another fails. Lower priority numbers go first. Repeated failures pause a provider for one minute.")
            providers.keys.map(p::config).sortedBy { it.priority }.forEach { c ->
                Panel {
                    Toggle("Allow ${c.id} fallback",c.fallback) { v -> update { it.withConfig(it.config(c.id).copy(fallback=v)) } }
                    Number("Priority",c.priority,1..12) { n -> update { it.withConfig(it.config(c.id).copy(priority=n)) } }
                    if (!c.enabled) Note("Disabled in provider settings")
                }
            }
        }
        "Library" -> {
            Note("Choose defaults, create a shortcut or map a profile. Pinned prompts, personas and templates appear on the keyboard.")
            Kind.entries.forEach { kind ->
                Link(kind.label,when(kind) {
                    Kind.Tone -> items.resolve(kind,p.tone)?.name.orEmpty()
                    Kind.Persona -> items.resolve(kind,p.persona)?.name ?: "No active persona"
                    Kind.Contact -> "Manual selection only"
                    else -> "${items.library(kind).count { !it.expired(p,System.currentTimeMillis()) }} saved"
                }) { go("Library/"+kind.name) }
            }
            Link("Import and export") { go("Transfer") }
        }
        "Settings" -> {
            listOf("Setup","Keyboard","Appearance","Languages","Toolbar","Writing","Voice","Emoji",
                "Privacy","Data","Transfer","Diagnostics","Help","About").forEach { name ->
                Link(name,when(name) {
                    "Languages" -> p.language
                    "Appearance" -> "${p.theme}  ·  ${p.accent}"
                    "Keyboard" -> "Size, layout, predictions and feedback"
                    "Data" -> "Manage and erase local data"
                    else -> ""
                }) { go(name) }
            }
        }
        "Match height" -> MatchHeight(store)
        "Keyboard" -> {
            KeyRows(p)
            Text(when {
                !p.standardSize -> "Manual key height"
                p.matchedHeightDp>0 -> "Matched portrait height · ${kotlin.math.round(p.matchedHeightDp).toInt()} dp"
                else -> "Standard portrait layout"
            })
            Note("The four-row layout leaves room for Android’s keyboard switcher. Hold the emoji key to change languages.")
            Strip {
                Button({ go("Match height") }) { Text("Match Gboard height") }
                OutlinedButton({ update { it.referenceSize() } }) { Text("Reset layout") }
            }
            Toggle("Automatic key height",p.standardSize) { b -> update { it.copy(standardSize=b,matchedHeightDp=0f) } }
            if (!p.standardSize) Number("Key height · dp",p.height,38..72) { n -> update { it.copy(height=n) } }
            Number("Extra bottom space · dp",p.extraBottom,0..32) { n -> update { it.copy(extraBottom=n) } }
            Toggle("Show language key beside space",p.globeKey) { b -> update { it.copy(globeKey=b) } }
            Number("Width · %",p.width,82..100) { n -> update { it.copy(width=n) } }
            Number("Key spacing · dp",p.spacing,0..8) { n -> update { it.copy(spacing=n) } }
            Number("Font · sp",p.font,15..27) { n -> update { it.copy(font=n) } }
            Choice("One hand",listOf("Center","Left","Right","Floating"),p.hand) { n -> update { it.copy(hand=n) } }
            Note("Floating uses a compact centered layout. Landscape height adjusts automatically.")
            Toggle("Number row",p.numbers) { b -> update { it.copy(numbers=b) } }
            Toggle("Key borders",p.borders) { b -> update { it.copy(borders=b) } }
            Toggle("Haptics",p.haptic) { b -> update { it.copy(haptic=b) } }
            Toggle("Sound",p.sounds) { b -> update { it.copy(sounds=b) } }
            Toggle("Suggestion strip",p.suggestions) { b -> update { it.copy(suggestions=b) } }
            Toggle("Automatic capitalization",p.autoCaps) { b -> update { it.copy(autoCaps=b) } }
            Toggle("Double space period",p.period) { b -> update { it.copy(period=b) } }
            Toggle("Correct common typos",p.correct) { b -> update { it.copy(correct=b) } }
            Toggle("Swipe common words · experimental",p.swipe) { b -> update { it.copy(swipe=b) } }
            Number("Long press · ms",p.longPress,200..800,50) { n -> update { it.copy(longPress=n) } }
            Number("Repeat · ms",p.repeatMs,35..155,10) { n -> update { it.copy(repeatMs=n) } }
        }
        "Appearance" -> {
            KeyRows(p)
            Choice("Theme",listOf("System","Light","Dark"),p.theme) { v -> update { it.copy(theme=v) } }
            Choice("Accent",listOf("Red","Blue","Amber"),p.accent) { v -> update { it.copy(accent=v) } }
            Button({ go("Playground") }) { Text("Try keyboard") }
        }
        "Languages" -> {
            Choice("Input",languages,p.language) { v -> update { it.copy(language=v) } }
            Note("Hold the emoji key to change languages. You can also enable a language key beside space in Keyboard settings. Hold that key for the Android keyboard picker. Roman → हिन्दी converts the preceding word on space. Use Hinglish for mixed Latin writing.")
            Field("Translation target",p.target) { v -> update { it.copy(target=v.take(60)) } }
            Link("Personal dictionary") { go("Library/Word") }
        }
        "Toolbar" -> {
            Toggle("Show AI toolbar",p.toolbar) { b -> update { it.copy(toolbar=b) } }
            Note("Use the arrows to reorder. Turn off any action to hide it.")
            (p.tools + toolbarItems).distinct().forEach { tool ->
                val index = p.tools.indexOf(tool)
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Checkbox(index>=0,{ checked -> update { it.copy(tools=if (checked) it.tools+tool else it.tools-tool) } })
                    Text(tool,Modifier.weight(1f))
                    for (step in listOf(-1,1)) if (index>=0 && index+step in p.tools.indices)
                        Pill(if(step<0) "↑" else "↓") {
                            update { it.copy(tools=it.tools.toMutableList().apply {
                                val i=indexOf(tool)
                                if (i>=0 && i+step in indices) add(i+step,removeAt(i))
                            }) }
                        }
                }
            }
            Pill("Reset order") { update { it.copy(tools=toolbarItems) } }
        }
        "Writing" -> {
            Number("Tone intensity",p.intensity,1..3) { v -> update { it.copy(intensity=v) } }
            Toggle("Suggest tone in tone picker",p.suggestTone) { b -> update { it.copy(suggestTone=b) } }
            Choice("Context",contexts,p.context) { v -> update { it.copy(context=v) } }
            Field("Custom context",p.context) { v -> update { it.copy(context=v.take(240)) } }
            listOf(Kind.Tone,Kind.Prompt,Kind.Persona,Kind.App,Kind.Contact).forEach { k ->
                Link(k.label) { go("Library/${k.name}") }
            }
        }
        "Voice" -> {
            var granted by remember { mutableStateOf(context.checkSelfPermission(Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED) }
            val mic = rememberLauncherForActivityResult(RequestPermission()) { granted=it }
            Toggle("Require on-device speech",p.speechLocal) { b -> update { it.copy(speechLocal=b) } }
            Note("On-device speech needs Android 12 or later and a compatible language pack. System recognition may send audio to another company, even in offline writing mode. Nothing is recorded until you tap a language in Voice.")
            if (!granted) Button({ mic.launch(Manifest.permission.RECORD_AUDIO) }) { Text("Allow microphone") }
            else Note("Microphone permission granted")
        }
        "Emoji" -> {
            Number("AI emoji intensity",p.emojiLevel,0..3) { v -> update { it.copy(emojiLevel=v) } }
            Note("Open ☺ and turn on Edit favorites to pick favorite emoji. Recent emoji require local learning.")
            Pill("Clear recent emoji") { update { it.copy(recent=emptyList()) } }
        }
        "Privacy" -> {
            Panel {
                Matrix("Privacy",height=19)
                Text("${p.mode}   ·   ${p.primary}")
                Note("Cloud writing consent   ·   "+p.configs.values.filter { it.id!="Local" && it.enabled }.joinToString { it.id }.ifEmpty { "None" })
                Note("Approved backups   ·   "+p.configs.values.filter { it.enabled && it.fallback }.joinToString { it.id }.ifEmpty { "None" })
            }
            Note("Only requests you start use AI. The selection or current line and writing instructions, including examples, may go to the chosen provider and approved backups. Providers may retain requests. Network access is also used to list models, download files or use system speech.")
            Note("The keyboard reads nearby text for typing. It disables context in known sensitive fields. Plain text secrets cannot always be detected. Avoid using AI, speech or learning with private data.")
            Toggle("Learn words and recent emoji locally",p.learn) { b -> update { it.copy(learn=b) } }
            Toggle("Enable manual clipboard history",p.history) { b ->
                update { it.copy(history=b) }; if (!b) store.clear(Kind.Clip)
            }
            if (p.history) {
                Note("Use Clipboard → Save current. Unpinned clips expire automatically. Turning this off clears all clips.")
                Number("Expiry · hours",p.expireHours,1..48) { n -> update { it.copy(expireHours=n) } }
            }
            Note("Settings, keys and library entries are encrypted locally. No draft, response or audio history. Exported libraries are readable by anyone with the file.")
            Link("Delete stored data") { go("Data") }
        }
        "Data" -> {
            var confirm by remember { mutableStateOf(false) }
            for (k in listOf(Kind.Word,Kind.Clip)) Pill("Clear "+k.label) { store.clear(k) }
            Pill("Reset usage statistics") { update { it.copy(calls=0,tokens=0,lastMs=0) } }
            if (!confirm) Button({ confirm=true }) { Text("Erase all app data") } else Panel {
                Note("Erase all preferences, API keys, library items and installed models on this device? External exports remain.")
                Strip {
                    Pill("Cancel") { confirm=false }
                    Pill("Erase",true) {
                        vm.viewModelScope.launch {
                            models.stop()
                            catalogue.forEach { models.remove(it) }
                            store.erase().join(); go("Home")
                        }
                    }
                }
            }
        }
        "Diagnostics" -> {
            DiagnosticPanel((context.applicationContext as AutoApp).report) { go("Playground") }
            Text("Android API ${Build.VERSION.SDK_INT}   ·   ${Build.SUPPORTED_ABIS.joinToString()}")
            Note("Available memory   ·   ${models.available()/1_000_000} MB")
            Note("Successful generations   ·   ${p.calls}\nReported tokens   ·   ${p.tokens}\nLast generation   ·   ${if (p.calls==0L) "—" else "${p.lastMs} ms"}")
            Note("No message or key logging. No analytics service.")
        }
        "About" -> {
            Text("TypeDot   /   ${BuildConfig.VERSION_NAME}")
            Note("AnonAmit\nIndependent project. No affiliation with Nothing Technology or Google.")
            Note("Original dot alphabet. Uses AndroidX, Kotlin, Dagger, OkHttp, Retrofit and LiteRT-LM. Model licenses are shown in Models.")
            Label("English dictionary")
            Note(remember { context.assets.open("SCOWL.txt").bufferedReader().use { it.readText() } })
        }
        "Help" -> {
            Note("Enable TypeDot, choose it in the system picker and open Playground. If the keyboard is missing, check Android’s physical keyboard settings.")
            Note("Choose an installed local model or configure a provider in AI. Pick a mode and enable the provider. Select text and tap Improve. Review every suggestion before inserting it.")
            Note("If rewriting fails, use a plain text editor, shorten the selection or change models. Some editors withhold text. Cloud models need valid credentials and may charge for requests.")
            Link("Setup") { go("Setup") }
        }
        "Transfer" -> Transfer(vm,items)
        else -> when(page.substringBefore('/')) {
            "Library" -> Library(Kind.valueOf(page.substringAfter('/')),vm,p,items)
            "Provider" -> ProviderScreen(page.substringAfter('/'),vm,p)
        }
    }
}
@Composable fun Number(title: String, value: Int, range: IntRange, step: Int = 1, onChange: (Int)->Unit) {
    var draft by remember(value) { mutableFloatStateOf(value.toFloat()) }
    Label("$title   /   ${draft.toInt()}")
    Slider(draft,{ draft=it },valueRange=range.first.toFloat()..range.last.toFloat(),
        steps=((range.last-range.first)/step-1).coerceAtLeast(0),onValueChangeFinished={ onChange(kotlin.math.round(draft).toInt()) })
}
