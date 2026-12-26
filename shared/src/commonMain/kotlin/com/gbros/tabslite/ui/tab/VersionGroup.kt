package com.gbros.tabslite.ui.tab

import com.gbros.tabslite.data.chord.Instrument
import com.gbros.tabslite.data.tab.FORM_CHORDS
import com.gbros.tabslite.data.tab.GUITAR
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.data.tab.instrumentId
import com.gbros.tabslite.data.tab.tabType
import com.gbros.tabslite.ui.create.NewTabKind

/** One section of the version menu: a song's versions of one [kind], where Chords are those for every instrument */
data class VersionGroup(
    val kind: NewTabKind,
    /** Most voted first; never empty */
    val versions: List<Tab>,
)

/** The section of the version menu the tab is in */
internal val Tab.versionKind: NewTabKind get() = NewTabKind.of(tabType, instrumentId)

/**
 * The sections of the version menu of the tab with [currentId], which is of [currentKind]: that kind first, then the others [versions] has.
 * Leaves out versions the app can't show, other than that tab.
 */
internal fun versionGroups(versions: List<Tab>, currentId: String, currentKind: NewTabKind): List<VersionGroup> = versions
    .filter { it.tabType != null || it.tabId == currentId }
    .groupBy { it.versionKind }
    .map { (kind, ofKind) -> VersionGroup(kind, ofKind.sortedByDescending { it.votes }) }
    .sortedWith(compareBy({ it.kind != currentKind }, { it.kind }))

/** The instrument a chord sheet is for, if that isn't guitar, which tells it apart in the menu's Chords section; null for tablature */
val Tab.chordsInstrument: Instrument?
    get() = when {
        tabType?.form != FORM_CHORDS || instrumentId == GUITAR -> null
        // its shapes aren't in Firestore, so it has no firestoreId
        instrumentId == "piano" -> Instrument.Piano
        else -> Instrument.entries.firstOrNull { it.firestoreId == instrumentId }
    }
