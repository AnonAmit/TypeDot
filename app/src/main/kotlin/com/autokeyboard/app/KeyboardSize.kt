package com.autokeyboard.app

import android.content.res.Configuration
import android.os.Build
import android.view.ViewTreeObserver
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.*
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.autokeyboard.engine.Preferences
import kotlin.math.roundToInt

// All lengths here are physical pixels. The full bottom includes any space the
// framework has already taken outside the input view, including three-button nav.
internal data class SystemSpace(val required: Int = 0, val outside: Int = 0, val sideBar: Boolean = false)

@Composable internal fun systemSpace(): SystemSpace {
    val view = LocalView.current
    var space by remember(view) { mutableStateOf(SystemSpace()) }
    DisposableEffect(view) {
        val location = IntArray(2)
        val types = WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout() or
            WindowInsetsCompat.Type.mandatorySystemGestures()
        val listener = ViewTreeObserver.OnGlobalLayoutListener {
            val root = ViewCompat.getRootWindowInsets(view)
            val bars = root?.getInsets(types)
            val nav = root?.getInsets(WindowInsetsCompat.Type.navigationBars())
            view.getLocationInWindow(location)
            val gap = (view.rootView.height - location[1] - view.height).coerceAtLeast(0)
            // Disregard transient positions while the input view attaches or hides.
            if (view.height > 0 && gap <= view.resources.displayMetrics.density * 120) {
                space = SystemSpace(bars?.bottom ?: 0, gap, (nav?.left ?: 0) + (nav?.right ?: 0) > 0)
            }
        }
        view.viewTreeObserver.addOnGlobalLayoutListener(listener)
        onDispose {
            if (view.viewTreeObserver.isAlive) view.viewTreeObserver.removeOnGlobalLayoutListener(listener)
        }
    }
    // Also observe insets dispatched to Compose when switching navigation modes.
    val density = LocalDensity.current
    val bottom = WindowInsets.systemBars.union(WindowInsets.displayCutout)
        .union(WindowInsets.mandatorySystemGestures).getBottom(density)
    return space.copy(required = maxOf(space.required, bottom))
}

internal data class KeyGrid(
    val strip: Int, val rows: Int, val bottom: Int, val unit: Float, val compact: Boolean
) {
    // Distribute rounding errors across row boundaries so the last key ends at
    // the measured position even at fractional device densities.
    fun row(index: Int, count: Int) =
        ((index + 1) * rows.toFloat() / count).roundToInt() - (index * rows.toFloat() / count).roundToInt()
}

// Portrait reference at 578 px wide: 66 px strip, 331 px keys, 76 px system controls.
internal fun measureGrid(width: Int, screenHeightDp: Int, density: Float, landscape: Boolean,
    space: SystemSpace, p: Preferences, count: Int, showStrip: Boolean, api: Int = Build.VERSION.SDK_INT): KeyGrid {
    val compact = landscape || screenHeightDp in 1..479
    val unit = (width / 578f).coerceIn(.55f*density, .78f*density)
    val normalBottom = when {
        space.sideBar -> 0
        compact -> if (api >= 35) (44*density).roundToInt() else 0
        else -> (76*unit).roundToInt()
    }
    val reserved = maxOf(normalBottom, space.required, space.outside)
    val lift = (p.extraBottom.coerceIn(0,32) * density).roundToInt()
    val bottom = reserved - space.outside + lift
    val strip = when {
        !showStrip -> 0
        compact -> (40*density).roundToInt()
        else -> (66*unit).roundToInt()
    }
    val matched = p.standardSize && !compact && p.matchedHeightDp in 180f..520f
    val content = when {
        compact -> (p.height * .7f).coerceIn(30f, 37f) * density * count
        matched -> p.matchedHeightDp * density - reserved - strip
        !p.standardSize -> p.height.coerceIn(38,72) * density * count
        else -> 331f * unit * count / 4
    }
    val minRow = if (compact) 26 else 36
    val maxRow = if (compact) 37 else 80
    val rows = content.coerceIn(minRow*density*count,maxRow*density*count).roundToInt()
    return KeyGrid(strip, rows, bottom, unit, compact)
}

internal fun Preferences.referenceSize() = copy(standardSize=true,matchedHeightDp=0f,height=50,
    width=100,hand="Center",spacing=3,font=21,numbers=false,globeKey=false,extraBottom=0)
