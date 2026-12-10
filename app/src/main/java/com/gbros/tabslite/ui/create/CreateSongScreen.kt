package com.gbros.tabslite.ui.create

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import kotlinx.serialization.Serializable
import com.gbros.tabslite.appContainer
import com.gbros.tabslite.LoadingState
import com.gbros.tabslite.R
import com.gbros.tabslite.data.tab.SongGenre
import com.gbros.tabslite.ui.common.stringRes
import com.gbros.tabslite.ui.common.ErrorCard
import com.gbros.tabslite.ui.common.InfoCard

/**
 * Adding a song that doesn't exist yet, starting with the name the user searched for. [importUri] is
 * a tab file being imported, passed on to the editor once the song is added.
 */
@Serializable
data class CreateSongRoute(val songName: String = "", val importUri: String? = null)

fun NavController.navigateToCreateSong(title: String = "", importUri: String? = null) {
    navigate(CreateSongRoute(title, importUri))
}

fun NavGraphBuilder.createSongScreen(onNavigateBack: () -> Unit, navigateToCreateTabContent: (songId: String, importUri: String?) -> Unit, onNavigateToAccount: () -> Unit) {
    composable<CreateSongRoute> { navBackStackEntry ->
        val route = navBackStackEntry.toRoute<CreateSongRoute>()
        val title = route.songName
        val app = LocalContext.current.appContainer
        val viewModel = viewModel { CreateSongViewModel(title, app.tabs, app.account) }
        val state by viewModel.state.collectAsStateWithLifecycle()

        // what the song name field shows is kept here, so typing never waits on the ViewModel
        var songName by remember { mutableStateOf(viewModel.songName) }
        CreateSongScreen(
            state = state,
            songName = songName,
            onSongNameChange = { songName = it; viewModel.songNameUpdated(it) },
            onArtistNameChange = viewModel::artistNameUpdated,
            onCreateArtist = viewModel::createNewArtist,
            onGenreChange = viewModel::songGenreUpdated,
            onCreateSong = viewModel::createSong,
            navigateBack = onNavigateBack,
            navigateToCreateTabContent = { songId -> navigateToCreateTabContent(songId, route.importUri) },
            onSignIn = onNavigateToAccount,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreateSongScreen(
    state: CreateSongUiState,
    songName: String,
    onSongNameChange: (String) -> Unit,
    onArtistNameChange: (String) -> Unit,
    onCreateArtist: () -> Unit,
    onGenreChange: (SongGenre) -> Unit,
    onCreateSong: () -> Unit,
    navigateBack: () -> Unit,
    navigateToCreateTabContent: (String) -> Unit,
    onSignIn: () -> Unit,
) {
    val artistName = state.artistName
    val songCreationState = state.songCreationState
    val newSongId = state.newSongId

    // success dialog
    var successDialogSuppressed by remember(songCreationState) { mutableStateOf(false) }
    if (songCreationState is LoadingState.Success && !successDialogSuppressed) {
        AlertDialog(
            onDismissRequest = { successDialogSuppressed = true },
            title = { Text(stringResource(id = R.string.message_song_creation_success_title)) },
            text = { Text(stringResource(id = R.string.message_song_creation_success_description)) },
            confirmButton = {
                TextButton(onClick = { navigateToCreateTabContent(newSongId ?: "") }) {
                    Text(stringResource(id = R.string.generic_action_continue))
                }
            }
        )
    }

    // error message dialog
    var errorDialogSuppressed by remember(songCreationState) { mutableStateOf(false) }
    if (songCreationState is LoadingState.Error && !errorDialogSuppressed) {
        val errorMessage = (songCreationState as LoadingState.Error)
        AlertDialog(
            onDismissRequest = { errorDialogSuppressed = true },
            title = { Text(stringResource(id = R.string.message_song_creation_failed_title)) },
            text = { Text(stringResource(id = errorMessage.message.stringRes()).format(errorMessage.errorDetails )) },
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
            title = { Text(text = stringResource(id = R.string.title_create_song)) },
            navigationIcon = {
                IconButton(onClick = navigateBack) {
                    Icon(imageVector = Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
            }
        )

        Column(
            modifier = Modifier
                .padding(16.dp)
                .verticalScroll(rememberScrollState())
        ) {
            if (!state.isSignedIn) {
                SignInToSubmitCard(onSignIn = onSignIn, modifier = Modifier.padding(bottom = 8.dp))
            }

            OutlinedTextField(
                value = songName,
                onValueChange = onSongNameChange,
                label = { Text(stringResource(id = R.string.label_create_tab_song_name)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            var currentArtistName by remember(artistName) { mutableStateOf(artistName) }
            OutlinedTextField(
                value = currentArtistName,
                onValueChange = { currentArtistName = it },
                label = { Text(stringResource(id = R.string.label_create_tab_artist_name)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().onFocusChanged({ focusState -> if (!focusState.isFocused) onArtistNameChange(currentArtistName) })
            )

            val artistFetchState = state.artistFetchState
            if (artistFetchState is LoadingState.Error) {
                val errorMessage = (artistFetchState as LoadingState.Error)
                if (!errorMessage.errorDetails.isBlank()) {
                    ErrorCard(stringResource(id = errorMessage.message.stringRes()).format(errorMessage.errorDetails))
                } else {
                    Card(
                        colors = CardDefaults.cardColors(MaterialTheme.colorScheme.surfaceVariant)
                    ) {
                        Column {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .padding(all = 8.dp)

                            ) {
                                Icon(
                                    imageVector = Icons.Default.Info,
                                    contentDescription = stringResource(id = R.string.info),
                                    modifier = Modifier.padding(all = 8.dp)
                                )
                                Text(
                                    text = stringResource(id = errorMessage.message.stringRes()),
                                    modifier = Modifier.padding(all = 4.dp)
                                )
                            }
                            Button(onClick = onCreateArtist, enabled = state.isSignedIn) {
                                Text(stringResource(id = R.string.action_create_artist))
                            }
                        }
                    }
                }
            } else if (artistFetchState is LoadingState.Success) {
                InfoCard("Artist found!")
            }

            val genreState = state.songGenre
            var genreExpanded by remember { mutableStateOf(false) }
            ExposedDropdownMenuBox(
                expanded = genreExpanded,
                onExpandedChange = { genreExpanded = !genreExpanded },
                modifier = Modifier.fillMaxWidth()
            ) {
                val fillMaxWidth = Modifier
                    .fillMaxWidth()
                OutlinedTextField(
                    modifier = fillMaxWidth.menuAnchor(ExposedDropdownMenuAnchorType.SecondaryEditable, true),
                    value = genreState .name,
                    onValueChange = {},
                    readOnly = true,
                    label = { Text(stringResource(id = R.string.label_create_song_genre)) },
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = genreExpanded) }
                )
                ExposedDropdownMenu(
                    expanded = genreExpanded,
                    onDismissRequest = { genreExpanded = false }
                ) {
                    SongGenre.entries.forEach { item ->
                        DropdownMenuItem(
                            text = { Text(item.name) },
                            onClick = {
                                onGenreChange(item)
                                genreExpanded = false
                            }
                        )
                    }
                }
            }

            val fieldValidation = state.canCreate
            Button(
                onClick = onCreateSong,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 16.dp),
                enabled = fieldValidation && state.isSignedIn && (songCreationState is LoadingState.NotStarted || songCreationState is LoadingState.Error)
            ) {
                Text(stringResource(id = R.string.action_create_song_and_continue))
            }
        }
    }
}
