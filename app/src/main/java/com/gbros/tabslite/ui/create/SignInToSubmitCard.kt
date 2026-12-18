package com.gbros.tabslite.ui.create

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.R
import com.gbros.tabslite.ui.theme.AppTheme

/** Shown to signed out users in the tab editor's review sheet, since submitting needs an account */
@Composable
fun SignInToSubmitCard(onSignIn: () -> Unit, modifier: Modifier = Modifier) {
    Card(
        colors = CardDefaults.cardColors(MaterialTheme.colorScheme.surfaceVariant),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.Info,
                    contentDescription = stringResource(id = R.string.info),
                    modifier = Modifier.padding(8.dp),
                )
                Text(
                    text = stringResource(id = R.string.message_sign_in_to_submit),
                    modifier = Modifier.padding(4.dp),
                )
            }
            Button(onClick = onSignIn, modifier = Modifier.align(Alignment.End)) {
                Text(stringResource(id = R.string.action_sign_in))
            }
        }
    }
}

/** Preview of [SignInToSubmitCard] */
@Composable @Preview
private fun SignInToSubmitCardPreview() {
    AppTheme {
        SignInToSubmitCard(onSignIn = {})
    }
}
