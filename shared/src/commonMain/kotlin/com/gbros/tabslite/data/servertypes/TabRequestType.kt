package com.gbros.tabslite.data.servertypes

import com.gbros.tabslite.data.chord.ChordMarker
import com.gbros.tabslite.data.chord.ChordTuning
import com.gbros.tabslite.data.chord.ChordVariation
import com.gbros.tabslite.data.chord.Finger
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.data.tab.TabTuning

class TabRequestType(
    var id: String = "",
    var song_id: String = "",
    var song_name: String = "",
    var artist_id: String = "",
    var artist_name: String = "",
    var type: String = "Chords",
    var part: String = "",
    var version: Int = 0,
    var votes: Int = 0,
    var rating: Double = 0.0,
    var date: Long = 0,
    var status: String = "pending",
    var tab_access_type: String = "public",
    var tonality_name: String = "",
    val version_description: String? = "",
    var verified: Int = 0,
    var unique_chords: String = "",
    var difficulty: String = "",
    var tuning: String = TabTuning.Standard.notes,
    var capo: Int = 0,

    // stored as "is_tab_ml" (see TabRequestTypeFields), not "_tab_ml" as Java Bean naming would have it
    var is_tab_ml: Boolean = false,

    var song_genre: String = "",
    var ug_difficulty: String = "",
    var versions_count: Int = 0,
    var contributor: ContributorInfo = ContributorInfo(),
    val content: String = "",

    // who can read a private tab, and the shared playlists it can be read through (see Tab)
    var readers: List<String> = emptyList(),
    var shared_via: List<String> = emptyList(),
) {
    class ContributorInfo(var user_id: String = "0", var username: String = "Unregistered")
    class ChordInfo(var chord: String = "", var variations: List<VarInfo> = emptyList()) {
        class VarInfo(
            var id: String = "", var listCapos: List<CapoInfo> = emptyList(), var noteIndex: Int = 0, var notes: List<Int> = emptyList(), var frets: List<Int> = emptyList(), var fingers: List<Int> = emptyList(), var fret: Int = 0) {
            class CapoInfo(var fret: Int = 0, var startString: Int = 0, var lastString: Int = 0, var finger: Int = 0)

            fun toChordVariation(chordName: String, tuning: ChordTuning): ChordVariation {
                val noteMarkerSet = ArrayList<ChordMarker.Note>()
                val openMarkerSet = ArrayList<ChordMarker.Open>()
                val mutedMarkerSet = ArrayList<ChordMarker.Muted>()
                val barMarkerSet = ArrayList<ChordMarker.Bar>()

                for ((string, fretNumber) in frets.withIndex()) {
                    when {
                        fretNumber > 0 -> {
                            val finger = Finger.fromNumber(fingers[string])
                            if (finger != Finger.UNKNOWN) {
                                noteMarkerSet.add(
                                    ChordMarker.Note(
                                        fret = fretNumber,
                                        string = string + 1,
                                        finger = finger
                                    )
                                )
                            }
                            // a fretted string with no finger is under a bar, which listCapos gives below
                        }

                        fretNumber == 0 -> {
                            openMarkerSet.add(ChordMarker.Open(string + 1))
                        }  // open string
                        else -> {
                            mutedMarkerSet.add(ChordMarker.Muted(string + 1))
                        }            // muted string
                    }
                }

                for (bar in listCapos) {
                    val myMarker = ChordMarker.Bar(
                        fret = bar.fret,
                        startString = bar.startString + 1,
                        endString = bar.lastString + 1,
                        finger = Finger.fromNumber(bar.finger)
                    )
                    barMarkerSet.add(myMarker)
                }

                return ChordVariation(
                    varId = id.lowercase(), chordId = chordName,
                    noteChordMarkers = noteMarkerSet, openChordMarkers = openMarkerSet,
                    mutedChordMarkers = mutedMarkerSet, barChordMarkers = barMarkerSet,
                    instrument = tuning.instrument,
                    tuning = tuning.notes,
                )
            }
        }
    }

    fun toTab(): Tab = Tab(
        tabId = id,
        songId = song_id,
        songName = song_name,
        songGenre = song_genre,
        artistName = artist_name,
        artistId = artist_id,
        type = type,
        part = part,
        version = version,
        votes = votes,
        isVerified = verified == 1,
        rating = rating,
        date = date,
        status = status,
        tabAccessType = tab_access_type,
        tonalityName = tonality_name,
        isTabMl = is_tab_ml,
        difficulty = difficulty,
        // never blank, which marks a stored tab whose details aren't known (Tab.hasUnknownDetails)
        tuning = tuning.ifBlank { TabTuning.Standard.notes },
        capo = capo,
        contributorUserId = contributor.user_id,
        contributorUserName = contributor.username,
        versionsCount = versions_count,
        versionDescription = version_description ?: "",
        content = content,
        readers = readers,
        sharedVia = shared_via,
    )
}
