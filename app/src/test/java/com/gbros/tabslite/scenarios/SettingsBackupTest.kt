package com.gbros.tabslite.scenarios

import com.gbros.tabslite.Edition
import com.gbros.tabslite.audio.ChordFollowCalibration
import com.gbros.tabslite.data.AutoscrollMode
import com.gbros.tabslite.data.FontStyle
import com.gbros.tabslite.data.ImmersiveMode
import com.gbros.tabslite.data.PageTurnerMode
import com.gbros.tabslite.data.Settings
import com.gbros.tabslite.data.ThemeSelection
import com.gbros.tabslite.data.chord.ChordCustomization
import com.gbros.tabslite.data.chord.ChordNotation
import com.gbros.tabslite.data.chord.ChordQuality
import com.gbros.tabslite.data.chord.ChordTuning
import com.gbros.tabslite.data.chord.Instrument
import com.gbros.tabslite.data.tab.TabSettings
import com.gbros.tabslite.data.tab.TabType
import com.gbros.tabslite.data.tuner.TunerInstrument
import com.gbros.tabslite.data.tuner.TunerMode
import com.gbros.tabslite.data.tuner.Tuning
import com.gbros.tabslite.testing.TestApp
import com.gbros.tabslite.testing.TestHomeScreen
import com.gbros.tabslite.ui.common.Message
import com.gbros.tabslite.ui.common.PlaylistsSortBy
import com.gbros.tabslite.ui.common.SortBy
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.Description
import org.junit.runner.RunWith
import org.junit.runners.model.Statement
import org.robolectric.RobolectricTestRunner

/** Backing up the settings with the playlists, and restoring them, on the same or another device */
@RunWith(RobolectricTestRunner::class)
class SettingsBackupTest {
    /** Runs [block] on a freshly installed app, after any before it are closed, as only one can have the main dispatcher */
    private fun <T : Any> onNewDevice(edition: Edition = Edition.FULL, block: TestApp.() -> T): T {
        lateinit var result: T
        val app = TestApp(edition)
        val statement = object : Statement() {
            override fun evaluate() {
                result = app.block()
            }
        }
        app.apply(statement, Description.EMPTY).evaluate()
        return result
    }

    /** A tuning the user made */
    private val myTuning = Tuning("custom_1", TunerInstrument.Guitar, listOf(38, 45, 50, 55, 59, 62), isPlus = true, customName = "Mine")

    /** The settings now, except that Recently played was added, which every start does and no backup has */
    private fun TestApp.savedSettings(): Settings {
        settle()
        return runBlocking { settings.current() }.copy(recentlyPlayedAdded = false)
    }

    /** Changes every setting that goes in backups from its default */
    private fun TestApp.changeEverySetting() = runBlocking {
        with(settings) {
            setAppTheme(ThemeSelection.ForceDark)
            setFontStyle(FontStyle.Mono)
            setCompactSpacing(true)
            setFitSongOnPage(true)
            setFavoritesSort(SortBy.ArtistName)
            setPopularSort(SortBy.Name)
            setPlaylistSort(PlaylistsSortBy.DateModified)
            setSearchTabTypes(setOf(TabType.Chords, TabType.Bass))
            setInstrument(Instrument.TenorBanjo)
            setChordTuning(ChordTuning.find(Instrument.Guitar, "D A D G A D")!!)
            setChordNotation(ChordNotation.German)
            setUseFlats(true)
            setChordSimplify(2, ChordCustomization(added = setOf(ChordQuality.HALF_DIM), removed = setOf(ChordQuality.SUS4), keepBass = true))
            setChordSimplifyCustom(true)
            setPinChords(true)
            setPinChordsInLandscape(false)
            setPinnedChordRows(3)
            setPinnedChordColumns(2)
            setAutoscrollSpeed(0.7f)
            setAutoscrollMode(AutoscrollMode.FollowChords)
            setAutoscrollButtonOpacity(0.2f)
            setImmersiveMode(ImmersiveMode.Always)
            setVolumeKeysSetSpeed(false)
            setPageTurnerMode(PageTurnerMode.LineDown)
            setCustomTunings(listOf(myTuning))
            setTunerTuningId(myTuning.id)
            setFavoriteTuningIds(listOf("guitar12_standard", myTuning.id, "guitar_standard"))
            setTunerMode(TunerMode.Chromatic)
            setTunerA4Hz(432.0)
            setTunerHaptics(false)
        }
    }

