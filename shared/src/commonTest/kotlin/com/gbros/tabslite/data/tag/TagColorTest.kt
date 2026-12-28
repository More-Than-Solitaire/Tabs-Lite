package com.gbros.tabslite.data.tag

import kotlin.math.pow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The website and the iPhone app have the same tests, in `web/test/tagColors.test.ts` and `TagColorTests.swift` */
class TagColorTest {
    /** The chip of a tag with the color [hex], as its background and text */
    private fun chip(hex: String, dark: Boolean): Pair<String, String> =
        TagChipColors.of(hex, dark).let { it.background.toHex() to it.text.toHex() }

    /** This 0xRRGGBB as #RRGGBB */
    private fun Int.toHex(): String = "#" + toString(16).padStart(6, '0').uppercase()

    /** How light this 0xRRGGBB is, as accessibility guidelines define it */
    private fun Int.luminance(): Double = listOf(0.2126 to 16, 0.7152 to 8, 0.0722 to 0).sumOf { (weight, shift) ->
        val value = (this shr shift and 0xFF) / 255.0
        weight * if (value <= 0.04045) value / 12.92 else ((value + 0.055) / 1.055).pow(2.4)
    }

    @Test
    fun aChipIsATintOfItsColor() {
        assertEquals("#FCD9C9" to "#632A0B", chip("#F76B15", dark = false))
        assertEquals("#612C11" to "#FFDCCD", chip("#F76B15", dark = true))
        assertEquals("#CEE4FD" to "#033E71", chip("#0090FF", dark = false))
        assertEquals("#143E69" to "#D4E7FD", chip("#0090FF", dark = true))
    }

    @Test
    fun anyColorIsReadableOnBothScreens() {
        val steps = listOf("00", "33", "66", "99", "CC", "FF")
        for (r in steps) for (g in steps) for (b in steps) for (dark in listOf(true, false)) {
            val colors = TagChipColors.of("#$r$g$b", dark)
            val (dim, bright) = listOf(colors.background.luminance(), colors.text.luminance()).sorted()
            assertTrue((bright + 0.05) / (dim + 0.05) >= 7, "#$r$g$b on a ${if (dark) "dark" else "light"} screen")
        }
    }

    @Test
    fun aColorIsStoredInCapitals() {
        assertEquals("#12ABEF", TagColor.parse("#12abEF"))
        for (bad in listOf(null, "", "red", "12ABEF", "#12ABE", "#12ABEFF", "#12ABEG")) assertNull(TagColor.parse(bad))
        for (color in TagColor.entries) assertEquals(color.hex, TagColor.parse(color.hex))
    }

    @Test
    fun aNewTagIsOfferedAColorFewOthersHave() {
        val all = TagColor.entries.map { it.hex }
        assertEquals(all[0], TagColor.suggest(emptyList()))
        assertEquals(all[1], TagColor.suggest(listOf(all[0], "#123456")))
        assertEquals(all[2], TagColor.suggest(all + all[0] + all[1]))
    }
}
