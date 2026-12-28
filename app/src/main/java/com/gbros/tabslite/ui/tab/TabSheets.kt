package com.gbros.tabslite.ui.tab

import com.gbros.tabslite.ui.common.TagsDialog
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.gbros.tabslite.R
import com.gbros.tabslite.data.FontStyle
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.data.tab.editor.FixLimit
import com.gbros.tabslite.ui.common.PlaylistChecklistDialog
import com.gbros.tabslite.ui.common.FeedbackSheet
import com.gbros.tabslite.utilities.openWebPage

/** Which of the tab screen's sheets and dialogs are open, apart from the chord sheet, which the ViewModel opens */
@Stable
internal class TabSheets(
    simplify: MutableState<Boolean>,
    viewMode: MutableState<Boolean>,
    note: MutableState<Boolean>,
    tags: MutableState<Boolean>,
    editChoice: MutableState<Boolean>,
    importUri: MutableState<String?>,
    feedback: MutableState<Boolean>,
    tvSettings: MutableState<Boolean>,
    tvPlaylists: MutableState<Boolean>,
    textAndLayout: MutableState<Boolean>,
) {
    /** The simplify chords sheet; open it with [openSimplify] */
    var simplify by simplify

    /** The picker of how much of the tab is shown */
    var viewMode by viewMode

    /** The user's note on the tab */
    var note by note

    /** The user's tags, to change which of them the tab has */
    var tags by tags

    /** Whether to suggest a fix, add a version or edit the user's own tab; open it with [openEditChoice] */
    var editChoice by editChoice

    /** The file the user picked to import (a URI), while they choose whether it's a fix or a new version; null if they're editing */
    var importUri by importUri
        private set

    /** The form to report a problem with the tab */
    var feedback by feedback

    /** The columns, fitting the text to the page, and the font */
    var textAndLayout by textAndLayout

    /** The TV's settings panel */
    var tvSettings by tvSettings

    /** The playlists to add the tab to, on a TV */
    var tvPlaylists by tvPlaylists

    /** Opens the simplify chords sheet, telling [actions] */
    fun openSimplify(actions: SimplifyChordsActions) {
        actions.onOpened()
        simplify = true
    }

    /** Asks what kind of edit the user wants to make, or what to import [importUri] as */
    fun openEditChoice(importUri: String?) {
        this.importUri = importUri
        editChoice = true
    }
}

/** The tab screen's sheets, all closed at first; the open ones are still open after the activity is recreated */
@Composable
internal fun rememberTabSheets(): TabSheets {
    val simplify = rememberSaveable { mutableStateOf(false) }
    val viewMode = rememberSaveable { mutableStateOf(false) }
    val note = rememberSaveable { mutableStateOf(false) }
    val tags = rememberSaveable { mutableStateOf(false) }
    val editChoice = rememberSaveable { mutableStateOf(false) }
    val importUri = rememberSaveable { mutableStateOf<String?>(null) }
    val feedback = rememberSaveable { mutableStateOf(false) }
    val tvSettings = rememberSaveable { mutableStateOf(false) }
    val tvPlaylists = rememberSaveable { mutableStateOf(false) }
    val textAndLayout = rememberSaveable { mutableStateOf(false) }
    return remember { TabSheets(simplify, viewMode, note, tags, editChoice, importUri, feedback, tvSettings, tvPlaylists, textAndLayout) }
}

/** Makes the text a step [bigger] or smaller, and saves it */
private fun TabActions.zoomStep(bigger: Boolean) {
    onZoom(if (bigger) KEYBOARD_ZOOM_FACTOR else 1 / KEYBOARD_ZOOM_FACTOR)
    onZoomFinished()
}

/** Shows the [sheets] that are open */
@Composable
internal fun TabSheetsHost(
    sheets: TabSheets,
    state: TabUiState,
    navigation: TabNavigation,
    actions: TabActions,
    chordActions: TabChordActions,
    /** The most columns there's room for */
    mostColumns: Int,
    /** Sizes the text so the whole song fits on the page */
    onFitText: () -> Unit,
) {
    if (sheets.simplify) {
        SimplifyChordsSheet(state = state.chords.simplify, actions = chordActions.simplify, onDismiss = { sheets.simplify = false })
    }

    if (sheets.textAndLayout) {
        TextAndLayoutSheet(
            columns = state.songColumns,
            mostColumns = mostColumns,
            compactSpacing = state.compactSpacing,
            monospace = state.fontStyle == FontStyle.Mono,
            onColumnsChange = actions.onSongColumnsChange,
            // closed, to see the song
            onFitText = {
                sheets.textAndLayout = false
                onFitText()
            },
            onCompactSpacingChange = actions.onCompactSpacingChange,
            onMonospaceChange = { actions.onFontStyleChange(if (it) FontStyle.Mono else FontStyle.Modern) },
            onDismiss = { sheets.textAndLayout = false },
        )
    }

    if (sheets.viewMode) {
        ViewModeSheet(
            selected = state.viewMode,
            available = state.availableViewModes,
            onSelect = {
                sheets.viewMode = false
                actions.onViewModeChange(it)
            },
            onDismiss = { sheets.viewMode = false },
        )
    }

    val tab = state.tab
    if (sheets.editChoice && tab != null) EditChoice(sheets, state, tab, navigation)

    if (sheets.tags) TagsDialog(state.tagChecklist, onChange = actions.onTagsChanged, onDismiss = { sheets.tags = false })

    if (sheets.note && state.canEditNote && state.noteState == NoteState.Loaded) {
        NoteDialog(
            note = state.myNote,
            onSave = { text ->
                sheets.note = false
                actions.onSaveNote(text)
            },
            onDismiss = { sheets.note = false }
        )
    }

    if (sheets.feedback) {
        FeedbackSheet(
            title = stringResource(R.string.feedback_title_tab),
            defaultEmail = state.accountEmail,
            isPro = state.chords.isPlus,
            onSend = { message, email, screenshot ->
                sheets.feedback = false
                actions.onSendFeedback(message, email, screenshot)
            },
            onDismiss = { sheets.feedback = false }
        )
    }
}

