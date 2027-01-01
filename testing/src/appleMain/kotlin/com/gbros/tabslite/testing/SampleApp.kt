package com.gbros.tabslite.testing

import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.room.immediateTransaction
import androidx.room.useWriterConnection
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.gbros.tabslite.AppContainer
import com.gbros.tabslite.AppPlatform
import com.gbros.tabslite.Edition
import com.gbros.tabslite.IosViewModels
import com.gbros.tabslite.audio.AudioInput
import com.gbros.tabslite.audio.SeekPrecision
import com.gbros.tabslite.data.AccountAuth
import com.gbros.tabslite.data.AccountUser
import com.gbros.tabslite.data.AppDatabase
import com.gbros.tabslite.data.AutoscrollMode
import com.gbros.tabslite.data.FontStyle
import com.gbros.tabslite.data.ImmersiveMode
import com.gbros.tabslite.data.NoProPurchases
import com.gbros.tabslite.data.PageTurnerMode
import com.gbros.tabslite.data.Passkeys
import com.gbros.tabslite.data.Preference
import com.gbros.tabslite.data.ProPurchases
import com.gbros.tabslite.data.SearchSuggestions
import com.gbros.tabslite.data.Settings
import com.gbros.tabslite.data.TabRepository
import com.gbros.tabslite.data.SongColumns
import com.gbros.tabslite.data.ThemeSelection
import com.gbros.tabslite.data.UiHost
import com.gbros.tabslite.data.chord.ChordNotation
import com.gbros.tabslite.data.chord.ChordVariation
import com.gbros.tabslite.data.filter.SearchScope
import com.gbros.tabslite.data.history.Play
import com.gbros.tabslite.data.playlist.Playlist
import com.gbros.tabslite.data.playlist.PlaylistEntry
import com.gbros.tabslite.data.search.SavedSearch
import com.gbros.tabslite.data.servertypes.SearchRequestType
import com.gbros.tabslite.data.servertypes.SongRequestType
import com.gbros.tabslite.data.servertypes.TabEditRequestType
import com.gbros.tabslite.data.servertypes.TabRequestType
import com.gbros.tabslite.data.sync.SharedPlaylist
import com.gbros.tabslite.data.sync.SharingRules
import com.gbros.tabslite.data.tab.DraftKind
import com.gbros.tabslite.data.tab.DraftSummary
import com.gbros.tabslite.data.tab.ReviewResponse
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.data.tab.TabDifficulty
import com.gbros.tabslite.data.tab.TabDraft
import com.gbros.tabslite.data.tab.TabTuning
import com.gbros.tabslite.data.tab.TabType
import com.gbros.tabslite.data.tag.SongTag
import com.gbros.tabslite.data.tag.TaggedTab
import com.gbros.tabslite.data.tuner.StoredCustomTuning
import com.gbros.tabslite.data.tuner.TunerMode
import com.gbros.tabslite.data.tuner.Tuning
import com.gbros.tabslite.ui.tab.TabViewModel
import com.gbros.tabslite.utilities.FeedbackSender
import com.gbros.tabslite.utilities.TabSharingBackend
import com.gbros.tabslite.utilities.TabsBackend
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.IO
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import kotlin.experimental.ExperimentalObjCName
import kotlin.native.ObjCName
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.seconds

/**
 * The real app over the fakes and a database in memory, for the iOS and Apple TV apps' `-fakes`, previews and tests, which fill it with [seed]
 * and the `update` functions. The callbacks run on the main thread.
 */
