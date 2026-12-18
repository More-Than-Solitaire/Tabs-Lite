package com.gbros.tabslite.data.servertypes

import com.gbros.tabslite.data.chord.ChordMarker
import com.gbros.tabslite.data.chord.ChordTuning
import com.gbros.tabslite.data.chord.ChordVariation
import com.gbros.tabslite.data.chord.Finger
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.data.tab.TabTuning
import com.gbros.tabslite.data.tab.TabType

/** A `tabs` document's fields ([TabRequestTypeFields] converts them); [toTab] makes it a [Tab] */
class TabRequestType(
    /** The tab's document ID, which becomes [Tab.tabId] */
    var id: String = "",
    /** Becomes [Tab.songId] */
    var song_id: String = "",
    /** Becomes [Tab.songName] */
    var song_name: String = "",
    /** Becomes [Tab.artistId] */
    var artist_id: String = "",
    /** Becomes [Tab.artistName] */
    var artist_name: String = "",
    /** The form ("Chords", "Tabs"), or an old combined name like "Ukulele Chords"; with [instrument] becomes [Tab.type] and [Tab.instrument] */
    var type: String = "Chords",
    /** The instrument's ID (as [com.gbros.tabslite.data.tab.instrumentId]); empty for guitar, which documents leave out */
    var instrument: String = "",
    /** Becomes [Tab.part] */
    var part: String = "",
    /** Becomes [Tab.version] */
    var version: Int = 0,
    /** Becomes [Tab.votes] */
    var votes: Int = 0,
    /** Becomes [Tab.rating] */
    var rating: Double = 0.0,
    /** Becomes [Tab.date]; for a tab it creates, the app sets it to the time in epoch milliseconds */
    var date: Long = 0,
    /** Becomes [Tab.status], e.g. [Tab.STATUS_PENDING] */
    var status: String = "pending",
    /** Becomes [Tab.tabAccessType] */
    var tab_access_type: String = "public",
    /** Becomes [Tab.tonalityName] */
    var tonality_name: String = "",
    /** Becomes [Tab.versionDescription]; null means empty */
    val version_description: String? = "",
    /** 1 if verified, which becomes [Tab.isVerified] */
    var verified: Int = 0,
    /** Read and written with the document, but not used by the app */
    var unique_chords: String = "",
    /** Becomes [Tab.difficulty] */
    var difficulty: String = "",
    /** Becomes [Tab.tuning], with standard tuning in place of a blank one */
    var tuning: String = TabTuning.Standard.notes,
    /** Becomes [Tab.capo] */
    var capo: Int = 0,
    /** Becomes [Tab.isTabMl] */
    var is_tab_ml: Boolean = false,
    /** Becomes [Tab.songGenre] */
    var song_genre: String = "",
    /** Read and written with the document, but not used by the app */
    var ug_difficulty: String = "",
    /** Becomes [Tab.versionsCount] */
    var versions_count: Int = 0,
    /** Who wrote the tab, which becomes [Tab.contributorUserId] and [Tab.contributorUserName] */
    var contributor: ContributorInfo = ContributorInfo(),
    /** Becomes [Tab.content] */
    val content: String = "",
    /** Becomes [Tab.readers] */
    var readers: List<String> = emptyList(),
    /** Becomes [Tab.sharedVia] */
    var shared_via: List<String> = emptyList(),
) {
    /** A tab's `contributor` field */
    class ContributorInfo(
        /** The author's uid, or "0" when there is none */
        var user_id: String = "0",
        /** The author's name; the app writes it empty */
        var username: String = "Unregistered",
    )

    /** A chord's fingerings document in `chordVariations` */
    class ChordInfo(
        /** The chord this document holds fingerings of */
        var chord: String = "",
        /** The chord's fingerings */
        var variations: List<VarInfo> = emptyList(),
    ) {
        /** One fingering of a chord; lists indexed by string hold string 1 first */
        class VarInfo(
            /** The fingering's ID, which becomes [ChordVariation.varId] in lower case */
            var id: String = "",
            /** The fingering's bars */
            var listCapos: List<CapoInfo> = emptyList(),
            /** Read from the document, but not used by the app */
            var noteIndex: Int = 0,
            /** Read from the document, but not used by the app */
            var notes: List<Int> = emptyList(),
            /** Each string's fret: 0 for open, negative for muted */
            var frets: List<Int> = emptyList(),
            /** Each string's finger number ([Finger.fromNumber]) */
            var fingers: List<Int> = emptyList(),
            /** Read from the document, but not used by the app */
            var fret: Int = 0,
        ) {
            /** A bar across strings [startString] to [lastString], counted from 0 */
            class CapoInfo(
                /** The fret the bar is on */
                var fret: Int = 0,
                /** The first string the bar covers, counted from 0 */
                var startString: Int = 0,
                /** The last string the bar covers, counted from 0 */
                var lastString: Int = 0,
                /** The finger number ([Finger.fromNumber]) */
                var finger: Int = 0,
            )

            /** This fingering of [chordName] in [tuning]; a fretted string with an unknown finger gets no note marker of its own; bars come from [listCapos] */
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
                        }
                        else -> {
                            mutedMarkerSet.add(ChordMarker.Muted(string + 1))
                        }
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

    /** This document as a [Tab] */
    fun toTab(): Tab = Tab(
        tabId = id,
        songId = song_id,
        songName = song_name,
        songGenre = song_genre,
        artistName = artist_name,
        artistId = artist_id,
        type = TabType.split(type, instrument).first,
        instrument = TabType.split(type, instrument).second.orEmpty(),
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
