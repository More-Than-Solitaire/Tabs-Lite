package com.gbros.tabslite

import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.gbros.tabslite.data.AppDatabase
import com.gbros.tabslite.data.NoAccountAuth
import com.gbros.tabslite.data.NoAccountFunctions
import com.gbros.tabslite.data.NoEntitlements
import com.gbros.tabslite.data.NoGoogleSignIn
import com.gbros.tabslite.data.NoProPurchases
import com.gbros.tabslite.data.proxy.ProxyRemotePlaylistStore
import com.gbros.tabslite.testing.FakeDocuments
import com.gbros.tabslite.testing.FakeMicrophone
import com.gbros.tabslite.testing.FakeSpeaker
import com.gbros.tabslite.testing.FakeTabPdfWriter
import com.gbros.tabslite.testing.FakeTabsBackend
import com.gbros.tabslite.ui.common.Message
import com.gbros.tabslite.utilities.FeedbackSender
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.test.Test
import kotlin.test.assertEquals

/** A tab screen's ViewModel as the iOS and tvOS apps build it, on their database and threads; the scenario tests run on Android's */
class AppleTabScreenTest {
    /** The tabs and chord shapes online */
    private val backend = FakeTabsBackend()

    /** The app, without accounts, as on Apple TV. Its database is never closed: queries still being cancelled when a test ends would crash the run. */
    private val app = AppContainer(
        edition = Edition.FOSS,
        platform = AppPlatform.APPLE_TV,
        database = Room.inMemoryDatabaseBuilder<AppDatabase>()
            .setDriver(BundledSQLiteDriver())
            .setQueryCoroutineContext(Dispatchers.IO)
            .build(),
        backend = backend,
        auth = NoAccountAuth,
        googleSignIn = NoGoogleSignIn,
        entitlements = NoEntitlements,
        accountFunctions = NoAccountFunctions,
        purchases = { NoProPurchases },
        remotePlaylists = ProxyRemotePlaylistStore(),
        remoteTags = null,
        remoteSavedSearches = null,
        documents = FakeDocuments(),
        tabPdfWriter = FakeTabPdfWriter(),
        feedback = FeedbackSender { _, _ -> false },
        newAudioInput = { FakeMicrophone() },
        newAudioOutput = { FakeSpeaker() },
        compactDatabase = {},
    )

    @Test
    fun aTabShowsItsChordsDiagrams() = runOnMainThread {
        val tabId = backend.addTab(songName = "Creep", content = "[tab]{ch:G}When you were {ch:C}here before[/tab]").tabId
        backend.addChord("G", listOf(3, 0, 0, 0, 2, 3))
        backend.addChord("C", listOf(0, 1, 0, 2, 3, -1))
        val viewModel = IosViewModels(app).tab(tabId, openedWithInvite = false, openedFromLink = false)
        val lifetime = ViewModelLifetime(viewModel)
        val shown = withTimeoutOrNull(15_000) { viewModel.state.first { it.chords.pinnedVariations.size == 2 } }
        val last = viewModel.state.value
        assertEquals(
            listOf("G", "C"),
            shown?.chords?.pinnedVariations?.map { it.chordId },
            "chords ${last.chordNames}, tuning ${last.chords.tuning}, instrument ${last.chords.instrument}, asked for ${backend.chordRequests}, loading ${last.loadingState}",
        )
        lifetime.clear()
    }

    @Test
    fun onlyATabOpenedOnTheTvSavesItsTransposition() = runOnMainThread {
        val tabId = backend.addTab(songName = "Creep", content = "[tab]{ch:G}When you were here before[/tab]").tabId
        app.playlists.addToFavorites(tabId, transpose = 0)
        val cast = IosViewModels(app).castTab(tabId)
        val castLifetime = ViewModelLifetime(cast)
        withTimeout(15_000) { cast.state.first { it.tab != null } }
        repeat(2) { cast.onTransposeUpClick() }
        withTimeout(15_000) { cast.state.first { it.transpose == 2 } }

        val own = IosViewModels(app).tab(tabId, openedWithInvite = false, openedFromLink = false)
        val ownLifetime = ViewModelLifetime(own)
        assertEquals(0, withTimeout(15_000) { own.state.first { it.tab != null } }.transpose)
        own.onTransposeUpClick()
        withTimeout(15_000) { app.playlists.observeTabWithFavoriteTranspose(tabId).first { it?.transpose == 1 } }
        castLifetime.clear()
        ownLifetime.clear()
    }

    @Test
    fun aPrivateTabAPhoneOpenedSaysItIsNotOnTheTv() = runOnMainThread {
        val viewModel = IosViewModels(app).castTab("private-tab")
        val lifetime = ViewModelLifetime(viewModel)
        val error = withTimeout(15_000) { viewModel.state.first { it.loadingState is LoadingState.Error } }.loadingState
        assertEquals(Message.TabNotOnTv, (error as LoadingState.Error).message)
        lifetime.clear()
    }

    @Test
    fun anArtistsSongsStartWithASearchForThem() = runOnMainThread {
        val viewModel = IosViewModels(app).artistSongs("5", "Oasis")
        val lifetime = ViewModelLifetime(viewModel)
        assertEquals("artist:\"Oasis\"", viewModel.tabSearchBarViewModel.query)
        lifetime.clear()
    }
}
