package com.gbros.tabslite.ui.create

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.LoadingState
import com.gbros.tabslite.R
import com.gbros.tabslite.data.tab.SongGenre
import com.gbros.tabslite.ui.common.stringRes

/**
 * Picking the song a new tab is for: songs found as the user types, and a new song they can describe instead,
 * which is only added once the tab is submitted
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SongPickerSheet(
    state: CreateTabUiState,
    actions: CreateTabActions,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        SongPickerContent(
            picker = state.songPicker,
            pickedSongName = state.songName,
            pickedArtistName = state.artistName,
            pickedIsNew = state.songIsNew,
            actions = actions,
            onPicked = onDismiss,
        )
    }
}

/** What [SongPickerSheet] shows; [onPicked] is called once a song is picked */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SongPickerContent(
    picker: SongPickerState,
    pickedSongName: String,
    pickedArtistName: String,
    pickedIsNew: Boolean,
    actions: CreateTabActions,
    onPicked: () -> Unit,
) {
    // what the fields show is kept here, so typing shows at once; taken from the state again when the ViewModel fills them in
    var query by remember(picker.revision) { mutableStateOf(picker.query) }
    var newSongName by remember(picker.revision) { mutableStateOf(picker.newSongName) }
    var newSongArtist by remember(picker.revision) { mutableStateOf(picker.newSongArtist) }
    var addingNewSong by rememberSaveable { mutableStateOf(pickedIsNew) }
    val focusManager = LocalFocusManager.current

    Column(
        modifier = Modifier
            .padding(start = 24.dp, end = 24.dp, bottom = 24.dp)
            .verticalScroll(rememberScrollState())
    ) {
        Text(stringResource(id = R.string.title_song_picker), style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(bottom = 4.dp))
        Text(
            text = stringResource(id = R.string.hint_song_picker),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 16.dp)
        )

        OutlinedTextField(
            value = query,
            onValueChange = {
                query = it
                actions.songQueryUpdated(it)
            },
            label = { Text(stringResource(id = R.string.label_search_songs)) },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
            modifier = Modifier.fillMaxWidth()
        )

        when (val searchState = picker.searchState) {
            is LoadingState.Loading -> LinearProgressIndicator(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp))
            is LoadingState.Error -> StatusText(stringResource(id = searchState.message.stringRes()))
            is LoadingState.Success -> if (picker.results.isEmpty()) StatusText(stringResource(id = R.string.message_song_picker_no_results))
            else -> Spacer(Modifier.height(8.dp))
        }

        // above the results, so it's in reach however many songs were found
        if (!addingNewSong) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        addingNewSong = true
                        // start the new song from what was searched for
                        if (newSongName.isBlank()) newSongName = query.trim()
                        actions.newSongUpdated(newSongName, newSongArtist, picker.newSongGenre)
                    }
                    .padding(vertical = 12.dp)
            ) {
                Icon(Icons.Default.Add, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text(
                    text = if (query.isBlank()) stringResource(id = R.string.action_add_new_song) else stringResource(id = R.string.action_add_named_new_song, query.trim()),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(start = 16.dp)
                )
            }
        } else {
            NewSongForm(
                songName = newSongName,
                artistName = newSongArtist,
                genre = picker.newSongGenre,
                artistMatch = picker.artistMatch,
                canPick = picker.canPickNewSong,
                onChange = { name, artist, genre ->
                    newSongName = name
                    newSongArtist = artist
                    actions.newSongUpdated(name, artist, genre)
                },
                onPick = {
                    actions.newSongPicked()
                    onPicked()
                },
            )
        }

        if (picker.results.isNotEmpty()) HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

        picker.results.forEach { song ->
            val picked = !pickedIsNew && song.songName == pickedSongName && song.artistName == pickedArtistName
            SongRow(
                title = song.songName,
                subtitle = song.artistName,
                picked = picked,
                onClick = {
                    actions.songPicked(song)
                    onPicked()
                }
            )
        }
    }
}

/** A line about the search: an error, or that nothing was found */
@Composable
private fun StatusText(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(vertical = 12.dp)
    )
}

/** A song found by the search, with a check if it's the one picked */
@Composable
private fun SongRow(title: String, subtitle: String, picked: Boolean, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (picked) Icon(Icons.Default.Check, contentDescription = stringResource(id = R.string.label_picked_song), tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
    }
}

/** Describing a song that isn't on Tabs Lite yet: its name, artist and (optionally) genre */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NewSongForm(
    songName: String,
    artistName: String,
    genre: SongGenre,
    artistMatch: ArtistMatch,
    canPick: Boolean,
    onChange: (songName: String, artistName: String, genre: SongGenre) -> Unit,
    onPick: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
        Text(stringResource(id = R.string.title_new_song), style = MaterialTheme.typography.titleMedium)
        OutlinedTextField(
            value = songName,
            onValueChange = { onChange(it, artistName, genre) },
            label = { Text(stringResource(id = R.string.label_create_tab_song_name)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Next),
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = artistName,
            onValueChange = { onChange(songName, it, genre) },
            label = { Text(stringResource(id = R.string.label_create_tab_artist_name)) },
            supportingText = when (artistMatch) {
                ArtistMatch.Checking -> ({ Text(stringResource(id = R.string.message_artist_checking)) })
                ArtistMatch.Existing -> ({ Text(stringResource(id = R.string.message_artist_existing)) })
                ArtistMatch.New -> ({ Text(stringResource(id = R.string.message_artist_new)) })
                ArtistMatch.Unknown -> null
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
            modifier = Modifier.fillMaxWidth()
        )

        var genreExpanded by remember { mutableStateOf(false) }
        ExposedDropdownMenuBox(expanded = genreExpanded, onExpandedChange = { genreExpanded = it }, modifier = Modifier.fillMaxWidth()) {
            OutlinedTextField(
                value = genre.label(),
                onValueChange = {},
                readOnly = true,
                label = { Text(stringResource(id = R.string.label_song_genre_optional)) },
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = genreExpanded) },
                modifier = Modifier
                    .fillMaxWidth()
                    .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable, true)
            )
            ExposedDropdownMenu(expanded = genreExpanded, onDismissRequest = { genreExpanded = false }) {
                // "not set" first, then the genres in order
                (listOf(SongGenre.Other) + SongGenre.entries.filter { it != SongGenre.Other }).forEach { item ->
                    DropdownMenuItem(
                        text = { Text(item.label()) },
                        onClick = {
                            onChange(songName, artistName, item)
                            genreExpanded = false
                        }
                    )
                }
            }
        }

        Button(onClick = onPick, enabled = canPick, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
            Text(stringResource(id = R.string.action_use_new_song))
        }
    }
}

/** The genre as the song picker shows it. Genre names are stored in English, so they're shown as they are. */
@Composable
private fun SongGenre.label(): String =
    if (this == SongGenre.Other) stringResource(id = R.string.label_song_genre_not_set) else toString().replaceFirstChar { it.uppercase() }
