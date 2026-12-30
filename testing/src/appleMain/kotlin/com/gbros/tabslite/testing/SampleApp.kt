package com.gbros.tabslite.testing

import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.gbros.tabslite.AppContainer
import com.gbros.tabslite.AppPlatform
import com.gbros.tabslite.Edition
import com.gbros.tabslite.IosViewModels
import com.gbros.tabslite.audio.AudioInput
import com.gbros.tabslite.data.AppDatabase
import com.gbros.tabslite.data.AutoscrollMode
import com.gbros.tabslite.data.FontStyle
import com.gbros.tabslite.data.ImmersiveMode
import com.gbros.tabslite.data.NoGoogleSignIn
import com.gbros.tabslite.data.NoProPurchases
import com.gbros.tabslite.data.PageTurnerMode
import com.gbros.tabslite.data.Preference
import com.gbros.tabslite.data.Settings
import com.gbros.tabslite.data.ThemeSelection
import com.gbros.tabslite.data.chord.ChordNotation
import com.gbros.tabslite.data.history.Play
import com.gbros.tabslite.data.servertypes.SongRequestType
import com.gbros.tabslite.data.servertypes.TabEditRequestType
import com.gbros.tabslite.data.servertypes.TabRequestType
import com.gbros.tabslite.data.tab.DraftKind
import com.gbros.tabslite.data.tab.DraftSummary
import com.gbros.tabslite.data.tab.ReviewResponse
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.data.tab.TabDifficulty
import com.gbros.tabslite.data.tab.TabDraft
import com.gbros.tabslite.data.tab.TabTuning
import com.gbros.tabslite.data.tag.SongTag
import com.gbros.tabslite.data.tag.TaggedTab
import com.gbros.tabslite.data.tuner.Note
import com.gbros.tabslite.data.tuner.StoredCustomTuning
import com.gbros.tabslite.data.tuner.TunerMode
import com.gbros.tabslite.data.tuner.Tuning
import com.gbros.tabslite.utilities.FeedbackSender
import com.gbros.tabslite.utilities.TabsBackend
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import kotlin.math.PI
import kotlin.math.sin

/**
 * The real app over the fakes and a database in memory, for the iOS and Apple TV apps' `-fakes`, previews and tests, which fill it with the
 * `update` functions. The callbacks run on the main thread.
 */
