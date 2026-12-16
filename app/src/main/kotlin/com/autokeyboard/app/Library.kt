package com.autokeyboard.app

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.sp
import com.autokeyboard.engine.*
import kotlinx.coroutines.*
import java.util.UUID

private val portable = setOf(Kind.Tone,Kind.Prompt,Kind.Persona,Kind.Template)
private val fieldsByKind = mapOf(
    Kind.Prompt to listOf("Description","Icon","Output language","Tone","Provider","Model","Temperature","Token limit"),
    Kind.Persona to listOf("Description","Writing style","Preferred language","Tone preferences","Vocabulary",
        "Emoji preference","Length","Custom instructions","Examples","Provider","Model"),
    Kind.App to listOf("Context","Tone","Persona","Prompt"),
    Kind.Contact to listOf("Context","Tone","Persona","Prompt")
)

@Composable fun Library(kind: Kind, vm: SettingsModel, p: Preferences, items: List<Item>) {
    val store=vm.store
    var editor by remember(kind) { mutableStateOf<Item?>(null) }
    var error by remember(kind) { mutableStateOf("") }
    var query by remember(kind) { mutableStateOf("") }
    var category by remember(kind) { mutableStateOf("") }
    val entries=items.library(kind).filter { !it.expired(p,System.currentTimeMillis()) }
    val e=editor
    Text(kind.label,fontSize=25.sp)
    if (e!=null) {
        fun field(label:String,value:String) { editor=e.copy(fields=e.fields+(label to value)) }
        if (kind==Kind.App) {
            val ctx=LocalContext.current
            val apps by produceState(emptyList<String>()) {
                value=withContext(Dispatchers.IO) {
                    val intent=Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                    ctx.packageManager.queryIntentActivities(intent,0).map { it.activityInfo.packageName }.distinct().sorted()
                }
            }
            Note("Use the exact package name. Only launchable apps are listed.")
            Choice("Installed",apps,e.name) { editor=e.copy(name=it) }
        }
        Field(when(kind) { Kind.App -> "Package name"; Kind.Word -> "Word"; else -> "Name" },e.name) { editor=e.copy(name=it) }
        if (kind in portable || kind==Kind.Clip) {
            Field("Category",e.category) { editor=e.copy(category=it) }
            Field(if (kind in setOf(Kind.Template,Kind.Clip)) "Text" else "Instructions",e.body,lines=3) { editor=e.copy(body=it) }
            if (kind==Kind.Prompt) Note("Use {{input_text}}, {{selected_text}}, {{tone}}, {{language}}, {{app_context}}, {{persona}} or {{user_instruction}}. Only writing fields are sent.")
        }
        if (kind==Kind.Contact) Note("Use a private nickname. Choose this profile manually from the keyboard. TypeDot does not read contacts.")
        for (name in fieldsByKind[kind].orEmpty()) {
            val related = Kind.entries.firstOrNull { it.name==name }
            when {
                related!=null -> {
                    Label(name)
                    Strip {
                        Pill("Default",e[name].isEmpty()) { field(name,"") }
                        items.library(related).forEach { ref -> Pill(ref.name,e[name]==ref.id) { field(name,ref.id) } }
                    }
                }
                name=="Provider" -> Choice(name,listOf("")+providers.keys,e[name]) { field(name,it) }
                else -> {
                    if (name=="Context") Choice("Context presets",contexts,e[name]) { field(name,it) }
                    Field(name,e[name],lines=if(name=="Examples") 3 else 1) { field(name,it) }
                }
            }
        }
        if (error.isNotBlank()) Note(error)
        Strip {
            Button({
                error=when {
                    e.name.isBlank() || ((kind in portable || kind==Kind.Clip) && e.body.isBlank()) -> "Enter a name and content."
                    e.name.length>160 || e.body.length>8000 || e.fields.values.any { it.length>4000 } -> "Shorten this entry."
                    kind==Kind.App && entries.any { it.name==e.name && it.id!=e.id } -> "Edit the existing app profile."
                    kind==Kind.Word && !e.name.all { it.isLetter() || it.category==CharCategory.NON_SPACING_MARK } -> "Enter a single word."
                    kind==Kind.Clip && Privacy.sensitive(e.body) -> "Sensitive clipboard text cannot be saved."
                    else -> ""
                }
                if (error.isEmpty()) { store.save(e.copy(name=e.name.trim())); editor=null }
            }) { Text("Save") }
            Pill("Cancel") { editor=null; error="" }
        }
        return
    }
    if (kind!=Kind.Clip) Button({ editor=Item(kind,"") }) { Text("Create "+kind.name.lowercase()) }
    else Note("Use Clipboard → Save current on the keyboard. Pinned clips do not expire.")
    Field("Search",query) { query=it }
    val groups=entries.map { it.category }.filter(String::isNotBlank).distinct()
    if (groups.isNotEmpty()) Choice("Category",listOf("")+groups,category) { category=it }
    if (kind==Kind.Word && entries.size>80) Note("Showing the first 80 matches. Search to narrow the list.")
    entries.filter { (it.name+it.body+it.category+it["Description"]).contains(query,true) &&
        (category=="" || it.category==category) }.take(80).forEach { item ->
        val preset=builtins.any { it.kind==kind && it.id==item.id }
        val active=item.id==when(kind) { Kind.Tone -> p.tone; Kind.Prompt -> p.prompt; Kind.Persona -> p.persona; else -> "" }
        Panel {
            Text((if(active) "●  " else "") + item["Icon"] + item.name,fontSize=17.sp)
            if (item.body.isNotBlank()) Note(item.body.take(180))
            Strip {
                if (kind in setOf(Kind.Tone,Kind.Prompt,Kind.Persona))
                    Pill(if(active) "Default" else "Use",active) {
                        val id=if(active && kind!=Kind.Tone) "" else item.id
                        store.update { when(kind) {
                            Kind.Tone -> it.copy(tone=id)
                            Kind.Prompt -> it.copy(prompt=id)
                            else -> it.copy(persona=id)
                        } }
                    }
                if (kind!=Kind.Word) Pill(if(item.pinned) "Unpin" else "Pin") { store.save(item.copy(pinned=!item.pinned)) }
                if (!preset) Pill("Edit") { editor=item }
                if (kind in portable || kind==Kind.Contact) Pill("Duplicate") {
                    editor=item.copy(name=item.name+" copy",id=UUID.randomUUID().toString(),pinned=false,created=System.currentTimeMillis())
                }
                if (kind==Kind.Tone) for (direction in listOf(-1,1)) {
                    val i=entries.indexOf(item)
                    if (i+direction in entries.indices && entries[i+direction].pinned==item.pinned) Pill(if(direction<0) "↑" else "↓") {
                        val reordered=entries.toMutableList().apply { add(i+direction,removeAt(i)) }
                        store.task { store.saveAll(reordered.mapIndexed { idx,it -> it.copy(order=idx) }) }
                    }
                }
                if (kind==Kind.Clip) Pill("To template") { store.save(Item(Kind.Template,item.name,item.body,"Clipboard")) }
                if (!preset) Pill("Delete") {
                    store.delete(item)
                    if (active) store.update { when(kind) {
                        Kind.Tone -> it.copy(tone="Friendly")
                        Kind.Persona -> it.copy(persona="")
                        else -> it.copy(prompt="")
                    } }
                }
            }
        }
    }
}

