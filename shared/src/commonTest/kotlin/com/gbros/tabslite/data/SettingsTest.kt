package com.gbros.tabslite.data

import com.gbros.tabslite.audio.ChordFollowCalibration
import com.gbros.tabslite.data.chord.ChordCustomization
import com.gbros.tabslite.data.chord.ChordNotation
import com.gbros.tabslite.data.chord.ChordProfile
import com.gbros.tabslite.data.chord.ChordQuality
import com.gbros.tabslite.data.chord.Instrument
import com.gbros.tabslite.data.tuner.Note
import com.gbros.tabslite.data.tuner.TunerInstrument
import com.gbros.tabslite.data.tuner.TunerMode
import com.gbros.tabslite.ui.common.PlaylistsSortBy
import com.gbros.tabslite.ui.common.SortBy
import kotlin.test.assertEquals
import com.gbros.tabslite.data.cast.SavedTv
import kotlin.test.Test

/** Tests of reading [Settings] from stored preferences ([Settings.fromPreferences]) */
class SettingsTest {
    @Test
    fun onlyFavoritesAreSortedByWhenSongsWerePlayed() {
        for (sortBy in listOf(SortBy.NotPlayedRecently, SortBy.MostPlayed)) {
            val settings = Settings.fromPreferences(mapOf(Preference.FAVORITES_SORT to sortBy.name, Preference.POPULAR_SORT to sortBy.name))

            assertEquals(sortBy, settings.favoritesSort)
            assertEquals(SortBy.Popularity, settings.popularSort)
        }
    }

    /** Popular could be sorted by date added until version 5.3.0, which listed it by popularity */
    @Test
    fun popularSortedByDateAddedIsStillByPopularity() {
        assertEquals(SortBy.Popularity, Settings.fromPreferences(mapOf(Preference.POPULAR_SORT to SortBy.DateAdded.name)).popularSort)
    }

    @Test
    fun aFreshInstallUsesTheDefaults() {
        val settings = Settings.fromPreferences(emptyMap())

        // the values that used to be inserted as rows on every launch
        assertEquals(SortBy.DateAdded, settings.favoritesSort)
        assertEquals(SortBy.Popularity, settings.popularSort)
        assertEquals(PlaylistsSortBy.Name, settings.playlistSort)
        assertEquals(0.5f, settings.autoscrollSpeed)
        assertEquals(Instrument.Guitar, settings.instrument)
        assertEquals(false, settings.useFlats)
        assertEquals(ChordNotation.English, settings.chordNotation)
        assertEquals(ThemeSelection.System, settings.appTheme)
        assertEquals(false, settings.pinChords)
        assertEquals(true, settings.pinChordsInLandscape)
        assertEquals(null, settings.pinnedChordColumns)
        assertEquals(null, settings.pinnedChordRows)
        assertEquals(FontStyle.Modern, settings.fontStyle)
        assertEquals(SongColumns.One, settings.songColumns)
        assertEquals(false, settings.compactSpacing)
        assertEquals(false, settings.fitSongOnPage)
        assertEquals(PageTurnerMode.Autoscroll, settings.pageTurnerMode)
        assertEquals(AutoscrollMode.Timed, settings.autoscrollMode)
        assertEquals(0.5f, settings.autoscrollButtonOpacity)
        assertEquals(ImmersiveMode.WhileAutoscrolling, settings.immersiveMode)
        assertEquals(true, settings.volumeKeysSetSpeed)
        assertEquals(false, settings.volumeKeysTipShown)
        assertEquals(false, settings.importTabFormatsDismissed)
        assertEquals(false, settings.tabGuideCardDismissed)

        assertEquals(null, settings.tunerTuningId)
        assertEquals(TunerMode.Auto, settings.tunerMode)
        assertEquals(Note.DEFAULT_A4_HZ, settings.tunerA4Hz, 0.0)
        assertEquals(true, settings.tunerHaptics)
        assertEquals(emptyList<Any>(), settings.customTunings)
    }

