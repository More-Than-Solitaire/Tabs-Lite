package com.gbros.tabslite.testing

import com.gbros.tabslite.audio.ChordFollowRecording
import com.gbros.tabslite.data.ChordFollowRecordingStore
import com.gbros.tabslite.utilities.AccessDeniedException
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

/** Cloud Storage for recordings, keeping what's uploaded; [refuse] makes it refuse them as the rules do when signed out */
class FakeChordFollowRecordingStore : ChordFollowRecordingStore {
    /** The files uploaded, by name */
    val files = mutableMapOf<String, ByteArray>()

    /** The recordings uploaded, read back from their files, in the order they came */
    val recordings: List<ChordFollowRecording> get() = files.values.map(ChordFollowRecording::fromFile)

    /** Whether uploads are refused */
    var refuse = false

    /** How many uploads were tried, refused ones included */
    var attempts = 0
        private set

    override suspend fun upload(name: String, file: ByteArray) {
        attempts++
        if (refuse) throw AccessDeniedException("Fake storage refused $name")
        check(name !in files) { "$name was uploaded twice" }
        files[name] = file
    }
}
