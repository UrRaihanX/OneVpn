package com.urraihanx.onevpn.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import com.urraihanx.onevpn.data.ThemeMode
import org.junit.Assert.assertTrue
import org.junit.Test

/** Locks the contrast numbers documented in docs/DESIGN_SYSTEM.md so a palette edit cannot quietly break them. */
class ThemeContrastTest {

    private fun ratio(a: Color, b: Color): Double {
        val hi = maxOf(a.luminance(), b.luminance()).toDouble()
        val lo = minOf(a.luminance(), b.luminance()).toDouble()
        return (hi + 0.05) / (lo + 0.05)
    }

    private val modes = listOf(ThemeMode.DARK, ThemeMode.AMOLED, ThemeMode.LIGHT)

    private fun forEachPalette(block: (String, Palette) -> Unit) {
        for (mode in modes) for (a in accentOptions) {
            block("$mode/${a.key}", paletteFor(mode, a.key, systemDark = false))
        }
    }

    private fun check(name: String, what: String, actual: Double, min: Double) {
        assertTrue("$name: $what is ${"%.2f".format(actual)}, needs $min", actual >= min)
    }

    @Test
    fun bodyTextReachesAA() = forEachPalette { n, p ->
        for ((label, bg) in listOf("bg" to p.bg, "surface" to p.surface, "raised" to p.raised)) {
            check(n, "text on $label", ratio(p.text, bg), 4.5)
            check(n, "dim on $label", ratio(p.dim, bg), 4.5)
            check(n, "faint on $label", ratio(p.faint, bg), 4.5)
        }
    }

    @Test
    fun accentAndStatusTextReachAAOnBackgroundAndSurface() = forEachPalette { n, p ->
        val colors = mapOf("accent" to p.accent, "emerald" to p.emerald, "amber" to p.amber, "alert" to p.alert)
        for ((name, c) in colors) {
            check(n, "$name on bg", ratio(c, p.bg), 4.5)
            check(n, "$name on surface", ratio(c, p.surface), 4.5)
        }
    }

    @Test
    fun textOnFilledAccentReachesAA() = forEachPalette { n, p ->
        for ((name, fill) in mapOf("accent" to p.accent, "emerald" to p.emerald, "amber" to p.amber, "alert" to p.alert)) {
            check(n, "onAccent on $name fill", ratio(p.onAccent, fill), 4.5)
        }
    }

    @Test
    fun labelsOnTheirOwnTintReachAA() = forEachPalette { n, p ->
        val colors = mapOf("accent" to p.accent, "emerald" to p.emerald, "amber" to p.amber, "alert" to p.alert)
        for ((name, c) in colors) {
            val label = tintLabelColor(c, p.isDark, p.text)
            for (alpha in listOf(Tint.soft, 0.14f)) for ((bgName, base) in listOf("surface" to p.surface, "raised" to p.raised)) {
                val bg = c.copy(alpha = alpha).compositeOver(base)
                check(n, "$name label on ${"%.2f".format(alpha)} tint over $bgName", ratio(label, bg), 4.5)
            }
        }
    }

    @Test
    fun interactiveBordersReach3to1() = forEachPalette { n, p ->
        // faint doubles as the border color of interactive controls.
        check(n, "faint border on surface", ratio(p.faint, p.surface), 3.0)
    }
}
