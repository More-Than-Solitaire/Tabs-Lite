package com.gbros.tabslite.data

import com.gbros.tabslite.data.chord.ChordCustomization
import com.gbros.tabslite.data.chord.ChordNotation
import com.gbros.tabslite.data.chord.ChordQuality
import com.gbros.tabslite.data.chord.ChordTuning
import com.gbros.tabslite.data.chord.Instrument
import com.gbros.tabslite.data.tab.TabType
import com.gbros.tabslite.data.tab.TabViewMode
import com.gbros.tabslite.data.tuner.Note
import com.gbros.tabslite.data.tuner.TunerInstrument
import com.gbros.tabslite.data.tuner.TunerMode
import com.gbros.tabslite.data.tuner.Tuning
import com.gbros.tabslite.data.tuner.TuningPresets
import com.gbros.tabslite.ui.common.PlaylistsSortBy
import com.gbros.tabslite.ui.common.SortBy
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlin.enums.enumEntries

/**
 * The [Settings] that go in a backup file, with the names they and their values have there. Files keep these names
 * forever, so never change one; `BACKUP_FORMAT.md` lists them, and what's left out and why.
 */
internal object PortableSettings {
    /** Every setting in a backup, in the order they're restored */
    val ALL: List<PortableSetting<*>> = listOf(
        choice("theme", { it.appTheme }, ::themeName) { setAppTheme(it) },
        choice("fontStyle", { it.fontStyle }, ::fontStyleName) { setFontStyle(it) },
        choice("songColumns", { it.songColumns }, ::songColumnsName) { setSongColumns(it) },
        toggle("compactSpacing", { it.compactSpacing }) { setCompactSpacing(it) },
        toggle("fitSongOnPage", { it.fitSongOnPage }) { setFitSongOnPage(it) },
        choice("tabViewMode", { it.tabViewMode }, ::tabViewModeName) { setTabViewMode(it) },
        choice("favoritesSort", { it.favoritesSort }, ::sortName, options = SortBy.forFavorites(keepsPlayHistory = true)) { setFavoritesSort(it) },
        choice("popularSort", { it.popularSort }, ::sortName, options = SortBy.FOR_POPULAR) { setPopularSort(it) },
        choice("playlistSort", { it.playlistSort }, ::playlistsSortName) { setPlaylistSort(it) },
        searchTabTypes(),

        choice("instrument", { it.instrument }, ::instrumentName, withoutPro = { instrument -> instrument.takeIf { !it.isPlus } }) { setInstrument(it) },
        chordTunings(),
        choice("chordNotation", { it.chordNotation }, ::notationName) { setChordNotation(it) },
        toggle("useFlats", { it.useFlats }) { setUseFlats(it) },
        chordSimplify(),
        toggle("pinChords", { it.pinChords }) { setPinChords(it) },
        toggle("pinChordsInLandscape", { it.pinChordsInLandscape }) { setPinChordsInLandscape(it) },
        count("pinnedChordRows", { it.pinnedChordRows }) { setPinnedChordRows(it) },
        count("pinnedChordColumns", { it.pinnedChordColumns }) { setPinnedChordColumns(it) },

        fraction("autoscrollSpeed", { it.autoscrollSpeed }) { setAutoscrollSpeed(it) },
        choice("autoscrollMode", { it.autoscrollMode }, ::autoscrollModeName, needsAccount = { it == AutoscrollMode.FollowChords }) { setAutoscrollMode(it) },
        fraction("autoscrollButtonOpacity", { it.autoscrollButtonOpacity }, withoutPro = { null }) { setAutoscrollButtonOpacity(it) },
        immersiveMode(),
        toggle("volumeKeysSetSpeed", { it.volumeKeysSetSpeed }) { setVolumeKeysSetSpeed(it) },
        choice("pageTurner", { it.pageTurnerMode }, ::pageTurnerName, withoutPro = { mode -> mode.takeIf { !it.needsPro } }) { setPageTurnerMode(it) },
        toggle("keepPlayHistory", { it.keepPlayHistory }) { setKeepPlayHistory(it) },

        // before the tuning selected and the favorites, which may be some of them
        customTunings(),
        tunerTuning(),
        favoriteTunings(),
        choice("tunerMode", { it.tunerMode }, ::tunerModeName) { setTunerMode(it) },
        tunerA4(),
        toggle("tunerHaptics", { it.tunerHaptics }) { setTunerHaptics(it) },
    )

