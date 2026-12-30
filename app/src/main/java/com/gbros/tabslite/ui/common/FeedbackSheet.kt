package com.gbros.tabslite.ui.common

import android.content.res.Configuration
import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.graphics.createBitmap
import com.gbros.tabslite.R
import com.gbros.tabslite.utilities.KeepSystemBarsHidden
import com.gbros.tabslite.ui.theme.AppTheme
import com.gbros.tabslite.utilities.BitmapScreenshot
import com.gbros.tabslite.utilities.AppLinks
import com.gbros.tabslite.utilities.MarkPrivateWhileShown
import com.gbros.tabslite.utilities.Screenshot
import com.gbros.tabslite.utilities.captureScreenshot
import com.gbros.tabslite.utilities.openWebPage
import com.gbros.tabslite.utilities.tryOpenUri
import com.gbros.tabslite.utilities.withPlainLineBreaks

/**
 * What a Send feedback button does: opens the form ([FeedbackSheet]), whose feedback goes to [onSend], or if [byEmail]
 * (without accounts, feedback is an email) writes one with [emailSubject] and [emailAbout], such as the screen it's about.
 */
@Composable
fun rememberFeedback(
    defaultEmail: String?,
    isPro: Boolean,
    title: String = stringResource(R.string.feedback_title),
    offersScreenshot: Boolean = true,
    byEmail: Boolean = false,
    emailSubject: String = "Tabs Lite feedback",
    emailAbout: String? = null,
    onSend: (message: String, email: String?, screenshot: Screenshot?) -> Unit,
): () -> Unit {
    var showSheet by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    if (showSheet) {
        FeedbackSheet(
            title = title,
            defaultEmail = defaultEmail,
            isPro = isPro,
            offersScreenshot = offersScreenshot,
            onSend = { message, email, screenshot ->
                showSheet = false
                onSend(message, email, screenshot)
            },
            onDismiss = { showSheet = false },
        )
    }
    return {
        if (byEmail) uriHandler.tryOpenUri(supportEmailUri(context, subject = emailSubject, about = emailAbout)) else showSheet = true
    }
}

/**
 * The Send feedback form as a bottom sheet. It screenshots the screen behind it on opening, which the user can choose
 * not to send; pass false for [offersScreenshot] on screens with personal data (`SentryScreens.isPrivate`).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FeedbackSheet(
    title: String,
    defaultEmail: String?,
    isPro: Boolean,
    offersScreenshot: Boolean,
    onSend: (message: String, email: String?, screenshot: Screenshot?) -> Unit,
    onDismiss: () -> Unit,
) {
    // the screen behind: the sheet is a window of its own, so it isn't in the screenshot
    val view = LocalView.current
    var screenshot by remember { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(view) { if (offersScreenshot) screenshot = captureScreenshot(view) }

    var message by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf(defaultEmail.orEmpty()) }
    var includeScreenshot by rememberSaveable { mutableStateOf(true) }
    var showEmptyError by rememberSaveable { mutableStateOf(false) }

    var askToDiscard by rememberSaveable { mutableStateOf(false) }
    val requestClose = { if (message.isNotBlank()) askToDiscard = true else onDismiss() }
    if (askToDiscard) {
        DiscardFeedbackDialog(onDiscard = onDismiss, onKeepWriting = { askToDiscard = false })
    }
    val sheetState = rememberModalBottomSheetState(
        skipPartiallyExpanded = true,
        confirmValueChange = { target ->
            if (target == SheetValue.Hidden && message.isNotBlank() && !askToDiscard) {
                askToDiscard = true
                false
            } else true
        }
    )
    ModalBottomSheet(onDismissRequest = requestClose, sheetState = sheetState) {
        KeepSystemBarsHidden()
        // its email field isn't sent in error reports' screenshots
        MarkPrivateWhileShown()
        FeedbackForm(
            title = title,
            message = message,
            email = email,
            screenshot = screenshot,
            includeScreenshot = includeScreenshot,
            showEmptyError = showEmptyError,
            isPro = isPro,
            onMessageChange = {
                message = it
                showEmptyError = false
            },
            onEmailChange = { email = it },
            onIncludeScreenshotChange = { includeScreenshot = it },
            onSend = {
                if (message.isBlank()) {
                    showEmptyError = true
                } else {
                    onSend(message.trim(), email.trim().ifEmpty { null }, screenshot?.takeIf { includeScreenshot }?.let(::BitmapScreenshot))
                }
            },
            onCancel = requestClose,
        )
    }
}

/** Asks whether to throw away the written feedback when the form is closed */
@Composable
private fun DiscardFeedbackDialog(onDiscard: () -> Unit, onKeepWriting: () -> Unit) {
    AlertDialog(
        onDismissRequest = onKeepWriting,
        title = { Text(stringResource(R.string.feedback_discard_title)) },
        text = { Text(stringResource(R.string.feedback_discard_message)) },
        confirmButton = { TextButton(onClick = onDiscard) { Text(stringResource(R.string.feedback_discard_confirm)) } },
        dismissButton = { TextButton(onClick = onKeepWriting) { Text(stringResource(R.string.feedback_discard_keep)) } },
    )
}

