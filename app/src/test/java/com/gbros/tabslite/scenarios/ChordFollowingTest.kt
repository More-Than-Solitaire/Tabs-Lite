package com.gbros.tabslite.scenarios

import com.gbros.tabslite.audio.ChordFollowCalibration
import com.gbros.tabslite.audio.ChordFollowRecording
import com.gbros.tabslite.audio.ChordFollowTab
import com.gbros.tabslite.ui.tab.SignInReason
import com.gbros.tabslite.data.AutoscrollMode
import com.gbros.tabslite.testing.TestApp
import com.gbros.tabslite.testing.TestTabScreen
import com.gbros.tabslite.ui.common.Message
import com.gbros.tabslite.ui.common.UserMessage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Autoscroll that follows the chords heard through the microphone instead of a timer. */
@RunWith(RobolectricTestRunner::class)
class ChordFollowingTest {
    /** The freshly installed app this test runs on. */
    @get:Rule
    val app = TestApp()

    /** Chord following is a beta for signed-in users */
    @Before
    fun signInToFollowChords() = app.signIn("player")

    /** Tab content with four chords, enough for autoscroll to follow. */
    private val chordTab = "[Verse]\n[tab]{ch:C}Hey there {ch:G}Delilah[/tab]\n[tab]{ch:Am}What's it {ch:F}like[/tab]"

    /** Tab content with eight chords, enough to calibrate on */
    private val longChordTab = "[Verse]\n{ch:C} {ch:G} {ch:Am} {ch:F}\n{ch:C} {ch:G} {ch:F} {ch:C}"

    /** Opens [content] following its chords, listening */
    private fun TestApp.followChordsIn(content: String) =
        newTabScreen(backend.addTab(songName = "Hey There Delilah", artistName = "Plain White T's", content = content).tabId).also {
            it.onAutoscrollModeChange(AutoscrollMode.FollowChords)
            settle()
            it.onAutoscrollButtonClick()
            it.startListening()
            settle()
        }

    @Test
    fun autoscrollStartsTimed() = app.scenario {
        val tab = newTabScreen(backend.addTab(songName = "Hey There Delilah", artistName = "Plain White T's", content = chordTab).tabId)
        assertEquals(AutoscrollMode.Timed, tab.state.shown().autoscroll.mode)
        assertEquals(true, tab.state.shown().autoscroll.canFollowChords)
        assertEquals(listOf("C", "G", "Am", "F"), tab.state.shown().chordSequence.events.map { it.name })
    }

    @Test
    fun choosingToFollowChordsIsRememberedForEveryTab() = app.scenario {
        val tab = newTabScreen(backend.addTab(songName = "Hey There Delilah", artistName = "Plain White T's", content = chordTab).tabId)
        tab.onAutoscrollModeChange(AutoscrollMode.FollowChords)
        settle()
        assertEquals(AutoscrollMode.FollowChords, tab.state.shown().autoscroll.mode)

        val otherTab = newTabScreen(backend.addTab(songName = "Creep", artistName = "Radiohead", content = chordTab).tabId)
        assertEquals(AutoscrollMode.FollowChords, otherTab.state.shown().autoscroll.mode)
        assertEquals(AutoscrollMode.FollowChords, newAdvancedSettings().state.shown().autoscrollMode)
    }

    @Test
    fun followingListensOnlyWhilePlaying() = app.scenario {
        val tab = newTabScreen(backend.addTab(songName = "Hey There Delilah", artistName = "Plain White T's", content = chordTab).tabId)
        tab.onAutoscrollModeChange(AutoscrollMode.FollowChords)
        settle()
        assertEquals(false, tab.state.shown().wantsMicrophone)
        tab.onAutoscrollButtonClick()
        settle()
        assertEquals(true, tab.state.shown().wantsMicrophone)
        // not listening yet, so nothing is highlighted
        assertNull(tab.state.shown().currentChord)
        tab.onAutoscrollButtonClick()
        settle()
        assertEquals(false, tab.state.shown().wantsMicrophone)
    }