    /** An on or off setting, as true or false */
    private fun toggle(
        name: String,
        get: (Settings) -> Boolean,
        withoutPro: (Boolean) -> Boolean? = { it },
        save: suspend SettingsRepository.(Boolean) -> Unit,
    ) = PortableSetting(name, { JsonPrimitive(get(it)) }, { element, _ -> (element as? JsonPrimitive)?.booleanOrNull }, withoutPro, save = save)

    /** A setting from 0 to 1 */
    private fun fraction(
        name: String,
        get: (Settings) -> Float,
        withoutPro: (Float) -> Float? = { it },
        save: suspend SettingsRepository.(Float) -> Unit,
    ) = PortableSetting(name, { JsonPrimitive(get(it)) }, { element, _ -> element.toFloatIn(0f..1f) }, withoutPro, save = save)

    /** A whole number from 1, left out until the user chooses one */
    private fun count(name: String, get: (Settings) -> Int?, save: suspend SettingsRepository.(Int) -> Unit) = PortableSetting(
        name,
        { settings -> get(settings)?.let { JsonPrimitive(it) } },
        { element, _ -> (element as? JsonPrimitive)?.intOrNull?.takeIf { it >= 1 } },
        save = save,
    )

    /** A setting with a fixed list of [options], as the option's [nameOf] */
    private inline fun <reified T : Enum<T>> choice(
        name: String,
        crossinline get: (Settings) -> T,
        noinline nameOf: (T) -> String,
        options: List<T> = enumEntries<T>(),
        noinline withoutPro: (T) -> T? = { it },
        noinline needsAccount: (T) -> Boolean = { false },
        noinline save: suspend SettingsRepository.(T) -> Unit,
    ) = PortableSetting(
        name,
        { JsonPrimitive(nameOf(get(it))) },
        { element, _ -> options.named(element, nameOf) },
        withoutPro,
        needsAccount,
        save,
    )

    /** When the system bars are hidden: true for always and false for never, as in backups from before there was a choice in between */
    private fun immersiveMode() = PortableSetting(
        "immersiveMode",
        { settings -> immersiveModeValue(settings.immersiveMode) },
        { element, _ -> ImmersiveMode.entries.firstOrNull { immersiveModeValue(it) == element } },
        withoutPro = { mode -> mode.takeIf { !it.needsPro } },
        save = { setImmersiveMode(it) },
    )

    /** What [mode] is in a backup */
    private fun immersiveModeValue(mode: ImmersiveMode): JsonPrimitive = when (mode) {
        ImmersiveMode.Off -> JsonPrimitive(false)
        ImmersiveMode.WhileAutoscrolling -> JsonPrimitive("whileAutoscrolling")
        ImmersiveMode.Always -> JsonPrimitive(true)
    }

    /** The kinds of tabs search shows, as a list of their names; kinds this version doesn't know are left out */
    private fun searchTabTypes() = PortableSetting(
        "searchTabTypes",
        { settings -> JsonArray(TabType.entries.filter { it in settings.searchTabTypes }.map { JsonPrimitive(tabTypeName(it)) }) },
        { element, _ -> (element as? JsonArray)?.mapNotNull { TabType.entries.named(it, ::tabTypeName) }?.toSet()?.ifEmpty { null } },
        save = { setSearchTabTypes(it) },
    )