/**
 * The feedback form's fields and buttons; the screenshot switch is hidden when [screenshot] is null
 * and [showEmptyError] marks an attempt to send without writing anything.
 */
@Composable
private fun FeedbackForm(
    title: String,
    message: String,
    email: String,
    screenshot: Bitmap?,
    includeScreenshot: Boolean,
    showEmptyError: Boolean,
    isPro: Boolean,
    onMessageChange: (String) -> Unit,
    onEmailChange: (String) -> Unit,
    onIncludeScreenshotChange: (Boolean) -> Unit,
    onSend: () -> Unit,
    onCancel: () -> Unit,
) {
    val context = LocalContext.current
    Column(
        modifier = Modifier
            .verticalScroll(rememberScrollState())
            .imePadding()
            .padding(start = 24.dp, end = 24.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column {
            Text(text = title, style = MaterialTheme.typography.titleLarge)
            Text(
                text = stringResource(R.string.feedback_description),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp)
            )
        }
        OutlinedTextField(
            value = message.withPlainLineBreaks(),
            onValueChange = onMessageChange,
            label = { Text(stringResource(R.string.feedback_hint_message)) },
            isError = showEmptyError,
            supportingText = if (showEmptyError) {
                { Text(stringResource(R.string.feedback_error_empty)) }
            } else null,
            minLines = 4,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = email,
            onValueChange = onEmailChange,
            label = { Text(stringResource(R.string.feedback_hint_email)) },
            supportingText = { Text(stringResource(R.string.feedback_email_supporting)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Done),
            modifier = Modifier.fillMaxWidth()
        )
        if (screenshot != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .toggleable(value = includeScreenshot, role = Role.Switch, onValueChange = onIncludeScreenshotChange)
            ) {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Image(
                        bitmap = screenshot.asImageBitmap(),
                        contentDescription = stringResource(R.string.feedback_screenshot_description),
                        contentScale = ContentScale.Fit,
                        alpha = if (includeScreenshot) 1f else 0.38f,
                        modifier = Modifier
                            .height(64.dp)
                            .clip(MaterialTheme.shapes.small)
                    )
                }
                Text(
                    text = stringResource(R.string.feedback_include_screenshot),
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 16.dp)
                )
                Switch(checked = includeScreenshot, onCheckedChange = null)
            }
        }
        if (isPro) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ProBadge(isPlus = true)
                Text(
                    text = stringResource(R.string.feedback_priority_support),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(R.string.feedback_disclosure),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f, fill = false)
            )
            TextButton(onClick = { context.openWebPage(AppLinks.PRIVACY_POLICY) }) {
                Text(stringResource(R.string.feedback_privacy_policy), style = MaterialTheme.typography.bodySmall)
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onCancel) {
                Text(stringResource(R.string.feedback_action_cancel))
            }
            Spacer(modifier = Modifier.width(8.dp))
            Button(onClick = onSend) {
                Text(stringResource(R.string.feedback_action_send))
            }
        }
    }
}

/** The feedback form in a theme, showing the empty-message error when [showEmptyError] */
@Composable
private fun FeedbackFormPreview(showEmptyError: Boolean = false) {
    AppTheme {
        Surface {
            FeedbackForm(
                title = stringResource(R.string.feedback_title),
                message = if (showEmptyError) "" else "The chords in the second verse are a line too low.",
                email = "",
                screenshot = createBitmap(108, 240),
                includeScreenshot = true,
                showEmptyError = showEmptyError,
                isPro = !showEmptyError,
                onMessageChange = {},
                onEmailChange = {},
                onIncludeScreenshotChange = {},
                onSend = {},
                onCancel = {},
            )
        }
    }
}

/** Preview of the feedback form in light mode */
@Preview
@Composable
private fun FeedbackFormLightPreview() = FeedbackFormPreview()

/** Preview of the feedback form in dark mode */
@Preview(uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun FeedbackFormDarkPreview() = FeedbackFormPreview()

/** Preview of the feedback form at a landscape size */
@Preview(widthDp = 800, heightDp = 360)
@Composable
private fun FeedbackFormLandscapePreview() = FeedbackFormPreview()

/** Preview of the feedback form after trying to send nothing */
@Preview
@Composable
private fun FeedbackFormEmptyErrorPreview() = FeedbackFormPreview(showEmptyError = true)
