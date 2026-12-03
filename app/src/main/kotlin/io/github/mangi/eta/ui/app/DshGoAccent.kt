package io.github.mangi.eta.ui.app

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import io.github.mangi.eta.data.model.AppearanceAccentColor
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

// Accent role values and rendering math adapted from DSH Go v1.6.1 (CikeSeven, MIT):
// https://github.com/ccch1mneyyy/dsh-Go/tree/v1.6.1/app/lib/ui/theme
// OKLab transform matrices: Björn Ottosson (2020), public domain.
internal data class DshAccentTones(
    val primary: Color,
    val onPrimary: Color,
    val container: Color,
    val onContainer: Color,
    val bubble: Color,
    val glow: Color,
    val haze: Color,
)

internal data class DshAccent(
    val tintHue: Double,
    val tintChroma: Double,
    val light: DshAccentTones,
    val dark: DshAccentTones,
) {
    fun neutral(color: Color): Color = retintDshNeutral(color, tintHue, tintChroma)

    fun tones(isDark: Boolean): DshAccentTones = if (isDark) dark else light

    companion object {
        val Mist = DshAccent(266.0, 1.0,
            tones(0xFF4B67B4, 0xFFFFFFFF, 0xFFDEE8FF, 0xFF213262, 0xFFD9E4FD, 0xFFABC3FC, 0xFFD5CBEB),
            tones(0xFF97B1F0, 0xFF121C34, 0xFF2E3C5F, 0xFFD8E1F6, 0xFF293144, 0xFF51679D, 0xFF514765),
        )
        private val Daiqing = DshAccent(238.0, 0.9,
            tones(0xFF236185, 0xFFFFFFFF, 0xFFDBEAF5, 0xFF123950, 0xFFD6E7F3, 0xFFA2CAE5, 0xFFC7D0EC),
            tones(0xFF8CB9D7, 0xFF0D1F2B, 0xFF274152, 0xFFD5E3ED, 0xFF26333C, 0xFF466E88, 0xFF444C66),
        )
        private val Dusk = DshAccent(295.0, 0.85,
            tones(0xFF726291, 0xFFFFFFFF, 0xFFEAE5F4, 0xFF392F4C, 0xFFE6E1F1, 0xFFC8BDE1, 0xFFE6C7D7),
            tones(0xFFB8ABD2, 0xFF1F1A29, 0xFF40394F, 0xFFE2DEEC, 0xFF332F3B, 0xFF6D6284, 0xFF5F4353),
        )
        private val Turquoise = DshAccent(190.0, 0.7,
            tones(0xFF34766F, 0xFFFFFFFF, 0xFFDBECE9, 0xFF123D39, 0xFFD6E8E6, 0xFFA3CEC8, 0xFFB9D7E3),
            tones(0xFF8DBEB7, 0xFF0D211F, 0xFF274340, 0xFFD6E5E2, 0xFF263533, 0xFF47726D, 0xFF34525E),
        )
        private val Amber = DshAccent(75.0, 0.75,
            tones(0xFF8D6636, 0xFFFFFFFF, 0xFFF2E6D9, 0xFF483011, 0xFFEEE2D3, 0xFFDCBE9D, 0xFFEAC8C1),
            tones(0xFFCCAC87, 0xFF271A0C, 0xFF4C3A25, 0xFFEADFD3, 0xFF392F24, 0xFF7F6343, 0xFF64443D),
        )
        private val Graphite = DshAccent(262.0, 0.25,
            tones(0xFF2C2E32, 0xFFFFFFFF, 0xFFE3E6EC, 0xFF2C2E32, 0xFFE0E3E8, 0xFFBBBEC3, 0xFFCED1D6),
            tones(0xFFE5E8ED, 0xFF191B1E, 0xFF3B3D41, 0xFFDEE1E7, 0xFF2E3034, 0xFF616368, 0xFF4A4D52),
        )

        fun resolve(choice: AppearanceAccentColor?, seed: Color): DshAccent = when (choice) {
            AppearanceAccentColor.MIST -> Mist
            AppearanceAccentColor.DAIQING -> Daiqing
            AppearanceAccentColor.DUSK -> Dusk
            AppearanceAccentColor.TURQUOISE -> Turquoise
            AppearanceAccentColor.AMBER -> Amber
            AppearanceAccentColor.GRAPHITE -> Graphite
            else -> derive(seed)
        }

        private fun derive(seed: Color): DshAccent {
            val pick = Oklch.from(seed)
            val c = minOf(pick.chroma, 0.13)
            val k = minOf(1.0, c / 0.1255)
            val hue = pick.hue
            val neutralChroma = 0.8 * k
            val lightness = pick.lightness.coerceIn(0.30, 0.60)
            fun tone(l: Double, ratio: Double) = Oklch(l, c * ratio, hue).color()
            val onDark = tone(0.231, 0.39)
            val lightPrimary = guardedAccent(
                Oklch(lightness, c, hue), retintDshNeutral(Color(0xFFDFE4EE), hue, neutralChroma), Color.White, dark = false,
            )
            val darkPrimary = guardedAccent(
                Oklch(minOf(0.93, lightness + 0.234), c * 0.76, hue),
                retintDshNeutral(Color(0xFF343944), hue, neutralChroma), onDark, dark = true,
            )
            return DshAccent(
                hue, neutralChroma,
                DshAccentTones(
                    lightPrimary, Color.White, tone(0.93, 0.26), tone(0.33, 0.70), tone(0.918, 0.29),
                    tone(0.819, 0.68), Oklch(0.86, 0.045 * k, hue + 33).color(),
                ),
                DshAccentTones(
                    darkPrimary, onDark, tone(0.361, 0.51), tone(0.909, 0.24), tone(0.314, 0.29),
                    tone(0.52, 0.72), Oklch(0.42, 0.05 * k, hue + 33).color(),
                ),
            )
        }

        private fun tones(
            primary: Long, onPrimary: Long, container: Long, onContainer: Long, bubble: Long, glow: Long, haze: Long,
        ) = DshAccentTones(Color(primary), Color(onPrimary), Color(container), Color(onContainer), Color(bubble), Color(glow), Color(haze))
    }
}