    @Test
    fun refusingTheMicrophoneFallsBackToTimedScrolling() = app.scenario {
        val tab = newTabScreen(backend.addTab(songName = "Hey There Delilah", artistName = "Plain White T's", content = chordTab).tabId)
        tab.onAutoscrollModeChange(AutoscrollMode.FollowChords)
        settle()
        tab.onAutoscrollButtonClick()
        tab.answerMicrophoneRequest(allow = false)
        settle()
        assertEquals(AutoscrollMode.Timed, tab.state.shown().autoscroll.mode)
        assertEquals(false, tab.state.shown().wantsMicrophone)
        assertEquals(true, tab.state.shown().userMessage != null)

        // picking it again tries again
        tab.onAutoscrollModeChange(AutoscrollMode.FollowChords)
        settle()
        assertEquals(AutoscrollMode.FollowChords, tab.state.shown().autoscroll.mode)
    }

    @Test
    fun tabsWithoutEnoughChordsCannotBeFollowed() = app.scenario {
        newAdvancedSettings().chooseAutoscrollMode(AutoscrollMode.FollowChords)
        settle()
        val bassTab = newTabScreen(backend.addTab(songName = "Seven Nation Army", artistName = "The White Stripes", content = "[tab]G|-----------|\nD|-7-7-10-7-5-3-2-|[/tab]").tabId)
        assertEquals(false, bassTab.state.shown().autoscroll.canFollowChords)
        assertEquals(AutoscrollMode.Timed, bassTab.state.shown().autoscroll.mode)
    }

    @Test
    fun offersToCalibrateWhenItCantTellWhereThePlayerIs() = app.scenario {
        val tab = followChordsIn(chordTab)
        assertNull(tab.state.shown().userMessage)
        microphone.hearNoise(40.0)
        settle()
        val message = tab.state.shown().userMessage
        assertEquals(Message.ChordFollowStruggling, message?.message)
        assertEquals(UserMessage.Action.CalibrateChordFollowing, message?.action)

        // only once per screen
        tab.onUserMessageShown()
        microphone.hearNoise(40.0)
        settle()
        assertNull(tab.state.shown().userMessage)
    }

    @Test
    fun calibratingShowsTheChordThePlayerSaysTheyreOn() = app.scenario {
        val tab = followChordsIn(longChordTab)
        tab.onUserMessageAction(UserMessage.Action.CalibrateChordFollowing)
        settle()
        assertEquals(0, tab.state.shown().calibration?.eventIndex)
        assertEquals("C", tab.state.shown().currentChord?.name)
        assertEquals("C", tab.state.shown().calibration?.chord)
        assertEquals("G", tab.state.shown().calibration?.nextChord)
        assertEquals(true, tab.state.shown().wantsMicrophone)

        tab.onCalibrationNext()
        tab.onCalibrationNext()
        assertEquals(2, tab.state.shown().calibration?.chordChanges)
        assertEquals("Am", tab.state.shown().currentChord?.name)
        assertEquals(false, tab.state.shown().calibration?.canFinish)

        // tapping a chord in the tab says that's where they are
        tab.onFollowPositionSet(5)
        assertEquals("G", tab.state.shown().currentChord?.name)

        tab.onCalibrationCancel()
        settle()
        assertNull(tab.state.shown().calibration)
        assertEquals(true, tab.state.shown().wantsMicrophone)
        assertTrue(backend.chordFollowCalibrations.isEmpty())
    }

    @Test
    fun aPositionSetAsFollowingStartsIsKept() = app.scenario {
        val tab = followChordsIn(longChordTab)
        tab.stopListening()
        tab.startListening()
        // before it has read the settings, as the screen does once it knows which chords are visible
        tab.onFollowPositionSet(5)
        settle()
        assertEquals("G", tab.state.shown().currentChord?.name)
    }

    @Test
    fun transposingWhileFollowingListensForTheNewChords() = app.scenario {
        val tab = followChordsIn(longChordTab)
        val opened = microphone.timesOpened

        tab.onTransposeUpClick()
        settle()

        assertEquals(opened + 1, microphone.timesOpened)
        microphone.hearNoise(40.0)
        settle()
        tab.stopListening()
        settle()
        assertEquals(1, backend.chordFollowSessions.last().tab?.transpose)
    }