/** Asks how to edit [tab], then opens the editor, or the website in an edition that can't edit */
@Composable
private fun EditChoice(sheets: TabSheets, state: TabUiState, tab: Tab, navigation: TabNavigation) {
    val context = LocalContext.current
    val importUri = sheets.importUri
    EditTabChoiceDialog(
        isImport = importUri != null,
        fixLimit = state.fixLimit ?: FixLimit.AnyMistake,
        // a tab that isn't on the server any more can't be fixed
        onSuggestFix = if (tab.status == Tab.STATUS_GONE) null else {
            {
                sheets.editChoice = false
                val onWeb = state.suggestFixOnWebUrl
                if (onWeb == null) navigation.toSuggestFix(tab.songId, tab.tabId, importUri) else context.openWebPage(onWeb)
            }
        },
        onAddNewVersion = {
            sheets.editChoice = false
            val onWeb = state.newVersionOnWebUrl
            if (onWeb == null) navigation.toNewVersion(tab.songId, tab.tabId, importUri) else context.openWebPage(onWeb)
        },
        onDismiss = { sheets.editChoice = false },
        onEditOwn = if (state.canEditOwn) {
            {
                sheets.editChoice = false
                navigation.toEditOwn(tab.songId, tab.tabId, importUri)
            }
        } else null,
    )
}

/** Shows the TV's settings panel and what it opens, if they are open in [sheets] */
@Composable
internal fun TvTabSheetsHost(
    sheets: TabSheets,
    state: TabUiState,
    navigation: TabNavigation,
    actions: TabActions,
    chordActions: TabChordActions,
    autoscrollActions: TabAutoscrollActions,
    onReportProblem: () -> Unit,
    /** Whether the panel offers rating the tab, which a phone casting to the TV does in its place */
    showRating: Boolean,
) {
    if (sheets.tvSettings) {
        // the panel closes for what it opens, so Back from there goes to the tab
        fun closeThen(action: () -> Unit) {
            sheets.tvSettings = false
            action()
        }
        LaunchedEffect(Unit) { actions.onVersionsOpened() }
        TvTabSettingsPanel(
            state = state,
            actions = TvTabSettingsActions(
                onTransposeUp = chordActions.onTransposeUp,
                onTransposeDown = chordActions.onTransposeDown,
                keyPicker = keyPicker(state, chordActions)?.takeIf { it.choices.isNotEmpty() },
                onZoom = { bigger -> actions.zoomStep(bigger) },
                onSpeed = {
                    autoscrollActions.onSpeedChange(it)
                    autoscrollActions.onSpeedChangeFinished()
                },
                onSimplify = { closeThen { sheets.openSimplify(chordActions.simplify) } },
                onUseFlats = { chordActions.onUseFlatsToggled(it, UseFlatsToggleLocation.Menu) },
                onCompactSpacing = actions.onCompactSpacingChange,
                onMonospace = { actions.onFontStyleChange(if (it) FontStyle.Mono else FontStyle.Modern) },
                onPreviousSong = { closeThen(navigation.toPreviousSong) },
                onNextSong = { closeThen(navigation.toNextSong) },
                onVersion = { closeThen { navigation.toVersion(it) } },
                onPlaylists = { closeThen { sheets.tvPlaylists = true } },
                onReload = { closeThen(actions.onReload) },
                onReportProblem = { closeThen(onReportProblem) },
                onRate = actions.onRate,
                onSignInToRate = { closeThen(navigation.toSignIn) },
                onArtist = {
                    closeThen {
                        val artistId = state.tab?.artistId
                        if (!artistId.isNullOrEmpty()) navigation.toArtist(artistId, state.tab?.artistName.orEmpty())
                    }
                },
            ),
            onDismiss = { sheets.tvSettings = false },
            showRating = showRating,
        )
    }
    if (sheets.tvPlaylists) {
        PlaylistChecklistDialog(
            checklist = state.playlistChecklist,
            onChange = actions.onPlaylistsChanged,
            onCreatePlaylist = actions.onCreatePlaylist,
            onDismiss = { sheets.tvPlaylists = false },
        )
    }
}