private fun retintDshNeutral(color: Color, hue: Double, chroma: Double): Color {
    if (hue == 266.0 && chroma == 1.0) return color
    val o = Oklch.from(color)
    return o.copy(hue = o.hue + (hue - 266.0), chroma = o.chroma * chroma).color()
}

private fun guardedAccent(start: Oklch, surface: Color, onAccent: Color, dark: Boolean): Color {
    fun ratio(a: Color, b: Color): Float {
        val l = a.luminance()
        val r = b.luminance()
        return (maxOf(l, r) + 0.05f) / (minOf(l, r) + 0.05f)
    }
    fun passes(accent: Color) = ratio(accent, surface) >= 3f && ratio(onAccent, accent) >= 4.5f
    val first = start.color()
    if (passes(first)) return first
    var pass = if (dark) 1.0 else 0.0
    var fail = start.lightness
    repeat(24) {
        val mid = (pass + fail) / 2
        if (passes(start.copy(lightness = mid).color())) pass = mid else fail = mid
    }
    return start.copy(lightness = pass).color()
}

private data class Oklch(val lightness: Double, val chroma: Double, val hue: Double) {
    fun color(): Color {
        val l = lightness.coerceIn(0.0, 1.0)
        val c = maxOf(chroma, 0.0)
        val radians = hue * PI / 180
        val hueCos = cos(radians)
        val hueSin = sin(radians)
        fun linearRgb(candidate: Double): LinearRgb {
            val a = candidate * hueCos
            val b = candidate * hueSin
            val lp = l + 0.3963377774 * a + 0.2158037573 * b
            val mp = l - 0.1055613458 * a - 0.0638541728 * b
            val sp = l - 0.0894841775 * a - 1.2914855480 * b
            val l3 = lp * lp * lp
            val m3 = mp * mp * mp
            val s3 = sp * sp * sp
            return LinearRgb(
                4.0767416621 * l3 - 3.3077115913 * m3 + 0.2309699292 * s3,
                -1.2684380046 * l3 + 2.6097574011 * m3 - 0.3413193965 * s3,
                -0.0041960863 * l3 - 0.7034186147 * m3 + 1.7076147010 * s3,
            )
        }
        var rgb = linearRgb(c)
        if (!rgb.inGamut) {
            // Keep lightness and hue; only reduce chroma when the result is outside sRGB.
            var low = 0.0
            var high = c
            repeat(24) {
                val mid = (low + high) / 2
                if (linearRgb(mid).inGamut) low = mid else high = mid
            }
            rgb = linearRgb(low)
        }
        fun toByte(v: Double): Int {
            val x = v.coerceIn(0.0, 1.0)
            val gamma = if (x <= 0.0031308) x * 12.92 else 1.055 * x.pow(1.0 / 2.4) - 0.055
            return (gamma * 255).roundToInt()
        }
        return Color(toByte(rgb.r), toByte(rgb.g), toByte(rgb.b))
    }

    companion object {
        fun from(color: Color): Oklch {
            fun linear(v: Float): Double = if (v <= 0.04045) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
            val r = linear(color.red)
            val g = linear(color.green)
            val b = linear(color.blue)
            val l = Math.cbrt(0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b)
            val m = Math.cbrt(0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b)
            val s = Math.cbrt(0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b)
            val a = 1.9779984951 * l - 2.4285922050 * m + 0.4505937099 * s
            val bb = 0.0259040371 * l + 0.7827717662 * m - 0.8086757660 * s
            return Oklch(
                0.2104542553 * l + 0.7936177850 * m - 0.0040720468 * s,
                hypot(a, bb),
                (atan2(bb, a) * 180 / PI + 360) % 360,
            )
        }
    }
}

private data class LinearRgb(val r: Double, val g: Double, val b: Double) {
    val inGamut: Boolean
        get() = r in -0.0001..1.0001 && g in -0.0001..1.0001 && b in -0.0001..1.0001
}