    @Test
    fun transposingWhilePausedDoesntListen() = app.scenario {
        val tab = followChordsIn(longChordTab)
        tab.stopListening()
        val opened = microphone.timesOpened

        tab.onTransposeUpClick()
        settle()

        assertEquals(opened, microphone.timesOpened)
    }

    @Test
    fun tappingAChordWhileFollowingFollowsFromItAndSaysOnceThatALongPressOpensItsChart() = app.scenario {
        val tab = followChordsIn(longChordTab)
        tab.tapFollowedChord(5)
        settle()
        assertEquals("G", tab.state.shown().currentChord?.name)
        assertNull("a tap doesn't open the chord's chart while following", tab.state.shown().chordDetails)
        assertEquals(Message.ChordFollowTapTip, tab.state.shown().userMessage?.message)
        tab.onUserMessageShown()

        tab.tapFollowedChord(6)
        settle()
        assertEquals("F", tab.state.shown().currentChord?.name)
        assertNull("the tip is shown once", tab.state.shown().userMessage)

        val otherTab = followChordsIn(longChordTab)
        otherTab.tapFollowedChord(2)
        settle()
        assertNull("not on another tab either", otherTab.state.shown().userMessage)
    }

    @Test
    fun tappingNearAChordOrScrollingShowsNoTip() = app.scenario {
        val tab = followChordsIn(longChordTab)
        tab.tapFollowedChord(3, exact = false)
        tab.onFollowPositionSet(4)
        settle()
        assertEquals("C", tab.state.shown().currentChord?.name)
        assertNull(tab.state.shown().userMessage)
    }

    /** Calibrates [tab] from its first chord with noise for each, tapping Next chord 7 times, and taps Done */
    private fun TestApp.calibrateWithNoise(tab: TestTabScreen) {
        tab.onUserMessageAction(UserMessage.Action.CalibrateChordFollowing)
        settle()
        tab.onFollowPositionSet(0)
        repeat(7) {
            microphone.hearNoise(4.0)
            settle()
            tab.onCalibrationNext()
        }
        tab.onCalibrationDone()
        settle()
    }

    @Test
    fun theMicrophoneStaysOffAfterACalibrationThatEndsWhileTheScreenIsAway() = app.scenario {
        val tab = followChordsIn(longChordTab)
        tab.onUserMessageAction(UserMessage.Action.CalibrateChordFollowing)
        settle()
        tab.onFollowPositionSet(0)
        repeat(7) {
            microphone.hearNoise(4.0)
            settle()
            tab.onCalibrationNext()
        }
        tab.onCalibrationDone()
        tab.stopListening()
        val opened = microphone.timesOpened
        assertNull(tab.state.shown().calibration)
        assertEquals(opened, microphone.timesOpened)

        // the screen comes back
        tab.startListening()
        settle()
        assertEquals(opened + 1, microphone.timesOpened)
    }

    @Test
    fun theMicrophoneFollowsAgainAfterACalibration() = app.scenario {
        val tab = followChordsIn(longChordTab)
        calibrateWithNoise(tab)
        assertNull(tab.state.shown().calibration)
        // to follow, to calibrate, and to follow again
        assertEquals(3, microphone.timesOpened)
    }

    @Test
    fun eachCalibrationIsUploadedWhenSignedIn() = app.scenario {
        val tab = followChordsIn(longChordTab)
        calibrateWithNoise(tab)
        calibrateWithNoise(tab)
        assertEquals(2, backend.chordFollowCalibrations.size)
    }

