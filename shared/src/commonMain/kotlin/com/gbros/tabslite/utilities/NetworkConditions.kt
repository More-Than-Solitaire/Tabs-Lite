package com.gbros.tabslite.utilities

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** What the device's connection is like, for uploads that should wait for one that doesn't cost the user */
interface NetworkConditions {
    /** Whether the device is on a connection that isn't metered (Wi-Fi or Ethernet, usually); false if unknown */
    val unmetered: StateFlow<Boolean>

    /** A device whose connection isn't known, so it's never taken to be unmetered */
    object Unknown : NetworkConditions {
        override val unmetered: StateFlow<Boolean> = MutableStateFlow(false)
    }
}
