package com.gbros.tabslite.ui.tab

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type

/** A held key repeats about 20 times a second, which would run through every speed in half a second, so only every 4th counts */
private const val REPEATS_PER_STEP = 4

/** Turns presses of the volume keys into autoscroll speed steps */
internal class VolumeKeySpeed {
    /** The volume key whose press changed the speed and that hasn't been let go, or null */
    private var held: Key? = null

    /**
     * Handles [event], calling [onStep] for a volume key pressed or held while [active] and [onRelease] once it's let go.
     * Returns false for keys left to the system, which then change the volume.
     */
    fun handle(event: KeyEvent, active: Boolean, onStep: (faster: Boolean) -> Unit, onRelease: () -> Unit): Boolean {
        val key = event.key
        if (key != Key.VolumeUp && key != Key.VolumeDown) return false
        val repeat = event.nativeKeyEvent.repeatCount
        if (event.type == KeyEventType.KeyDown) {
            // a key still held once autoscroll stops doesn't start changing the volume, nor the other way around
            if (if (repeat == 0) !active else held != key) return false
            held = key
            if (active && repeat % REPEATS_PER_STEP == 0) onStep(key == Key.VolumeUp)
            return true
        }
        if (held != key) return false
        held = null
        onRelease()
        return true
    }
}
