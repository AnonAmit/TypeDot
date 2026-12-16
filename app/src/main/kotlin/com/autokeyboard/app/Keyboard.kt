package com.autokeyboard.app

import android.content.res.Configuration
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.layout.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import com.autokeyboard.engine.*

private val more = mapOf("a" to "àáâäæãåā","e" to "èéêëē","i" to "ìíîïī","o" to "òóôöœøō",
    "u" to "ùúûüū","c" to "çćč","n" to "ñń","s" to "ßśš","y" to "ýÿ","." to "?!…:;।",
    "," to "'\"()@","₹" to "$€£¥","क" to "क़","ज" to "ज़","ड" to "ड़","ढ" to "ढ़","फ" to "फ़")
private val abc = listOf("qwertyuiop","asdfghjkl","zxcvbnm")
private fun String.keys() = map { it.toString() }
internal fun rows(layer: Int, hindi: Boolean, shift: Int, numbers: Boolean, globe: Boolean): List<List<String>> {
    val digits = "1234567890".keys()
    return buildList {
        if (layer == 0 && numbers) add(digits)
        when {
            layer == 1 -> {
                add(digits); add("@#₹%&-*+()".keys())
                add(listOf("#+=") + "!?/:;\"'".keys() + "⌫")
            }
            layer == 2 -> {
                add("~`|•√π÷×¶∆".keys()); add("£€$¢^_={}\\".keys())
                add(listOf("123") + "[]<>©®™".keys() + "⌫")
            }
            hindi -> {
                val hi = if (shift == 0) listOf("ौैाीूबहगदजड","ोे्िुपरकतचट","ंमनवलसयश") else
                    listOf("औऐआईऊभङघधझढ","ओएअइउफऱखथछठ","ँणञऋळष़ः")
                add(hi[0].keys()); add(hi[1].keys()); add(listOf("⇧")+hi[2].keys()+"⌫")
            }
            else -> {
                val letters = abc.map { if (shift == 0) it else it.uppercase() }
                add(letters[0].keys()); add(letters[1].keys()); add(listOf("⇧")+letters[2].keys()+"⌫")
            }
        }
        add(listOf(if (layer == 0) "123" else "ABC", ",") +
            (if (globe) listOf("Language") else emptyList()) +
            listOf("Emoji","Space",if(hindi) "।" else ".","Enter"))
    }
}
@Composable fun Keyboard(ime: AutoIme, p: Preferences, items: List<Item>) {
    KeyboardSurface(ime, p, items, systemSpace())
}

@Composable internal fun KeyboardSurface(ime: AutoIme, p: Preferences, items: List<Item>, space: SystemSpace) {
    val config = LocalConfiguration.current
    val density = LocalDensity.current
    val width = when (p.hand) { "Center" -> 1f; "Floating" -> .82f; else -> .8f }
    val align = when(p.hand) { "Left" -> Alignment.Start; "Right" -> Alignment.End; else -> Alignment.CenterHorizontally }
    val count = if (ime.layer == 0 && p.numbers) 5 else 4
    val hasStrip = p.toolbar || p.suggestions || ime.privateMode || ime.canUndo ||
        ime.alternatives.isNotEmpty() || ime.notice.isNotBlank()
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Surface(color = colors.background, contentColor = colors.onSurface) {
            BoxWithConstraints(Modifier.fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))) {
                val window = LocalWindowInfo.current.containerSize
                // An IME window can report only its content height even in portrait.
                val portraitHeight = if (window.height >= constraints.maxWidth)
                    (window.height / density.density).toInt() else 0
                val grid = measureGrid(constraints.maxWidth,portraitHeight,density.density,
                    config.orientation == Configuration.ORIENTATION_LANDSCAPE,space,p,count,hasStrip)
                fun dp(px: Int) = with(density) { px.toDp() }
                Column(Modifier.fillMaxWidth().padding(bottom=dp(grid.bottom)), horizontalAlignment=align) {
                    Column(Modifier.fillMaxWidth(width*p.width/100)) {
                        if (ime.privateMode || ime.panel.isEmpty()) {
                            if (hasStrip) Box(Modifier.fillMaxWidth().height(dp(grid.strip)),
                                contentAlignment = Alignment.Center) {
                                QuickBar(ime,p,items)
                            }
                        } else {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Pill("‹  Keys") { ime.cancelPanel() }
                                Spacer(Modifier.width(12.dp))
                                Text(ime.panel, fontFamily = D.mono)
                            }
                            Column(Modifier.fillMaxWidth().heightIn(min = 48.dp, max = dp(grid.rows))
                                .verticalScroll(rememberScrollState()).padding(5.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (ime.panel == "Edit") {
                                    Strip { listOf("←","→","Select","All","Undo","Redo","Language","Picker").forEach {
                                        Pill(it,it == "Select" && ime.selecting) { ime.key(it) }
                                    } }
                                } else ExtraPanel(ime,p,items)
                            }
                        }
                        if (ime.privateMode || ime.panel.isEmpty() || ime.panel == "Edit") {
                            KeyRows(p,ime,grid=grid)
                        }
                    }
                }
            }
        }
    }
}

