package com.gbros.tabslite.data.tab

/**
 * A tab's kind, from its form ([form]) and the instrument it's written for ([instrument]). Other
 * kinds (Guitar Pro, Power Tab, video lessons) need a player the app doesn't have, so they're
 * never searched for or listed. [ugId] is the number ultimate-guitar.com's search takes in `type[]`,
 * and [serverName] the combined name UG (and tabs written before the `instrument` field) use.
 */
enum class TabType(val ugId: Int, val serverName: String, val form: String, val instrument: String?) {
    Chords(300, "Chords", form = FORM_CHORDS, instrument = null),
    Tabs(200, "Tabs", form = FORM_TABS, instrument = null),
    Ukulele(800, "Ukulele Chords", form = FORM_CHORDS, instrument = "ukulele"),
    Bass(400, "Bass Tabs", form = FORM_TABS, instrument = "bass"),
    Drums(700, "Drum Tabs", form = FORM_TABS, instrument = "drums"),
    ;

    companion object {
        /** What search shows until the user picks other types: the only type the app used to show */
        val DEFAULT_SEARCH_TYPES: Set<TabType> = setOf(Chords)

        /**
         * The kind of a tab whose `type` is [type] and `instrument` is [instrument] (null or blank
         * for guitar). [type] may also be an old combined name like "Ukulele Chords". A form on an
         * instrument with no kind of its own (piano chords) counts as that form; null if the app
         * can't show it.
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

/** Null if the app can't show it */
val Tab.tabType: TabType? get() = TabType.of(type, instrument)

/** The ID of the instrument the tab is written for ("guitar" when it has none), as in `Instrument.firestoreId` plus "drums" */
val Tab.instrumentId: String get() = TabType.split(type, instrument).second ?: GUITAR

/** Equal for tabs of the same kind, whichever shape their type came in; tabs of kinds the app can't show compare by type and instrument */
val Tab.kindKey: String get() = tabType?.name ?: "$type/$instrument"
