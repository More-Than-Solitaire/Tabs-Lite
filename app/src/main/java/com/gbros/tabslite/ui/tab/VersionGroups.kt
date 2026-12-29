package com.gbros.tabslite.ui.tab

import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.semantics
import com.gbros.tabslite.R
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.ui.create.NewTabKind
import com.gbros.tabslite.ui.common.label

/** The sections of a version menu, each a heading that shows or hides its versions ([item]). One is open at a time, at first the first, the kind of the tab shown */
@Composable
internal fun VersionGroups(groups: List<VersionGroup>, modifier: Modifier = Modifier, item: @Composable (Tab) -> Unit) {
    // the versions can load after the menu opens, so the first section is only known by its place until the user picks one
    var picked by remember { mutableStateOf(false) }
    var pickedKind by remember { mutableStateOf<NewTabKind?>(null) }
    val open = if (picked) pickedKind else groups.firstOrNull()?.kind
    for (group in groups) {
        key(group.kind) {
            val expanded = group.kind == open
            val bringIntoView = remember { BringIntoViewRequester() }
            VersionGroupHeading(
                group = group,
                expanded = expanded,
                onToggle = {
                    picked = true
                    pickedKind = group.kind.takeUnless { expanded }
                },
                modifier = modifier.bringIntoViewRequester(bringIntoView),
            )
            // closing a long section above moves this one up, maybe off the screen
            if (picked && expanded) LaunchedEffect(Unit) {
                withFrameNanos { }
                bringIntoView.bringIntoView()
            }
            if (expanded) for (version in group.versions) key(version.tabId) { item(version) }
        }
    }
}

/** The kind of [group] and how many versions it has, with an arrow that says whether they're shown */
@Composable
private fun VersionGroupHeading(group: VersionGroup, expanded: Boolean, onToggle: () -> Unit, modifier: Modifier = Modifier) {
    DropdownMenuItem(
        text = {
            Text(
                text = stringResource(R.string.song_versions_type_tab, group.kind.label(), group.versions.size),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
            )
        },
        trailingIcon = { Icon(Icons.Default.ArrowDropDown, contentDescription = null, modifier = Modifier.rotate(if (expanded) 180f else 0f)) },
        onClick = onToggle,
        // a screen reader says whether it's expanded from which of these it has
        modifier = modifier.semantics {
            if (expanded) collapse { onToggle(); true } else expand { onToggle(); true }
        },
    )
}
