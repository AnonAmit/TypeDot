package com.autokeyboard.app

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.input.*
import androidx.compose.ui.unit.*
import com.autokeyboard.engine.Preferences

object D {
    val key = RoundedCornerShape(9.dp)
    val card = RoundedCornerShape(22.dp)
    val gutter = 20.dp
    val pad = 12.dp
    val flat = 0.dp
    const val motion = 160
    val mono = FontFamily.Monospace
}
val colors @Composable get() = MaterialTheme.colorScheme
val muted @Composable get() = colors.onSurfaceVariant
val keyColor @Composable get() = if (colors.background.luminance() < .5f) Color(0xff252525) else Color.White
@Composable fun AutoTheme(p: Preferences, content: @Composable () -> Unit) {
    val dark = p.theme == "Dark" || (p.theme == "System" && isSystemInDarkTheme())
    val accent = when(p.accent) {
        "Blue" -> Color(0xff4085fc)
        "Amber" -> Color(0xffffa426)
        else -> if (dark) Color(0xffff3333) else Color(0xffe63232)
    }
    val scheme = if (dark) darkColorScheme(primary = accent, onPrimary = Color.Black,
        background = Color(0xff080808), surface = Color(0xff141414), surfaceVariant = Color(0xff1c1c1c),
        onSurface = Color.White, onBackground = Color.White, onSurfaceVariant = Color(0xffa0a0a0),
        outlineVariant = Color(0xff303030)) else lightColorScheme(primary = accent, onPrimary = Color.Black,
        background = Color(0xfff5f5f5), surface = Color.White, surfaceVariant = Color(0xffeaeaea),
        onSurface = Color(0xff111111), onBackground = Color(0xff111111), onSurfaceVariant = Color(0xff666666),
        outlineVariant = Color(0xffd9d9d9))
    MaterialTheme(colorScheme = scheme, content = content)
}

// Original five-column dot alphabet, drawn directly at device density.
private val dots = "7e0909097e 7f49494936 3e41414122 7f4141221c 7f49494941 7f09090901 3e4149497a 7f0808087f 00417f4100 2040413f01 7f08142241 7f40404040 7f020c027f 7f0408107f 3e4141413e 7f09090906 3e4151215e 7f09192946 4649494931 01017f0101 3f4040403f 1f2040201f 7f2018207f 6314081463 0304780403 6151494543"
    .split(" ").map { row -> row.chunked(2).map { it.toInt(16) } }
@Composable fun Wordmark(height: Int = 25) {
    Matrix(stringResource(R.string.app_name), height=height, separatorAfter=4)
}

@Composable fun Matrix(label: String, modifier: Modifier = Modifier, height: Int = 25, separatorAfter: Int? = null) {
    val ink = colors.onSurface
    val glyphs = if (separatorAfter == null) label else
        label.take(separatorAfter) + "•" + label.drop(separatorAfter)
    Canvas(modifier.fillMaxWidth().height(height.dp).semantics { contentDescription = label }) {
        val unit = minOf(size.width / (glyphs.length * 6f), size.height / 7)
        glyphs.uppercase().forEachIndexed { i, c ->
            if (c == '•') {
                drawCircle(Color(0xffff3333), unit * 1.75f,
                    androidx.compose.ui.geometry.Offset((6*i+2.5f)*unit,3.5f*unit))
            }
            dots.getOrNull(c - 'A')?.forEachIndexed { col, bits ->
                repeat(7) { row -> if (bits and (1 shl row) != 0)
                    drawCircle(ink, unit * .415f, androidx.compose.ui.geometry.Offset(
                        (6*i+col+.5f)*unit,(row+.5f)*unit)) }
            }
        }
    }
}
@Composable fun Note(text: String) = Text(text, fontSize = 14.sp, lineHeight = 21.sp, color = muted)
@Composable fun Label(text: String) = Text(text.uppercase(), color = muted, fontFamily = D.mono,
    fontSize = 12.sp, letterSpacing = 1.sp, modifier = Modifier.padding(top = 10.dp))
@Composable fun Panel(block: @Composable ColumnScope.() -> Unit) = Column(
    Modifier.fillMaxWidth().clip(D.card).background(colors.surface).padding(17.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp), content = block)
@Composable fun Link(name: String, detail: String = "", tap: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(D.key).clickable(onClick = tap).heightIn(min = 52.dp)
        .padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(name, fontSize = 17.sp, fontWeight = FontWeight.Medium)
            if (detail.isNotBlank()) Note(detail)
        }
        Text("›", color = muted, fontSize = 24.sp)
    }
    HorizontalDivider(color = colors.outlineVariant)
}
@Composable fun Pill(text: String, on: Boolean = false, tap: () -> Unit) {
    Text(text, fontSize = 14.sp, maxLines = 1, fontWeight = FontWeight.Medium,
        color = if (on) colors.background else colors.onSurface,
        modifier = Modifier.clip(RoundedCornerShape(30.dp))
            .background(if (on) colors.onSurface else colors.surfaceVariant)
            .clickable(onClick = tap).padding(horizontal = 15.dp, vertical = 11.dp))
}
@Composable fun Strip(content: @Composable RowScope.() -> Unit) =
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically, content = content)
@Composable fun Choice(name: String, list: List<String>, current: String, set: (String) -> Unit) {
    if (name.isNotEmpty()) Label(name)
    Strip { list.forEach { Pill(it.ifBlank { "None" }, it == current) { set(it) } } }
}
@Composable fun Toggle(label: String, value: Boolean, set: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f)); Switch(value, set)
    }
}
@Composable fun Field(label: String, value: String, secret: Boolean = false, lines: Int = 1,
    set: (String) -> Unit) = OutlinedTextField(value, set, Modifier.fillMaxWidth(), label = { Text(label) },
    shape = D.key, minLines = lines, singleLine = lines == 1,
    visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
    keyboardOptions = if (secret) androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Password)
        else androidx.compose.foundation.text.KeyboardOptions.Default)
