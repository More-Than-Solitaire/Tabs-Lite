package com.gbros.tabslite.ui.common

import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import com.gbros.tabslite.R
import com.gbros.tabslite.ui.theme.AppTheme
import kotlinx.coroutines.launch

/**
 * A link to share, in a read-only single-line field that scrolls sideways when the link is too
 * long, with a button inside it that copies the link
 */
@Composable
fun ShareLinkField(link: String, modifier: Modifier = Modifier) {
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    var copied by remember(link) { mutableStateOf(false) }
    OutlinedTextField(
        value = link,
        onValueChange = {},
        readOnly = true,
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyMedium,
        trailingIcon = {
            IconButton(onClick = {
                scope.launch {
                    clipboard.setClipEntry(ClipEntry(ClipData.newPlainText(link, link)))
                    copied = true
                }
            }) {
                Icon(
                    imageVector = if (copied) Icons.Default.Check else Icons.Default.ContentCopy,
                    contentDescription = stringResource(R.string.generic_action_copy),
                )
            }
        },
        modifier = modifier.fillMaxWidth(),
    )
}

/** Open the system share sheet to send an invite or shared link */
fun sendLink(context: Context, link: String, title: String) {
    val sendIntent = Intent().apply {
        action = Intent.ACTION_SEND
        putExtra(Intent.EXTRA_TEXT, link)
        putExtra(Intent.EXTRA_TITLE, title)
        type = "text/plain"
    }
    context.startActivity(Intent.createChooser(sendIntent, null))
}

/** Preview of [ShareLinkField] with a long link */
@Composable @Preview
private fun ShareLinkFieldPreview() {
    AppTheme {
        ShareLinkField("https://tabslite.com/tab/abc?invite=0123456789abcdefghijklmnopqrstuvwxyzABCDEFG")
    }
}