// without it, Swift would see the class with a prefix, as this module is not one the framework exports
@OptIn(ExperimentalObjCName::class)
@ObjCName("SampleApp", exact = true)
class SampleApp(
    /** The edition the screens are for */
    private val edition: Edition = Edition.FULL,
    /** The user's account, which every way of signing in signs in to */
    private val account: AccountUser = AccountUser("you", "you@example.com", "Sam"),
    /** Gets each tab that's saved, joined or left, or that someone was removed from, before the ViewModel that did it knows it was */
    private val onTabSaved: (Tab) -> Unit = {},
    /** Gets every draft */
    onDraftsChanged: (List<DraftSummary>) -> Unit = {},
    /** Gets every tag, by name, and the IDs of the tabs with each, by the tag's ID (left out if it has none) */
    onTagsChanged: (List<SongTag>, Map<Int, Set<String>>) -> Unit = { _, _ -> },
    /** Gets the settings when one that [updateSettings] sets changed */
    onSettingsChanged: (Settings) -> Unit = {},
    /** Gets the user's playlists, and every entry of those, Favorites and Popular, each playlist's in its order */
    onPlaylistsChanged: (List<Playlist>, List<PlaylistEntry>) -> Unit = { _, _ -> },
    /** Gets whether the user is signed in, and whether the account has Pro (also while signed out); called when signing in before a ViewModel knows */
    private val onAccountChanged: (isSignedIn: Boolean, hasPro: Boolean) -> Unit = { _, _ -> },
    /** The size tabs are shown at until the user zooms, in points; the iPhone app's if it's null */
    defaultFontSize: Float? = null,
) {
    /** The tabs online */
    private val backend = FakeTabsBackend()

    /** Who is signed in, and the account's Pro and passkeys: at first the one [SamplePasskeys] signs in with */
    private val accounts = FakeAccountServer().also { it.addPasskeyElsewhere(account.uid, SamplePasskeys.COMPUTER, "Chrome on Windows") }

    /** The playlists online: the account's, and those other people share */
    private val remotePlaylists = FakeRemotePlaylistStore().also {
        it.now = { Clock.System.now().toEpochMilliseconds() }
        it.isEntitled = accounts::hasPro
        backend.isEntitled = accounts::hasPro
        backend.playlistMembers = it::membersOf
        backend.playlistIsLive = it::isLive
    }

    /** The TVs to cast to */
    private val tv = SampleTv(MainScope()) { backend.tab(it)?.songName }

    /** Whether the microphone hears only noise, for [offerToCalibrate] and [startCalibrating] */
    private var isNoisy = false

    /** The searches the search bar can suggest */
    private var searches = emptyList<String>()

    /** The IDs of the tabs [update] was last given */
    private var tabIds = emptySet<String>()

    /** The next load of a song's details fails */
    private var songLoadFails = false

    /** What's stored on the device */
    private val database = Room.inMemoryDatabaseBuilder<AppDatabase>()
        .setDriver(BundledSQLiteDriver())
        .setQueryCoroutineContext(Dispatchers.IO)
        .build()

    /** The repositories, over the fakes */
    private val container = SampleContainer().apply { start() }

    /** Makes the screens' ViewModels */
    val viewModels = if (defaultFontSize == null) IosViewModels(container) else IosViewModels(container, defaultFontSize)

    init {
        MainScope().launch { container.tabs.drafts.collect { onDraftsChanged(it) } }
        MainScope().launch { combine(container.tags.tags, container.tags.tabsByTag, ::Pair).collect { (tags, tabsByTag) -> onTagsChanged(tags, tabsByTag) } }
        MainScope().launch { container.settings.settings.distinctUntilChangedBy { it.toPreferences() }.collect { onSettingsChanged(it) } }
        MainScope().launch {
            val dataAccess = database.dataAccess()
            dataAccess.observePlaylistChanges().collect {
                val playlists = dataAccess.getPlaylists()
                val ids = listOf(Playlist.FAVORITES_PLAYLIST_ID, Playlist.TOP_TABS_PLAYLIST_ID) + playlists.map { it.playlistId }
                onPlaylistsChanged(playlists, ids.flatMap { dataAccess.getOrderedEntriesInPlaylist(it) })
            }
        }
        MainScope().launch {
            // as they are now rather than what's collected, which can be a mix of old and new
            combine(accounts.currentUser, accounts.observe(account.uid)) { _, _ -> }.collect { onAccountChanged(accounts.currentUser.value != null, accounts.hasPro(account.uid)) }
        }
    }

    /**
     * What the app starts with, besides what the `update` functions change: the play history [plays], "Recently played", the IDs of the tabs in
     * Popular ([topTabIds]) and Newly added, the [searches] to suggest, the user's [notes] by their tabs' IDs, and the [chords] there are
     * shapes of. Call once, before making a ViewModel.
     */
    fun seed(
        plays: List<Play>,
        topTabIds: List<String>,
        newlyAddedTabIds: List<String>,
        searches: List<String>,
        notes: Map<String, String> = emptyMap(),
        chords: List<ChordVariation> = emptyList(),
    ) {
        chords.forEach(backend::addChord)
        notes.forEach { (tabId, text) -> backend.saveNoteElsewhere(account.uid, tabId, text) }
        backend.topTabIds = topTabIds
        backend.newlyAddedTabIds = newlyAddedTabIds
        this.searches = searches
        val dataAccess = database.dataAccess()
        runBlocking {
            plays.forEach { dataAccess.insert(it) }
            // the app adds it too, but in the background, and a ViewModel made before that would say it was deleted
            dataAccess.insertIfNew(SavedSearch.recentlyPlayed(Clock.System.now().toEpochMilliseconds()))
            dataAccess.upsertPreferences(
                listOf(
                    // so signing in doesn't take the playlists for another account's and give them new IDs
                    Preference(Preference.SYNC_ACCOUNT_UID, account.uid),
                    // so screenshots of a saved search don't start with the explanation
                    Preference(Preference.SAVED_SEARCHES_EXPLAINED, true.toString()),
                ),
            )
        }
    }

    /** Connects to a TV, on which somebody picked the tab [tvTabId] and does again when the phone opens another there, or nobody if it's null */
    fun startCasting(tvTabId: String?) = tv.start(tvTabId)

    /** Makes [tab] offer to calibrate chord following some seconds after it has its chords, as the player puts the position right again and again */
    fun offerToCalibrate(tab: TabViewModel) = hearNoise(tab) {
        tab.startListening()
        // moves in the first 5 seconds don't count; hearing nothing but noise would also do, but takes much longer
        delay(6.seconds)
        repeat(3) { tab.onFollowPositionTapped(0, SeekPrecision.Near) }
    }

    /** Starts calibrating chord following in [tab] once it has its chords, two chord changes in */
    fun startCalibrating(tab: TabViewModel) = hearNoise(tab) {
        tab.startCalibration()
        repeat(2) { tab.onCalibrationNext() }
    }

    /** Makes the microphone hear noise from now on, and does [start] once [tab] has its chords */
    private fun hearNoise(tab: TabViewModel, start: suspend () -> Unit) {
        isNoisy = true
        tab.viewModelScope.launch {
            tab.state.first { it.chordSequence.events.isNotEmpty() }
            start()
        }
    }

    /** Puts [playlist] online as [id], owned by [ownerUid] and shared with [people], or with a link if that's null */
    fun putPlaylistOnline(id: String, ownerUid: String, playlist: SharedPlaylist.Snapshot, people: List<SharingRules.Access>?) =
        remotePlaylists.putOnline(id, ownerUid, playlist, people)

    /** Says how the [people] the private tab [tabId] is shared with joined it */
    fun putTabAccessOnline(tabId: String, people: List<SharingRules.Access>) = people.forEach { backend.putAccess(tabId, it) }

    /** Puts an invite online that [by] just made to their private tab, or to the playlist online as [id], for whoever has its [secret] */
    fun putInviteOnline(target: SharingRules.Target, id: String, secret: String, by: String) {
        val invite = SharingRules.newInvite(by, Clock.System.now().toEpochMilliseconds())
        when (target) {
            SharingRules.Target.Tab -> backend.putInvite(id, secret, invite)
            SharingRules.Target.Playlist -> remotePlaylists.putInvite(id, secret, invite)
        }
    }

    /**
     * Makes [tabs] the ones online and on the device, and [drafts] the unfinished ones (one it doesn't have yet is made up from its summary).
     * Returns once that's stored, so a ViewModel made next sees it. With [tabsChangedSinceDrafts] the fixes made up are to an older version of
     * their tab, and with [songLoadFails] the next load of a song's details fails.
     */
    fun update(tabs: List<Tab>, drafts: List<DraftSummary>, tabsChangedSinceDrafts: Boolean = false, songLoadFails: Boolean = false) {
        this.songLoadFails = songLoadFails
        backend.replaceTabs(tabs)
        val dataAccess = database.dataAccess()
        runBlocking {
            val online = tabs.map { it.tabId }.toSet()
            (tabIds - online).forEach { dataAccess.deleteTab(it) }
            tabIds = online
            // one stored that the user can't read would say they lost access to it, rather than to join it
            dataAccess.upsertAll(tabs.filter { !it.isPrivate || account.uid in it.readers })
            val stored = container.tabs.drafts.first().map { it.editor }
            (stored - drafts.map { it.editor }.toSet()).forEach { dataAccess.deleteTabDraft(it) }
            drafts.filter { it.editor !in stored }.forEach { dataAccess.saveTabDraft(it.toDraft(tabsChangedSinceDrafts)) }
        }
    }

    /** Makes [tags] the user's tags, with the IDs they have, and [tabsByTag] the IDs of the tabs with each. Returns once that's stored. */
    fun updateTags(tags: List<SongTag>, tabsByTag: Map<Int, Set<String>>) {
        val dataAccess = database.dataAccess()
        runBlocking {
            val stored = dataAccess.getTags().associateBy { it.tagId }
            (stored.keys - tags.map { it.tagId }.toSet()).forEach { dataAccess.deleteTag(it) }
            for (tag in tags) {
                val old = stored[tag.tagId]
                if (old == null) dataAccess.insert(tag) else if (old.name != tag.name || old.color != tag.color) dataAccess.setTag(tag.tagId, tag.name, tag.color)
                val tabIds = tabsByTag[tag.tagId].orEmpty()
                val storedTabIds = dataAccess.getTabsWithTag(tag.tagId).map { it.tabId }.toSet()
                (storedTabIds - tabIds).forEach { dataAccess.removeTagFromTab(tag.tagId, it) }
                dataAccess.insertTaggedTabs((tabIds - storedTabIds).map { TaggedTab(tag.tagId, it, dateAdded = 0) })
            }
        }
    }

    /**
     * Makes [playlists] the user's playlists, and [entries] everything in those, Favorites and Popular, each playlist's in its order, with the
     * IDs they have (their links are worked out here). Returns once that's stored.
     */
    fun updatePlaylists(playlists: List<Playlist>, entries: List<PlaylistEntry>) {
        val dataAccess = database.dataAccess()
        runBlocking {
            // in one transaction, so that no mix of old and new playlists is told of
            database.useWriterConnection { transactor ->
                transactor.immediateTransaction<Unit> {
                    val stored = dataAccess.getPlaylists().associateBy { it.playlistId }
                    (stored.keys - playlists.map { it.playlistId }.toSet()).forEach { dataAccess.deletePlaylist(it) }
                    playlists.filter { it != stored[it.playlistId] }.forEach { dataAccess.upsert(it) }
                    val ids = listOf(Playlist.FAVORITES_PLAYLIST_ID, Playlist.TOP_TABS_PLAYLIST_ID) + playlists.map { it.playlistId }
                    val changed = ids.associateWith { id -> entries.filter { it.playlistId == id }.linked() }
                        .filter { (id, linked) -> linked != dataAccess.getOrderedEntriesInPlaylist(id) }
                    // all of them first, as an entry's ID can be one that another playlist had
                    changed.keys.forEach { dataAccess.clearPlaylist(it) }
                    changed.values.flatten().forEach { dataAccess.insert(it) }
                }
            }
        }
    }

    /** These entries of one playlist linked in this order */
    private fun List<PlaylistEntry>.linked(): List<PlaylistEntry> =
        mapIndexed { index, entry -> entry.copy(prevEntryId = getOrNull(index - 1)?.entryId, nextEntryId = getOrNull(index + 1)?.entryId) }

    /** Saves these settings, all at once so that no mix of old and new ones is told of. Returns once they're stored. */
    fun updateSettings(
        fontStyle: FontStyle,
        useFlats: Boolean,
        appTheme: ThemeSelection,
        autoscrollMode: AutoscrollMode,
        autoscrollButtonOpacity: Float,
        immersiveMode: ImmersiveMode,
        pageTurnerMode: PageTurnerMode,
        chordNotation: ChordNotation,
        adminMode: Boolean,
        keepPlayHistory: Boolean,
        tunerTuningId: String?,
        tunerMode: TunerMode,
        tunerA4Hz: Double,
        tunerHaptics: Boolean,
        customTunings: List<Tuning>,
        pinChords: Boolean,
        songColumns: SongColumns,
        fitSongOnPage: Boolean,
        compactSpacing: Boolean,
    ) {
        val settings = Settings(
            fontStyle = fontStyle, useFlats = useFlats, appTheme = appTheme, autoscrollMode = autoscrollMode, autoscrollButtonOpacity = autoscrollButtonOpacity,
            immersiveMode = immersiveMode, pageTurnerMode = pageTurnerMode, chordNotation = chordNotation, adminMode = adminMode, keepPlayHistory = keepPlayHistory,
            tunerTuningId = tunerTuningId, tunerMode = tunerMode, tunerA4Hz = tunerA4Hz, tunerHaptics = tunerHaptics, customTunings = customTunings,
            pinChords = pinChords, songColumns = songColumns, fitSongOnPage = fitSongOnPage, compactSpacing = compactSpacing,
        )
        runBlocking { database.dataAccess().upsertPreferences(settings.toPreferences()) }
    }

    /** The settings [updateSettings] sets, as [com.gbros.tabslite.data.SettingsRepository] stores them */
    private fun Settings.toPreferences(): List<Preference> = listOfNotNull(
        Preference(Preference.FONT_STYLE, fontStyle.name),
        Preference(Preference.USE_FLATS, useFlats.toString()),
        Preference(Preference.APP_THEME, appTheme.name),
        Preference(Preference.AUTOSCROLL_MODE, autoscrollMode.name),
        Preference(Preference.AUTOSCROLL_BUTTON_OPACITY, autoscrollButtonOpacity.toString()),
        Preference(Preference.IMMERSIVE_MODE, immersiveMode.name),
        Preference(Preference.PAGE_TURNER_MODE, pageTurnerMode.name),
        Preference(Preference.CHORD_NOTATION, chordNotation.name),
        Preference(Preference.ADMIN_MODE, adminMode.toString()),
        Preference(Preference.KEEP_PLAY_HISTORY, keepPlayHistory.toString()),
        tunerTuningId?.let { Preference(Preference.TUNER_TUNING_ID, it) },
        Preference(Preference.TUNER_MODE, tunerMode.name),
        Preference(Preference.TUNER_A4, tunerA4Hz.toString()),
        Preference(Preference.TUNER_HAPTICS, tunerHaptics.toString()),
        Preference(Preference.TUNER_CUSTOM_TUNINGS, Json.encodeToString(ListSerializer(StoredCustomTuning.serializer()), customTunings.map { it.toStored() })),
        Preference(Preference.PIN_CHORDS, pinChords.toString()),
        Preference(Preference.SONG_COLUMNS, songColumns.name),
        Preference(Preference.FIT_SONG_ON_PAGE, fitSongOnPage.toString()),
        Preference(Preference.COMPACT_SPACING, compactSpacing.toString()),
    )

    /** Makes [responses], latest first, everything moderators answered. Returns once that's stored. */
    fun updateReviewResponses(responses: List<ReviewResponse>) {
        val dated = responses.mapIndexed { index, response -> response.copy(reviewedAt = (responses.size - index).toLong()) }
        if (!backend.replaceReviewResponses(dated)) return
        runBlocking { database.dataAccess().replaceReviewResponses(dated) }
        // a fetch that started before could store the old ones again
        container.reviews.refreshNow()
    }

    /** Signs in or out, and gives the account Pro from the App Store and makes it an admin, or no longer, signed in or not */
    fun updateAccount(isSignedIn: Boolean, hasPro: Boolean = false, isAdmin: Boolean = false) {
        val uid = account.uid
        if (hasPro && !accounts.hasPro(uid)) accounts.grantPro(uid, (Clock.System.now() + 30.days).toEpochMilliseconds(), source = "app_store")
        if (!hasPro) accounts.endPro(uid)
        accounts.makeAdmin(uid, isAdmin)
        if (isAdmin) backend.admins += uid else backend.admins -= uid
        signIn(if (isSignedIn) account else null)
    }

    /** Signs in as [user], or out if it's null, on every server */
    private fun signIn(user: AccountUser?) {
        if (accounts.currentUser.value == user) return
        backend.signedInUid = user?.uid
        remotePlaylists.signedInUid = user?.uid
        accounts.signIn(user)
    }

    /** [accounts], with only [account] to sign in to */
    private inner class SampleAuth : AccountAuth by accounts {
        override suspend fun signInWithGoogleIdToken(idToken: String) = signIn()

        override suspend fun signInWithAppleIdToken(idToken: String, rawNonce: String) = signIn()

        override suspend fun signInWithCustomToken(token: String) = signIn()

        override suspend fun signInWithEmailLink(email: String, link: String) = signIn()

        override fun signOut() = signIn(null)

        /** Signs in to [account] */
        private suspend fun signIn() = withContext(Dispatchers.Main) {
            // first, as the popup that asked to sign in closes once its ViewModel knows, which drops what it was for
            onAccountChanged(true, accounts.hasPro(account.uid))
            signIn(account)
        }
    }

    /**
     * A draft with this summary: what's written is its first line in a new tab, and the tab as it is in a new version or fix. If [tabChanged],
     * a fix is to an older version of the tab, with its first line added.
     */
    private fun DraftSummary.toDraft(tabChanged: Boolean): TabDraft {
        val fixesOlderTab = tabChanged && kind == DraftKind.Fix
        val tab = startedFrom?.takeIf { kind != DraftKind.NewTab }?.let(backend::tab)
        val written = buildJsonObject {
            put("content", if (fixesOlderTab) "${tab?.content.orEmpty()}\n\n[Outro]\n$firstLine" else tab?.content ?: firstLine)
            put("capo", tab?.capo ?: 0)
            put("tuning", tab?.let { TabTuning.fromStringOrNull(it.tuning) }?.name)
            put("songId", songId)
        }
        // CreateTabViewModel.Draft, whose fields without a default are all here; SampleAppTest fails if that changes
        val draft = buildJsonObject {
            put("editing", written)
            putJsonObject("baseline") { put("songId", songId) }
            put("baselineContent", "")
            if (fixesOlderTab) {
                // without content, so it differs from the tab as it is
                putJsonObject("original") {
                    put("content", "")
                    put("versionDescription", "")
                    put("difficulty", TabDifficulty.NotSet.name)
                    put("tuning", JsonNull)
                    put("capo", 0)
                }
            } else {
                put("original", JsonNull)
            }
            put("originalContent", JsonNull)
            put("songName", songName)
            put("artistName", artistName)
            put("newSongArtistId", JsonNull)
            put("keepPrivate", true)
            put("hasPendingFix", false)
            put("submitted", false)
            put("createdTabId", JsonNull)
            put("isSavedDraft", true)
        }
        return TabDraft(editor, draft.toString(), songId, songName, artistName, firstLine, editedAt)
    }

    /** [backend], which says when a tab was saved, suggests [searches], and can fail to load a song or find anything */
    private inner class SavingBackend : TabsBackend by backend {
        override val sharing: TabSharingBackend = SavingSharing()

        override suspend fun createTab(tab: TabRequestType, isPrivate: Boolean): Tab = backend.createTab(tab, isPrivate).also { saved(it.tabId) }

        override suspend fun updateOwnTab(update: TabEditRequestType, resubmit: Boolean, forgetAnswer: Boolean) {
            backend.updateOwnTab(update, resubmit, forgetAnswer)
            saved(update.tab_id)
        }

        // not found rather than an exception, which would be reported as an error
        override suspend fun fetchSongDetails(songId: String): SongRequestType? =
            if (songLoadFails) null.also { songLoadFails = false } else backend.fetchSongDetails(songId)

        override suspend fun search(title: String, artistId: String?, page: Int, types: Set<TabType>): SearchRequestType {
            if (title.equals(OFFLINE, ignoreCase = true)) offline()
            return backend.search(title, artistId, page, types)
        }

        override suspend fun fetchTabsBySongId(songId: String): List<Tab> = if (songId == OFFLINE) offline() else backend.fetchTabsBySongId(songId)

        override suspend fun searchSuggest(query: String, scope: SearchScope?): SearchSuggestions? {
            val key = TabRepository.suggestionKey(query)
            if (scope != null || key.isBlank()) return backend.searchSuggest(query, scope)
            return SearchSuggestions(key, searches.filter { key in it && it != key })
        }

        /** Fails as without internet */
        private fun offline(): Nothing = throw TabsBackend.NoInternetException("The sample $OFFLINE can't be loaded")
    }

    /** [backend]'s sharing, which says when who can read a tab changed */
    private inner class SavingSharing : TabSharingBackend by backend {
        override suspend fun joinTab(tabId: String, uid: String, access: Map<String, Any>) {
            backend.joinTab(tabId, uid, access)
            saved(tabId)
        }

        override suspend fun removeTabReader(tabId: String, uid: String) {
            backend.removeTabReader(tabId, uid)
            saved(tabId)
        }
    }

    /** Tells [onTabSaved] about the tab [tabId] as it is online */
    private suspend fun saved(tabId: String) {
        val tab = backend.tab(tabId) ?: return
        withContext(Dispatchers.Main) { onTabSaved(tab) }
    }

    /** The app's container */
    private inner class SampleContainer : AppContainer(
        edition = edition,
        platform = AppPlatform.IOS,
        database = database,
        backend = SavingBackend(),
        auth = SampleAuth(),
        googleSignIn = FakeGoogleSignIn(),
        passkeys = SamplePasskeys(),
        entitlements = accounts,
        accountFunctions = accounts,
        purchases = { if (edition.proAvailable) FakePlayStore(ProPurchases.Store.AppStore, yearlyPrice = "$8.99", monthlyPrice = "$0.99") else NoProPurchases },
        remotePlaylists = remotePlaylists,
        remoteTags = FakeRemoteTagStore(),
        remoteSavedSearches = FakeRemoteSavedSearchStore(),
        documents = FakeDocuments(),
        tabPdfWriter = FakeTabPdfWriter(),
        feedback = FeedbackSender { _, _ -> true },
        newAudioInput = { SampleMicrophone() },
        newAudioOutput = { FakeSpeaker() },
        compactDatabase = {},
        sponsorshipSource = accounts,
        castTransport = tv,
    ) {
        /** Only the repositories' own work, without what else a start of the app fetches and reports */
        fun start() = startRepositories()
    }

    /** A flat guitar string, or noise once [isNoisy], which is only known after a tab has its microphone */
    private inner class SampleMicrophone : AudioInput {
        override val sampleRate: Int = 48_000

        override fun windows(windowSize: Int, hopSize: Int): Flow<FloatArray> = (if (isNoisy) NoisyRoom() else FlatGuitar()).windows(windowSize, hopSize)
    }

    private companion object {
        /** The search, and the ID of the song, that can't be loaded, for screenshots of that */
        const val OFFLINE = "offline"
    }
}

/** Passkeys the user always picks one of: the one made on their computer to sign in, and a new one to add */
private class SamplePasskeys : Passkeys {
    /** How many were made here */
    private var made = 0

    override val isAvailable: Boolean = true

    override val deviceName: String = "iPhone"

    override suspend fun create(host: UiHost, optionsJson: String): Passkeys.Result = Passkeys.Result.Answer("iphone-${made++}")

    override suspend fun get(host: UiHost, optionsJson: String): Passkeys.Result = Passkeys.Result.Answer(COMPUTER)

    companion object {
        /** The ID of the passkey made on the user's computer */
        const val COMPUTER = "computer"
    }
}