    /** The tuning each instrument's chords are shown in, as a map from the instrument to the strings' notes */
    private fun chordTunings() = PortableSetting(
        "chordTunings",
        { settings ->
            JsonObject(
                Instrument.entries.mapNotNull { instrument ->
                    ChordTuning.find(instrument, settings.chordTunings[instrument])?.let { instrumentName(instrument) to JsonPrimitive(it.notes) }
                }.toMap()
            )
        },
        { element, _ ->
            (element as? JsonObject)?.mapNotNull { (name, notes) ->
                val instrument = Instrument.entries.firstOrNull { instrumentName(it) == name } ?: return@mapNotNull null
                ChordTuning.forInstrument(instrument).firstOrNull { it.notes == notes.textOrNull() }
            }
        },
        withoutPro = { tunings -> tunings.filter { !it.isPlus } },
        save = { tunings ->
            val saved = current()
            tunings.filter { it != saved.chordTuning(it.instrument, isPlus = true) }.forEach { setChordTuning(it) }
        },
    )

    /** How chords are simplified: the slider's level and the user's changes to it, which are only right together */
    private data class ChordSimplify(val level: Int, val customize: Boolean, val customization: ChordCustomization)

    /** The names of the simplify slider's levels, from 0 */
    val SIMPLIFY_LEVELS: List<String> = listOf("majors", "majorsAndMinors", "sevenths", "seventhsAndBassNotes", "asWritten")

    /** [ChordSimplify] as an object; kinds of chord are written as in chord names (`m7`) */
    private fun chordSimplify() = PortableSetting(
        "chordSimplify",
        { settings ->
            val changes = settings.chordCustomization
            buildJsonObject {
                put("level", JsonPrimitive(SIMPLIFY_LEVELS[settings.chordSimplifyLevel]))
                put("customize", JsonPrimitive(settings.chordSimplifyCustom))
                put("keep", changes.added.toJson())
                put("simplify", changes.removed.toJson())
                changes.keepBass?.let { put("keepBassNotes", JsonPrimitive(it)) }
                changes.keepRepeats?.let { put("keepRepeats", JsonPrimitive(it)) }
                changes.keepExtras?.let { put("keepExtensions", JsonPrimitive(it)) }
            }
        },
        { element, _ ->
            val level = SIMPLIFY_LEVELS.indexOf((element as? JsonObject)?.get("level")?.textOrNull())
            if (element !is JsonObject || level == -1) return@PortableSetting null
            fun flag(name: String) = (element[name] as? JsonPrimitive)?.booleanOrNull
            ChordSimplify(
                level,
                customize = flag("customize") ?: false,
                ChordCustomization(
                    added = element["keep"].toQualities(),
                    removed = element["simplify"].toQualities(),
                    keepBass = flag("keepBassNotes"),
                    keepRepeats = flag("keepRepeats"),
                    keepExtras = flag("keepExtensions"),
                ),
            )
        },
        // like moving the slider, which anyone can do
        withoutPro = { if (it.customization == ChordCustomization()) it else ChordSimplify(it.level, customize = false, ChordCustomization()) },
        save = {
            setChordSimplify(it.level, it.customization)
            setChordSimplifyCustom(it.customize)
        },
    )

    /** These kinds of chord as a list, in a fixed order; major, which has no suffix, is always kept */
    private fun Set<ChordQuality>.toJson() =
        JsonArray(ChordQuality.entries.filter { it in this && it != ChordQuality.MAJOR }.map { JsonPrimitive(it.suffix) })

    /** The kinds of chord in this list that this version knows */
    private fun JsonElement?.toQualities(): Set<ChordQuality> =
        (this as? JsonArray).orEmpty().mapNotNull { ChordQuality.entries.named(it, ChordQuality::suffix) }.filter { it != ChordQuality.MAJOR }.toSet()

    /** The tunings the user made. The device keeps its others: restoring only adds, and replaces ones with the same ID. */
    private fun customTunings() = PortableSetting(
        "customTunings",
        { settings ->
            JsonArray(settings.customTunings.map { tuning ->
                buildJsonObject {
                    put("id", JsonPrimitive(tuning.id))
                    put("instrument", JsonPrimitive(tunerInstrumentName(tuning.instrument)))
                    put("name", JsonPrimitive(tuning.customName.orEmpty()))
                    put("strings", JsonArray(tuning.strings.map { JsonPrimitive(it) }))
                }
            })
        },
        { element, _ -> (element as? JsonArray)?.mapNotNull { it.toCustomTuning() }?.distinctBy { it.id } },
        withoutPro = { emptyList() },
        save = { restored ->
            val ids = restored.mapTo(HashSet()) { it.id }
            setCustomTunings(current().customTunings.filter { it.id !in ids } + restored)
        },
    )

