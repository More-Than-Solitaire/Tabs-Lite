package com.gbros.tabslite.utilities

import org.junit.Assert.assertEquals
import org.junit.Test
import java.net.URLEncoder
import kotlin.random.Random

/** Search URLs must stay what they were when they were encoded with `java.net.URLEncoder` */
class FormUrlEncodingTest {
    /** [value] encoded with `java.net.URLEncoder`, as search URLs used to be */
    private fun old(value: String): String = URLEncoder.encode(value, "utf-8")

    @Test
    fun commonQueriesMatchUrlEncoder() {
        for (query in listOf("", "Wonderwall", "AC/DC", "guns n' roses", "a+b & c#d=e", "100%", "~*._-", "Beyoncé", "日本 🎸")) {
            assertEquals(old(query), formUrlEncode(query))
        }
    }

    @Test
    fun everyCharacterMatchesUrlEncoder() {
        val random = Random(3)
        repeat(5_000) {
            // any UTF-16 code units, including lone surrogates
            val value = String(CharArray(random.nextInt(0, 12)) { random.nextInt(0, 0x10000).toChar() })
            assertEquals(old(value), formUrlEncode(value))
        }
        val ascii = (0 until 128).map { it.toChar() }.joinToString("")
        assertEquals(old(ascii), formUrlEncode(ascii))
    }
}
