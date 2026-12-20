package com.gbros.tabslite.platform

import com.gbros.tabslite.utilities.AppLog
import com.gbros.tabslite.utilities.RemoteSettings
import com.gbros.tabslite.utilities.TAG
import com.google.firebase.remoteconfig.FirebaseRemoteConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await

/** [RemoteSettings] from Firebase Remote Config, the parameters named in the companion object */
class FirebaseRemoteSettings : RemoteSettings {
    /** Remote Config, with the defaults used until values are fetched (or when the console doesn't set them) */
    private val config: FirebaseRemoteConfig by lazy {
        FirebaseRemoteConfig.getInstance().apply { setDefaultsAsync(mapOf(CHORD_FOLLOW_RECORDING_PERCENT to 0.0)) }
    }

    override val chordFollowRecordingPercent: Double
        get() = config.getDouble(CHORD_FOLLOW_RECORDING_PERCENT).coerceIn(0.0, 100.0)

    override suspend fun refresh() {
        try {
            config.fetchAndActivate().await()
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: Exception) {
            AppLog.w(TAG, "Couldn't fetch the remote settings: ${ex.message}", ex)
        }
    }

    companion object {
        /** The Remote Config parameter for [chordFollowRecordingPercent]: a number 0..100, 0 (none) if unset */
        const val CHORD_FOLLOW_RECORDING_PERCENT = "chord_follow_recording_percent"
    }
}
