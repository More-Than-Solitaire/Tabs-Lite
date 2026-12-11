package com.gbros.tabslite.ui.common

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.R
import com.gbros.tabslite.data.sync.SharingRules
import com.gbros.tabslite.ui.theme.AppTheme
import com.gbros.tabslite.utilities.MarkPrivateWhileShown

/**
 * Who a private tab or playlist is shared with, by the name each person chose, for its owner, with
 * a button to remove each
 *
 * @param people Everyone it's shared with, or null while loading
 * @param removing The uids of the people being removed
 */
@Composable
fun PeopleWithAccess(
    people: List<SharingRules.Access>?,
    removing: Set<String>,
    onRemove: (uid: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    // names and email addresses aren't sent in error reports' screenshots
    MarkPrivateWhileShown()
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(text = stringResource(R.string.label_people_with_access), style = MaterialTheme.typography.titleSmall)
        when {
            people == null -> CircularProgressIndicator(modifier = Modifier.padding(8.dp).size(24.dp), strokeWidth = 2.dp)
            people.isEmpty() -> Text(
                text = stringResource(R.string.people_with_access_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            else -> people.forEach { person ->
                val name = person.name.ifBlank { stringResource(R.string.person_without_name) }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.Person, contentDescription = null, modifier = Modifier.padding(end = 8.dp))
                    Text(text = name, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    if (person.uid in removing) {
                        CircularProgressIndicator(modifier = Modifier.padding(12.dp).size(24.dp), strokeWidth = 2.dp)
                    } else {
                        IconButton(onClick = { onRemove(person.uid) }) {
                            Icon(Icons.Default.Close, contentDescription = stringResource(R.string.action_remove_person, name))
                        }
                    }
                }
            }
        }
    }
}

/**
 * Open the system share sheet to send an invite or shared link
 */
fun sendLink(context: Context, link: String, title: String) {
    val sendIntent = Intent().apply {
        action = Intent.ACTION_SEND
        putExtra(Intent.EXTRA_TEXT, link)
        putExtra(Intent.EXTRA_TITLE, title)
        type = "text/plain"
    }
    context.startActivity(Intent.createChooser(sendIntent, null))
}

@Composable @Preview(showBackground = true)
private fun PeopleWithAccessPreview() {
    AppTheme {
        PeopleWithAccess(
            people = listOf(SharingRules.Access("1", "Ada", 0, null), SharingRules.Access("2", "Grace", 0, "p"), SharingRules.Access("3", "", 0, null)),
            removing = setOf("2"),
            onRemove = {},
        )
    }
}