    @Test
    fun signedOutPlayersCantFollowChords() = app.scenario {
        newAdvancedSettings().chooseAutoscrollMode(AutoscrollMode.FollowChords)
        settle()
        signIn(null)

        val tab = newTabScreen(backend.addTab(songName = "Hey There Delilah", artistName = "Plain White T's", content = chordTab).tabId)
        assertEquals(false, tab.state.shown().autoscroll.canFollowChords)
        assertEquals(AutoscrollMode.Timed, tab.state.shown().autoscroll.mode)
        val settings = newAdvancedSettings()
        assertEquals(false, settings.state.shown().signedIn)
        assertEquals(AutoscrollMode.Timed, settings.state.shown().autoscrollMode)

        // the choice was kept, so it's back on signing in again
        signIn("player")
        assertEquals(AutoscrollMode.FollowChords, tab.state.shown().autoscroll.mode)
    }

    @Test
    fun smartScrollPickedSignedOutTurnsOnOnceSignedIn() = app.scenario {
        signIn(null)
        val tab = newTabScreen(backend.addTab(songName = "Hey There Delilah", artistName = "Plain White T's", content = chordTab).tabId)
        assertEquals(true, tab.state.shown().autoscroll.offersFollowChords)
        tab.onAutoscrollButtonClick()
        tab.onAutoscrollModeChange(AutoscrollMode.FollowChords)
        settle()

        val asking = tab.state.shown()
        assertEquals(SignInReason.SmartScroll, asking.signInFor)
        assertEquals(AutoscrollMode.Timed, asking.autoscroll.mode)
        assertEquals("waits behind the popup", true, asking.autoscroll.paused)
        assertEquals(false, asking.wantsMicrophone)
        assertEquals(0, microphone.openCount)

        newSignInPrompt().signInWithGoogle()
        settle()
        assertEquals("not listening until the popup closes", false, tab.state.shown().wantsMicrophone)
        tab.signInPromptClosed()
        assertEquals(null, tab.state.shown().signInFor)
        assertEquals(AutoscrollMode.FollowChords, tab.state.shown().autoscroll.mode)
        assertEquals(true, tab.state.shown().wantsMicrophone)
    }

    @Test
    fun smartScrollPickedSignedOutStaysOffIfThePopupIsClosed() = app.scenario {
        signIn(null)
        val tab = newTabScreen(backend.addTab(songName = "Hey There Delilah", artistName = "Plain White T's", content = chordTab).tabId)
        tab.onAutoscrollButtonClick()
        tab.onAutoscrollModeChange(AutoscrollMode.FollowChords)
        newSignInPrompt().dismiss()
        tab.signInPromptClosed()
        settle()
        assertEquals(null, tab.state.shown().signInFor)
        assertEquals(AutoscrollMode.Timed, tab.state.shown().autoscroll.mode)
        assertEquals("carries on", false, tab.state.shown().autoscroll.paused)

        // nor later, when they sign in for something else
        signIn("player")
        assertEquals(AutoscrollMode.Timed, tab.state.shown().autoscroll.mode)
        assertEquals(0, microphone.openCount)
    }

    @Test
    fun signedOutPlayersArentOfferedToFollowATabWithoutChords() = app.scenario {
        signIn(null)
        val tab = newTabScreen(backend.addTab(songName = "Seven Nation Army", artistName = "The White Stripes", content = "[tab]G|-----------|\nD|-7-7-10-7-5-3-2-|[/tab]").tabId)
        assertEquals(false, tab.state.shown().autoscroll.offersFollowChords)
    }

    @Test
    fun finishingACalibrationUploadsWhatItFound() = app.scenario {
        val tab = followChordsIn(longChordTab)
        tab.onUserMessageAction(UserMessage.Action.CalibrateChordFollowing)
        settle()
        repeat(7) {
            microphone.hearNoise(4.0)
            settle()
            tab.onCalibrationNext()
        }
        assertEquals(true, tab.state.shown().calibration?.canFinish)

        tab.onCalibrationDone()
        settle()
        assertNull(tab.state.shown().calibration)
        val message = tab.state.shown().userMessage?.message
        assertTrue("$message", message == Message.ChordFollowCalibrated || message == Message.ChordFollowCalibrationNotBetter)
        val report = backend.chordFollowCalibrations.single()
        assertEquals(ChordFollowCalibration.DEFAULTS_VERSION, report.defaultsVersion)
        assertEquals(7, report.chordChanges)
        assertEquals(message == Message.ChordFollowCalibrated, report.applied)
        assertEquals(tab.state.shown().tab?.tabId, report.tab?.tabId)
        assertEquals(0, report.tab?.transpose)
        // back to following
        assertNotNull(tab.state.shown().autoscroll.followStatus)
    }

