package com.gbros.tabslite.testing

import com.gbros.tabslite.utilities.NetworkConditions
import com.gbros.tabslite.utilities.RemoteSettings
import kotlinx.coroutines.flow.MutableStateFlow

/** Remote settings a test sets directly; nothing is recorded until it does */
class FakeRemoteSettings : RemoteSettings {
    override var chordFollowRecordingPercent: Double = 0.0

    /** How many times the app asked for the latest values */
    var refreshes = 0
        private set

    override suspend fun refresh() {
        refreshes++
    }
}

/** A connection a test switches between metered and not; metered to start with */
class FakeNetworkConditions : NetworkConditions {
    override val unmetered = MutableStateFlow(false)
}