@Composable fun Transfer(vm: SettingsModel, items: List<Item>) {
    val resolver=LocalContext.current.contentResolver
    val scope=rememberCoroutineScope()
    var msg by remember { mutableStateOf("") }
    var kind by remember { mutableStateOf(Kind.Prompt) }
    var pending by remember { mutableStateOf(emptyList<Item>()) }
    val export=rememberLauncherForActivityResult(CreateDocument("application/json")) { uri ->
        if (uri!=null) scope.launch {
            msg=withContext(Dispatchers.IO) {
                runCatching {
                    val records=items.filter { it.kind==kind }
                    checkNotNull(resolver.openOutputStream(uri)).bufferedWriter().use {
                        it.write(codec.encodeToString(records))
                    }
                    "Exported ${records.size} records."
                }.getOrDefault("Could not export.")
            }
        }
    }
    val load=rememberLauncherForActivityResult(OpenDocument()) { uri ->
        if (uri!=null) scope.launch {
            pending=withContext(Dispatchers.IO) {
                runCatching {
                    val input=checkNotNull(resolver.openInputStream(uri)).bufferedReader().use { r ->
                        val b=CharArray(8192)
                        buildString {
                            while (true) {
                                val n=r.read(b); if(n<0) break
                                require(length+n<=1_000_000)
                                append(b,0,n)
                            }
                        }
                    }
                    val entries=codec.decodeFromString<List<Item>>(input)
                    require(entries.size<=200 && entries.all { it.kind in portable && it.name.length in 1..160 &&
                        it.body.length<=8000 && it.fields.values.all { value -> value.length<=4000 } })
                    entries.map { it.copy(id=UUID.randomUUID().toString(),pinned=false,created=System.currentTimeMillis(),
                        fields=it.fields.filterKeys { name -> name in fieldsByKind[it.kind].orEmpty() && name !in listOf("Provider","Model") }) }
                }.getOrDefault(emptyList())
            }
            msg=if(pending.isEmpty()) "No valid entries. Use a TypeDot JSON export up to 1 MB." else "Review imported instructions before activating them."
        }
    }
    Note("Exports include your writing examples and custom instructions in readable JSON. Keep the file private. Credentials, clipboard, profiles and dictionary are excluded.")
    Choice("Library",portable.map { it.name },kind.name) { kind=Kind.valueOf(it) }
    Button({ export.launch("TypeDot-${kind.name}.json") }) { Text("Export user entries") }
    Pill("Choose JSON to import") { load.launch(arrayOf("application/json","text/plain")) }
    Note(msg)
    if (pending.isNotEmpty()) {
        pending.forEach { Note(it.name+"  ·  "+it.body.take(100)) }
        Note("Imported copies are unpinned. Assign providers and models again after import.")
        Strip {
            Pill("Import ${pending.size}",true) {
                val copy=pending
                vm.store.task { vm.store.saveAll(copy) }
                pending=emptyList(); msg="Import requested."
            }
            Pill("Cancel") { pending=emptyList() }
        }
    }
}
