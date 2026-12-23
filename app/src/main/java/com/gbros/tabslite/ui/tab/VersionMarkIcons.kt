package com.gbros.tabslite.ui.tab

import com.gbros.tabslite.ui.common.NewReviewResponseIcon
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.R
import com.gbros.tabslite.ui.theme.AppTheme

/** Small icons after a version's name: a pencil if the user wrote it, a heart if it's a favorite, a playlist if it's in one, and a message if moderators answered about it; nothing for null */
@Composable
fun VersionMarkIcons(marks: VersionMarks?) {
    if (marks == null) return
    val modifier = Modifier.padding(start = 6.dp).size(16.dp)
    Row {
        if (marks.isOwn) {
            Icon(Icons.Default.Edit, stringResource(R.string.label_version_own), modifier, tint = MaterialTheme.colorScheme.primary)
        }
        if (marks.isFavorite) {
            Icon(Icons.Default.Favorite, stringResource(R.string.label_version_favorite), modifier, tint = FAVORITE_RED)
        }
        if (marks.inPlaylist) {
            Icon(
                ImageVector.vectorResource(R.drawable.ic_playlist_play),
                stringResource(R.string.label_version_in_playlist),
                modifier,
                tint = MaterialTheme.colorScheme.primary,
            )
        }
        if (marks.hasNewResponse) NewReviewResponseIcon(modifier)
    }
}

/** Preview of every icon */
@Composable @Preview(showBackground = true)
private fun VersionMarkIconsPreview() {
    AppTheme {
        VersionMarkIcons(VersionMarks(isOwn = true, isFavorite = true, inPlaylist = true, hasNewResponse = true))
    }
}
