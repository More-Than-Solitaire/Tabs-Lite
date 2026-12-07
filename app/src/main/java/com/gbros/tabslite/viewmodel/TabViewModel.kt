package com.gbros.tabslite.viewmodel

import android.Manifest
import android.content.ContentResolver
import android.content.Context
import android.content.res.Resources.NotFoundException
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.SystemClock
import android.provider.DocumentsContract
import android.util.Log
import androidx.annotation.RequiresPermission
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.buildAnnotatedString
import androidx.lifecycle.LiveData
import androidx.lifecycle.MediatorLiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.asLiveData
import androidx.lifecycle.distinctUntilChanged
import androidx.lifecycle.map
import androidx.lifecycle.switchMap
import androidx.lifecycle.viewModelScope
import com.gbros.tabslite.LoadingState
import com.gbros.tabslite.R
import com.gbros.tabslite.audio.AudioInput
import com.gbros.tabslite.audio.ChordFollowListener
import com.gbros.tabslite.audio.ChordFollowState
import com.gbros.tabslite.audio.ChordFollowStatus
import com.gbros.tabslite.data.AccountRepository
import com.gbros.tabslite.data.AutoscrollMode
import com.gbros.tabslite.data.DataAccess
import com.gbros.tabslite.data.PlaylistRepository
import com.gbros.tabslite.data.FontStyle
import com.gbros.tabslite.data.PageTurnerMode
import com.gbros.tabslite.data.SettingsRepository
import com.gbros.tabslite.data.TabRepository
import com.gbros.tabslite.data.chord.Chord
import com.gbros.tabslite.data.chord.ChordEvent
import com.gbros.tabslite.data.chord.ChordSequence
import com.gbros.tabslite.data.chord.ChordVariation
import com.gbros.tabslite.data.chord.Instrument
import com.gbros.tabslite.data.chord.PianoChord
import com.gbros.tabslite.data.chord.PianoChordVoicing
import com.gbros.tabslite.data.playlist.Playlist
import com.gbros.tabslite.data.playlist.PlaylistTab
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.data.tab.TabContentBlock
import com.gbros.tabslite.data.tab.TabLink
import com.gbros.tabslite.data.tab.TabType
import com.gbros.tabslite.data.tab.tabType
import com.gbros.tabslite.data.tab.TabWithTranspose
import com.gbros.tabslite.data.tab.TablatureTranspose
import com.gbros.tabslite.utilities.TabsBackend
import com.gbros.tabslite.utilities.TAG
import com.gbros.tabslite.utilities.UsageMetrics
import com.gbros.tabslite.utilities.combine
import com.gbros.tabslite.view.tabview.ITabViewState
import com.gbros.tabslite.view.usermessage.UserMessage
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.launch

// font size constraints, measured in sp
private const val MIN_FONT_SIZE_SP = 6f
private const val MAX_FONT_SIZE_SP = 42f

/**
 * Tabs with fewer chords than this aren't worth following along with
 */