    /** A backup of this device, with its settings */
    private fun TestApp.backup(): String {
        val home = newHome()
        val file = home.exportPlaylists(includeSettings = true)
        settle()
        assertEquals(Message.PlaylistExportSuccess, home.state.shown().userMessage?.message)
        return documents.text(file).orEmpty()
    }

    /** Imports [backup], restoring its settings if [restore] */
    private fun TestApp.import(backup: String, restore: Boolean = true): TestHomeScreen {
        val home = newHome()
        home.importPlaylists(backup)
        assertTrue("it should ask about the settings", home.state.shown().askToRestoreSettings)
        home.answerRestoreSettings(restore)
        assertFalse(home.state.shown().askToRestoreSettings)
        return home
    }

    /** A backup with only these [settings], as JSON members */
    private fun backupWith(settings: String) = """{"formatVersion":1,"playlists":[],"settings":{$settings}}"""

    @Test
    fun everySettingIsRestoredOnAnotherDevice() {
        val (backup, expected) = onNewDevice {
            changeEverySetting()
            backup() to savedSettings()
        }

        onNewDevice {
            signInWithPro("player")
            val home = import(backup)

            assertEquals(Message.PlaylistImportSuccess, home.state.shown().userMessage?.message)
            assertEquals(expected, savedSettings())
        }
    }