// A single strip keeps the key rows stationary when suggestions or tools change.
@Composable private fun QuickBar(ime: AutoIme,p: Preferences,items: List<Item>) {
    if (ime.privateMode) {
        Strip { Pill("Switch keyboard") { ime.key("Picker") }; Note("Private input") }
        return
    }
    if (ime.alternatives.isNotEmpty()) {
        Strip { ime.alternatives.forEach { Pill(it) { ime.key(it) } } }
        return
    }
    if (ime.notice.isNotBlank()) {
        Row(Modifier.fillMaxWidth().padding(horizontal=7.dp), verticalAlignment=Alignment.CenterVertically) {
            Text(ime.notice,Modifier.weight(1f).horizontalScroll(rememberScrollState()),fontSize=14.sp,maxLines=1)
            Pill("×") { ime.notice="" }
        }
        return
    }
    val words = if (p.suggestions) ime.words else emptyList()
    val expanded = p.toolbar && ime.barOpen
    Row(Modifier.fillMaxSize().padding(horizontal=3.dp),verticalAlignment=Alignment.CenterVertically,
        horizontalArrangement=Arrangement.spacedBy(6.dp)) {
        if (p.toolbar) {
            Box(Modifier.semantics { contentDescription = if (expanded) "Show suggestions" else "Show tools" }) {
                Pill(if (expanded) "‹" else "›") { ime.barOpen = !expanded }
            }
        }
        // Keep the same hit target if predictions arrive between touch down and up.
        // Respect a custom toolbar order when the user moves Improve elsewhere.
        val pinImprove = p.toolbar && p.tools.firstOrNull() == "Improve"
        if (pinImprove || (!expanded && p.toolbar && "Improve" in p.tools)) {
            Pill("✦ Improve",true) { ime.studio.improve() }
        }
        if (expanded) {
            Box(Modifier.weight(1f)) {
                Strip {
                    if (ime.canUndo) Pill("Undo edit") { ime.key("Undo edit") }
                    Toolbar(ime,if (pinImprove) p.tools.drop(1) else p.tools,items)
                }
            }
        } else {
            if (ime.canUndo) Pill("Undo edit") { ime.key("Undo edit") }
            words.forEach { word ->
                Box(Modifier.weight(1f).fillMaxHeight().clickable { ime.chooseWord(word) },
                    contentAlignment=Alignment.Center) {
                    Text(word,maxLines=1,fontSize=15.sp,
                        overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable internal fun KeyRows(p: Preferences, ime: AutoIme? = null, height: Float = 33f, grid: KeyGrid? = null) {
    val layer = ime?.layer ?: 0
    val shift = ime?.shift ?: 0
    val hindi = p.language == languages[2]
    val layout = remember(layer,shift,hindi,p.numbers,p.globeKey) { rows(layer,hindi,shift,p.numbers,p.globeKey) }
    val positions = remember(layer,hindi,p.globeKey,p.numbers) { mutableMapOf<String,Rect>() }
    val view = LocalView.current
    val density = LocalDensity.current
    val scale = if (grid==null) height/83f else grid.unit/density.density
    val spacing = p.spacing.coerceIn(0,8)
    for ((row,keys) in layout.withIndex()) {
        val rowHeight = if (grid==null) height.dp else with(density) { grid.row(row,layout.size).toDp() }
        val gapX = ((3.55f*scale + (spacing-3)*.5f).coerceAtLeast(0f)).dp
        val gapY = ((8.2f*scale + (spacing-3)*.5f).coerceIn(0f,rowHeight.value*.16f)).dp
        Row(Modifier.fillMaxWidth().height(rowHeight).padding(horizontal=(2.9f*scale).dp),
            horizontalArrangement = Arrangement.Center) {
            val inset = keys.size == 9 && layer == 0 && "⇧" !in keys
            if (inset) Spacer(Modifier.weight(.5f))
            for (key in keys) {
                val width = when(key) {
                    "Space" -> if(p.globeKey) 3f else 4f
                    "Enter","⌫","⇧","#+=","ABC","123" -> 1.5f
                    else -> 1f
                }
                val text = when(key) {
                    "Space" -> listOf("English","Hinglish","हिन्दी","A → अ").getOrNull(languages.indexOf(p.language)) ?: "Space"
                    "Language" -> "◎"
                    "Emoji" -> if (ime?.privateMode == true) "⚙" else "☺"
                    "Enter" -> ime?.enter ?: "↵"
                    "⇧" -> if (shift == 2) "⇪" else key
                    else -> key
                }
                val action = if (key == "Emoji" && ime?.privateMode == true) "Settings" else key
                val desc = when(action) {
                    "Language" -> "Language, hold for input picker"
                    "Emoji" -> "Emoji, hold to change language"
                    "Space" -> "Space, ${p.language}, hold for editing"
                    "⇧" -> if (shift==2) "Caps lock on" else "Shift"
                    "⌫" -> "Backspace"
                    "Enter" -> if (text=="↵") "Enter" else text
                    else -> action
                }
                var pressed by remember { mutableStateOf(false) }
                val letter = key.length == 1 && key[0].lowercaseChar() in 'a'..'z'
                val current by rememberUpdatedState(action)
                val one = action.length == 1
                val background = when {
                    pressed || (key == "⇧" && shift > 0) -> colors.onSurface
                    key == "Enter" -> colors.primary
                    one || key == "Space" -> keyColor
                    else -> colors.surfaceVariant
                }
                var mod = Modifier.weight(width).fillMaxHeight()
                if (ime != null) {
                    mod = mod.semantics {
                        contentDescription = desc
                        role = Role.Button
                        onClick { ime.key(action); true }
                        if (action=="Emoji") onLongClick("Change language") { ime.key("Language"); true }
                        if (action=="Language") onLongClick("Choose keyboard") { ime.key("Picker"); true }
                    }.onGloballyPositioned { if (letter) positions[action.lowercase()] = it.boundsInRoot() }
                        .pointerInput(row,layer,p.longPress,p.repeatMs,p.swipe,hindi,p.numbers,p.globeKey) {
                            awaitEachGesture {
                                val down = awaitFirstDown()
                                val k = current
                                val gesture = p.swipe && !ime.privateMode && k.length == 1 && k[0].lowercaseChar() in 'a'..'z'
                                val trace = StringBuilder(if (gesture) k.lowercase() else "")
                                val origin = positions[k.lowercase()]?.topLeft
                                var held = false
                                pressed = true
                                ime.feedback(view)
                                try {
                                    if (k == "⌫") ime.key(k)
                                    while (true) {
                                        val event = withTimeoutOrNull(if (held) p.repeatMs.toLong() else p.longPress.toLong()) {
                                            awaitPointerEvent()
                                        }
                                        if (event == null) {
                                            if (k == "⌫") ime.key(k)
                                            else if (!held) {
                                                val chars = more[k.lowercase()].orEmpty() +
                                                    if (letter && row == (if(p.numbers) 1 else 0)) "1234567890"[abc[0].indexOf(k.lowercase())] else ""
                                                when {
                                                    k == "Language" -> ime.key("Picker")
                                                    k == "Emoji" -> ime.key("Language")
                                                    k == "Space" && !ime.privateMode -> ime.key("Edit")
                                                    chars.isNotEmpty() && !ime.privateMode -> ime.alternatives = chars.keys()
                                                    else -> ime.key(k)
                                                }
                                            }
                                            held = true
                                            if (k != "⌫") { waitForUpOrCancellation(); break }
                                            continue
                                        }
                                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                        if (!change.pressed) {
                                            if (!held && k != "⌫" && !(trace.length >= 3 && ime.swipe(trace.toString()))) ime.key(k)
                                            change.consume()
                                            break
                                        }
                                        if (gesture && origin != null) {
                                            positions.entries.find { it.value.contains(change.position+origin) }?.key?.let {
                                                if (!trace.endsWith(it)) trace.append(it)
                                            }
                                        }
                                    }
                                } finally { pressed = false }
                            }
                        }
                }
                Box(mod.padding(horizontal=gapX,vertical=gapY).clip(D.key).background(background)
                    .then(if (p.borders) Modifier.border(1.dp,colors.outlineVariant,D.key) else Modifier),
                    contentAlignment = Alignment.Center) {
                    val size = if (ime == null) 13 else if (!one && text.length > 1) 12 else p.font
                    val ink = when(background) {
                        colors.onSurface -> colors.background
                        colors.primary -> colors.onPrimary
                        else -> colors.onSurface
                    }
                    if (action == "Emoji" || action == "Language" || text=="↵") {
                        ActionSymbol(action,ink,if (ime==null) 15 else 21)
                    } else {
                        val fit = if (grid == null) 1f else p.width/100f * if (p.hand=="Center") 1f else .8f
                        val limit = with(density) { ((rowHeight - gapY*2)*.78f).toSp().value }
                        Text(text, fontSize = minOf(size*fit,limit).sp, maxLines = 1, color = ink)
                    }
                }
            }
            if (inset) Spacer(Modifier.weight(.5f))
        }
    }
}


@Composable private fun ActionSymbol(action: String, ink: Color, dpSize: Int) {
    Canvas(Modifier.size(dpSize.dp)) {
        val u=size.minDimension/24
        val stroke=androidx.compose.ui.graphics.drawscope.Stroke(width=1.7f*u)
        fun line(x1:Int,y1:Int,x2:Int,y2:Int) = drawLine(ink,Offset(x1*u,y1*u),Offset(x2*u,y2*u),
            1.9f*u,cap=androidx.compose.ui.graphics.StrokeCap.Round)
        when (action) {
            "Emoji" -> {
                drawCircle(ink,10*u,style=stroke)
                drawCircle(ink,1.2f*u,Offset(8.5f*u,9.5f*u))
                drawCircle(ink,1.2f*u,Offset(15.5f*u,9.5f*u))
                drawArc(ink,30f,120f,false,Offset(6.5f*u,6.5f*u),Size(11*u,11*u),style=stroke)
            }
            "Language" -> {
                drawCircle(ink,10*u,style=stroke)
                drawOval(ink,Offset(7.8f*u,2*u),Size(8.4f*u,20*u),style=stroke)
                line(3,12,21,12)
            }
            else -> {
                line(21,5,21,15); line(21,15,3,15)
                line(3,15,8,10); line(3,15,8,20)
            }
        }
    }
}