private const val MIN_CHORDS_TO_FOLLOW = 4

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel(assistedFactory = TabViewModel.TabViewModelFactory::class)
class TabViewModel
@AssistedInject constructor(
    @Assisted private val providedTabId: String? = null,
    @Assisted private val entryId: Int? = null,
    @Assisted private val defaultFontSize: Float,
    @Assisted private val dataAccess: DataAccess,
    @Assisted private val tabs: TabRepository,
    @Assisted private val playlists: PlaylistRepository,
    @Assisted private val account: AccountRepository,
    @Assisted private val urlHandler: UriHandler,
    @Assisted private val onNavigateToPlaylistEntry: (Int) -> Unit,
    @Assisted private val audioInput: AudioInput? = null,
    @Assisted private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel(), ITabViewState {

    //#region dependency injection factory

    @AssistedFactory
    interface TabViewModelFactory {
        fun create(tabId: String? = null, entryId: Int? = null, defaultFontSize: Float, dataAccess: DataAccess, tabs: TabRepository, playlists: PlaylistRepository, account: AccountRepository, urlHandler: UriHandler, navigateToPlaylistEntryById: (Int) -> Unit, audioInput: AudioInput? = null, ioDispatcher: CoroutineDispatcher = Dispatchers.IO): TabViewModel
    }

    //#endregion

    private val settings = SettingsRepository(dataAccess)

    //#region private methods

    /**
     * Handle transposition by a set number of steps. Transposes the tab content, saves the updated
     * transpose value to the playlist if the tab is favorited or in a playlist, and ensures all the
     * new chords are downloaded for quick access
     */
    private fun transpose(numHalfSteps: Int) {
        val currentTab = tab.value
        val currentTranspose = transpose.value
        if (currentTab != null && currentTranspose != null) {

            val newTranspose = (currentTranspose + numHalfSteps) % 12  // update tab.transpose variable

            // if tab is in a playlist or favorite, save the transposition preference to the db
            CoroutineScope(ioDispatcher).launch {
                playlists.saveTranspose(playlistTab.value?.entry?.entryId, currentTab.tabId, newTranspose)

                // backup transposition in case this tab's not in a playlist or favorited. This is only used when the tab.transpose value from the database is null
                nonPlaylistTranspose.postValue(newTranspose)
            }
        } else {
            Log.e(TAG, "Transpose button clicked while tab was null.")
        }
    }

    //#region autoscroll

    /**
     * Autoscroll slider midpoint (default starting speed). Should be between [minDelay] and [maxDelay]
     */
    private val middleDelay: Float = 15f
    /**
     * Autoscroll shortest delay between 1px scrolls (fastest speed)
     */
    private val minDelay: Float = 1f  // fastest speed
    /**
     * Autoscroll longest delay between 1px scrolls (slowest speed)
     */
    private val maxDelay: Float = 75f // slowest speed
    /**
     * Maps the autoscroll slider value to the delay between 1px scrolls for autoscroll
     */
    private val mapAutoscrollSliderToScrollDelay = getValueMapperFunction(minOutput = minDelay, middleOutput = maxDelay - middleDelay, maxOutput = maxDelay)

    /**
     * Creates a quadratic function that maps 0f..1f to [minOutput]..[maxOutput] where 0.5f maps to [middleOutput]
     */
    private fun getValueMapperFunction(minOutput: Float, middleOutput: Float, maxOutput: Float): (x: Float) -> Float {
        val coefficients = findQuadraticCoefficients(y1 = minOutput, y2 = middleOutput, y3 = maxOutput)

        val (a, b, c) = coefficients
        return {
                x: Float ->
            val returnVal = (a * (x * x)) + (b * x) + c
            (maxOutput - returnVal).coerceIn(minimumValue = minOutput, maximumValue = maxOutput)
        }
    }
    private fun findQuadraticCoefficients(y1: Float, y2: Float, y3: Float): Triple<Float, Float, Float> {
        val b = 4 * (y2 - y1) - y3
        val a = (2*y3) - (4 * (y2 - y1)) - (2*y1)
        val c = y1

        return Triple(a, b, c)
    }

    //#endregion autoscroll

    //#region per-tab settings and usage metrics

    /**
     * The tab ID that zoom level and autoscroll speed are saved against. Resolved from the playlist
     * entry if this tab was opened from a playlist.
     */
    @Volatile private var resolvedTabId: String? = providedTabId

    @Volatile private var userAdjustedZoom = false
    @Volatile private var userAdjustedAutoscroll = false
    @Volatile private var zoomRestored = false
    @Volatile private var autoscrollRestored = false
    @Volatile private var autoscrollUsed = false

    private suspend fun getTabIdForSettings(): String? {
        resolvedTabId?.let { return it }
        val tabId = entryId?.let { dataAccess.getEntryById(it)?.tabId }
        resolvedTabId = tabId
        return tabId
    }

    private fun currentDisplayState(): UsageMetrics.TabDisplayState {
        val sliderPosition = autoScrollSpeedSliderPosition.value ?: 0.5f
        return UsageMetrics.TabDisplayState(
            fontSizeSp = fontSizeSp.value ?: defaultFontSize,
            defaultFontSizeSp = defaultFontSize,
            autoscrollSliderPosition = sliderPosition,
            autoscrollDelayMs = mapAutoscrollSliderToScrollDelay(sliderPosition),
        )
    }

    //#endregion

    private fun load(forceReload: Boolean = false) {
        _state.postValue(LoadingState.Loading)
        val reloadJob = CoroutineScope(ioDispatcher).async {
            var tabId = tab.value?.tabId
            if (tabId == null) {
                // tab hasn't loaded yet. try to load the tab via the passed ID
                if (entryId != null) {
                    tabId = dataAccess.getEntryById(entryId)?.tabId
                    if (tabId == null) {
                        Log.e(TAG, "Couldn't get tab from playlist entry $entryId")
                        _state.postValue(LoadingState.Error(R.string.message_tab_load_from_playlist_unexpected_error))
                    }
                } else if (providedTabId != null) {
                    tabId = providedTabId
                } else {
                    Log.e(TAG, "Couldn't load tab in TabViewModel. Both tabId and entryId were null.")
                    _state.postValue(LoadingState.Error(R.string.message_tab_load_unexpected_error, "tabId and entryId both null"))
                }
            }

            if (tabId != null) {
                tabs.load(tabId, forceDownload = forceReload)
            }
        }
        reloadJob.invokeOnCompletion { ex ->
            when (ex) {
                null -> {
                    // success
                    _state.postValue(LoadingState.Success)
                }
                is TabsBackend.NoInternetException -> {
                    Log.i(TAG, "No internet while fetching tab $providedTabId / playlist entry $entryId", ex)
                    _state.postValue(LoadingState.Error(R.string.message_tab_load_no_internet))
                }
                is TabsBackend.UnavailableForLegalReasonsException -> {
                    Log.i(TAG, "Tab ${tab.value?.songName} (${tab.value?.tabId}) unavailable for legal reasons.")
                    _state.postValue(LoadingState.Error(R.string.message_tab_unavailable_for_legal_reasons))
                }
                is NotFoundException -> {
                    // this shouldn't happen. We only get to this page through the app; it's strange to have a tab ID somewhere else, but not found here.
                    Log.e(TAG, "Tab $providedTabId / playlist entry $entryId not found.", ex)
                    if (entryId != null) {
                        _state.postValue(LoadingState.Error(R.string.message_tab_playlist_entry_not_found))
                    } else {
                        _state.postValue(LoadingState.Error(R.string.message_tab_not_found))
                    }
                }
                else -> {
                    Log.e(TAG, "Unexpected error loading tab $providedTabId / playlist entry $entryId: ${ex.message}", ex)
                    _state.postValue(LoadingState.Error(R.string.message_tab_load_unexpected_error, ex.message.toString()))
                }
            }
        }
    }

    /**
     * Create a PDF document from the current tab
     */
    private fun createPdf(): PdfDocument {
        val doc = PdfDocument()
        val pageInfo = PdfDocument.PageInfo.Builder(595, 842, 1).create() // A4 page size

        // Margins
        val leftMargin = 40f
        val topMargin = 50f
        val bottomMargin = 50f

        var currentPageNumber = 1

        fun startNewPage(pageNumber: Int): PdfDocument.Page {
            val newPageInfo = PdfDocument.PageInfo.Builder(pageInfo.pageWidth, pageInfo.pageHeight, pageNumber).create()
            return doc.startPage(newPageInfo)
        }

        var page = startNewPage(currentPageNumber)
        var canvas = page.canvas
        var currentY = topMargin

        // draw title
        val titlePaint = Paint().apply {
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textSize = 18f
            textAlign = Paint.Align.CENTER
            color = android.graphics.Color.BLACK // Explicitly set text color
        }
        val titleX = pageInfo.pageWidth / 2f // center the title on the page
        val title = "${songName.value} - ${artist.value}"
        canvas.drawText(title, titleX, currentY, titlePaint)
        currentY += titlePaint.fontSpacing * 2 // Add some vertical space after the title

        // setup paints for content
        val contentPaint = Paint().apply {
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
            textSize = 12f
            color = android.graphics.Color.BLACK
        }
        val chordTextPaint = Paint().apply {
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textSize = 12f
            color = android.graphics.Color.BLACK
        }

        // Each block is a separate line (or group of lines) with its surrounding line breaks trimmed, so join them with newlines
        val annotatedContent: AnnotatedString = buildAnnotatedString {
            TabContent(urlHandler::openUri, transposedContentString.value ?: "").contentBlocks.forEachIndexed { index, block ->
                if (index > 0) append('\n')
                append(block.content)
            }
        }
        val lineRegex = Regex("(.*)\\R?") // Regex to match a full line including its newline characters; group 1 is the line without them

        lineRegex.findAll(annotatedContent).forEach { lineMatchResult ->
            // The line content without its line break. Trailing spaces are kept because chord annotations can sit on them.
            val line = lineMatchResult.groupValues[1]
            val lineStartOffset = lineMatchResult.range.first

            // Check if there's enough space for both the lyrics and the chords above them, otherwise start a new page
            val requiredSpace = contentPaint.fontSpacing + chordTextPaint.fontSpacing
            if (currentY + requiredSpace > pageInfo.pageHeight - bottomMargin) {
                // Finish current page and start a new one
                doc.finishPage(page)
                page = startNewPage(++currentPageNumber)
                canvas = page.canvas
                currentY = topMargin
            }

            var currentX = leftMargin
            val lineEndOffset = lineStartOffset + line.length

            // Get all chord annotations for the current line
            val lineAnnotations = annotatedContent.getStringAnnotations("chord", lineStartOffset, lineEndOffset)

            var lastCharIndexInLine = 0
            var lastChordRightEdge = 0f // right edge of the last chord drawn above this line, so chords don't overlap
            for (annotation in lineAnnotations) {
                // getStringAnnotations returns annotations that overlap the line, so clamp them to the line's bounds
                val annotationStartInLine = (annotation.start - lineStartOffset).coerceIn(0, line.length)
                val annotationEndInLine = (annotation.end - lineStartOffset).coerceIn(annotationStartInLine, line.length)

                // Draw text before this annotation
                if (annotationStartInLine > lastCharIndexInLine) {
                    val textBefore = line.substring(lastCharIndexInLine, annotationStartInLine)
                    canvas.drawText(textBefore, currentX, currentY, contentPaint)
                    currentX += contentPaint.measureText(textBefore)
                }

                // The character in the main text that the chord is attached to
                val annotatedChar = line.substring(annotationStartInLine, annotationEndInLine)
                val annotatedCharWidth = contentPaint.measureText(annotatedChar)

                // Extract chord name and check if it's an inline chord
                var chordText = annotation.item
                val isInline = chordText.startsWith("{il}")
                if (isInline) {
                    chordText = chordText.substring(4)
                }

                // Draw the chord text above the current position
                if (!isInline) {
                    val chordY = currentY - contentPaint.textSize // Position above the main text line
                    // Push a chord right if it would overlap the previous one, and move the rest of the lyrics with it
                    // so the chord stays above the character it belongs to
                    currentX = maxOf(currentX, lastChordRightEdge)
                    canvas.drawText(chordText, currentX, chordY, chordTextPaint)
                    lastChordRightEdge = currentX + chordTextPaint.measureText("$chordText ")

                    // Draw the annotated character(s) itself
                    canvas.drawText(annotatedChar, currentX, currentY, contentPaint)
                    currentX += annotatedCharWidth // Advance currentX
                } else {
                    // If it's an inline chord, just draw the chord, not the annotated character
                    canvas.drawText(chordText, currentX, currentY, chordTextPaint)
                    currentX += chordTextPaint.measureText(chordText)
                }

                lastCharIndexInLine = annotationEndInLine
            }

            // Draw any remaining text after the last annotation
            if (lastCharIndexInLine < line.length) {
                val remainingText = line.substring(lastCharIndexInLine)
                canvas.drawText(remainingText, currentX, currentY, contentPaint)
            }

            // Move to the next line position
            currentY += contentPaint.fontSpacing * 2f // Add extra spacing for lines with chords
        }

        doc.finishPage(page)
        return doc
    }

    //#endregion

    //#region private data

    /**
     * The playlist entry this tab was opened from, with its tab; null if it wasn't opened from a playlist
     */
    private val playlistTab: LiveData<PlaylistTab?> = if (entryId != null) dataAccess.getPlaylistTab(entryId) else MutableLiveData(null)

    /**
     * The tab, if it wasn't opened from a playlist, with its transposition saved in Favorites
     */
    private val favoriteTab: LiveData<TabWithTranspose?> = if (entryId == null && providedTabId != null) dataAccess.getTabWithFavoriteTranspose(providedTabId) else MutableLiveData(null)

    private val tab: LiveData<Tab?> = if (entryId != null) playlistTab.map { pt -> pt?.tab } else favoriteTab.map { ft -> ft?.tab }

    /**
     * The chord name to look up in the database and display
     */
    private var currentChordToDisplay: MutableLiveData<String> = MutableLiveData("")

    /**
     * The instrument the user picked while viewing this tab, if they did
     */
    private val instrumentChosenHere = MutableLiveData<Instrument>()

    /**
     * The instrument from the settings, except that ukulele chord tabs show ukulele chords to
     * someone who'd otherwise see guitar ones, until they pick an instrument here
     */
    override val chordInstrument: LiveData<Instrument> = MediatorLiveData<Instrument>().apply {
        val preferred = settings.observe { it.instrument }.asLiveData()
        fun update() {
            val fromSettings = preferred.value ?: return  // wait for the settings to load
            val instrument = instrumentChosenHere.value
                ?: if (tab.value?.tabType == TabType.Ukulele && fromSettings == Instrument.Guitar) Instrument.Ukulele else fromSettings
            if (instrument != value) value = instrument
        }
        addSource(preferred) { update() }
        addSource(tab) { update() }
        addSource(instrumentChosenHere) { update() }
    }

    private val currentChordInstrumentCombo: LiveData<Pair<String?, Instrument?>> =
        currentChordToDisplay.combine(chordInstrument) { chord, instrument ->
            Pair(chord, instrument)
        } as MutableLiveData<Pair<String?, Instrument?>>

    override val fontSizeSp: MutableLiveData<Float> = MutableLiveData(defaultFontSize)

    override val allPlaylists: LiveData<List<Playlist>> = dataAccess.getLivePlaylists()

    private val _addToPlaylistDialogSelectedPlaylist: MutableLiveData<Playlist> = MutableLiveData()
    private var addToPlaylistDialogSelectedPlaylist: LiveData<Playlist?> = _addToPlaylistDialogSelectedPlaylist.combine(allPlaylists) { currentSelection, playlistList ->
        currentSelection  // use the current selection if there is one
            ?: if (!playlistList.isNullOrEmpty()) {
                playlistList.first()  // default to the first element in the list of playlists if the list of playlists is populated
            } else {
                null  // fallback to a null selection to let the UI handle the nothing-is-selected case
            }
    }

    //#endregion

    //#region view state

    override val tabId: LiveData<String> = tab.map { t -> t?.tabId ?: "" }

    override val songId: LiveData<String> = tab.map { t -> t?.songId ?: "" }

    override val artistId: LiveData<String?> = tab.map { t -> t?.artistId }

    override val useFlats: LiveData<Boolean> = settings.observe { it.useFlats }.asLiveData()

    override val chordsPinned: LiveData<Boolean> = settings.observe { it.pinChords }.asLiveData()

    override val songName: LiveData<String> = tab.map { t -> t?.songName ?: "" }

    override val version: LiveData<Int> = tab.map { t -> t?.version ?: 0 }

    override val rating: LiveData<Double> = tab.map { t -> t?.rating ?: 0.0 }

    override val votes: LiveData<Int> = tab.map { t -> t?.votes ?: 0 }

    override val canRate: LiveData<Boolean> = account.signedInUid.asLiveData().map { uid -> uid != null }

    /**
     * Loads the user's rating of this tab, so a newer load or a new rating can cancel it
     */
    private var myRatingLoad: Job? = null

    /**
     * The tab and user the shown rating belongs to. The user's rating is reloaded when either changes.
     */
    private val ratingOwner: LiveData<Pair<String, String?>> = tabId.combine(account.signedInUid.asLiveData()) { id, uid ->
        Pair(id.orEmpty(), uid)
    }.distinctUntilChanged()

    override val myRating: MediatorLiveData<Int?> = MediatorLiveData<Int?>(null).apply {
        addSource(ratingOwner) { (id, uid) ->
            myRatingLoad?.cancel()
            value = null
            if (id.isNotEmpty() && uid != null) {
                myRatingLoad = CoroutineScope(ioDispatcher).launch {
                    try {
                        postValue(tabs.myRating(id))
                    } catch (ex: CancellationException) {
                        throw ex
                    } catch (ex: Exception) {
                        Log.w(TAG, "Couldn't load the user's rating of tab $id", ex)
                    }
                }
            }
        }
    }

    // only versions of the same type, so a chords tab's version picker doesn't list bass or drum tabs
    override val songVersions: LiveData<List<Tab>> = tab.switchMap { t ->
        if (t == null) MutableLiveData(listOf()) else tabs.observeVersions(t.songId).map { versions -> versions.filter { it.type == t.type } }.asLiveData()
    }

    override val isFavorite: LiveData<Boolean> = if (entryId != null) dataAccess.playlistEntryExistsInFavorites(entryId) else if (providedTabId != null) dataAccess.tabExistsInFavoritesLive(providedTabId) else MutableLiveData(false)

    /**
     * Whether to display the playlist navigation bar
     */
    override val isPlaylistEntry: LiveData<Boolean> = playlistTab.map { pt -> pt != null && pt.entry.playlistId > 0 }

    override val playlistTitle: LiveData<String> = playlistTab.map { pt -> pt?.entry?.playlistId }.distinctUntilChanged().switchMap { playlistId ->
        if (playlistId == null) MutableLiveData("") else dataAccess.observePlaylist(playlistId).asLiveData().map { playlist -> playlist?.title ?: "" }
    }

    override val playlistNextSongButtonEnabled = playlistTab.map { pt -> pt?.entry?.nextEntryId != null }

    override val playlistPreviousSongButtonEnabled = playlistTab.map { pt -> pt?.entry?.prevEntryId != null }

    override val difficulty: LiveData<String> = tab.map { t -> t?.difficulty ?: "" }

    override val tuning: LiveData<String> = tab.map { t -> t?.tuning ?: "" }

    override val capo: LiveData<Int> = tab.map { t -> t?.capo ?: 0 }

    override val key: LiveData<String> = tab.map { t -> t?.tonalityName ?: "" }
    
    override val author: LiveData<String> = tab.map { t -> t?.contributorUserName ?: "" }

    override val artist: LiveData<String> = tab.map { t -> t?.artistName ?: "" }

    override val fontStylePreference: LiveData<FontStyle> = settings.observe { it.fontStyle }.asLiveData()

    /**
     * What a page turner / foot pedal press does. Page turner support is a Tabs Lite Pro feature,
     * so presses are ignored without Pro.
     */
    override val pageTurnerMode: LiveData<PageTurnerMode> = settings.observe { it.pageTurnerMode }.asLiveData()
        .combine(account.isPlus.asLiveData()) { mode, isPlus ->
            if (isPlus == true) mode ?: PageTurnerMode.Autoscroll else PageTurnerMode.Off
        }

    /**
     * Fallback method of saving transposition while this tab is open, if this tab is not in a playlist or favorites. This is only used when no transposition is saved
     */
    private val nonPlaylistTranspose: MutableLiveData<Int> = MutableLiveData(0)

    /**
     * The transposition saved with the playlist entry, or with the tab in Favorites; null if neither
     */
    private val savedTranspose: LiveData<Int?> = if (entryId != null) playlistTab.map { pt -> pt?.entry?.transpose } else favoriteTab.map { ft -> ft?.transpose }
    override val transpose: LiveData<Int> = savedTranspose.combine(nonPlaylistTranspose) { saved, nonPlaylistTranspose ->
        saved ?: nonPlaylistTranspose ?: 0
    }

    // tab content after transposition (of both tablature fret numbers and chords) and useFlats
    private val transposedContentString: LiveData<String> = tab.combine(transpose, useFlats) { t, tr, f ->
        val currentDbContent = t?.content ?: ""
        val currentTranspose = tr ?: 0
        val useFlats = f == true

        val chordPattern = Regex("\\{ch:([^}]+?)\\}")
        val transposedContent = chordPattern.replace(TablatureTranspose.transpose(currentDbContent, currentTranspose)) {
            val chord = it.groupValues[1]
            "{ch:" + Chord.transposeChord(chord, currentTranspose, useFlats) + "}"
        }

        return@combine transposedContent
    }

    private val tabContent: LiveData<TabContent> = transposedContentString.map { transposed -> TabContent(urlHandler::openUri, transposed) }
    // transposed content converted to a list of TabContentBlock (tags are stripped and chords are annotations not text)
    override val content: LiveData<List<TabContentBlock>> = tabContent.map { tc -> tc.contentBlocks }

    override val hasChords: LiveData<Boolean> = tabContent.map { tc -> tc.chords.isNotEmpty() }

    override val pinnedChordVariations: LiveData<List<ChordVariation>> = tabContent
        .map{c -> c.chords.toList() }
        .combine(chordInstrument) { chords, instrument ->
            if (chords != null && instrument != null && instrument != Instrument.Piano) {
                CoroutineScope(ioDispatcher).launch {
                    // anytime chords or instrument are updated, download the new chords
                    tabs.downloadChords(chords, instrument)
                }
            }
            Pair(chords, instrument)
        }
        .switchMap { (chords, instrument) ->
            if (chords == null || instrument == null) null
            else if (instrument == Instrument.Piano) MutableLiveData(emptyList())  // piano uses pinnedPianoChords
            else dataAccess.getFirstChordVariations(chords, instrument)
        }

    override val pinnedPianoChords: LiveData<List<PianoChordVoicing>> = tabContent.map { c ->
        c.chords.mapNotNull { chord -> PianoChord.voicings(chord)?.firstOrNull() }
    }
    
    private val _state: MutableLiveData<LoadingState> = MutableLiveData(LoadingState.Loading)
    override val state: LiveData<LoadingState> = transposedContentString.combine(_state) { c, _ ->
        // check for an update in status if we're still in Loading (or Failure) state before returning
        if (c != null) {
            if (_state.value != LoadingState.Success && c.isNotEmpty()) {
                _state.postValue(LoadingState.Success)  // content successfully loaded and formatted
            }
        }
        _state.value ?: LoadingState.Loading
    }

    /**
     * Whether we're currently autoscrolling
     */
    private val _autoscrollPaused: MutableLiveData<Boolean> = MutableLiveData(true)
    override val autoscrollPaused: LiveData<Boolean> = _autoscrollPaused

    private var _autoscrollSpeedSliderPosition: MutableLiveData<Float> = MutableLiveData(.5f)
    override val autoScrollSpeedSliderPosition: LiveData<Float> = _autoscrollSpeedSliderPosition

    /**
     * Whether to display the chord fingerings for the current chord
     */
    private val _chordDetailsActive: MutableLiveData<Boolean> = MutableLiveData(false)
    override val chordDetailsActive: LiveData<Boolean> = _chordDetailsActive

    /**
     * The title for the chord details section (usually the name of the active chord being displayed)
     */
    override val chordDetailsTitle: LiveData<String> = currentChordToDisplay

    /**
     * A list of chord fingerings to be displayed in the chord details section
     */
    override val chordDetailsVariations: LiveData<List<ChordVariation>> = currentChordInstrumentCombo.switchMap { (chord, instrument) ->
        if (chord == null || instrument == null || instrument == Instrument.Piano) {
            MutableLiveData(listOf())  // piano uses chordDetailsPianoVoicings
        } else {
            CoroutineScope(ioDispatcher).launch {
                // double check that the chord is downloaded
                tabs.downloadChords(listOf(chord), instrument)
            }
            dataAccess.chordVariations(chord, instrument)
        }
    }

    /**
     * Piano voicings for the chord in the chord details section, generated from the chord name
     */
    override val chordDetailsPianoVoicings: LiveData<List<PianoChordVoicing>> = currentChordToDisplay.map { chord ->
        PianoChord.voicings(chord).orEmpty()
    }

    /**
     * The state of the chord details section (loading until the details have been fetched successfully)
     */
    private val _chordDetailsState: MutableLiveData<LoadingState> = MutableLiveData(LoadingState.Loading)
    override val chordDetailsState: LiveData<LoadingState> = chordDetailsVariations.switchMap { c ->
        // check for an update in status if we're still in Loading (or Failure) state before returning
        if (c != null) {
            _chordDetailsState.postValue(LoadingState.Success)  // chords successfully loaded
        }
        _chordDetailsState
    }

    override val autoscrollDelay: LiveData<Float> = autoScrollSpeedSliderPosition.map { sliderPosition -> mapAutoscrollSliderToScrollDelay(sliderPosition) }

    //#region chord following

    override val chordSequence: LiveData<ChordSequence> = content.map { blocks -> ChordSequence.from(blocks) }

    override val canFollowChords: LiveData<Boolean> = chordSequence.map { sequence -> sequence.events.size >= MIN_CHORDS_TO_FOLLOW }

    /**
     * Whether the microphone was refused or couldn't be opened while this tab was open, which
     * falls back to timed autoscroll until the user picks chord following again
     */
    private val microphoneUnavailable = MutableLiveData(false)

    override val autoscrollButtonOpacity: LiveData<Float> = settings.observe { it.autoscrollButtonOpacity }.asLiveData()

    override val autoscrollMode: LiveData<AutoscrollMode> = settings.observe { it.autoscrollMode }.asLiveData()
        .combine(canFollowChords, microphoneUnavailable) { mode, canFollow, unavailable ->
            if (mode == AutoscrollMode.FollowChords && canFollow == true && unavailable != true) AutoscrollMode.FollowChords else AutoscrollMode.Timed
        }

    /**
     * Whether the screen should be listening to the microphone: chord following is on and playing
     */
    val wantsMicrophone: LiveData<Boolean> = autoscrollMode.combine(autoscrollPaused) { mode, paused ->
        mode == AutoscrollMode.FollowChords && paused == false
    }.distinctUntilChanged()

    private val followState = MutableLiveData<ChordFollowState?>(null)

    /**
     * Whether a listener is running. Positions posted by a listener that has just been stopped can
     * arrive late, so they're only shown while this is true.
     */
    private val listening = MutableLiveData(false)

    override val chordFollowStatus: LiveData<ChordFollowStatus?> = followState.combine(listening) { state, isListening ->
        if (isListening == true) state?.status else null
    }

    override val currentChord: LiveData<ChordEvent?> = combine(followState, chordSequence, listening) { values ->
        val state = values[0] as ChordFollowState?
        val sequence = values[1] as ChordSequence?
        if (values[2] == true && state != null) sequence?.events?.getOrNull(state.eventIndex) else null
    }

    private var listener: ChordFollowListener? = null
    private var listenJob: Job? = null
    @Volatile private var followIndex = 0
    private var followStartedMs: Long? = null
    @Volatile private var chordsFollowed = 0
    @Volatile private var keyOffsetFound = false

    //#endregion

    override val shareUrl: LiveData<String> = tab.map { t -> TabLink.link(t?.tabId.orEmpty()) }

    override fun getShareTitle(context: Context): LiveData<String> = tab.map { t -> t?.let { String.format(format = context.getString(R.string.tab_title), t.songName, it.artistName) } ?: "" }

    override val addToPlaylistDialogSelectedPlaylistTitle: LiveData<String?> = addToPlaylistDialogSelectedPlaylist.map { p -> p?.title }

    override val addToPlaylistDialogConfirmButtonEnabled: LiveData<Boolean> = addToPlaylistDialogSelectedPlaylist.map { p -> p != null }

    private val _userMessage: MutableLiveData<UserMessage?> = MutableLiveData(null)
    override val userMessage: LiveData<UserMessage?> = _userMessage

    //#endregion

    //#region event handling

    fun onExportToPdfClick(exportFile: Uri, contentResolver: ContentResolver) {
        val exportJob = CoroutineScope(ioDispatcher).async {
            val pdfDoc = createPdf()
            contentResolver.openOutputStream(exportFile).use { outputStream ->
                pdfDoc.writeTo(outputStream)
                pdfDoc.close()
                outputStream?.flush()
            }
        }

        exportJob.invokeOnCompletion { ex ->
            if (ex != null) {
                Log.e(TAG, "Unexpected error during PDF export", ex)
                // don't leave an empty or partial file behind
                try {
                    DocumentsContract.deleteDocument(contentResolver, exportFile)
                } catch (deleteEx: Exception) {
                    Log.w(TAG, "Couldn't delete incomplete PDF export", deleteEx)
                }
                _userMessage.postValue(UserMessage(R.string.message_pdf_export_failed, isError = true))
            } else {
                _userMessage.postValue(UserMessage(R.string.message_pdf_export_success))
            }
        }
    }

    /**
     * Called once the UI has shown [userMessage], so it isn't shown again
     */
    fun onUserMessageShown() {
        _userMessage.value = null
    }

    fun onPlaylistNextSongClick() {
        val currentEntry = playlistTab.value?.entry
        if (currentEntry != null) {
            val entryIdToNavigateTo = currentEntry.nextEntryId
            if (entryIdToNavigateTo != null) {
                onNavigateToPlaylistEntry(entryIdToNavigateTo)
            } else {
                Log.w(TAG, "Playlist next song click event triggered while next entry id is null")
            }
        } else {
            Log.w(TAG, "Playlist next song clicked while tab (id: $providedTabId, playlistEntryId: $entryId) is null or not playlist entry: ${tab.value?.toString()}")
        }
    }

    fun onPlaylistPreviousSongClick() {
        val currentEntry = playlistTab.value?.entry
        if (currentEntry != null) {
            val entryIdToNavigateTo = currentEntry.prevEntryId
            if (entryIdToNavigateTo != null) {
                onNavigateToPlaylistEntry(entryIdToNavigateTo)
            } else {
                Log.w(TAG, "Playlist previous song click event triggered while previous entry id is null")
            }
        } else {
            Log.w(TAG, "Playlist previous song clicked while tab (tabId: $providedTabId, playlistEntryId: $entryId) is null or not playlist entry: ${tab.value?.toString()}")
        }
    }

    fun onTransposeResetClick() {
        transpose(-(transpose.value ?: 0))
    }

    fun onTransposeUpClick() {
        transpose(1)
    }

    fun onTransposeDownClick() {
        transpose(-1)
    }

    /**
     * Callback to be called when the user triggers a tab refresh. Tries to retrieve a tab ID if the
     * initial load failed, and re-fetches the tab from the internet
     */
    fun onReload() {
        load(true)
    }

    /**
     * Callback for when a chord is clicked, to display the chord fingering diagram
     */
    @OptIn(ExperimentalTextApi::class)
    fun onChordClick(chord: String) {
        _chordDetailsState.value = LoadingState.Loading
        _chordDetailsActive.postValue(true)
        currentChordToDisplay.postValue(chord)

        // todo: handle link clicks
//        content.value?.getUrlAnnotations(clickLocation, clickLocation)?.firstOrNull()?.item?.let {
//                urlAnnotation ->
//            try {
//                uriHandler.openUri(urlAnnotation.url.trim())
//            } catch (ex: ActivityNotFoundException) {
//                Log.i(TAG, "Couldn't launch URL, copying to clipboard instead")
//                clipboardManager.nativeClipboard.setPrimaryClip(ClipData.newPlainText(urlAnnotation.url.trim(), urlAnnotation.url.trim()))
//            }
//        }
    }

    fun onChordDetailsDismiss() {
        _chordDetailsActive.postValue(false)
    }

    fun onAutoscrollSliderValueChange(newValue: Float) {
        userAdjustedAutoscroll = true
        _autoscrollSpeedSliderPosition.postValue(newValue)
    }

    /**
     * Callback for when the user lifts their finger after adjusting the autoscroll speed. Save the new
     * autoscroll slider position to the database here rather than in [onAutoscrollSliderValueChange]
     * to prevent too many database calls. The position is saved for this tab, and as the global
     * "last used" value that tabs without their own saved speed start from.
     */
    fun onAutoscrollSliderValueChangeFinished() {
        val sliderPosition = autoScrollSpeedSliderPosition.value ?: return
        CoroutineScope(ioDispatcher).launch {
            settings.setAutoscrollSpeed(sliderPosition)
            getTabIdForSettings()?.let { tabId -> dataAccess.setTabAutoscrollPosition(tabId, sliderPosition) }
        }
        UsageMetrics.tabAutoscrollSpeedChanged(currentDisplayState())
    }

    /**
     * Callback for when the Play/Pause button is pressed, to enabled or disable autoscroll
     */
    fun onAutoscrollButtonClick() {
        val starting = autoscrollPaused.value != false
        _autoscrollPaused.postValue(!starting)  // toggle the pause state of autoscroll
        if (starting) {
            autoscrollUsed = true
            UsageMetrics.tabAutoscrollStarted(currentDisplayState(), autoscrollMode.value ?: AutoscrollMode.Timed)
        }
    }

    /**
     * Switch between timed autoscroll and following the chords. Saved for every tab.
     */
    fun onAutoscrollModeChange(mode: AutoscrollMode) {
        if (mode == AutoscrollMode.FollowChords) {
            // picking it again is the way to retry after the microphone was refused
            microphoneUnavailable.value = false
        }
        CoroutineScope(ioDispatcher).launch {
            settings.setAutoscrollMode(mode)
        }
        UsageMetrics.tabAutoscrollModeChanged(mode)
    }

    /**
     * Called with the answer when the microphone permission was asked for to follow chords
     */
    fun onMicrophonePermissionResult(granted: Boolean) {
        if (!granted) {
            microphoneUnavailable.value = true
            _userMessage.value = UserMessage(R.string.message_chord_follow_needs_microphone, isError = true)
        }
    }

    /**
     * Start following the chords through the microphone, from the last known position. Restarts
     * if the tab's chords have changed (e.g. it was transposed).
     */
    @RequiresPermission(Manifest.permission.RECORD_AUDIO)
    fun startListening() {
        val input = audioInput ?: return
        val sequence = chordSequence.value ?: return
        if (sequence.events.isEmpty()) return
        stopListening()

        val newListener = ChordFollowListener(input, sequence, capo.value ?: 0, followIndex.coerceIn(0, sequence.events.size - 1))
        listener = newListener
        listening.value = true
        followStartedMs = SystemClock.elapsedRealtime()
        listenJob = viewModelScope.launch(ioDispatcher) {
            try {
                newListener.states().collect { state ->
                    if (state.eventIndex != followIndex) chordsFollowed++
                    if (state.keyOffset != null) keyOffsetFound = true
                    followIndex = state.eventIndex
                    followState.postValue(state)
                }
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                Log.w(TAG, "Couldn't listen to follow chords", ex)
                microphoneUnavailable.postValue(true)
                _userMessage.postValue(UserMessage(R.string.message_chord_follow_microphone_error, isError = true))
            }
        }
    }

    /**
     * Stop listening to the microphone
     */
    fun stopListening() {
        listenJob?.cancel()
        listenJob = null
        listener = null
        listening.value = false
        followStartedMs?.let { started ->
            UsageMetrics.tabChordFollowEnded((SystemClock.elapsedRealtime() - started) / 1000.0, chordsFollowed, keyOffsetFound)
        }
        followStartedMs = null
        chordsFollowed = 0
        keyOffsetFound = false
    }

    /**
     * Tell chord following where the player is, e.g. after they scrolled the tab by hand
     *
     * @param eventIndex The index in [chordSequence] of the chord the player is at
     */
    fun onFollowPositionSet(eventIndex: Int) {
        followIndex = eventIndex
        listener?.seek(eventIndex)
    }

    fun onFavoriteButtonClick() {
        CoroutineScope(ioDispatcher).launch {
            if(isFavorite.value == true) {
                tab.value?.let { playlists.removeFromFavorites(it.tabId) }
            } else {
                val transpose = transpose.value ?: 0
                tab.value?.let { playlists.addToFavorites(it.tabId, transpose) }
            }
        }
    }

    /**
     * Rate this tab [stars] (1-5). Shows the new rating right away, and puts the old one back if
     * saving it fails.
     */
    fun onRate(stars: Int) {
        val currentTab = tab.value
        if (currentTab == null || account.signedInUid.value == null || stars !in 1..5) {
            Log.w(TAG, "Rating ignored: tab loaded ${currentTab != null}, signed in ${account.signedInUid.value != null}, stars $stars")
            return
        }
        // a rating that's still loading would overwrite this one
        myRatingLoad?.cancel()
        val previous = myRating.value
        myRating.value = stars
        CoroutineScope(ioDispatcher).launch {
            try {
                val result = tabs.rateTab(currentTab, stars)
                myRating.postValue(result.stars)
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                Log.w(TAG, "Couldn't rate tab ${currentTab.tabId}", ex)
                myRating.postValue(previous)
                _userMessage.postValue(UserMessage(R.string.message_rating_failed, isError = true))
            }
        }
    }

    fun onAddPlaylistDialogPlaylistSelected(selection: Playlist) {
        _addToPlaylistDialogSelectedPlaylist.postValue(selection)
    }

    /**
     * Callback for when the AddToPlaylist dialog Confirm button is pressed. Add the current tab
     * to the selected playlist
     */
    fun onAddToPlaylist() {
        val selectedPlaylist = addToPlaylistDialogSelectedPlaylist.value
        val currentTab = tab.value
        val currentTranspose = transpose.value

        if (selectedPlaylist != null && currentTab != null && currentTranspose != null) {
            CoroutineScope(ioDispatcher).launch {
                playlists.addToPlaylist(selectedPlaylist.playlistId, currentTab.tabId, currentTranspose)
            }
        }
    }

    fun onCreatePlaylist(title: String, description: String) {
        CoroutineScope(ioDispatcher).launch {
            _addToPlaylistDialogSelectedPlaylist.postValue(playlists.createPlaylist(title, description))
        }
    }

    /**
     * Handle user zooming in and out
     */
    fun onZoom(zoomFactor: Float) {
        val currentFontSize = fontSizeSp.value
        if (currentFontSize != null) {
            userAdjustedZoom = true
            fontSizeSp.value =
                currentFontSize.times(zoomFactor).coerceIn(  // Add checks for maximum and minimum font size
                    MIN_FONT_SIZE_SP,
                    MAX_FONT_SIZE_SP
                )
        }
    }

    /**
     * Callback for when the user finishes a pinch-zoom gesture. Save the zoom level for this tab
     * here rather than in [onZoom] to prevent too many database calls.
     */
    fun onZoomFinished() {
        val fontSize = fontSizeSp.value ?: return
        CoroutineScope(ioDispatcher).launch {
            getTabIdForSettings()?.let { tabId -> dataAccess.setTabFontSize(tabId, fontSize) }
        }
        UsageMetrics.tabZoomFinished(currentDisplayState())
    }

    /**
     * Handle user selecting a different instrument to display tabs for
     */
    fun onInstrumentSelected(instrument: Instrument) {
        instrumentChosenHere.value = instrument
        _chordDetailsState.value = LoadingState.Loading
        CoroutineScope(ioDispatcher).launch {
            settings.setInstrument(instrument)
            _chordDetailsState.postValue(LoadingState.Success)
        }
    }

    /**
     * Handle user toggling between flats and sharps by converting all chords to use flats or sharps
     * depending on the passed parameter
     */
    fun onUseFlatsToggled(useFlats: Boolean) {
        _chordDetailsState.value = LoadingState.Loading
        // use the transpose function to force the correct flat/sharp
        currentChordToDisplay.value = Chord.transposeChord(currentChordToDisplay.value.toString(), 0, useFlats)

        CoroutineScope(ioDispatcher).launch {
            settings.setUseFlats(useFlats)
        }
    }

    /**
     * Handle user toggling the pinned chords display
     */
    fun onChordsPinnedToggled(pinChords: Boolean) {
        CoroutineScope(ioDispatcher).launch {
            settings.setPinChords(pinChords)
        }
    }

    //#endregion

    //#region init

    init {
        // load the tab content from the database (or the internet if no cached database value)
        val scope = CoroutineScope(ioDispatcher)
        load()

        // restore this tab's saved zoom level and autoscroll speed. Tabs without a saved zoom level
        // use the default font size; tabs without a saved speed use the last-used global speed.
        // Don't overwrite anything the user has already adjusted while this was loading.
        scope.launch {
            try {
                val tabSettings = getTabIdForSettings()?.let { tabId -> dataAccess.getTabSettings(tabId) }

                val savedFontSize = tabSettings?.fontSizeSp
                if (savedFontSize != null && !userAdjustedZoom) {
                    zoomRestored = true
                    fontSizeSp.postValue(savedFontSize.coerceIn(MIN_FONT_SIZE_SP, MAX_FONT_SIZE_SP))
                }

                val savedSliderPosition = tabSettings?.autoscrollSliderPosition
                val sliderPosition = savedSliderPosition ?: settings.current().autoscrollSpeed
                if (!userAdjustedAutoscroll) {
                    autoscrollRestored = savedSliderPosition != null
                    _autoscrollSpeedSliderPosition.postValue(sliderPosition)
                }
            } catch (ex: Exception) {
                Log.e(TAG, "Couldn't load saved tab settings: ${ex.message}", ex)
                if (!userAdjustedAutoscroll) {
                    _autoscrollSpeedSliderPosition.postValue(0.5f) // have a fallback value in case of exception or database errors
                }
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        stopListening()
        UsageMetrics.tabSessionEnded(
            state = currentDisplayState(),
            flags = UsageMetrics.TabSessionFlags(
                zoomChanged = userAdjustedZoom,
                zoomRestored = zoomRestored,
                autoscrollUsed = autoscrollUsed,
                autoscrollChanged = userAdjustedAutoscroll,
                autoscrollRestored = autoscrollRestored,
            )
        )
    }

    //#endregion
}
