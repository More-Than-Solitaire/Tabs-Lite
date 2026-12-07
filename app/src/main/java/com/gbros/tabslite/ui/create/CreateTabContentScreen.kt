package com.gbros.tabslite.ui.create

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.gbros.tabslite.appContainer
import com.gbros.tabslite.LoadingState
import com.gbros.tabslite.R
import com.gbros.tabslite.data.FontStyle
import com.gbros.tabslite.data.tab.TabDifficulty
import com.gbros.tabslite.data.tab.TabTuning
import com.gbros.tabslite.data.tab.editor.EditorMode
import com.gbros.tabslite.ui.common.InfoCard
import com.gbros.tabslite.utilities.KeepScreenOn
import com.gbros.tabslite.ui.tab.TabContentBlockView
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

/**
 * Writing a new version of the song with [songId], starting from the content of [tabId] if given, or
 * suggesting a fix to the tab with [editTabId]
 */
@Serializable
data class CreateTabContentRoute(val songId: String, val tabId: String? = null, val editTabId: String? = null)

fun NavController.navigateToCreateTabContent(songId: String) {
    navigate(CreateTabContentRoute(songId))
}

fun NavController.navigateToPrefilledCreateTabContent(songId: String, tabId: String) {
    navigate(CreateTabContentRoute(songId, tabId))
}

fun NavController.navigateToSuggestTabFix(songId: String, tabId: String) {
    navigate(CreateTabContentRoute(songId, editTabId = tabId))
}

