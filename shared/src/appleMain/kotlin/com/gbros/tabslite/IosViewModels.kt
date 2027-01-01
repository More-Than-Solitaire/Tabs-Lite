package com.gbros.tabslite

import com.gbros.tabslite.data.search.SearchDefinition
import com.gbros.tabslite.ui.tags.ManageTagsViewModel
import com.gbros.tabslite.data.sync.SharingRules
import com.gbros.tabslite.data.tab.TabType
import com.gbros.tabslite.data.tuner.TunerInstrument
import com.gbros.tabslite.ui.account.AccountViewModel
import com.gbros.tabslite.ui.account.SignInPromptViewModel
import com.gbros.tabslite.ui.account.TvApprovalViewModel
import com.gbros.tabslite.ui.cast.CastBarViewModel
import com.gbros.tabslite.ui.cast.CastPickerViewModel
import com.gbros.tabslite.ui.common.JoinViewModel
import com.gbros.tabslite.ui.common.SponsorNoticeViewModel
import com.gbros.tabslite.ui.common.TabSharingViewModel
import com.gbros.tabslite.ui.create.CreateTabViewModel
import com.gbros.tabslite.ui.drafts.DraftsViewModel
import com.gbros.tabslite.ui.home.HomeViewModel
import com.gbros.tabslite.ui.home.StorageStatus
import com.gbros.tabslite.ui.playlist.PlaylistViewModel
import com.gbros.tabslite.ui.playlist.SharedPlaylistViewModel
import com.gbros.tabslite.ui.review.ReviewResponsesViewModel
import com.gbros.tabslite.ui.search.SearchViewModel
import com.gbros.tabslite.ui.search.SongVersionViewModel
import com.gbros.tabslite.ui.settings.AdvancedSettingsViewModel
import com.gbros.tabslite.ui.tab.TabPageLayout
import com.gbros.tabslite.ui.tab.TabViewModel
import com.gbros.tabslite.ui.tuner.TunerViewModel
import com.gbros.tabslite.ui.tuner.TuningPickerViewModel
import com.gbros.tabslite.utilities.UsageMetrics
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.useContents
import platform.UIKit.UIScreen

/** The shorter side of this device's screen, in points, however it's turned */
@OptIn(ExperimentalForeignApi::class)
private fun shortSideOfScreen(): Float = UIScreen.mainScreen.bounds.useContents { minOf(size.width, size.height) }.toFloat()

/**
 * The ViewModels of the iOS and tvOS apps' screens, from the [ViewModels] every platform shares. Kotlin default arguments aren't Swift
 * defaults, so the defaults are filled in here rather than in Swift.
 */
