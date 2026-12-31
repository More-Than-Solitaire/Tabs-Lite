package com.gbros.tabslite.data

import com.gbros.tabslite.data.chord.ChordProfile
import org.junit.Assert.assertEquals
import org.junit.Test
import java.lang.reflect.Modifier

/** Checks that every setting is either in backup files or left out on purpose; on the JVM, to list the settings by reflection */
class PortableSettingsTest {
    /** The fields of [Settings] that backups have, with their names there, which must never change */
    private val portable = mapOf(
        "appTheme" to "theme",
        "fontStyle" to "fontStyle",
        "songColumns" to "songColumns",
        "compactSpacing" to "compactSpacing",
        "fitSongOnPage" to "fitSongOnPage",
        "tabViewMode" to "tabViewMode",
        "favoritesSort" to "favoritesSort",
        "popularSort" to "popularSort",
        "playlistSort" to "playlistSort",
        "searchTabTypes" to "searchTabTypes",
        "instrument" to "instrument",
        "chordTunings" to "chordTunings",
        "chordNotation" to "chordNotation",
        "useFlats" to "useFlats",
        "chordSimplifyLevel" to "chordSimplify",
        "chordSimplifyCustom" to "chordSimplify",
        "chordCustomization" to "chordSimplify",
        "pinChords" to "pinChords",
        "pinChordsInLandscape" to "pinChordsInLandscape",
        "pinnedChordRows" to "pinnedChordRows",
        "pinnedChordColumns" to "pinnedChordColumns",
        "autoscrollSpeed" to "autoscrollSpeed",
        "autoscrollMode" to "autoscrollMode",
        "autoscrollButtonOpacity" to "autoscrollButtonOpacity",
        "immersiveMode" to "immersiveMode",
        "volumeKeysSetSpeed" to "volumeKeysSetSpeed",
        "pageTurnerMode" to "pageTurner",
        "keepPlayHistory" to "keepPlayHistory",
        "customTunings" to "customTunings",
        "tunerTuningId" to "tunerTuning",
        "favoriteTuningIds" to "favoriteTunings",
        "tunerMode" to "tunerMode",
        "tunerA4Hz" to "tunerA4",
        "tunerHaptics" to "tunerHaptics",
    )

    /** The fields of [Settings] left out: about this device, hints already shown, or the account (`BACKUP_FORMAT.md`) */
    private val leftOut = setOf(
        "chordFollowCalibration", "savedAppleTvs",
        "volumeKeysTipShown", "chordFollowTapTipShown", "importTabFormatsDismissed", "tabGuideCardDismissed", "recentlyPlayedAdded", "savedSearchesExplained", "savesNotesOnDevice",
        "adminMode", "reviewNotifications",
    )

    @Test
    fun everySettingIsInBackupsOrLeftOutOnPurpose() {
        val fields = Settings::class.java.declaredFields.filter { !Modifier.isStatic(it.modifiers) && !it.isSynthetic }.map { it.name }.toSet()
        assertEquals(fields, portable.keys + leftOut)
        assertEquals(portable.values.toSet(), PortableSettings.ALL.map { it.name }.toSet())
    }

    @Test
    fun everySimplifyLevelHasAName() {
        assertEquals(ChordProfile.ORIGINAL_LEVEL + 1, PortableSettings.SIMPLIFY_LEVELS.size)
    }
}