fun NavGraphBuilder.createTabContentScreen(onNavigateBack: () -> Unit, onNavigateToTabByTabId: (String) -> Unit, onNavigateToAccount: () -> Unit) {
    composable<CreateTabContentRoute> { navBackStackEntry ->
        val route = navBackStackEntry.toRoute<CreateTabContentRoute>()
        val app = LocalContext.current.appContainer
        val viewModel = viewModel { CreateTabViewModel(route.songId, route.tabId, route.editTabId, app.tabs, app.playlists, app.settings, app.account) }
        val state by viewModel.state.collectAsStateWithLifecycle()

        CreateTabContentScreen(
            state = state,
            content = viewModel.content,
            versionDescription = viewModel.versionDescription,
            summary = viewModel.summary,
            actions = viewModel,
            navigateBack = onNavigateBack,
            navigateToTabByTabId = onNavigateToTabByTabId,
            onSignIn = onNavigateToAccount,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun CreateTabContentScreen(
    state: CreateTabUiState,
    content: TextFieldValue,
    versionDescription: String,
    summary: String,
    actions: CreateTabActions,
    navigateBack: () -> Unit,
    navigateToTabByTabId: (String) -> Unit,
    onSignIn: () -> Unit,
) {
    val isFix = state.mode == CreateTabMode.SuggestFix
    val pagerState = rememberPagerState(pageCount = { 3 })
    val scope = rememberCoroutineScope()
    val keyboardController = LocalSoftwareKeyboardController.current
    KeepScreenOn()

    // success dialog
    var successDialogSuppressed by remember { mutableStateOf(false) }
    if (state.submissionStatus is LoadingState.Success && !successDialogSuppressed && isFix) {
        AlertDialog(
            onDismissRequest = navigateBack,
            title = { Text(stringResource(id = R.string.message_fix_submitted_title)) },
            text = { Text(stringResource(id = R.string.message_fix_submitted_description)) },
            confirmButton = {
                TextButton(onClick = navigateBack) {
                    Text(stringResource(id = R.string.generic_action_close))
                }
            }
        )
    } else if (state.submissionStatus is LoadingState.Success && !successDialogSuppressed) {
        AlertDialog(
            onDismissRequest = { successDialogSuppressed = true },
            title = { Text(stringResource(id = R.string.message_tab_creation_success_title)) },
            text = { Text(stringResource(id = R.string.message_tab_creation_success_description)) },
            confirmButton = {
                TextButton(onClick = { navigateToTabByTabId(state.createdTabId ?: "") }) {
                    Text(stringResource(id = R.string.action_navigate_to_new_tab))
                }
            }
        )
    }

    // error dialog
    var errorDialogSuppressed by remember(state.submissionStatus) { mutableStateOf(false) }
    if (state.submissionStatus is LoadingState.Error && !errorDialogSuppressed) {
        val errorMessage = (state.submissionStatus as LoadingState.Error)
        AlertDialog(
            onDismissRequest = { errorDialogSuppressed = true },
            title = { Text(stringResource(id = if (isFix) R.string.action_suggest_fix else R.string.message_tab_creation_failed_title)) },
            text = { Text(stringResource(id = errorMessage.messageStringRef).format(errorMessage.errorDetails )) },
            confirmButton = {
                TextButton(onClick = { errorDialogSuppressed = true }) {
                    Text(stringResource(id = R.string.generic_action_close))
                }
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
    ) {
        TopAppBar(
            title = {
                val title = when (state.mode) {
                    CreateTabMode.NewTab -> R.string.title_create_tab
                    CreateTabMode.NewVersion -> R.string.title_new_version
                    CreateTabMode.SuggestFix -> R.string.action_suggest_fix
                }
                Text(text = stringResource(id = title))
            },
            navigationIcon = {
                IconButton(onClick = navigateBack) {
                    Icon(imageVector = Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(id = R.string.generic_action_back))
                }
            }
        )
        SecondaryTabRow(selectedTabIndex = pagerState.currentPage) {
            Tab(text = { Text(stringResource(id = R.string.tab_title_create_tab_details)) },
                selected = pagerState.currentPage == 0,
                onClick = { scope.launch { pagerState.animateScrollToPage(0) } })
            Tab(text = { Text(stringResource(id = R.string.tab_title_create_tab_content)) },
                selected = pagerState.currentPage == 1,
                onClick = { scope.launch { pagerState.animateScrollToPage(1) } })
            Tab(text = { Text(stringResource(id = R.string.generic_action_preview)) },
                selected = pagerState.currentPage == 2,
                onClick = {
                    keyboardController?.hide()
                    scope.launch { pagerState.animateScrollToPage(2) }
                })
        }
        HorizontalPager(state = pagerState, modifier = Modifier.weight(1f)) { page ->
            when (page) {
                0 -> { // Details page
                    Column(
                        modifier = Modifier
                            .padding(16.dp)
                            .verticalScroll(rememberScrollState())
                    ) {
                        if (!state.isSignedIn) {
                            SignInToSubmitCard(onSignIn = onSignIn, modifier = Modifier.padding(bottom = 8.dp))
                        }
                        if (state.hasPendingFix) {
                            InfoCard(stringResource(id = R.string.message_pending_fix))
                        }
                        if (isFix) {
                            OutlinedTextField(
                                value = summary,
                                onValueChange = actions::summaryUpdated,
                                label = { Text(stringResource(id = R.string.label_edit_summary)) },
                                supportingText = { Text(stringResource(id = R.string.hint_edit_summary)) },
                                singleLine = false,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        OutlinedTextField(
                            value = state.songName,
                            onValueChange = {},
                            label = { Text(stringResource(id = R.string.label_create_tab_song_name)) },
                            enabled = false,
                            modifier = Modifier.fillMaxWidth()
                        )

                        OutlinedTextField(
                            value = state.artistName,
                            onValueChange = { },
                            label = { Text(stringResource(id = R.string.label_create_tab_artist_name)) },
                            enabled = false,
                            modifier = Modifier.fillMaxWidth()
                        )

                        OutlinedTextField(
                            value = versionDescription,
                            onValueChange = actions::versionDescriptionUpdated,
                            label = { Text(stringResource(id = R.string.label_create_tab_version_description)) },
                            supportingText = { Text(stringResource(id = R.string.hint_create_tab_version_description)) },
                            singleLine = false,
                            minLines = 2,
                            modifier = Modifier.fillMaxWidth()
                        )

                        val difficultyState = state.difficulty
                        var difficultyExpanded by remember { mutableStateOf(false) }
                        ExposedDropdownMenuBox(
                            expanded = difficultyExpanded,
                            onExpandedChange = { difficultyExpanded = !difficultyExpanded },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            val fillMaxWidth = Modifier
                                .fillMaxWidth()
                            OutlinedTextField(
                                modifier = fillMaxWidth.menuAnchor(ExposedDropdownMenuAnchorType.SecondaryEditable, true),
                                value = difficultyState.name,
                                onValueChange = {},
                                readOnly = true,
                                label = { Text(stringResource(id = R.string.label_create_tab_difficulty)) },
                                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = difficultyExpanded) }
                            )
                            ExposedDropdownMenu(
                                expanded = difficultyExpanded,
                                onDismissRequest = { difficultyExpanded = false }
                            ) {
                                TabDifficulty.entries.forEach { item ->
                                    DropdownMenuItem(
                                        text = { Text(item.name) },
                                        onClick = {
                                            actions.difficultyUpdated(item)
                                            difficultyExpanded = false
                                        }
                                    )
                                }
                            }
                        }

                        val tuningState = state.tuning
                        var tuningExpanded by remember { mutableStateOf(false) }
                        ExposedDropdownMenuBox(
                            expanded = tuningExpanded,
                            onExpandedChange = { tuningExpanded = !tuningExpanded },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            val fillMaxWidth = Modifier
                                .fillMaxWidth()
                            OutlinedTextField(
                                modifier = fillMaxWidth.menuAnchor(ExposedDropdownMenuAnchorType.SecondaryEditable, true),
                                value = tuningState.name,
                                onValueChange = {},
                                readOnly = true,
                                label = { Text(stringResource(id = R.string.label_create_tab_tuning)) },
                                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = tuningExpanded) }
                            )
                            ExposedDropdownMenu(
                                expanded = tuningExpanded,
                                onDismissRequest = { tuningExpanded = false }
                            ) {
                                TabTuning.entries.forEach { item ->
                                    DropdownMenuItem(
                                        text = { Text(item.name) },
                                        onClick = {
                                            actions.tuningUpdated(item)
                                            tuningExpanded = false
                                        }
                                    )
                                }
                            }
                        }

                        val capo = state.capo
                        OutlinedTextField(
                            value = capo.toString(),
                            onValueChange = { actions.capoUpdated(it.toIntOrNull() ?: 0) },
                            label = { Text(stringResource(id = R.string.label_create_tab_capo)) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.fillMaxWidth()
                        )


                        Button(
                            onClick = { scope.launch { pagerState.animateScrollToPage(1) } },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(stringResource(id = R.string.generic_action_next))
                        }
                    }
                }
                1 -> { // Content page
                    Column(
                        modifier = Modifier
                            .padding(16.dp)
                            .fillMaxSize()
                    ) {
                        val editorMode = state.editorMode
                        val modes = listOf(
                            EditorMode.Visual to R.string.label_editor_mode_visual,
                            EditorMode.Markup to R.string.label_editor_mode_markup
                        )
                        SingleChoiceSegmentedButtonRow(modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp)) {
                            modes.forEachIndexed { index, (mode, label) ->
                                SegmentedButton(
                                    selected = editorMode == mode,
                                    onClick = { actions.editorModeUpdated(mode) },
                                    shape = SegmentedButtonDefaults.itemShape(index = index, count = modes.size)
                                ) {
                                    Text(stringResource(id = label))
                                }
                            }
                        }

                        if (editorMode == EditorMode.Visual) {
                            VisualTabEditor(
                                document = state.document,
                                usedChords = state.usedChords,
                                actions = actions,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f)
                            )
                        } else {
                            val tabContent = content
                            var chordToInsert by remember { mutableStateOf("") }

                            OutlinedTextField(
                                value = tabContent,
                                onValueChange = actions::contentUpdated,
                                label = { Text(stringResource(id = R.string.label_create_tab_content)) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f)
                            )
                            Row(modifier = Modifier.fillMaxWidth()) {
                                OutlinedTextField(
                                    value = chordToInsert,
                                    onValueChange = { chordToInsert = it },
                                    label = { Text(stringResource(id = R.string.label_create_tab_chord)) },
                                    modifier = Modifier.weight(1f),
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii)
                                )
                                Button(onClick = {
                                    actions.insertChord(chordToInsert)
                                    chordToInsert = ""
                                }) {
                                    Text(stringResource(id = R.string.action_insert_chord))
                                }
                            }
                        }

                        Button(
                            onClick = {
                                keyboardController?.hide()
                                scope.launch { pagerState.animateScrollToPage(2) }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(stringResource(id = R.string.generic_action_preview))
                        }
                    }
                }
                2 -> { // Preview page
                    Column(
                        modifier = Modifier
                            .padding(16.dp)
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                    ) {
                        val preview = state.preview
                        preview.forEach { annotation ->
                            TabContentBlockView (
                                block = annotation,
                                fontSizeSp = 14f,
                                fontStyle = state.fontStyle,
                                onChordClick = {}
                            )
                        }

                        Row(modifier = Modifier.fillMaxWidth()) {
                            Button(
                                onClick = { scope.launch { pagerState.animateScrollToPage(1) } },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(stringResource(id = R.string.generic_action_back))
                            }
                            if (state.isSignedIn) {
                                Button(
                                    onClick = actions::submitTab,
                                    modifier = Modifier.weight(1f),
                                    enabled = state.canSubmit && (state.submissionStatus is LoadingState.NotStarted || state.submissionStatus is LoadingState.Error)
                                ) {
                                    Text(stringResource(id = if (isFix) R.string.action_submit_fix else R.string.action_create_tab))
                                }
                            } else {
                                Button(onClick = onSignIn, modifier = Modifier.weight(1f)) {
                                    Text(stringResource(id = R.string.action_sign_in_to_submit))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
