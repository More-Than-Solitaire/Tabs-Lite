package com.gbros.tabslite.data.tag

import kotlin.math.atan2
import kotlin.math.cbrt
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/** A color there is to choose for a tag; a tag can have any other too ([SongTag.color]) */
enum class TagColor(
    /** As it's stored, #RRGGBB in capitals */
    val hex: String,
) {
    Red("#E5484D"),
    Orange("#F76B15"),
    Yellow("#FFC53D"),
    Green("#46A758"),
    Teal("#12A594"),
    Blue("#0090FF"),
    Purple("#8E4EC6"),
    Pink("#D6409F"),
    Brown("#A18072"),
    Gray("#8B8D98");

    companion object {
        /** The color of a tag that came without one that can be read; also the default in the database */
        const val DEFAULT_HEX = "#0090FF"

        /** What a stored color looks like, in capitals or not */
        private val HEX = Regex("#[0-9a-fA-F]{6}")

        /** [color] as it's stored, #RRGGBB in capitals, or null if it isn't one */
        fun parse(color: String?): String? = color?.takeIf { HEX.matches(it) }?.uppercase()

        /** The color to offer for a new tag beside ones with the colors [used]: the first of those used least */
        fun suggest(used: List<String>): String = entries.minBy { color -> used.count { it == color.hex } }.hex
    }
}

/**
 * What a tag's chip is drawn with, as 0xRRGGBB: its color's hue as a pale tint with dark text, or the other way around on a dark
 * screen, so any color is readable on both. The website and the iPhone app have the same logic in `tagColors.ts` and `TagColor.swift`,
 * with the same tests, so keep them in step.
 */
data class TagChipColors(
    /** What the chip is filled with */
    val background: Int,
    /** Its text and icons */
    val text: Int,
) {
    companion object {
        /** The chip of a tag with the color [hex], on a [dark] screen or a light one */
        fun of(hex: String, dark: Boolean): TagChipColors {
            val color = Oklch.of(TagColor.parse(hex) ?: TagColor.DEFAULT_HEX)
            return if (dark) TagChipColors(color.with(0.36, 0.45).toRgb(), color.with(0.92, 0.35).toRgb())
            else TagChipColors(color.with(0.91, 0.4).toRgb(), color.with(0.36, 0.6).toRgb())
        }
    }
}

/** A color in OKLCH, where the same [lightness] (0 to 1) looks equally light in every [hue] (in radians) and at every [chroma] (how colorful it is) */
private class Oklch(val lightness: Double, val chroma: Double, val hue: Double) {
    /** This hue at another [lightness], with its chroma times [chromaScale] */
    fun with(lightness: Double, chromaScale: Double) = Oklch(lightness, chroma * chromaScale, hue)

    /** As 0xRRGGBB, less colorful if a screen can't show it, since clipping would change its lightness */
    fun toRgb(): Int {
        val rgb = generateSequence(chroma) { it * 0.9 }.take(40).map(::toLinearRgb).let { colors ->
            colors.firstOrNull { rgb -> rgb.all { it in 0.0..1.0 } } ?: colors.last()
        }
        return rgb.fold(0) { all, value ->
            val clipped = value.coerceIn(0.0, 1.0)
            val encoded = if (clipped <= 0.0031308) 12.92 * clipped else 1.055 * clipped.pow(1 / 2.4) - 0.055
            all * 256 + (encoded * 255).roundToInt()
        }
    }

    /** Its red, green and blue with [chroma] instead, before gamma; outside 0 to 1 if a screen can't show it */
    private fun toLinearRgb(chroma: Double): List<Double> {
        val a = chroma * cos(hue)
        val b = chroma * sin(hue)
        val l = (lightness + 0.3963377774 * a + 0.2158037573 * b).pow(3)
        val m = (lightness - 0.1055613458 * a - 0.0638541728 * b).pow(3)
        val s = (lightness - 0.0894841775 * a - 1.291485548 * b).pow(3)
        return listOf(
            4.0767416621 * l - 3.3077115913 * m + 0.2309699292 * s,
            -1.2684380046 * l + 2.6097574011 * m - 0.3413193965 * s,
            -0.0041960863 * l - 0.7034186147 * m + 1.707614701 * s,
        )
    }

    companion object {
        /** The color [hex], which is #RRGGBB */
        fun of(hex: String): Oklch {
            val (r, g, b) = listOf(1, 3, 5).map { at ->
                val value = hex.substring(at, at + 2).toInt(16) / 255.0
                if (value <= 0.04045) value / 12.92 else ((value + 0.055) / 1.055).pow(2.4)
            }
            val l = cbrt(0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b)
            val m = cbrt(0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b)
            val s = cbrt(0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b)
            val labA = 1.9779984951 * l - 2.428592205 * m + 0.4505937099 * s
            val labB = 0.0259040371 * l + 0.7827717662 * m - 0.808675766 * s
            return Oklch(0.2104542553 * l + 0.793617785 * m - 0.0040720468 * s, hypot(labA, labB), atan2(labB, labA))
        }
    }
}
