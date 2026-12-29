package com.gbros.tabslite.ui.tab

import androidx.compose.ui.input.key.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import android.view.KeyEvent as AndroidKeyEvent

/** Which volume key events change the autoscroll speed, and which are left to change the volume */
@RunWith(RobolectricTestRunner::class)
class VolumeKeySpeedTest {
    /** What handles the keys */
    private val keys = VolumeKeySpeed()

    /** The steps asked for, true for faster, oldest first */
    private val steps = mutableListOf<Boolean>()

    /** How many times a key that changed the speed was let go */
    private var releases = 0

    /** Sends a key event; returns whether it was consumed */
    private fun send(keyCode: Int, down: Boolean = true, repeat: Int = 0, active: Boolean = true): Boolean = keys.handle(
        event = KeyEvent(AndroidKeyEvent(0, 0, if (down) AndroidKeyEvent.ACTION_DOWN else AndroidKeyEvent.ACTION_UP, keyCode, repeat)),
        active = active,
        onStep = { steps += it },
        onRelease = { releases++ },
    )

    @Test
    fun aPressIsOneStep() {
        assertTrue(send(AndroidKeyEvent.KEYCODE_VOLUME_UP))
        assertTrue(send(AndroidKeyEvent.KEYCODE_VOLUME_UP, down = false))
        assertTrue(send(AndroidKeyEvent.KEYCODE_VOLUME_DOWN))
        assertTrue(send(AndroidKeyEvent.KEYCODE_VOLUME_DOWN, down = false))
        assertEquals(listOf(true, false), steps)
        assertEquals(2, releases)
    }

    @Test
    fun aHeldKeyStepsOnMoreSlowlyThanItRepeats() {
        for (repeat in 0..4) assertTrue(send(AndroidKeyEvent.KEYCODE_VOLUME_UP, repeat = repeat))
        assertEquals(listOf(true, true, true), steps)
    }

    @Test
    fun theVolumeChangesWhileAutoscrollIsOff() {
        assertFalse(send(AndroidKeyEvent.KEYCODE_VOLUME_UP, active = false))
        // still held when autoscroll starts
        assertFalse(send(AndroidKeyEvent.KEYCODE_VOLUME_UP, repeat = 4))
        assertFalse(send(AndroidKeyEvent.KEYCODE_VOLUME_UP, down = false))
        assertEquals(emptyList<Boolean>(), steps)
        assertEquals(0, releases)
    }

    @Test
    fun aKeyHeldAsAutoscrollStopsDoesntChangeTheVolume() {
        send(AndroidKeyEvent.KEYCODE_VOLUME_DOWN)
        assertTrue(send(AndroidKeyEvent.KEYCODE_VOLUME_DOWN, repeat = 4, active = false))
        assertTrue(send(AndroidKeyEvent.KEYCODE_VOLUME_DOWN, down = false, active = false))
        assertEquals(listOf(false), steps)
    }

    @Test
    fun aTvsSpeedButtonStepsForThePressAndWhileHeld() {
        var stepped = 0
        fun press(keyCode: Int, action: Int, repeat: Int = 0) =
            stepWhileHeld(KeyEvent(AndroidKeyEvent(0, 0, action, keyCode, repeat))) { stepped++ }
        for (repeat in 0..4) assertTrue(press(AndroidKeyEvent.KEYCODE_DPAD_CENTER, AndroidKeyEvent.ACTION_DOWN, repeat))
        assertTrue(press(AndroidKeyEvent.KEYCODE_DPAD_CENTER, AndroidKeyEvent.ACTION_UP))
        assertEquals(3, stepped)
        // moving to another button
        assertFalse(press(AndroidKeyEvent.KEYCODE_DPAD_LEFT, AndroidKeyEvent.ACTION_DOWN))
        assertEquals(3, stepped)
    }

    @Test
    fun otherKeysAreLeftAlone() {
        assertFalse(send(AndroidKeyEvent.KEYCODE_PAGE_DOWN))
        assertFalse(send(AndroidKeyEvent.KEYCODE_VOLUME_MUTE))
    }
}
