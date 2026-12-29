package com.gbros.tabslite.testing

import com.gbros.tabslite.ui.common.JoinStatus
import com.gbros.tabslite.utilities.ErrorReports

/** The names of the songs the playlist [playlistId] shows, in order; it only shows tabs that have been downloaded */
fun TestApp.songsIn(playlistId: Int): List<String> = newPlaylistScreen(playlistId).state.shown().songs.map { it.tab.songName }

/** The names of the songs the only playlist titled [title] shows, in order */
fun TestApp.songsIn(title: String): List<String> = songsIn(newHome().state.shown().playlists.single { it.title == title }.playlistId)

/** The names of the favorites [home] shows, in order */
fun TestApp.favoritesIn(home: TestHomeScreen): List<String> {
    settle()
    return home.state.shown().favorites.songs.map { it.tab.songName }
}

/** Joins through [link] as the signed-in account, typing [name] if given; returns the join status. */
fun TestApp.join(link: String, name: String? = null): JoinStatus {
    val sheet = newJoin(link)
    sheet.state.shown()
    if (name != null) sheet.typeName(name)
    sheet.join()
    return sheet.state.shown().status
}

/** Records what's reported from now until the test ends */
fun recordErrorReports(): RecordingErrorReporter = RecordingErrorReporter().also { ErrorReports.reporter = it }
