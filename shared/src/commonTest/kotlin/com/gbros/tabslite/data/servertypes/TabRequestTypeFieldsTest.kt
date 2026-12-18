package com.gbros.tabslite.data.servertypes

import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlin.test.Test

/** Tests of [TabRequestTypeFields] */
class TabRequestTypeFieldsTest {

    @Test
    fun aNewTabIsWrittenWithTheFieldsFirestoreMappingWrote() {
        val tab = TabRequestType(id = "tab-1", song_id = "song-1", is_tab_ml = true, version_description = null, contributor = TabRequestType.ContributorInfo("uid-1", ""))

        val fields = TabRequestTypeFields.toFields(tab)

        // the 26 properties Firestore's object mapping wrote
        val expected = setOf(
            "id", "song_id", "song_name", "artist_id", "artist_name", "type", "part", "version", "votes", "rating", "date", "status",
            "tab_access_type", "tonality_name", "version_description", "verified", "unique_chords", "difficulty", "tuning", "capo",
            "is_tab_ml", "song_genre", "ug_difficulty", "versions_count", "contributor", "content",
        )
        assertEquals(expected, fields.keys)
        assertEquals(true, fields["is_tab_ml"])
        assertNull(fields["version_description"])
        assertEquals(mapOf("user_id" to "uid-1", "username" to ""), fields["contributor"])
    }

    @Test
    fun aTabReadsBackWhatWasWritten() {
        val tab = TabRequestType(id = "tab-1", song_name = "Creep", version = 3, rating = 4.5, date = 1_700_000_000_000L, capo = 2, is_tab_ml = true, content = "[ch]G[/ch]")

        val read = TabRequestTypeFields.tab(TabRequestTypeFields.toFields(tab))

        assertEquals(TabRequestTypeFields.toFields(tab), TabRequestTypeFields.toFields(read))
    }

    @Test
    fun firestoreNumbersAndMissingFieldsAreRead() {
        // Firestore returns whole numbers as Longs, and documents may lack fields or have extra ones
        val read = TabRequestTypeFields.tab(mapOf("id" to "tab-1", "version" to 2L, "rating" to 5L, "verified" to 1L, "unknown" to "ignored"))

        assertEquals(2, read.version)
        assertEquals(5.0, read.rating, 0.0)
        assertEquals(1, read.verified)
        assertEquals("Chords", read.type)
        assertEquals("pending", read.status)
        assertEquals("Unregistered", read.contributor.username)
    }

    @Test
    fun theInstrumentIsOnlyWrittenForInstrumentsOtherThanGuitar() {
        assertEquals("ukulele", TabRequestTypeFields.toFields(TabRequestType(instrument = "ukulele"))["instrument"])
        assertTrue("instrument" !in TabRequestTypeFields.toFields(TabRequestType(instrument = "guitar")))
        assertTrue("instrument" !in TabRequestTypeFields.toFields(TabRequestType()))
    }

    @Test
    fun oldAndNewShapedTypesBecomeTheSameTab() {
        val old = TabRequestTypeFields.tab(mapOf("id" to "tab-1", "type" to "Ukulele Chords")).toTab()
        val new = TabRequestTypeFields.tab(mapOf("id" to "tab-1", "type" to "Chords", "instrument" to "ukulele")).toTab()

        assertEquals("Chords" to "ukulele", old.type to old.instrument)
        assertEquals(old, new)
        assertEquals("Tabs" to "", TabRequestTypeFields.tab(mapOf("type" to "Tabs", "instrument" to "guitar")).toTab().let { it.type to it.instrument })
    }

    @Test
    fun aFieldOfTheWrongTypeIsAnError() {
        assertFailsWith<IllegalArgumentException> { TabRequestTypeFields.tab(mapOf("song_name" to 12L)) }
    }

    @Test
    fun aChordDocumentIsRead() {
        val fields = mapOf(
            "chord" to "C",
            "variations" to listOf(
                mapOf(
                    "id" to "C-1",
                    "frets" to listOf(-1L, 3L, 2L, 0L, 1L, 0L),
                    "fingers" to listOf(0L, 3L, 2L, 0L, 1L, 0L),
                    "listCapos" to listOf(mapOf("fret" to 1L, "startString" to 0L, "lastString" to 5L, "finger" to 1L)),
                    "extra" to true,
                ),
            ),
        )

        val chord = TabRequestTypeFields.chord(fields)

        assertEquals("C", chord.chord)
        val variation = chord.variations.single()
        assertEquals(listOf(-1, 3, 2, 0, 1, 0), variation.frets)
        assertEquals(5, variation.listCapos.single().lastString)
        assertTrue(variation.notes.isEmpty())
    }

    @Test
    fun aPrivateTabIsWrittenWithItsReaders() {
        val tab = TabRequestType(id = "tab-1", status = "private", readers = listOf("uid-1"))

        val fields = TabRequestTypeFields.toFields(tab)

        // the rules only allow readers on a private tab, and shared_via is only ever set later by its author
        assertEquals(listOf("uid-1"), fields["readers"])
        assertTrue("shared_via" !in fields)
        assertEquals(listOf("uid-1"), TabRequestTypeFields.tab(fields).toTab().readers)
    }

    @Test
    fun aPendingTabIsWrittenWithoutReaders() {
        val fields = TabRequestTypeFields.toFields(TabRequestType(id = "tab-1", status = "pending"))

        assertTrue("readers" !in fields)
    }

    @Test
    fun whoCanReadAPrivateTabIsRead() {
        val read = TabRequestTypeFields.tab(mapOf("id" to "tab-1", "status" to "private", "readers" to listOf("uid-1", "uid-2"), "shared_via" to listOf("p-1")))

        val tab = read.toTab()

        assertTrue(tab.isPrivate)
        assertTrue(tab.isSharedWithOthers)
        assertEquals(listOf("p-1"), tab.sharedVia)
    }

    @Test
    fun aDownloadedTabKeepsItsTuningAndDifficulty() {
        val tab = TabRequestTypeFields.tab(mapOf("id" to "tab-1", "tuning" to "D A D G B E", "difficulty" to "advanced", "is_tab_ml" to true)).toTab()

        assertEquals("D A D G B E", tab.tuning)
        assertEquals("advanced", tab.difficulty)
        assertTrue(tab.isTabMl)
    }

    @Test
    fun aDownloadedTabWithoutATuningIsInStandardTuning() {
        assertEquals("E A D G B E", TabRequestTypeFields.tab(mapOf("id" to "tab-1", "tuning" to "")).toTab().tuning)
    }
}