    @Test
    fun storedValuesAreRead() {
        val settings = Settings.fromPreferences(mapOf(
            Preference.FAVORITES_SORT to "ArtistName",
            Preference.AUTOSCROLL_DELAY to "0.8",
            Preference.INSTRUMENT to "Ukulele",
            Preference.USE_FLATS to "true",
            Preference.CHORD_NOTATION to "Solfege",
            Preference.APP_THEME to "ForceDark",
            Preference.PIN_CHORDS to "true",
            Preference.PIN_CHORDS_LANDSCAPE to "false",
            Preference.PINNED_CHORD_COLUMNS to "3",
            Preference.PINNED_CHORD_ROWS to "2",
            Preference.SONG_COLUMNS to "Auto",
            Preference.COMPACT_SPACING to "true",
            Preference.FIT_SONG_ON_PAGE to "true",
            Preference.PAGE_TURNER_MODE to "PageDown",
            Preference.AUTOSCROLL_MODE to "FollowChords",
            Preference.AUTOSCROLL_BUTTON_OPACITY to "0.0",
            Preference.IMMERSIVE_MODE to "Always",
            Preference.VOLUME_KEYS_SET_SPEED to "false",
            Preference.VOLUME_KEYS_TIP_SHOWN to "true",
            Preference.IMPORT_TAB_FORMATS_DISMISSED to "true",
            Preference.TAB_GUIDE_CARD_DISMISSED to "true",
            Preference.SAVED_APPLE_TVS to """[{"id":"apple-tv","name":"Den","added":"later"}]""",
            Preference.TUNER_TUNING_ID to "drop-d",
            Preference.TUNER_A4 to "432.0",
            Preference.TUNER_HAPTICS to "false",
            Preference.TUNER_CUSTOM_TUNINGS to """[{"id":"c1","instrument":"Guitar","name":"Open G","strings":[38,43,50,55,59,62]}]""",
        ))

        assertEquals(SortBy.ArtistName, settings.favoritesSort)
        assertEquals(0.8f, settings.autoscrollSpeed)
        assertEquals(Instrument.Ukulele, settings.instrument)
        assertEquals(true, settings.useFlats)
        assertEquals(ChordNotation.Solfege, settings.chordNotation)
        assertEquals(ThemeSelection.ForceDark, settings.appTheme)
        assertEquals(true, settings.pinChords)
        assertEquals(false, settings.pinChordsInLandscape)
        assertEquals(3, settings.pinnedChordColumns)
        assertEquals(2, settings.pinnedChordRows)
        assertEquals(SongColumns.Auto, settings.songColumns)
        assertEquals(true, settings.compactSpacing)
        assertEquals(true, settings.fitSongOnPage)
        assertEquals(PageTurnerMode.PageDown, settings.pageTurnerMode)
        assertEquals(AutoscrollMode.FollowChords, settings.autoscrollMode)
        assertEquals(0f, settings.autoscrollButtonOpacity)
        assertEquals(ImmersiveMode.Always, settings.immersiveMode)
        assertEquals(false, settings.volumeKeysSetSpeed)
        assertEquals(true, settings.volumeKeysTipShown)
        assertEquals(true, settings.importTabFormatsDismissed)
        assertEquals(true, settings.tabGuideCardDismissed)
        assertEquals(listOf(SavedTv("apple-tv", "Den")), settings.savedAppleTvs)
        assertEquals("drop-d", settings.tunerTuningId)
        assertEquals(432.0, settings.tunerA4Hz, 0.0)
        assertEquals(false, settings.tunerHaptics)
        assertEquals(listOf("Open G"), settings.customTunings.map { it.customName })
        assertEquals(TunerInstrument.Guitar, settings.customTunings.single().instrument)
    }

