package com.gbros.tabslite.testing

import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.gbros.tabslite.AppContainer
import com.gbros.tabslite.AppPlatform
import com.gbros.tabslite.Edition
import com.gbros.tabslite.IosViewModels
import com.gbros.tabslite.data.AppDatabase
import com.gbros.tabslite.data.FontStyle
import com.gbros.tabslite.data.NoGoogleSignIn
import com.gbros.tabslite.data.NoProPurchases
import com.gbros.tabslite.data.servertypes.SongRequestType
import com.gbros.tabslite.data.servertypes.TabEditRequestType
import com.gbros.tabslite.data.servertypes.TabRequestType
import com.gbros.tabslite.data.tab.DraftKind
import com.gbros.tabslite.data.tab.DraftSummary
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.data.tab.TabDifficulty
import com.gbros.tabslite.data.tab.TabDraft
import com.gbros.tabslite.data.tab.TabTuning
import com.gbros.tabslite.data.tag.SongTag
import com.gbros.tabslite.data.tag.TaggedTab
import com.gbros.tabslite.utilities.FeedbackSender
import com.gbros.tabslite.utilities.TabsBackend
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/**
 * The real app over the fakes and a database in memory, for the iOS app's `-fakes`, previews and tests, which fill it with [update] and
 * [updateTags]. The callbacks run on the main thread: [onTabSaved] before the ViewModel that saved a tab knows it did, [onDraftsChanged] with
 * every draft, and [onTagsChanged] with every tag, by name, and the IDs of the tabs with each, by the tag's ID (left out if it has none).
 */
class SampleApp(
    private val onTabSaved: (Tab) -> Unit,
    onDraftsChanged: (List<DraftSummary>) -> Unit,
    onTagsChanged: (List<SongTag>, Map<Int, Set<String>>) -> Unit,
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
    }

    /**
     * Makes [tabs] the ones online and on the device, [drafts] the unfinished ones (one it doesn't have yet is made up from its summary), and
     * [signedInUid] the account, or null for none. Returns once that's stored, so a ViewModel made next sees it. With [tabsChangedSinceDrafts]
     * the fixes made up are to an older version of their tab, and with [songLoadFails] the next load of a song's details fails.
     */
    fun update(tabs: List<Tab>, drafts: List<DraftSummary>, signedInUid: String?, fontStyle: FontStyle, tabsChangedSinceDrafts: Boolean = false, songLoadFails: Boolean = false) {
        this.songLoadFails = songLoadFails
        backend.replaceTabs(tabs)
        signIn(signedInUid)
        val dataAccess = database.dataAccess()
        runBlocking {
            dataAccess.upsertAll(tabs)
            container.settings.setFontStyle(fontStyle)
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

    /** Signs in to the account [uid], or out if it's null */
    fun signIn(uid: String?) {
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

    /** The app's container. In the edition without Pro, since nothing it's used for so far needs that. */
    private inner class SampleContainer : AppContainer(
        edition = Edition.FREE,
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
        newAudioInput = { FakeMicrophone() },
        newAudioOutput = { FakeSpeaker() },
        compactDatabase = {},
        sponsorshipSource = accounts,
    ) {
        /** Only the repositories' own work, without what else a start of the app fetches and reports */
        fun start() = startRepositories()
    }
}
