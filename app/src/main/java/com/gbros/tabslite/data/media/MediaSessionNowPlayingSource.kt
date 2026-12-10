package com.gbros.tabslite.data.media

import android.content.ComponentName
import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import com.gbros.tabslite.utilities.AppLog
import androidx.core.app.NotificationManagerCompat
import com.gbros.tabslite.utilities.TAG
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn

/**
 * Reads what's playing from the device's media sessions. Android only shares other apps' sessions
 * with an app whose [NowPlayingListenerService] the user has given notification access.
 */
class MediaSessionNowPlayingSource(private val context: Context) : NowPlayingSource {
    private val listenerComponent = ComponentName(context, NowPlayingListenerService::class.java)

    override fun hasAccess(): Boolean =
        NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)

    override val track: Flow<NowPlaying?> = callbackFlow {
        val manager = context.getSystemService(MediaSessionManager::class.java)
        if (manager == null || !hasAccess()) {
            send(null)
            awaitClose()
            return@callbackFlow
        }

        // everything here runs on the main thread (see flowOn), so the callbacks don't race
        val handler = Handler(Looper.getMainLooper())
        var controllers: List<MediaController> = emptyList()
        val emitCurrent = { trySend(current(controllers)) }
        val controllerCallback = object : MediaController.Callback() {
            override fun onPlaybackStateChanged(state: PlaybackState?) { emitCurrent() }
            override fun onMetadataChanged(metadata: MediaMetadata?) { emitCurrent() }
            override fun onSessionDestroyed() { emitCurrent() }
        }
        val watch = { newControllers: List<MediaController>? ->
            controllers.forEach { it.unregisterCallback(controllerCallback) }
            controllers = newControllers.orEmpty()
            controllers.forEach { it.registerCallback(controllerCallback, handler) }
            emitCurrent()
        }
        val sessionsListener = MediaSessionManager.OnActiveSessionsChangedListener { watch(it) }

        try {
            manager.addOnActiveSessionsChangedListener(sessionsListener, listenerComponent, handler)
            watch(manager.getActiveSessions(listenerComponent))
        } catch (ex: SecurityException) {
            // notification access was taken away since hasAccess() was checked
            AppLog.i(TAG, "No access to media sessions: ${ex.message}")
            send(null)
        }

        awaitClose {
            try {
                manager.removeOnActiveSessionsChangedListener(sessionsListener)
            } catch (ex: RuntimeException) {
                AppLog.w(TAG, "Couldn't stop watching media sessions: ${ex.message}", ex)
            }
            controllers.forEach { it.unregisterCallback(controllerCallback) }
        }
    }.flowOn(Dispatchers.Main).distinctUntilChanged()

    /**
     * The track of the first session that's playing, or else of the first that has one (e.g. a
     * paused song). Sessions come most important first.
     */
    private fun current(controllers: List<MediaController>): NowPlaying? {
        val tracks = controllers.mapNotNull { controller ->
            try {
                val metadata = controller.metadata ?: return@mapNotNull null
                val track = NowPlaying.of(
                    title = metadata.getString(MediaMetadata.METADATA_KEY_TITLE),
                    artist = metadata.getString(MediaMetadata.METADATA_KEY_ARTIST)
                        ?: metadata.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST),
                ) ?: return@mapNotNull null
                track to (controller.playbackState?.state == PlaybackState.STATE_PLAYING)
            } catch (ex: RuntimeException) {
                // the session's app may have died
                AppLog.w(TAG, "Couldn't read a media session: ${ex.message}", ex)
                null
            }
        }
        return (tracks.firstOrNull { (_, playing) -> playing } ?: tracks.firstOrNull())?.first
    }
}