    /** The custom tuning this describes, or null if it isn't one that the tuning editor could have made */
    private fun JsonElement.toCustomTuning(): Tuning? {
        if (this !is JsonObject) return null
        // a built-in tuning's ID would hide this one
        val id = get("id")?.textOrNull()?.takeIf { it.isNotBlank() && TuningPresets.byId(it) == null } ?: return null
        val instrument = get("instrument")?.let { TunerInstrument.entries.named(it, ::tunerInstrumentName) } ?: return null
        val name = get("name")?.textOrNull()?.trim()?.take(Tuning.MAX_CUSTOM_NAME_LENGTH)?.ifEmpty { null } ?: return null
        val strings = (get("strings") as? JsonArray)?.map { (it as? JsonPrimitive)?.intOrNull?.takeIf(Tuning.CUSTOM_STRING_NOTES::contains) ?: return null }
        if (strings == null || strings.size !in 1..Tuning.MAX_CUSTOM_STRINGS) return null
        return Tuning(id = id, instrument = instrument, strings = strings, isPlus = true, customName = name)
    }

    /** The tuning selected in the tuner, by its ID */
    private fun tunerTuning() = PortableSetting(
        "tunerTuning",
        { settings -> settings.tunerTuningId?.let { JsonPrimitive(it) } },
        { element, current ->
            val id = element.textOrNull()
            TuningPresets.find(id, current.customTunings)
        },
        withoutPro = { tuning -> tuning.takeIf { it.isAvailable(isPlus = false) } },
        save = { setTunerTuningId(it.id) },
    )

    /** The tunings starred in the tuner, by their IDs. The device keeps its others: restoring only adds. */
    private fun favoriteTunings() = PortableSetting(
        "favoriteTunings",
        { settings -> JsonArray(TuningPresets.favorites(settings.favoriteTuningIds, settings.customTunings).map { JsonPrimitive(it.id) }) },
        { element, current -> (element as? JsonArray)?.let { ids -> TuningPresets.favorites(ids.mapNotNull { it.textOrNull() }.distinct(), current.customTunings) } },
        withoutPro = { tunings -> tunings.filter { it.isAvailable(isPlus = false) } },
        save = { restored -> setFavoriteTuningIds((current().favoriteTuningIds + restored.map { it.id }).distinct()) },
    )

    /** The tuner's reference pitch, in Hz */
    private fun tunerA4() = PortableSetting(
        "tunerA4",
        { JsonPrimitive(it.tunerA4Hz) },
        { element, _ -> (element as? JsonPrimitive)?.doubleOrNull?.takeIf { it in Note.MIN_A4_HZ..Note.MAX_A4_HZ } },
        withoutPro = { null },
        save = { setTunerA4Hz(it) },
    )

    /** The text of this JSON string, or null if it isn't one */
    private fun JsonElement.textOrNull(): String? = (this as? JsonPrimitive)?.takeIf { it.isString }?.content

    /** The entry whose [nameOf] is [element], or null if there's none */
    private fun <T : Enum<T>> List<T>.named(element: JsonElement, nameOf: (T) -> String): T? {
        val name = element.textOrNull() ?: return null
        return firstOrNull { nameOf(it) == name }
    }

    // The names of the options are written out, so renaming a constant doesn't change what old files mean.

    /** The theme's name in a backup */
    private fun themeName(theme: ThemeSelection) = when (theme) {
        ThemeSelection.System -> "system"
        ThemeSelection.ForceDark -> "dark"
        ThemeSelection.ForceLight -> "light"
    }

    /** The font's name in a backup */
    private fun fontStyleName(style: FontStyle) = when (style) {
        FontStyle.Mono -> "monospace"
        FontStyle.Modern -> "modern"
    }