class SampleApp(
    /** The edition the screens are for */
    private val edition: Edition = Edition.FULL,
    /** Gets each tab that's saved, before the ViewModel that saved it knows it was */
    private val onTabSaved: (Tab) -> Unit = {},
    /** Gets every draft */
    onDraftsChanged: (List<DraftSummary>) -> Unit = {},
    /** Gets every tag, by name, and the IDs of the tabs with each, by the tag's ID (left out if it has none) */
    onTagsChanged: (List<SongTag>, Map<Int, Set<String>>) -> Unit = { _, _ -> },
    /** Gets the settings when one that [updateSettings] sets changed */
    onSettingsChanged: (Settings) -> Unit = {},
    /** The play history is empty now */
    onPlayHistoryCleared: () -> Unit = {},
) {
    /** The tabs online */
    private val backend = FakeTabsBackend()

    /** Who is signed in */
    private val accounts = FakeAccountServer()

    /** The account's playlists online, which nothing shows */
    private val remotePlaylists = FakeRemotePlaylistStore()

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
    val viewModels = IosViewModels(container)

    init {
        MainScope().launch { container.tabs.drafts.collect { onDraftsChanged(it) } }
        MainScope().launch { combine(container.tags.tags, container.tags.tabsByTag, ::Pair).collect { (tags, tabsByTag) -> onTagsChanged(tags, tabsByTag) } }
        MainScope().launch { container.settings.settings.distinctUntilChangedBy { it.toPreferences() }.collect { onSettingsChanged(it) } }
        MainScope().launch { container.playHistory.hasHistory.collect { if (!it) onPlayHistoryCleared() } }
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
            dataAccess.upsertAll(tabs)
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
    ) {
        val settings = Settings(
            fontStyle = fontStyle, useFlats = useFlats, appTheme = appTheme, autoscrollMode = autoscrollMode, autoscrollButtonOpacity = autoscrollButtonOpacity,
            immersiveMode = immersiveMode, pageTurnerMode = pageTurnerMode, chordNotation = chordNotation, adminMode = adminMode, keepPlayHistory = keepPlayHistory,
            tunerTuningId = tunerTuningId, tunerMode = tunerMode, tunerA4Hz = tunerA4Hz, tunerHaptics = tunerHaptics, customTunings = customTunings,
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
    )

    /** Makes the tabs of [plays] the ones in the play history; one that's there already keeps its times. Returns once that's stored. */
    fun updatePlayHistory(plays: List<Play>) {
        val dataAccess = database.dataAccess()
        runBlocking {
            val stored = dataAccess.observeOpenedTabs().first().map { it.tabId }
            // added before the others go, so a history that's only replaced is never told of as cleared
            plays.filter { it.tabId !in stored }.forEach { dataAccess.insert(it) }
            dataAccess.removeFromPlayHistory(stored - plays.map { it.tabId }.toSet())
        }
    }

    /** Makes [responses], latest first, everything moderators answered. Returns once that's stored. */
    fun updateReviewResponses(responses: List<ReviewResponse>) {
        val dated = responses.mapIndexed { index, response -> response.copy(reviewedAt = (responses.size - index).toLong()) }
        if (!backend.replaceReviewResponses(dated)) return
        runBlocking { database.dataAccess().replaceReviewResponses(dated) }
        // a fetch that started before could store the old ones again
        container.reviews.refreshNow()
    }

    /** Signs in to the account [uid], or out if it's null, and gives the account Pro and makes it an admin, or no longer */
    fun updateAccount(uid: String?, hasPro: Boolean = false, isAdmin: Boolean = false) {
        if (uid != null) {
            if (hasPro && !accounts.hasPro(uid)) accounts.grantPro(uid)
            if (!hasPro) accounts.endPro(uid)
            accounts.makeAdmin(uid, isAdmin)
            if (isAdmin) backend.admins += uid else backend.admins -= uid
        }
        if (backend.signedInUid == uid && accounts.currentUser.value?.uid == uid) return
        backend.signedInUid = uid
        remotePlaylists.signedInUid = uid
        accounts.signInAs(uid)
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

    /** [backend], which says when a tab was saved, and can fail to load a song */
    private inner class SavingBackend : TabsBackend by backend {
        override suspend fun createTab(tab: TabRequestType, isPrivate: Boolean): Tab = backend.createTab(tab, isPrivate).also { saved(it.tabId) }

        override suspend fun updateOwnTab(update: TabEditRequestType, resubmit: Boolean, forgetAnswer: Boolean) {
            backend.updateOwnTab(update, resubmit, forgetAnswer)
            saved(update.tab_id)
        }

        // not found rather than an exception, which would be reported as an error
        override suspend fun fetchSongDetails(songId: String): SongRequestType? =
            if (songLoadFails) null.also { songLoadFails = false } else backend.fetchSongDetails(songId)

        /** Tells [onTabSaved] about the tab [tabId] as it is online */
        private suspend fun saved(tabId: String) {
            val tab = backend.tab(tabId) ?: return
            withContext(Dispatchers.Main) { onTabSaved(tab) }
        }
    }

    /** The app's container */
    private inner class SampleContainer : AppContainer(
        edition = edition,
        platform = AppPlatform.IOS,
        database = database,
        backend = SavingBackend(),
        auth = accounts,
        googleSignIn = NoGoogleSignIn,
        entitlements = accounts,
        accountFunctions = accounts,
        purchases = { NoProPurchases },
        remotePlaylists = remotePlaylists,
        remoteTags = FakeRemoteTagStore(),
        remoteSavedSearches = FakeRemoteSavedSearchStore(),
        documents = FakeDocuments(),
        tabPdfWriter = FakeTabPdfWriter(),
        feedback = FeedbackSender { _, _ -> false },
        newAudioInput = { FlatGuitar() },
        newAudioOutput = { FakeSpeaker() },
        compactDatabase = {},
        sponsorshipSource = accounts,
    ) {
        /** Only the repositories' own work, without what else a start of the app fetches and reports */
        fun start() = startRepositories()
    }
}

/** A microphone that hears a guitar's A string as someone turns its peg, always a little flat */
private class FlatGuitar : AudioInput {
    override val sampleRate: Int = 48_000

    override fun windows(windowSize: Int, hopSize: Int): Flow<FloatArray> = flow {
        var seconds = 0.0
        while (true) {
            // from 22 to 6 cents flat and back, so it's never in tune
            val hz = Note.frequency(A_STRING + (-14 + 8 * sin(seconds * 1.5)) / 100)
            emit(FloatArray(windowSize) { i -> (0.5 * sin(2 * PI * hz * i / sampleRate)).toFloat() })
            delay(hopSize * 1000L / sampleRate)
            seconds += hopSize.toDouble() / sampleRate
        }
    }

    private companion object {
        /** The A string's MIDI note */
        const val A_STRING = 45.0
    }
}
