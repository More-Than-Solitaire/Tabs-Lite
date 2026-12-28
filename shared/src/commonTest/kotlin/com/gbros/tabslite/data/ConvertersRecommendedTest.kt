package com.gbros.tabslite.data

import kotlin.test.assertEquals
import kotlin.test.Test

/** These fixtures are what Gson wrote to `tabs.recommended` before kotlinx.serialization, so stored rows still read back and new rows are written as the same text */
class ConvertersRecommendedTest {
    /** The [Converters] under test */
    private val converters = Converters()

    /** Each list paired with the stored JSON text it must read from and be written as */
    private val fixtures: List<Pair<ArrayList<String>, String>> = listOf(
        arrayListOf<String>() to "[]",
        arrayListOf("Am7", "C/G", "F#m") to """["Am7","C/G","F#m"]""",
        arrayListOf("<b>bold</b> & 'quoted' a=b", "say \"hi\"", "back\\slash") to
            """["%u003cb%u003ebold%u003c/b%u003e %u0026 %u0027quoted%u0027 a%u003db","say %"hi%"","back%%slash"]""".withBackslashes(),
        arrayListOf("é ñ 日本 🎸", "line\nbreak\ttab\r\u0001\u001f", "   \u007f  ") to
            "[\"é ñ 日本 🎸\",\"line\\nbreak\\ttab\\r\\u0001\\u001f\",\"\\u2028\\u2029 \u007f  \"]",
        arrayListOf("") to """[""]""",
    )

    /** [this] with each `%` replaced by a backslash, so the fixtures read like the stored JSON */
    private fun String.withBackslashes() = replace('%', 92.toChar())

    @Test
    fun rowsWrittenByGsonReadBack() {
        for ((list, gsonJson) in fixtures) assertEquals(list, converters.jsonToArrayList(gsonJson))
    }

    @Test
    fun newRowsAreWrittenAsGsonWroteThem() {
        for ((list, gsonJson) in fixtures) assertEquals(gsonJson, converters.arrayListToJson(list))
    }

    @Test
    fun newRowsReadBack() {
        for ((list, _) in fixtures) assertEquals(list, converters.jsonToArrayList(converters.arrayListToJson(list)))
    }

    @Test
    fun everyCharacterRoundTrips() {
        val all = (0 until 0x3000).map { it.toChar() }.filterNot { it.isSurrogate() }.joinToString("")
        val list = arrayListOf(all, all.reversed())
        assertEquals(list, converters.jsonToArrayList(converters.arrayListToJson(list)))
    }

    @Test
    fun aNullListIsStoredAsNullAndReadsAsEmpty() {
        assertEquals("null", converters.arrayListToJson(null))
        assertEquals(arrayListOf<String>(), converters.jsonToArrayList("null"))
    }

    @Test
    fun theColumnsEmptyDefaultReadsAsAnEmptyList() {
        assertEquals(arrayListOf<String>(), converters.jsonToArrayList(""))
    }
}
