package com.gbros.tabslite.view.playlists

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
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
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import com.gbros.tabslite.R
import com.gbros.tabslite.ui.theme.AppTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaylistHeader(
    title: LiveData<String>,
    description: LiveData<String>,
    titleChanged: (title: String) -> Unit,
    descriptionChanged: (description: String) -> Unit,
    navigateBack: () -> Unit,
    deletePlaylist: () -> Unit,
    sharePlaylist: (() -> Unit)? = null,
    isShared: Boolean = false,
) {
    var titleToDisplay: String by remember(key1 = title.observeAsState().value) { mutableStateOf(title.value ?: "") }
    var descriptionToDisplay: String by remember(key1 = description.observeAsState().value) { mutableStateOf(description.value ?: "") }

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
                            if (titleWasFocused && !it.isFocused && titleToDisplay != title.value) {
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
                    if (descriptionWasFocused && !it.isFocused && descriptionToDisplay != description.value) {
                        descriptionChanged(descriptionToDisplay)
                    }
                    descriptionWasFocused = it.isFocused
                }
        )

        if (isShared && sharePlaylist != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = sharePlaylist)
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                Icon(Icons.Default.Link, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                Text(
                    text = stringResource(R.string.playlist_shared_status),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

@Composable @Preview
private fun PlaylistHeaderPreview() {
    AppTheme {
        PlaylistHeader(MutableLiveData("Playlist title"), MutableLiveData("playlist description"), {}, {}, {}, {}, sharePlaylist = {}, isShared = true)
    }
}