class IosViewModels(
    /** The repositories and services the ViewModels are built with */
    private val app: AppContainer,
    /** The size tabs are shown at until the user zooms, in points */
    private val defaultFontSize: Float,
) {
    /** For the iPhone and iPad app, with the size of Android's body text, made bigger on an iPad */
    constructor(app: AppContainer) : this(app, defaultFontSize = TabPageLayout.defaultFontSize(systemDefaultSp = 16f, smallestScreenWidthDp = shortSideOfScreen()))

    /** The factory every platform shares */
    private val factory get() = app.viewModels

    /** The home screen's ViewModel; [recentlyPlayedName] is what this language calls the "Recently played" saved search */
    fun home(recentlyPlayedName: String): HomeViewModel =
        // iOS doesn't watch for full storage, so the storage-full banner never shows there
        factory.home(recentlyPlayedName, StorageStatus.Available)

    /** The ViewModel of the results of searching for [definition] */
    fun search(definition: SearchDefinition): SearchViewModel = factory.search(definition)

    /** The search screen's ViewModel, showing the saved search with [id] */
    fun savedSearch(id: Int): SearchViewModel = factory.savedSearch(id)

    /** The search screen's ViewModel, listing the songs of the artist [artistId]; the search bar starts with [artistName], or empty if it's blank */
    fun artistSongs(artistId: String, artistName: String): SearchViewModel = factory.artistSongs(artistId, artistName)

    /** The ViewModel of the versions of the song [songId], showing [type] first if it has any */
    fun songVersions(songId: String, type: TabType?): SongVersionViewModel = factory.songVersions(songId, type)

    /** The tab screen's ViewModel for the tab [tabId]; [openedWithInvite] says whether it was opened from an invite link */
    fun tab(tabId: String, openedWithInvite: Boolean, openedFromLink: Boolean): TabViewModel =
        factory.tab(tabId, entryId = null, defaultFontSize, openedWithInvite = openedWithInvite, openedFromLink = openedFromLink)

    /** The tab screen's ViewModel for the tab [tabId] a phone opened on this TV; transposing it here isn't saved, as the phone does that */
    fun castTab(tabId: String): TabViewModel = factory.tab(tabId, entryId = null, defaultFontSize, openedFrom = UsageMetrics.TabSource.REMOTE)

    /** The tab screen's ViewModel for the playlist entry [entryId] */
    fun playlistEntry(entryId: Int): TabViewModel = factory.tab(tabId = null, entryId, defaultFontSize)

    /** The same for an entry of the tab that's open, which was just added to the playlist, so it isn't counted as opened again */
    fun addedPlaylistEntry(entryId: Int): TabViewModel =
        factory.tab(tabId = null, entryId, defaultFontSize, openedFrom = UsageMetrics.TabSource.ADDED_TO_PLAYLIST)

    /** The playlist screen's ViewModel for the playlist [playlistId] */
    fun playlist(playlistId: Int): PlaylistViewModel = factory.playlist(playlistId)

    /** The ViewModel of the list to rename and delete tags in */
    fun manageTags(): ManageTagsViewModel = factory.manageTags()

    /** The ViewModel of the playlist shared with the share ID [shareId] */
    fun sharedPlaylist(shareId: String): SharedPlaylistViewModel = factory.sharedPlaylist(shareId)

    /**
     * The create screen's ViewModel. [tabId] is the tab a new version starts from, [importFile] a document
     * whose text is imported, [songQuery] the song search to start with when [songId] is null, and [draft] the
     * editor of the draft to carry on from.
     */
    fun createTab(songId: String?, tabId: String?, editTabId: String?, importFile: String?, editOwn: Boolean, songQuery: String?, draft: String?): CreateTabViewModel = factory.createTab(
        songId = songId,
        startingTabId = tabId,
        editTabId = editTabId,
        editOwn = editOwn,
        importFile = importFile?.let { document -> { app.documents.readText(document) ?: throw IllegalStateException("Couldn't read the file to import") } },
        songQuery = songQuery,
        draft = draft,
    )

    /** The tuner screen's ViewModel */
    fun tuner(): TunerViewModel = factory.tuner()

    /** The tuning picker's ViewModel, showing [instrument]'s tunings, or the list of instruments if null */
    fun tuningPicker(instrument: TunerInstrument?): TuningPickerViewModel = factory.tuningPicker(instrument)

    /** The advanced settings screen's ViewModel */
    fun advancedSettings(): AdvancedSettingsViewModel = factory.advancedSettings()

    /** The ViewModel of the list of moderators' answers */
    fun reviewResponses(): ReviewResponsesViewModel = factory.reviewResponses()

    /** The ViewModel of the list of the user's unfinished tabs */
    fun drafts(): DraftsViewModel = factory.drafts()

    /** The account screen's ViewModel */
    fun account(): AccountViewModel = factory.account()

    /** The ViewModel of the popup that asks to sign in for what was just tapped */
    fun signInPrompt(): SignInPromptViewModel = factory.signInPrompt()

    /** The ViewModel of the screen that signs a TV in to this account, with the code from the link that opened it, or null */
    fun tvApproval(linkCode: String?): TvApprovalViewModel = factory.tvApproval(linkCode)

    /** Joining the private tab [id] with the invite [secret] from its link */
    fun joinTab(id: String, secret: String): JoinViewModel = factory.join(SharingRules.Target.Tab, id, secret)

    /** [id] is the playlist's share ID. */
    fun joinPlaylist(id: String, secret: String): JoinViewModel = factory.join(SharingRules.Target.Playlist, id, secret)

    /** The sharing sheet of the private tab [tabId] */
    fun tabSharing(tabId: String): TabSharingViewModel = factory.tabSharing(tabId)

    /** The dialog that says who sponsors Pro */
    fun sponsorNotice(): SponsorNoticeViewModel = factory.sponsorNotice()

    /** The cast bar's ViewModel */
    fun castBar(): CastBarViewModel = factory.castBar()

    /** The cast picker's ViewModel */
    fun castPicker(): CastPickerViewModel = factory.castPicker()
}