    @Test
    fun favoritesSortedByTheirPlaysAreInBackupsAndPopularCantBe() {
        for ((sortBy, name) in listOf(SortBy.NotPlayedRecently to "notPlayedRecently", SortBy.MostPlayed to "mostPlayed")) {
            val backup = onNewDevice {
                runBlocking { settings.setFavoritesSort(sortBy) }
                backup()
            }
            onNewDevice {
                import(backup)
                assertEquals(sortBy, savedSettings().favoritesSort)
            }
            onNewDevice {
                runBlocking { settings.setPopularSort(SortBy.Name) }
                import(backupWith(""""popularSort":"$name""""))
                assertEquals(SortBy.Name, savedSettings().popularSort)
            }
        }
    }

    @Test
    fun defaultsAreRestoredOverWhatTheDeviceHas() {
        val backup = onNewDevice { backup() }

        onNewDevice {
            signInWithPro("player")
            runBlocking {
                settings.setAppTheme(ThemeSelection.ForceLight)
                settings.setChordTuning(ChordTuning.find(Instrument.Ukulele, "D G B E")!!)
            }

            import(backup)

            assertEquals(ThemeSelection.System, savedSettings().appTheme)
            assertEquals(ChordTuning.standard(Instrument.Ukulele), savedSettings().chordTuning(Instrument.Ukulele, isPlus = true))
        }
    }

    @Test
    fun aTabsOwnSettingsAreRestored() {
        val backup = onNewDevice {
            runBlocking {
                tabs.saveFontSize("7567-1", 20f)
                tabs.saveAutoscrollPosition("7567-2", 0.3f)
            }
            backup()
        }

        onNewDevice {
            runBlocking { tabs.saveFontSize("7567-2", 12f) }

            import(backup)

            settle()
            assertEquals(
                listOf(TabSettings("7567-1", fontSizeSp = 20f), TabSettings("7567-2", fontSizeSp = 12f, autoscrollSliderPosition = 0.3f)),
                runBlocking { tabs.allTabSettings() },
            )
        }
    }

    @Test
    fun aBackupWithoutSettingsHasNoneAndDoesntAsk() {
        val backup = onNewDevice {
            runBlocking { settings.setAppTheme(ThemeSelection.ForceDark) }
            newHome().createPlaylist("Gig")
            settle()
            val file = newHome().exportPlaylists(includeSettings = false)
            settle()
            documents.text(file).orEmpty()
        }
        assertEquals(setOf("formatVersion", "playlists"), Json.parseToJsonElement(backup).jsonObject.keys)

        onNewDevice {
            val home = newHome()
            home.importPlaylists(backup)

            assertFalse(home.state.shown().askToRestoreSettings)
            assertEquals(Message.PlaylistImportSuccess, home.state.shown().userMessage?.message)
            assertEquals(Settings(), savedSettings())
        }
    }

    @Test
    fun decliningTheSettingsStillImportsThePlaylists() {
        val backup = onNewDevice {
            newHome().createPlaylist("Gig")
            runBlocking { settings.setAppTheme(ThemeSelection.ForceDark) }
            settle()
            backup()
        }

        onNewDevice {
            val home = import(backup, restore = false)

            assertEquals(Message.PlaylistImportSuccess, home.state.shown().userMessage?.message)
            assertEquals(listOf("Gig"), home.state.shown().playlists.map { it.title })
            assertEquals(Settings(), savedSettings())
        }
    }

    @Test
    fun decliningTheSettingsOfABackupWithNothingElseSaysSo() = onNewDevice {
        val home = import(backupWith(""""theme":"dark""""), restore = false)
        assertEquals(Message.PlaylistImportNothingFound, home.state.shown().userMessage?.message)
        assertEquals(ThemeSelection.System, savedSettings().appTheme)
    }

    @Test
    fun closingTheQuestionImportsNothing() = onNewDevice {
        val home = newHome()
        home.importPlaylists(backupWith(""""theme":"dark""""))
        settle()

        home.cancelImport()

        assertFalse(home.state.shown().askToRestoreSettings)
        assertNull(home.state.shown().userMessage)
        assertEquals(Settings(), savedSettings())
    }

    @Test
    fun invalidAndUnknownValuesAreSkippedAndTheRestRestored() = onNewDevice {
        signInWithPro("player")
        runBlocking { settings.setTunerMode(TunerMode.Manual) }
        val home = import(
            backupWith(
                """
                "theme":"hologram","fontStyle":3,"favoritesSort":null,"autoscrollSpeed":7,"autoscrollButtonOpacity":"NaN","tunerA4":20,
                "pinnedChordRows":0,"useFlats":[true],"instrument":{"name":"guitar"},"tunerTuning":"nope","chordSimplify":{"level":"none"},
                "searchTabTypes":["bass","kazoo"],"chordTunings":{"guitar":"A A A A A A","ukulele":"D G B E","kazoo":"C"},
                "customTunings":[{"id":"custom_2","instrument":"kazoo","name":"K","strings":[60]},{"id":"guitar_standard","instrument":"guitar","name":"Hides","strings":[60]},
                {"id":"custom_3","instrument":"guitar","name":"Low","strings":[1]},{"id":"custom_4","instrument":"ukulele","name":"Good","strings":[60,64]}],
                "tabs":{"7567-1":{"textSize":900,"autoscrollSpeed":0.4},"7567-2":5},
                "fromTheFuture":{"a":1},"chordNotation":"solfege"
                """
            )
        )

        assertEquals(Message.PlaylistImportSuccess, home.state.shown().userMessage?.message)
        assertEquals(
            Settings(
                tunerMode = TunerMode.Manual,
                searchTabTypes = setOf(TabType.Bass),
                chordTunings = mapOf(Instrument.Ukulele to "D G B E"),
                customTunings = listOf(Tuning("custom_4", TunerInstrument.Ukulele, listOf(60, 64), isPlus = true, customName = "Good")),
                chordNotation = ChordNotation.Solfege,
            ),
            savedSettings(),
        )
        assertEquals(listOf(TabSettings("7567-1", autoscrollSliderPosition = 0.4f)), runBlocking { tabs.allTabSettings() })
    }

    @Test
    fun withoutProOrAnAccountTheSettingsThatNeedThemAreLeftOut() {
        val (backup, original) = onNewDevice {
            changeEverySetting()
            backup() to savedSettings()
        }

        onNewDevice {
            val home = import(backup)

            assertEquals(Message.BackupSettingsNeedPro, home.state.shown().userMessage?.message)
            val defaults = Settings()
            assertEquals(
                original.copy(
                    instrument = defaults.instrument,
                    chordTunings = savedSettings().chordTunings,
                    chordSimplifyCustom = false,
                    chordCustomization = ChordCustomization(),
                    autoscrollMode = defaults.autoscrollMode,
                    autoscrollButtonOpacity = defaults.autoscrollButtonOpacity,
                    immersiveMode = defaults.immersiveMode,
                    pageTurnerMode = defaults.pageTurnerMode,
                    customTunings = emptyList(),
                    tunerTuningId = null,
                    favoriteTuningIds = listOf("guitar12_standard", "guitar_standard"),
                    tunerA4Hz = defaults.tunerA4Hz,
                ),
                savedSettings(),
            )
            assertEquals(ChordTuning.standard(Instrument.Guitar), savedSettings().chordTuning(Instrument.Guitar, isPlus = true))
        }
    }

    @Test
    fun immersiveModeIsReadFromOldAndNewBackups() {
        for (mode in ImmersiveMode.entries) {
            val backup = onNewDevice {
                runBlocking { settings.setImmersiveMode(mode) }
                backup()
            }
            onNewDevice {
                signInWithPro("player")
                import(backup)
                assertEquals(mode, savedSettings().immersiveMode)
            }
        }
        // up to 5.2.0 it was on or off
        for ((value, mode) in listOf("true" to ImmersiveMode.Always, "false" to ImmersiveMode.Off)) onNewDevice {
            signInWithPro("player")
            import(backupWith(""""immersiveMode":$value"""))
            assertEquals(mode, savedSettings().immersiveMode)
        }
    }

    @Test
    fun aFreeUsersOwnBackupNeedsNoPro() {
        val backup = onNewDevice { backup() }
        onNewDevice {
            assertEquals(Message.PlaylistImportSuccess, import(backup).state.shown().userMessage?.message)
        }
    }

    @Test
    fun theFreeSoftwareEditionDoesntMentionPro() {
        val backup = onNewDevice {
            changeEverySetting()
            backup()
        }
        onNewDevice(Edition.FOSS) {
            assertEquals(Message.PlaylistImportSuccess, import(backup).state.shown().userMessage?.message)
            assertEquals(ThemeSelection.ForceDark, savedSettings().appTheme)
            assertEquals(PageTurnerMode.Autoscroll, savedSettings().pageTurnerMode)
        }
    }

    @Test
    fun customTuningsAreAddedToTheDevicesOwn() = onNewDevice {
        signInWithPro("player")
        val own = myTuning.copy(id = "custom_own", customName = "Own")
        runBlocking { settings.setCustomTunings(listOf(own, myTuning.copy(customName = "Old name"))) }

        import(backupWith(""""customTunings":[{"id":"custom_1","instrument":"guitar","name":"Mine","strings":[38,45,50,55,59,62]}]"""))

        assertEquals(listOf(own, myTuning), savedSettings().customTunings)
    }

    @Test
    fun favoriteTuningsAreAddedToTheDevicesOwn() = onNewDevice {
        runBlocking { settings.setFavoriteTuningIds(listOf("bass_standard", "guitar_standard")) }

        import(backupWith(""""favoriteTunings":["guitar_standard","guitar12_standard","custom_gone",5]"""))

        assertEquals(listOf("bass_standard", "guitar_standard", "guitar12_standard"), savedSettings().favoriteTuningIds)
    }

    @Test
    fun nothingAboutTheAccountOrThisDeviceIsInABackup() = onNewDevice {
        signInAsAdmin("secret-uid")
        runBlocking { settings.setChordFollowCalibration(ChordFollowCalibration.DEFAULT) }
        settle()

        val backup = backup()

        assertFalse(backup, backup.contains("secret-uid") || backup.contains("@"))
        assertFalse(backup, backup.contains("admin", ignoreCase = true) || backup.contains("calibration", ignoreCase = true))
    }

    @Test
    fun aBackupFromANewerVersionSaysSo() = onNewDevice {
        val home = newHome()
        home.importPlaylists("""{"formatVersion":2,"playlists":[],"settings":{"theme":"dark"}}""")
        assertEquals(Message.BackupNewerVersion, home.state.shown().userMessage?.message)
        assertEquals(Settings(), savedSettings())
    }
}
