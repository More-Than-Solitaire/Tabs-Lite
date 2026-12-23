package com.gbros.tabslite.data.tab.editor

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Which changes are too big for a fix. `web/test/fixSize.test.ts` has the same cases. */
class FixSizeTest {
    /** One line of the verses, with three chords */
    private val line = "[tab]{ch:G}Amazing grace how {ch:C}sweet the {ch:G}sound[/tab]"
    /** Four verses of four lines */
    private val tab = (1..4).joinToString("\n\n") { verse -> "[Verse $verse]\n" + List(4) { line }.joinToString("\n") }

    /** Whether changing [tab] to [edited] is big */
    private fun big(edited: String, description: String = "", original: String = tab) = FixSize.isBigChange(original, edited, description)

    @Test
    fun typosAndAFewChordsAreASmallChange() {
        assertFalse(big(tab))
        assertFalse(big(tab.replaceFirst("Amazing", "Amazin").replaceFirst("{ch:C}", "{ch:Cadd9}")))
    }

    @Test
    fun spacingAndWhereChordsSitDontCount() {
        assertFalse(big(tab.replace("{ch:C}sweet the ", "sweet  {ch:C}the ").replace("{ch:G}Amazing", "Ama{ch:G}zing")))
    }

    @Test
    fun removingAddingOrRewritingAlotIsBig() {
        assertTrue(big(tab.substringBefore("[Verse 3]")))
        assertTrue(big("$tab\n\n$tab"))
        assertTrue(big(tab.replace("Amazing grace how", "Some other words")))
    }

    @Test
    fun aDifferentKeyIsBig() {
        assertTrue(big(tab.replace("{ch:G}", "{ch:A}").replace("{ch:C}", "{ch:D}")))
    }

    @Test
    fun movingNotesIntoTheDescriptionIsntBig() {
        val notes = List(8) { "Play this part $it slowly, and let every string ring out" }.joinToString("\n")
        assertFalse(big(tab, description = notes, original = "$notes\n\n$tab"))
        // just removing them is
        assertTrue(big(tab, original = "$notes\n\n$tab"))
    }

    @Test
    fun aShortTabCanStillBeFixed() {
        assertFalse(big("[tab]{ch:D}Amazing {ch:A}grace[/tab]", original = "[tab]{ch:G}Amazing {ch:C}grace[/tab]"))
    }

    @Test
    fun rewrittenTablatureIsBig() {
        val staff = "[tab]e|--0--1--|--3-----|\nB|--1--1--|--0-----|[/tab]"
        val original = List(6) { staff }.joinToString("\n\n")
        assertFalse(big(original.replaceFirst("--3--", "--5--"), original = original))
        assertTrue(big(original.replace("--3--", "--5--").replace("--0--1--", "--2--2--"), original = original))
    }
}