    @Test
    fun unreadableValuesFallBackToTheDefaults() {
        // e.g. a value written by a newer version, or an option that was renamed
        val settings = Settings.fromPreferences(mapOf(
            Preference.INSTRUMENT to "Kazoo",
            Preference.USE_FLATS to "yes",
            Preference.CHORD_NOTATION to "Klingon",
            Preference.AUTOSCROLL_DELAY to "fast",
            Preference.APP_THEME to "",
            Preference.TUNER_CUSTOM_TUNINGS to "not json",
            Preference.TUNER_FAVORITE_TUNINGS to "not json",
            Preference.CHORD_TUNINGS to "not json",
            Preference.CHORD_FOLLOW_CALIBRATION to "not json",
        ))

        assertEquals(Instrument.Guitar, settings.instrument)
        assertEquals(false, settings.useFlats)
        assertEquals(ChordNotation.English, settings.chordNotation)
        assertEquals(0.5f, settings.autoscrollSpeed)
        assertEquals(ThemeSelection.System, settings.appTheme)
        assertEquals(emptyList<Any>(), settings.customTunings)
        assertEquals(emptyList<Any>(), settings.favoriteTuningIds)
        assertEquals(emptyMap<Instrument, String>(), settings.chordTunings)
        assertEquals(ChordFollowCalibration.DEFAULT, settings.chordFollowCalibration)
    }

    @Test
    fun aChordFollowCalibrationIsReadBackKeepingWhatItKnows() {
        // a newer version may have added fields this one doesn't know
        val stored = """{"maxFlatness":0.5,"fifthAboveWeight":0.4,"someFutureField":3}"""
        val settings = Settings.fromPreferences(mapOf(Preference.CHORD_FOLLOW_CALIBRATION to stored))
        assertEquals(ChordFollowCalibration(maxFlatness = 0.5, fifthAboveWeight = 0.4), settings.chordFollowCalibration)
    }

    @Test
    fun chordTuningsKeepOnlyKnownInstrumentsAndTunings() {
        val settings = Settings.fromPreferences(mapOf(
            Preference.CHORD_TUNINGS to """{"Guitar":"D A D G A D","Ukulele":"A D F# B","Kazoo":"C"}""",
        ))

        assertEquals(mapOf(Instrument.Guitar to "D A D G A D"), settings.chordTunings)
        assertEquals("D A D G A D", settings.chordTuning(Instrument.Guitar, isPlus = true)?.notes)
        // a Pro tuning falls back to standard without Pro
        assertEquals("E A D G B E", settings.chordTuning(Instrument.Guitar, isPlus = false)?.notes)
        assertEquals("G C E A", settings.chordTuning(Instrument.Ukulele, isPlus = true)?.notes)
        assertEquals(null, settings.chordTuning(Instrument.Piano, isPlus = true))
    }

    @Test
    fun sevenStringGuitarIsReadBack() {
        // SettingsRepository.setInstrument stores the enum's name
        val settings = Settings.fromPreferences(mapOf(Preference.INSTRUMENT to Instrument.SevenStringGuitar.name))

        assertEquals(Instrument.SevenStringGuitar, settings.instrument)
        assertEquals("B E A D G B E", settings.chordTuning(Instrument.SevenStringGuitar, isPlus = true)?.notes)
    }

    @Test
    fun theTunerReferencePitchStaysInRange() {
        assertEquals(Note.MAX_A4_HZ, Settings.fromPreferences(mapOf(Preference.TUNER_A4 to "1000")).tunerA4Hz, 0.0)
        assertEquals(Note.MIN_A4_HZ, Settings.fromPreferences(mapOf(Preference.TUNER_A4 to "1")).tunerA4Hz, 0.0)
    }

    @Test
    fun theAutoscrollButtonOpacityStaysInRange() {
        assertEquals(1f, Settings.fromPreferences(mapOf(Preference.AUTOSCROLL_BUTTON_OPACITY to "3")).autoscrollButtonOpacity)
        assertEquals(0f, Settings.fromPreferences(mapOf(Preference.AUTOSCROLL_BUTTON_OPACITY to "-1")).autoscrollButtonOpacity)
        assertEquals(0.5f, Settings.fromPreferences(mapOf(Preference.AUTOSCROLL_BUTTON_OPACITY to "NaN")).autoscrollButtonOpacity)
    }

