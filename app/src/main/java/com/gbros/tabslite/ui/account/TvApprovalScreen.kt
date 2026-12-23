package com.gbros.tabslite.ui.account

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.navDeepLink
import androidx.navigation.toRoute
import com.gbros.tabslite.R
import com.gbros.tabslite.appContainer
import com.gbros.tabslite.data.TvApproval
import com.gbros.tabslite.data.TvSignIn
import com.gbros.tabslite.ui.common.ErrorCard
import com.gbros.tabslite.ui.common.InfoCard
import com.gbros.tabslite.ui.common.readableWidth
import com.gbros.tabslite.ui.theme.AppTheme
import kotlinx.serialization.Serializable

/** Signs a TV in to this phone's account; opened from the TV's approve link, whose [code] is null if it had none */
@Serializable
data class TvApprovalRoute(val code: String? = null)

/** Registers the TV approval screen, opened from its deep link */
fun NavGraphBuilder.tvApprovalScreen(onNavigateBack: () -> Unit, onNavigateToAccount: () -> Unit) {
    composable<TvApprovalRoute>(
        deepLinks = listOf(navDeepLink { uriPattern = TvSignIn.APPROVE_LINK_PATTERN }),
    ) { backStackEntry ->
        val account = LocalContext.current.appContainer.account
        val code = backStackEntry.toRoute<TvApprovalRoute>().code
        val viewModel = viewModel { TvApprovalViewModel(account, code, createSavedStateHandle()) }
        val state by viewModel.state.collectAsStateWithLifecycle()
        TvApprovalScreen(
            state = state,
            onCodeChange = viewModel::onCodeChange,
            onApprove = viewModel::approve,
            onSignIn = onNavigateToAccount,
            onNavigateBack = onNavigateBack,
        )
    }
}

/** The TV approval screen: sign in first, then type or confirm the TV's code and approve it */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TvApprovalScreen(
    state: TvApprovalUiState,
    onCodeChange: (String) -> Unit,
    onApprove: () -> Unit,
    onSignIn: () -> Unit,
    onNavigateBack: () -> Unit,
) {
    val keyboard = LocalSoftwareKeyboardController.current
    val approve = {
        keyboard?.hide()
        onApprove()
    }
    Column(modifier = Modifier.fillMaxSize().imePadding()) {
        TopAppBar(
            title = { Text(text = stringResource(R.string.tv_approve_title)) },
            navigationIcon = {
                IconButton(onClick = onNavigateBack) {
                    Icon(imageVector = Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.generic_action_back))
                }
            },
        )
        if (state.isBusy) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
                .readableWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (!state.isSignedIn) {
                InfoCard(text = stringResource(R.string.tv_approve_sign_in_first))
                Button(modifier = Modifier.fillMaxWidth(), onClick = onSignIn) { Text(text = stringResource(R.string.action_sign_in)) }
                return@Column
            }
            if (state.result == TvApproval.Approved) {
                InfoCard(text = stringResource(R.string.tv_approve_done))
                return@Column
            }
            CodeField(code = state.code, onCodeChange = onCodeChange, onDone = { if (state.canApprove) approve() }, readOnly = state.isBusy)
            Text(text = stringResource(R.string.tv_approve_warning))
            state.signedInEmail?.let { Text(text = stringResource(R.string.tv_approve_account, it)) }
            when (state.result) {
                TvApproval.WrongCode -> ErrorCard(text = stringResource(R.string.tv_approve_wrong_code))
                TvApproval.Failed -> ErrorCard(text = stringResource(R.string.tv_approve_failed))
                TvApproval.AlreadyApproved -> InfoCard(text = stringResource(R.string.tv_approve_already))
                TvApproval.Approved, null -> Unit
            }
            Button(modifier = Modifier.fillMaxWidth(), onClick = approve, enabled = state.canApprove) {
                Text(text = stringResource(R.string.tv_approve_action))
            }
        }
    }
}

/** The field keeps its own text, with any dash the user typed, so typing never lags or jumps */
@Composable
private fun CodeField(code: String, onCodeChange: (String) -> Unit, onDone: () -> Unit, readOnly: Boolean) {
    var text by rememberSaveable { mutableStateOf(TvSignIn.formatCode(code)) }
    OutlinedTextField(
        value = text,
        onValueChange = {
            text = it.uppercase()
            onCodeChange(it)
        },
        label = { Text(text = stringResource(R.string.tv_approve_code_label)) },
        singleLine = true,
        // the ViewModel takes no changes while approving, so the code shown would no longer be the one approved
        readOnly = readOnly,
        textStyle = MaterialTheme.typography.headlineMedium.copy(fontFamily = FontFamily.Monospace),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, autoCorrectEnabled = false, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { onDone() }),
        modifier = Modifier.fillMaxWidth(),
    )
}

/** Preview of [TvApprovalScreen] signed in, with a code */
@Composable
@Preview
private fun TvApprovalScreenPreview() {
    AppTheme {
        TvApprovalScreen(
            state = TvApprovalUiState(code = "BCDFGHJK", isSignedIn = true, signedInEmail = "you@example.com"),
            onCodeChange = {},
            onApprove = {},
            onSignIn = {},
            onNavigateBack = {},
        )
    }
}
