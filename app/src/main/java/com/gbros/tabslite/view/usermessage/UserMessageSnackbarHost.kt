package com.gbros.tabslite.view.usermessage

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.tooling.preview.Preview
import com.gbros.tabslite.R
import com.gbros.tabslite.ui.theme.AppTheme

/**
 * Shows [message] (if any) as a snackbar at the bottom of the screen, styled as an error if [UserMessage.isError].
 * Calls [onMessageShown] once the snackbar has been dismissed, so the caller can clear the message.
 *
 * Place this as an overlay on top of the screen content; it fills the available space and aligns the snackbar itself.
 */
@Composable
fun UserMessageSnackbarHost(
    message: UserMessage?,
    onMessageShown: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val resources = LocalResources.current

    LaunchedEffect(message) {
        if (message != null) {
            val text = resources.getString(message.messageStringRef, *message.formatArgs.toTypedArray())
            snackbarHostState.showSnackbar(text)  // suspends until the snackbar is dismissed
            onMessageShown()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing),
        contentAlignment = Alignment.BottomCenter,
    ) {
        SnackbarHost(hostState = snackbarHostState) { data ->
            if (message?.isError == true) {
                Snackbar(
                    snackbarData = data,
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                )
            } else {
                Snackbar(snackbarData = data)
            }
        }
    }
}

@Composable @Preview(showBackground = true)
private fun UserMessageSnackbarHostErrorPreview() {
    AppTheme {
        UserMessageSnackbarHost(
            message = UserMessage(R.string.message_pdf_export_failed, isError = true),
            onMessageShown = { },
        )
    }
}