    @Test
    fun immersiveModeChosenWhenItWasOnOrOffIsKept() {
        assertEquals(ImmersiveMode.Always, Settings.fromPreferences(mapOf(Preference.IMMERSIVE_MODE to "true")).immersiveMode)
        assertEquals(ImmersiveMode.Off, Settings.fromPreferences(mapOf(Preference.IMMERSIVE_MODE to "false")).immersiveMode)
        for (mode in ImmersiveMode.entries) {
            assertEquals(mode, Settings.fromPreferences(mapOf(Preference.IMMERSIVE_MODE to mode.name)).immersiveMode)
        }
        assertEquals(ImmersiveMode.WhileAutoscrolling, Settings.fromPreferences(mapOf(Preference.IMMERSIVE_MODE to "later")).immersiveMode)
    }

    @Test
    fun theBarsAreHiddenAsImmersiveModeSays() {
        assertEquals(listOf(false, false, true), ImmersiveMode.entries.map { it.hidesBars(autoscrolling = false) })
        assertEquals(listOf(false, true, true), ImmersiveMode.entries.map { it.hidesBars(autoscrolling = true) })
    }

    @Test
    fun theAutoscrollButtonOpacityAndAlwaysHidingTheSystemBarsOnlyApplyWithPro() {
        val chosen = Settings(autoscrollButtonOpacity = 0.2f, immersiveMode = ImmersiveMode.Always)
        assertEquals(0.2f, chosen.autoscrollButtonOpacity(isPlus = true))
        assertEquals(ImmersiveMode.Always, chosen.immersiveMode(isPlus = true))
        assertEquals(0.5f, chosen.autoscrollButtonOpacity(isPlus = false))
        assertEquals(ImmersiveMode.WhileAutoscrolling, chosen.immersiveMode(isPlus = false))
        assertEquals(ImmersiveMode.Off, Settings(immersiveMode = ImmersiveMode.Off).immersiveMode(isPlus = false))
    }

    @Test
    fun chordsAreShownAsWrittenByDefault() {
        val settings = Settings.fromPreferences(emptyMap())
        assertEquals(ChordProfile.ORIGINAL_LEVEL, settings.chordSimplifyLevel)
        assertEquals(false, settings.chordSimplifyCustom)
        assertEquals(ChordCustomization(), settings.chordCustomization)
        assertEquals(null, settings.chordProfile(isPlus = true))
    }

    @Test
    fun chordSimplifySettingsAreRead() {
        val settings = Settings.fromPreferences(mapOf(
            Preference.CHORD_SIMPLIFY_LEVEL to "1",
            Preference.CHORD_SIMPLIFY_CUSTOM to "true",
            Preference.CHORD_SIMPLIFY_CUSTOMIZATION to """{"added":["DOM7"],"keepRepeats":true}""",
        ))
        assertEquals(1, settings.chordSimplifyLevel)
        assertEquals(ChordCustomization(added = setOf(ChordQuality.DOM7), keepRepeats = true), settings.chordCustomization)
        assertEquals(ChordCustomization(added = setOf(ChordQuality.DOM7), keepRepeats = true).applyTo(ChordProfile.forLevel(1)), settings.chordProfile(isPlus = true))
        // without Pro, only the level applies
        assertEquals(ChordProfile.forLevel(1), settings.chordProfile(isPlus = false))
    }

    @Test
    fun unreadableChordSimplifySettingsFallBackToTheDefaults() {
        val settings = Settings.fromPreferences(mapOf(
            Preference.CHORD_SIMPLIFY_LEVEL to "9",
            Preference.CHORD_SIMPLIFY_CUSTOMIZATION to """{"added":["NOT_A_CHORD"]}""",
        ))
        assertEquals(ChordProfile.ORIGINAL_LEVEL, settings.chordSimplifyLevel)
        assertEquals(ChordCustomization(), settings.chordCustomization)
    }
}
