package com.gbros.tabslite.data

import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.gbros.tabslite.data.chord.ChordMarker
import com.gbros.tabslite.data.chord.ChordTuning
import com.gbros.tabslite.data.chord.ChordVariation
import com.gbros.tabslite.data.chord.Finger
import com.gbros.tabslite.data.chord.Instrument
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** The database on the bundled SQLite that the iOS and tvOS apps use; Android's tests run on another */
class AppleDatabaseTest {
    /** An empty database in memory */
    private val database = Room.inMemoryDatabaseBuilder<AppDatabase>()
        .setDriver(BundledSQLiteDriver())
        .setQueryCoroutineContext(Dispatchers.IO)
        .build()

    @AfterTest
    fun close() = database.close()

    /** A shape of the chord [name] */
    private fun shape(name: String) = ChordVariation(
        varId = "shape-$name",
        chordId = name,
        noteChordMarkers = arrayListOf(ChordMarker.Note(fret = 2, string = 3, finger = Finger.INDEX)),
        openChordMarkers = arrayListOf(ChordMarker.Open(1)),
        mutedChordMarkers = arrayListOf(ChordMarker.Muted(6)),
        barChordMarkers = arrayListOf(),
        instrument = Instrument.Guitar,
        tuning = ChordTuning.standard(Instrument.Guitar)!!.notes,
    )

    @Test
    fun chordShapesReachWhoeverIsWatchingOnceStored() = runBlocking(Dispatchers.Default) {
        val dataAccess = database.dataAccess()
        val shapes = listOf(shape("A"), shape("D"))
        val shown = async {
            dataAccess.observeFirstChordVariations(listOf("A", "D"), Instrument.Guitar, shapes.first().tuning).first { it.size == 2 }
        }
        delay(200)
        dataAccess.insertAll(shapes)
        assertEquals(shapes, withTimeout(10_000) { shown.await() }.sortedBy { it.chordId })
    }
}
