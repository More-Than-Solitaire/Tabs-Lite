package com.gbros.tabslite.testing

import com.gbros.tabslite.data.media.NowPlaying
import com.gbros.tabslite.data.media.NowPlayingSource
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine

/**
 * Another app on the device playing music, as far as Tabs Lite can see it. Tabs Lite starts without
 * notification access; give it with [TestApp.grantNotificationAccess].
 */
class FakeMusicApp : NowPlayingSource {
    private val playing = MutableStateFlow<NowPlaying?>(null)
    private val access = MutableStateFlow(false)

    /**
     * Start playing the song [title] by [artist]
     */
    fun play(title: String, artist: String?) {
        playing.value = NowPlaying.of(title, artist)
    }

    /**
     * Stop playing, closing the player
     */
    fun stop() {
        playing.value = null
    }

    internal fun setAccess(granted: Boolean) {
        access.value = granted
    }

    override fun hasAccess(): Boolean = access.value

    // like the real one, nothing is seen without access
    override val track: Flow<NowPlaying?> = combine(playing, access) { track, granted -> track.takeIf { granted } }
}
