package com.gbros.tabslite.ui.common

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import com.gbros.tabslite.R
import com.gbros.tabslite.ui.theme.AppTheme
import com.gbros.tabslite.utilities.AppLinks
import com.gbros.tabslite.utilities.openWebPage

/** Small print: [text] with a [linkText] button beside it that opens [url], a page of the website, in a browser */
@Composable
fun NoticeWithLink(text: String, linkText: String, url: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    Row(verticalAlignment = Alignment.CenterVertically, modifier = modifier.fillMaxWidth()) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f)
        )
        TextButton(onClick = { context.openWebPage(url) }) {
            Text(text = linkText, style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** Preview of [NoticeWithLink] */
@Preview(showBackground = true)
@Composable
private fun NoticeWithLinkPreview() {
    AppTheme {
        NoticeWithLink(stringResource(R.string.terms_agree_sign_in), stringResource(R.string.terms_of_use), AppLinks.TERMS_OF_USE)
    }
}
