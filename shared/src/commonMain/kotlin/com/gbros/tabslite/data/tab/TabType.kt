package com.gbros.tabslite.data.tab

/**
 * A tab's kind, from its [form] and [instrument]; kinds that need a player the app doesn't have (Guitar Pro, video lessons) are left out.
 * The names are what tabslite.com's search takes in `kinds`; [serverName] is the combined name UG's and older tabs use.
 */
enum class TabType(val serverName: String, val form: String, val instrument: String?) {
    Chords("Chords", form = FORM_CHORDS, instrument = null),
    Tabs("Tabs", form = FORM_TABS, instrument = null),
    Ukulele("Ukulele Chords", form = FORM_CHORDS, instrument = "ukulele"),
    Bass("Bass Tabs", form = FORM_TABS, instrument = "bass"),
    Drums("Drum Tabs", form = FORM_TABS, instrument = "drums"),
    ;

    companion object {
        /** What search shows until the user picks other types: the only type the app used to show */
        val DEFAULT_SEARCH_TYPES: Set<TabType> = setOf(Chords)

        /**
         * The kind of a tab whose `type` is [type] (or an old combined name like "Ukulele Chords") and `instrument` is [instrument] (null or blank
         * for guitar). An instrument with no kind of its own (piano) counts as the form's; null if the app can't show it.
         */
        fun of(type: String, instrument: String? = null): TabType? {
            val trimmed = type.trim()
            val byName = entries.firstOrNull { it.serverName.equals(trimmed, ignoreCase = true) } ?: return null
            val instrumentId = normalizeInstrument(instrument) ?: return byName
            if (byName.instrument != null) return byName  // an old combined name already says its instrument
            return entries.firstOrNull { it.form == byName.form && it.instrument == instrumentId } ?: byName
        }

        /** [type] and [instrument] in the new shape: a form ("Chords", "Tabs") and an instrument ID, null for guitar; other types are kept as they are */
        fun split(type: String, instrument: String? = null): Pair<String, String?> {
            val instrumentId = normalizeInstrument(instrument)
            val byName = entries.firstOrNull { it.serverName.equals(type.trim(), ignoreCase = true) }
                ?: return type to instrumentId
            return byName.form to (byName.instrument ?: instrumentId)
        }

        /** [instrument] as stored, or null for guitar (blank, missing or "guitar") */
        private fun normalizeInstrument(instrument: String?): String? =
            instrument?.trim()?.lowercase()?.takeUnless { it.isEmpty() || it == GUITAR }
    }
}

/** The `type` of chord sheets */
const val FORM_CHORDS = "Chords"

/** The `type` of tablature */
const val FORM_TABS = "Tabs"

/** The `instrument` a tab without one is written for */
const val GUITAR = "guitar"

/** The `instrument` of drum tablature, which has no tuning */
const val DRUMS = "drums"

/** Null if the app can't show it */
val Tab.tabType: TabType? get() = TabType.of(type, instrument)

/** The ID of the instrument the tab is written for ("guitar" when it has none), as in `Instrument.firestoreId` plus "drums" */
val Tab.instrumentId: String get() = TabType.split(type, instrument).second ?: GUITAR

/** Equal for tabs of the same kind, whichever shape their type came in; tabs of kinds the app can't show compare by type and instrument */
val Tab.kindKey: String get() = tabType?.name ?: "$type/$instrument"
