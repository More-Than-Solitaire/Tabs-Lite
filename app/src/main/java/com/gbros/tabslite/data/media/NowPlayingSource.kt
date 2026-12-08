package com.gbros.tabslite.data.media

import kotlinx.coroutines.flow.Flow

/**
 * Where the app finds out what other apps are playing
 */
interface NowPlayingSource {
    /**
     * Whether the user has let the app see what's playing
     */
    fun hasAccess(): Boolean

    /**
     * The track that's playing, updated as it changes; null while nothing is, or without access
     */
    val track: Flow<NowPlaying?>
}
