package com.gbros.tabslite.ui.tab

import android.app.Activity.RESULT_OK
import android.content.Context
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Calculate
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Feedback
import androidx.compose.material.icons.filled.FormatSize
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.R
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.data.tab.TabFileFormat
import com.gbros.tabslite.data.tab.TabLink
import com.gbros.tabslite.platform.EditionServices
import com.gbros.tabslite.ui.common.BackButton
import com.gbros.tabslite.ui.theme.AppTheme
import com.gbros.tabslite.utilities.AppLog
import com.gbros.tabslite.utilities.UsageMetrics
import com.gbros.tabslite.utilities.UsageMetrics.TabMenuItem
import com.gbros.tabslite.utilities.launchFilePicker
import com.gbros.tabslite.ui.common.PlaylistChecklistDialog

/** Shares [shareUrl] with another app, or calls [onShareClick] instead if it isn't null (as for a private tab) */
@Composable
internal fun ShareTabButton(title: String, shareUrl: String, onShareClick: (() -> Unit)? = null, enabled: Boolean = true) {
    val context = LocalContext.current
    IconButton(onClick = onShareClick ?: { context.shareTabLink(title, shareUrl) }, enabled = enabled) {
        Icon(
            imageVector = Icons.Default.Share,
            contentDescription = stringResource(R.string.generic_action_share),
        )
    }
}

/** Let the user pick an app to send a tab's link with */
internal fun Context.shareTabLink(title: String, shareUrl: String) {
    val sendIntent = Intent().apply {
        action = Intent.ACTION_SEND
        putExtra(Intent.EXTRA_TEXT, shareUrl)
        putExtra(Intent.EXTRA_TITLE, title)
        type = "text/plain"
    }
    startActivity(Intent.createChooser(sendIntent, null))
}

/** What the top bar logs under */
private const val LOG_TAG = "TabTopAppBar"

