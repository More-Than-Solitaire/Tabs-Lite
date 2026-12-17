package com.gbros.tabslite.ui.common

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.gbros.tabslite.R
import com.gbros.tabslite.appContainer
import com.gbros.tabslite.data.sync.SharingRules
import com.gbros.tabslite.ui.theme.AppTheme

/**
 * Joins a private tab or playlist opened from an invite link: a sheet over its screen asking the
 * user to sign in, then for the name its owner sees. Goes away once the user can open it.
 *
 * @param onJoined Called once the user can open it: they joined, or already had access
 * @param onNavigateToAccount Opens the account screen to sign in
 * @param visible Whether the sheet is open; the user can close it and open it again from the
 * screen (its Join button)
 * @param onDismiss Called when the user closes the sheet
 */
@Composable
fun JoinWithInvite(
    target: SharingRules.Target,
    id: String,
    secret: String,
    onJoined: () -> Unit,
    onNavigateToAccount: () -> Unit,
    visible: Boolean,
    onDismiss: () -> Unit,
) {
    val app = LocalContext.current.appContainer
    val viewModel = viewModel(key = "join-${target.path}-$id") { JoinViewModel(target, id, secret, app.tabs, app.playlists, app.account) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    var reported by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(state.status) {
        if (state.status == JoinStatus.Joined && !reported) {
            reported = true
            onJoined()
        }
    }

    if (visible && state.status != JoinStatus.Joined) {
        JoinSheet(
            state = state,
            onNameChange = viewModel::onNameChange,
            onJoin = viewModel::join,
            onSignIn = onNavigateToAccount,
            onDismiss = onDismiss,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun JoinSheet(
    state: JoinUiState,
    onNameChange: (String) -> Unit,
    onJoin: () -> Unit,
    onSignIn: () -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        JoinSheetContent(state, onNameChange, onJoin, onSignIn)
    }
}

@Composable
private fun JoinSheetContent(
    state: JoinUiState,
    onNameChange: (String) -> Unit,
    onJoin: () -> Unit,
    onSignIn: () -> Unit,
) {
    // what the field shows, taking the ViewModel's name when it changes it (the account's name)
    var name by rememberSaveable(state.nameRevision) { mutableStateOf(state.name) }

    Column(
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(start = 24.dp, end = 24.dp, bottom = 32.dp),
    ) {
        Text(
            text = stringResource(if (state.target == SharingRules.Target.Tab) R.string.join_title_tab else R.string.join_title_playlist),
            style = MaterialTheme.typography.headlineSmall,
        )
        // only Pro subscribers can make invite links
        Text(stringResource(if (state.target == SharingRules.Target.Tab) R.string.join_shared_by_pro_tab else R.string.join_shared_by_pro_playlist))
        when {
            !state.isSignedIn -> {
                Text(stringResource(R.string.join_sign_in_description))
                Button(onClick = onSignIn, modifier = Modifier.align(Alignment.End)) {
                    Text(stringResource(R.string.action_sign_in))
                }
            }
            state.status == JoinStatus.Checking -> Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            else -> {
                Text(stringResource(R.string.join_name_description))
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it; onNameChange(it) },
                    label = { Text(stringResource(R.string.label_join_name)) },
                    singleLine = true,
                    enabled = state.status != JoinStatus.Joining,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { onJoin() }),
                    modifier = Modifier.fillMaxWidth(),
                )
                val failed = state.status as? JoinStatus.Failed
                if (failed != null) {
                    ErrorCard(stringResource(failed.message.stringRes()))
                }
                Button(onClick = onJoin, enabled = state.canJoin, modifier = Modifier.align(Alignment.End)) {
                    if (state.status == JoinStatus.Joining) {
                        CircularProgressIndicator(modifier = Modifier.padding(end = 8.dp).size(18.dp), strokeWidth = 2.dp)
                    }
                    Text(stringResource(R.string.action_join))
                }
            }
        }
    }
}

@Composable @Preview(showBackground = true)
private fun JoinSheetPreview() {
    AppTheme {
        JoinSheetContent(JoinUiState(SharingRules.Target.Tab, isSignedIn = true, name = "Ada"), {}, {}, {})
    }
}

@Composable @Preview(showBackground = true)
private fun JoinSheetSignedOutPreview() {
    AppTheme {
        JoinSheetContent(JoinUiState(SharingRules.Target.Playlist), {}, {}, {})
    }
}

@Composable @Preview(showBackground = true)
private fun JoinSheetExpiredPreview() {
    AppTheme {
        JoinSheetContent(JoinUiState(SharingRules.Target.Tab, isSignedIn = true, name = "Ada", status = JoinStatus.Failed(Message.InviteExpired)), {}, {}, {})
    }
}