    @Test
    fun howFollowingWentIsUploadedWhenItStopsWhileSignedIn() = app.scenario {
        val tab = followChordsIn(longChordTab)
        microphone.hearNoise(40.0)
        settle()
        assertTrue(backend.chordFollowSessions.isEmpty())

        tab.stopListening()
        settle()
        val report = backend.chordFollowSessions.single()
        assertEquals(40.0, report.soundSeconds, 0.5)
        // white noise is nothing like the song's chords
        assertTrue("${report.droppedNoise}", report.droppedNoise > 0.9)
        assertNull(report.keyFoundSeconds)
        assertEquals(8, report.tabChords)
        assertEquals(48_000, report.sampleRate)
        assertEquals(ChordFollowCalibration.DEFAULTS_VERSION, report.defaultsVersion)
        assertTrue(report.struggled)
        assertTrue(report.calibrationOffered)
    }

    @Test
    fun howFollowingWentSaysWhichTabAsTransposed() = app.scenario {
        val tabId = backend.addTab(songName = "Hey There Delilah", artistName = "Plain White T's", content = longChordTab).tabId
        val tab = newTabScreen(tabId)
        tab.onAutoscrollModeChange(AutoscrollMode.FollowChords)
        tab.onTransposeUpClick()
        settle()
        tab.onAutoscrollButtonClick()
        tab.startListening()
        settle()
        microphone.hearNoise(40.0)
        settle()

        tab.stopListening()
        settle()
        assertEquals(ChordFollowTab(tabId = tabId, transpose = 1, simplified = false), backend.chordFollowSessions.single().tab)
    }

    @Test
    fun closingTheTabUploadsHowFollowingWent() = app.scenario {
        val tab = followChordsIn(longChordTab)
        microphone.hearNoise(40.0)
        settle()
        close(tab)
        assertEquals(1, backend.chordFollowSessions.size)
    }

    @Test
    fun howFollowingWentIsInTheUsageMetrics() = app.scenario {
        val tab = followChordsIn(longChordTab)
        microphone.hearNoise(10.0)
        settle()
        tab.tapFollowedChord(3)
        tab.onFollowPositionSet(5)
        microphone.hearNoise(20.0)
        settle()
        tab.stopListening()
        settle()

        assertEquals(1, metrics.named("tab.chord_follow.following_percent").size)
        assertTrue(metrics.named("tab.chord_follow.dropped_noise_percent").single().value > 90.0)
        val corrections = metrics.named("tab.chord_follow.corrections_per_minute").associate { it.attributes["kind"] to it.value }
        assertEquals(2.0, corrections.getValue("chord_tap"), 0.2)
        assertEquals(2.0, corrections.getValue("scroll"), 0.2)
        assertEquals(0.0, corrections.getValue("line_tap"), 0.0)
        assertEquals(setOf("p50", "p95"), metrics.named("tab.chord_follow.frame_ms").map { it.attributes["percentile"] }.toSet())
    }

    @Test
    fun aSampledSessionIsRecordedAndWaitsForAnUnmeteredConnection() = app.scenario {
        remoteSettings.chordFollowRecordingPercent = 100.0
        val tab = followChordsIn(longChordTab)
        microphone.hearNoise(10.0)
        settle()
        tab.tapFollowedChord(3)
        microphone.hearNoise(30.0)
        settle()
        tab.stopListening()
        settle()
        assertTrue(recordingStore.recordings.isEmpty())

        network.unmetered.value = true
        settle()
        val recording = recordingStore.recordings.single()
        assertEquals(backend.chordFollowSessions.single().tab, recording.tab)
        assertEquals(listOf("C", "G", "Am", "F", "C", "G", "F", "C"), recording.chordNames)
        // about 23 frames a second
        assertEquals(40 * 23.4, recording.frameCount.toDouble(), 40.0)
        assertEquals(recording.frameCount, ChordFollowRecording.decodeFrames(recording.frames).size)
        assertEquals(3, recording.events.single { it.kind == "Exact" }.index)
        assertEquals(ChordFollowRecording.FOLLOWING, recording.kind)
    }

