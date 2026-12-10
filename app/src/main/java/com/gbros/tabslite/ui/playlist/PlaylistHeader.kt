package com.gbros.tabslite.ui.playlist

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import com.gbros.tabslite.R
import com.gbros.tabslite.ui.theme.AppTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaylistHeader(
    title: String,
    description: String,
    titleChanged: (title: String) -> Unit,
    descriptionChanged: (description: String) -> Unit,
    navigateBack: () -> Unit,
    deletePlaylist: () -> Unit,
    sharePlaylist: (() -> Unit)? = null,
    isShared: Boolean = false,
    isSharedWithPeople: Boolean = false,
) {
    var titleToDisplay: String by remember(title) { mutableStateOf(title) }
    var descriptionToDisplay: String by remember(description) { mutableStateOf(description) }

    var titleWasFocused: Boolean by remember { mutableStateOf(false) }
    var descriptionWasFocused: Boolean by remember { mutableStateOf(false) }

    Column {
        TopAppBar(
            title = {
                TextField(
                    value = titleToDisplay,
                    onValueChange = {newTitle: String -> titleToDisplay = newTitle},
                    singleLine = true,
                    placeholder = { Text("Playlist Name") },
                    colors = TextFieldDefaults.colors(unfocusedContainerColor = MaterialTheme.colorScheme.background),
                    modifier = Modifier
                        .fillMaxWidth()
                        .onFocusChanged {
                            if (titleWasFocused && !it.isFocused && titleToDisplay != title) {
                                titleChanged(titleToDisplay)
                            }
                            titleWasFocused = it.isFocused
                        }
                )
            },
            navigationIcon = {
                IconButton(onClick = navigateBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back")
                }
            },
            actions = {
                if (sharePlaylist != null) {
                    IconButton(onClick = sharePlaylist) {
                        if (isShared) {
                            Icon(Icons.Default.Link, stringResource(R.string.playlist_share_dialog_title), tint = MaterialTheme.colorScheme.primary)
                        } else if (isSharedWithPeople) {
                            Icon(Icons.Default.Group, stringResource(R.string.playlist_shared_with_people_status), tint = MaterialTheme.colorScheme.primary)
                        } else {
                            Icon(Icons.Default.Share, stringResource(R.string.playlist_action_share))
                        }
                    }
                }
                IconButton(onClick = deletePlaylist) {
                    Icon(Icons.Default.Delete, "Delete")
                }
            }
        )

        TextField(
            value = descriptionToDisplay,
            onValueChange = { newDescription: String -> descriptionToDisplay = newDescription },
            placeholder = { Text("Playlist Description") },
            colors = TextFieldDefaults.colors(unfocusedContainerColor = MaterialTheme.colorScheme.background),
            modifier = Modifier
                .fillMaxWidth()
                .onFocusChanged {
                    if (descriptionWasFocused && !it.isFocused && descriptionToDisplay != description) {
                        descriptionChanged(descriptionToDisplay)
                    }
                    descriptionWasFocused = it.isFocused
                }
        )
    }
}

@Composable @Preview
private fun PlaylistHeaderPreview() {
    AppTheme {
        PlaylistHeader("Playlist title", "playlist description", {}, {}, {}, {}, sharePlaylist = {}, isShared = true)
    }
}