/**
 * The tab screen's top bar on a phone or tablet (a TV has [TvTabTopBar]): Back, Cast, pin chords, Favorite, Share and a
 * menu of the rest, with their dialogs, or the [sheets] they open.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TabTopAppBar(
    state: TabUiState,
    title: String,
    /** Whether the chords are pinned in this orientation */
    chordsPinned: Boolean,
    landscape: Boolean,
    sheets: TabSheets,
    navigation: TabNavigation,
    actions: TabActions,
    chordActions: TabChordActions,
    /** Opens the share dialog of a private tab, which shares it with people rather than with its link */
    onSharePrivateTab: () -> Unit,
    onReportProblem: () -> Unit,
    /** Replaces the Back button, e.g. with the button that hides the list beside the tab */
    navigationIcon: (@Composable () -> Unit)? = null,
    /** The Cast button, shown when the tab can be shown on a TV */
    castButton: @Composable () -> Unit = { EditionServices.CastButton() },
) {
    val tabId = state.tab?.tabId
    val hasChords = state.showsChords
    val canCast = state.cast.available
    // not a tab a phone sent to this TV, which isn't stored
    val canFavorite = !state.isCopyFromPhone
    // the status bar is always hidden, so there's room beside the camera
    val besideCamera = LocalTabTakesBarRoom.current

    var showMenu by remember { mutableStateOf(false) }

    /** Closes the menu, counts [item] as picked and does what it's for */
    fun pick(item: TabMenuItem, action: () -> Unit) {
        showMenu = false
        UsageMetrics.tabMenuItemPicked(item)
        action()
    }

    val context = LocalContext.current
    var showPlaylistsDialog by rememberSaveable { mutableStateOf(false) }

    var showExportDialog by rememberSaveable { mutableStateOf(false) }

    var exportFormat by rememberSaveable { mutableStateOf(TabFileFormat.Pdf) }
    val exportDataFilePickerActivityLauncher = rememberLauncherForActivityResult(contract = ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == RESULT_OK && result.data?.data != null) {
            actions.onExport(exportFormat, result.data!!.data!!.toString())
        }
    }

    val buttonCount = listOf(canCast, hasChords, canFavorite, true, true).count { it }
    // the whole window until it's laid out, which is where it is on a phone
    val windowWidth = LocalWindowInfo.current.containerSize.width.toFloat()
    var toolbarBounds by remember(windowWidth) { mutableStateOf(0f to windowWidth) }
    // with the status bar hidden the toolbar moves up beside the camera, rather than leaving that strip of the screen empty
    val cameraGap = if (besideCamera) rememberToolbarGap(buttonCount, toolbarBounds.first, toolbarBounds.second) else null

    /** Leaves room for the camera, if it goes just before the last [buttonsLeft] buttons */
    @Composable
    fun CameraGap(buttonsLeft: Int) {
        if (cameraGap?.buttonsAfter == buttonsLeft) Spacer(Modifier.width(cameraGap.width))
    }

    TopAppBar(
        modifier = Modifier.onGloballyPositioned { toolbarBounds = it.positionInWindow().x.let { left -> left to left + it.size.width } },
        windowInsets = when {
            !besideCamera -> TopAppBarDefaults.windowInsets
            // below a camera that leaves no room beside it
            cameraGap == null -> TabInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top)
            else -> TabInsets.safeDrawing.only(WindowInsetsSides.Horizontal)
        },
        // the song's name is right under the bar, which scrolls away with it
        title = {},
        navigationIcon = navigationIcon ?: {
            BackButton(onClick = navigation.onBack)
        },
        actions = {
            val buttonsAfterChords = if (canFavorite) 3 else 2
            if (canCast) {
                CameraGap(buttonCount)
                castButton()
            }

            if (hasChords) {
                CameraGap(buttonsAfterChords + 1)
                // a toggle, so a screen reader says whether the chords are pinned
                IconToggleButton(checked = chordsPinned, onCheckedChange = { chordActions.onChordsPinnedToggled(it, landscape) }) {
                    Icon(
                        imageVector = ImageVector.vectorResource(if (chordsPinned) R.drawable.ic_chords_pinned else R.drawable.ic_chords),
                        contentDescription = stringResource(R.string.tab_pin_chords),
                    )
                }
            }

            if (canFavorite) {
                CameraGap(3)
                // a toggle too, so a screen reader says whether the tab is in Favorites
                IconToggleButton(checked = state.isFavorite, onCheckedChange = { actions.onFavoriteButtonClick() }) {
                    Icon(
                        imageVector = if (state.isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                        contentDescription = stringResource(R.string.tab_favorite_button_accessibility_text),
                        tint = FAVORITE_RED
                    )
                }
            }

            CameraGap(2)
            ShareTabButton(title = title, shareUrl = TabLink.link(tabId.orEmpty()), onShareClick = if (state.sharesPrivateTab) onSharePrivateTab else null, enabled = tabId != null)

            // the menu lines up with what it's in: without this that's the whole row of buttons, not this one
            CameraGap(1)
            Box {
                IconButton(onClick = { showMenu = !showMenu }) {
                    Icon(Icons.Default.MoreVert, stringResource(R.string.generic_action_more))
                }

                DropdownMenu(
                    expanded = showMenu,
                    onDismissRequest = { showMenu = false }
                ) {
                    /** An item of the menu, which closes it, counts [item] as picked and calls [onClick] */
                    @Composable
                    fun Item(item: TabMenuItem, icon: ImageVector, text: String, enabled: Boolean = true, onClick: () -> Unit) {
                        DropdownMenuItem(
                            enabled = enabled,
                            text = {
                                Row {
                                    Icon(imageVector = icon, contentDescription = null)
                                    Text(text = text, modifier = Modifier.padding(top = 2.dp, start = 4.dp))
                                }
                            },
                            onClick = { pick(item, onClick) },
                        )
                    }

                    Item(TabMenuItem.PLAYLISTS, ImageVector.vectorResource(R.drawable.ic_playlist_add), stringResource(R.string.title_add_to_playlist_dialog)) {
                        showPlaylistsDialog = true
                    }
                    Item(TabMenuItem.VIEW_MODE, Icons.Default.Visibility, stringResource(state.viewMode.nameResId()), onClick = { sheets.viewMode = true })
                    if (hasChords) {
                        val useFlats = state.chords.useFlats
                        UseFlatsMenuItem(useFlats = useFlats, onClick = { pick(TabMenuItem.USE_FLATS) { chordActions.onUseFlatsToggled(!useFlats, UseFlatsToggleLocation.Menu) } })
                    }
                    if (state.keyCalculator != null) {
                        Item(TabMenuItem.KEY_CALCULATOR, Icons.Default.Calculate, stringResource(R.string.key_calculator), onClick = { sheets.keyCalculator = true })
                    }
                    Item(TabMenuItem.TEXT_AND_LAYOUT, Icons.Default.FormatSize, stringResource(R.string.tab_text_and_layout), onClick = { sheets.textAndLayout = true })
                    Item(TabMenuItem.EXPORT, Icons.Default.FileDownload, stringResource(R.string.label_export), enabled = state.canExport) { showExportDialog = true }
                    Item(TabMenuItem.EDIT, Icons.Default.Edit, stringResource(R.string.action_edit_tab)) {
                        if (tabId != null) sheets.editChoice = true else AppLog.w(LOG_TAG, "Edit picked before the tab loaded")
                    }
                    Item(TabMenuItem.RELOAD, Icons.Default.Refresh, stringResource(R.string.generic_action_reload), onClick = actions::onReload)
                    Item(TabMenuItem.FEEDBACK, Icons.Default.Feedback, stringResource(R.string.tab_action_report_problem), onClick = onReportProblem)
                }
            }
            CameraGap(0)
        }
    )

    if (showPlaylistsDialog) {
        PlaylistChecklistDialog(
            checklist = state.playlistChecklist,
            onChange = actions::onPlaylistsChanged,
            onCreatePlaylist = actions::onCreatePlaylist,
            onDismiss = { showPlaylistsDialog = false }
        )
    }

    if (showExportDialog) {
        TabExportDialog(
            onExport = { format ->
                showExportDialog = false
                exportFormat = format
                val exportFileIntent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = format.mimeType
                    putExtra(Intent.EXTRA_TITLE, "$title.${format.extension}")
                }
                exportDataFilePickerActivityLauncher.launchFilePicker(context, exportFileIntent)
            },
            onDismiss = { showExportDialog = false },
        )
    }
}

/** Preview of the top bar of a favorite tab. */
@Composable @Preview
private fun TabTopAppBarPreview() {
    AppTheme {
        TabTopAppBar(
            state = TabUiState(tab = Tab("1234"), isFavorite = true, hasChords = true),
            title = "",
            chordsPinned = false,
            landscape = false,
            sheets = rememberTabSheets(),
            navigation = TabNavigation(),
            actions = NoTabActions,
            chordActions = NoTabActions,
            onSharePrivateTab = {},
            onReportProblem = {},
        )
    }
}