    /** The number of columns' name in a backup */
    private fun songColumnsName(columns: SongColumns) = when (columns) {
        SongColumns.One -> "one"
        SongColumns.Two -> "two"
        SongColumns.Three -> "three"
        SongColumns.Auto -> "auto"
    }

    /** The view mode's name in a backup */
    private fun tabViewModeName(mode: TabViewMode) = when (mode) {
        TabViewMode.Default -> "default"
        TabViewMode.LyricsOnly -> "lyricsOnly"
        TabViewMode.ChordMap -> "chordMap"
    }

    /** The song order's name in a backup */
    private fun sortName(sort: SortBy) = when (sort) {
        SortBy.DateAdded -> "dateAdded"
        SortBy.Name -> "name"
        SortBy.ArtistName -> "artist"
        SortBy.Popularity -> "popularity"
        SortBy.NotPlayedRecently -> "notPlayedRecently"
        SortBy.MostPlayed -> "mostPlayed"
        SortBy.NewlyAdded -> "newlyAdded"
        SortBy.PlaylistOrder -> "playlistOrder" // never saved
    }

    /** The playlist order's name in a backup */
    private fun playlistsSortName(sort: PlaylistsSortBy) = when (sort) {
        PlaylistsSortBy.Name -> "name"
        PlaylistsSortBy.DateAdded -> "dateAdded"
        PlaylistsSortBy.DateModified -> "dateModified"
    }

    /** The kind of tab's name in a backup */
    private fun tabTypeName(type: TabType) = when (type) {
        TabType.Chords -> "chords"
        TabType.Tabs -> "tabs"
        TabType.Ukulele -> "ukulele"
        TabType.Bass -> "bass"
        TabType.Drums -> "drums"
    }

    /** The chord instrument's name in a backup */
    private fun instrumentName(instrument: Instrument) = when (instrument) {
        Instrument.Guitar -> "guitar"
        Instrument.SevenStringGuitar -> "guitar7"
        Instrument.Bass -> "bass"
        Instrument.Ukulele -> "ukulele"
        Instrument.Banjo -> "banjo"
        Instrument.TenorBanjo -> "tenorBanjo"
        Instrument.Piano -> "piano"
    }

    /** The notation's name in a backup */
    private fun notationName(notation: ChordNotation) = when (notation) {
        ChordNotation.English -> "english"
        ChordNotation.German -> "german"
        ChordNotation.Solfege -> "solfege"
    }

    /** The autoscroll mode's name in a backup */
    private fun autoscrollModeName(mode: AutoscrollMode) = when (mode) {
        AutoscrollMode.Timed -> "timed"
        AutoscrollMode.FollowChords -> "followChords"
    }

    /** What a page turner does, as named in a backup */
    private fun pageTurnerName(mode: PageTurnerMode) = when (mode) {
        PageTurnerMode.Off -> "off"
        PageTurnerMode.Autoscroll -> "autoscroll"
        PageTurnerMode.PageDown -> "page"
        PageTurnerMode.LineDown -> "line"
    }

    /** The tuner mode's name in a backup */
    private fun tunerModeName(mode: TunerMode) = when (mode) {
        TunerMode.Auto -> "auto"
        TunerMode.Manual -> "manual"
        TunerMode.Chromatic -> "chromatic"
    }

    /** The tuner instrument's name in a backup */
    private fun tunerInstrumentName(instrument: TunerInstrument) = when (instrument) {
        TunerInstrument.Guitar -> "guitar"
        TunerInstrument.Guitar12 -> "guitar12"
        TunerInstrument.Guitar7 -> "guitar7"
        TunerInstrument.BaritoneGuitar -> "baritoneGuitar"
        TunerInstrument.Bass -> "bass"
        TunerInstrument.Bass5 -> "bass5"
        TunerInstrument.Ukulele -> "ukulele"
        TunerInstrument.Banjo -> "banjo"
        TunerInstrument.TenorBanjo -> "tenorBanjo"
        TunerInstrument.Mandolin -> "mandolin"
        TunerInstrument.Violin -> "violin"
        TunerInstrument.Viola -> "viola"
        TunerInstrument.Cello -> "cello"
    }
}