    @Test
    fun aSampledCalibrationIsRecordedWithThePlayersMoves() = app.scenario {
        remoteSettings.chordFollowRecordingPercent = 100.0
        network.unmetered.value = true
        val tab = followChordsIn(longChordTab)
        calibrateWithNoise(tab)

        val recording = recordingStore.recordings.single { it.kind == ChordFollowRecording.CALIBRATION }
        assertEquals(7, recording.events.count { it.kind == ChordFollowRecording.POSITION })
        assertEquals(backend.chordFollowCalibrations.single().tab, recording.tab)
    }

    @Test
    fun aRecordingStorageRefusesIsDroppedNotTriedAgain() = app.scenario {
        remoteSettings.chordFollowRecordingPercent = 100.0
        recordingStore.refuse = true
        network.unmetered.value = true
        val tab = followChordsIn(longChordTab)
        microphone.hearNoise(40.0)
        settle()
        tab.stopListening()
        settle()
        assertEquals(1, recordingStore.attempts)

        network.unmetered.value = false
        settle()
        network.unmetered.value = true
        settle()
        assertEquals(1, recordingStore.attempts)
        assertTrue(recordingStore.files.isEmpty())
    }

    @Test
    fun sessionsAreNotRecordedUnlessTheRemoteSettingPicksThem() = app.scenario {
        network.unmetered.value = true
        val tab = followChordsIn(longChordTab)
        microphone.hearNoise(40.0)
        settle()
        tab.stopListening()
        settle()
        assertEquals(1, backend.chordFollowSessions.size)
        assertTrue(recordingStore.recordings.isEmpty())
    }

    @Test
    fun sessionsTooShortToReportAreNotRecorded() = app.scenario {
        remoteSettings.chordFollowRecordingPercent = 100.0
        network.unmetered.value = true
        val tab = followChordsIn(longChordTab)
        microphone.hearNoise(20.0)
        settle()
        tab.stopListening()
        settle()
        assertTrue(recordingStore.recordings.isEmpty())
    }

    @Test
    fun followingForUnderHalfAMinuteIsNotReported() = app.scenario {
        val tab = followChordsIn(longChordTab)
        microphone.hearNoise(20.0)
        settle()
        tab.stopListening()
        settle()
        assertTrue(backend.chordFollowSessions.isEmpty())
    }

    @Test
    fun thePlayersCorrectionsAreReported() = app.scenario {
        val tab = followChordsIn(longChordTab)
        microphone.hearNoise(10.0)
        settle()
        tab.onFollowPositionSet(3)
        microphone.hearNoise(30.0)
        settle()
        tab.stopListening()
        settle()
        val correction = backend.chordFollowSessions.single().corrections.single()
        assertEquals(0, correction.from)
        assertEquals(3, correction.to)
        assertEquals(10.0, correction.atSeconds, 0.5)
    }

    @Test
    fun startingToCalibrateEndsTheSessionReport() = app.scenario {
        val tab = followChordsIn(longChordTab)
        microphone.hearNoise(40.0)
        settle()
        tab.onUserMessageAction(UserMessage.Action.CalibrateChordFollowing)
        settle()
        val report = backend.chordFollowSessions.single()
        assertTrue(report.calibrationOffered)
        assertTrue(report.calibrationStarted)
    }

    @Test
    fun theMicrophoneIsOnOnlyWhileListening() = app.scenario {
        val tab = followChordsIn(longChordTab)
        assertEquals(1, microphone.openCount)

        tab.stopListening()
        settle()
        assertEquals(0, microphone.openCount)
        assertNull(tab.state.shown().currentChord)

        tab.startListening()
        // asked twice, as after a permission answer and the screen resuming
        tab.startListening()
        settle()
        assertEquals(1, microphone.openCount)
    }

    @Test
    fun hidingTheScreenTurnsTheMicrophoneOffUntilAutoscrollIsStartedAgain() = app.scenario {
        val tab = followChordsIn(longChordTab)

        tab.leaveApp()
        tab.stopListening()
        settle()
        assertEquals(0, microphone.openCount)
        assertEquals(false, tab.state.shown().wantsMicrophone)

        tab.comeToFront()
        settle()
        assertEquals(0, microphone.openCount)
        assertEquals(false, tab.state.shown().wantsMicrophone)

        tab.onAutoscrollButtonClick()
        settle()
        assertEquals(true, tab.state.shown().wantsMicrophone)
    }

    @Test
    fun closingTheTabTurnsTheMicrophoneOff() = app.scenario {
        val following = followChordsIn(longChordTab)
        close(following)
        assertEquals(0, microphone.openCount)

        val calibrating = followChordsIn(longChordTab)
        calibrating.onUserMessageAction(UserMessage.Action.CalibrateChordFollowing)
        settle()
        assertEquals(1, microphone.openCount)
        close(calibrating)
        assertEquals(0, microphone.openCount)
    }

    @Test
    fun aCalibrationCarriesOnAfterTheScreenWasHidden() = app.scenario {
        val tab = followChordsIn(longChordTab)
        tab.onUserMessageAction(UserMessage.Action.CalibrateChordFollowing)
        settle()
        repeat(3) {
            microphone.hearNoise(4.0)
            settle()
            tab.onCalibrationNext()
        }

        tab.leaveApp()
        tab.stopListening()
        settle()
        assertEquals(0, microphone.openCount)
        assertEquals(3, tab.state.shown().calibration?.chordChanges)
        assertEquals(true, tab.state.shown().wantsMicrophone)

        tab.comeToFront()
        tab.startListening()
        settle()
        assertEquals(1, microphone.openCount)
        repeat(4) {
            microphone.hearNoise(4.0)
            settle()
            tab.onCalibrationNext()
        }
        tab.onCalibrationDone()
        settle()
        assertEquals(7, backend.chordFollowCalibrations.single().chordChanges)
        // hiding the screen paused autoscroll, so it doesn't go back to following
        assertEquals(0, microphone.openCount)
    }

    @Test
    fun comingBackWhileACalibrationIsWorkedOutListensOnceItsDone() = app.scenario {
        val tab = followChordsIn(longChordTab)
        tab.onUserMessageAction(UserMessage.Action.CalibrateChordFollowing)
        settle()
        repeat(7) {
            microphone.hearNoise(4.0)
            settle()
            tab.onCalibrationNext()
        }
        val opened = microphone.timesOpened

        tab.onCalibrationDone()
        tab.stopListening()
        tab.startListening()
        settle()

        assertNull(tab.state.shown().calibration)
        assertEquals(opened + 1, microphone.timesOpened)
        assertEquals(1, microphone.openCount)
    }

    @Test
    fun transposingWhileCalibratingGoesBackToFollowing() = app.scenario {
        val tab = followChordsIn(longChordTab)
        tab.onUserMessageAction(UserMessage.Action.CalibrateChordFollowing)
        settle()

        tab.onTransposeUpClick()
        settle()

        assertNull(tab.state.shown().calibration)
        assertNotNull(tab.state.shown().autoscroll.followStatus)
        assertEquals(1, microphone.openCount)
    }

    @Test
    fun aMicrophoneThatFailsWhileCalibratingEndsTheCalibration() = app.scenario {
        val tab = followChordsIn(longChordTab)
        microphone.failing = true
        tab.onUserMessageAction(UserMessage.Action.CalibrateChordFollowing)
        settle()

        assertNull(tab.state.shown().calibration)
        assertEquals(Message.ChordFollowMicrophoneError, tab.state.shown().userMessage?.message)
        assertEquals(AutoscrollMode.Timed, tab.state.shown().autoscroll.mode)
        assertEquals(0, microphone.openCount)
    }
}
