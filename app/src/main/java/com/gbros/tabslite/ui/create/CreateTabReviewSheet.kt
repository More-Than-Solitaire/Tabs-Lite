package com.gbros.tabslite.ui.create

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.LoadingState
import com.gbros.tabslite.R
import com.gbros.tabslite.ui.common.InfoCard
import com.gbros.tabslite.data.tab.TabDifficulty
import com.gbros.tabslite.ui.common.label
import com.gbros.tabslite.ui.common.tabKindLabel
import com.gbros.tabslite.ui.tab.capoText
import com.gbros.tabslite.ui.theme.AppTheme
import com.gbros.tabslite.utilities.AppLinks
import com.gbros.tabslite.utilities.openWebPage

/** Where to go to fix a [SubmitProblem]: a detail sheet, or null for the editor itself */
fun SubmitProblem.detail(): TabDetail? = when (this) {
    SubmitProblem.NoDifficulty -> TabDetail.Difficulty
    SubmitProblem.NoTuning, SubmitProblem.TuningDoesNotFitType -> TabDetail.Tuning
    SubmitProblem.CapoOutOfRange -> TabDetail.Capo
    SubmitProblem.NoDescription, SubmitProblem.DescriptionTooLong -> TabDetail.Description
    SubmitProblem.SummaryTooLong -> TabDetail.Summary
    SubmitProblem.NoSong -> TabDetail.Song
    SubmitProblem.SongNotLoaded, SubmitProblem.NoContent, SubmitProblem.NothingChanged, SubmitProblem.TabNotLoaded -> null
}

/** What the review sheet says about this problem */
@Composable
private fun SubmitProblem.message(): String = stringResource(
    id = when (this) {
        SubmitProblem.SongNotLoaded -> R.string.problem_song_not_loaded
        SubmitProblem.NoContent -> R.string.problem_no_content
        SubmitProblem.NoDifficulty -> R.string.problem_no_difficulty
        SubmitProblem.NoTuning -> R.string.problem_no_tuning
        SubmitProblem.TuningDoesNotFitType -> R.string.problem_tuning_does_not_fit_type
        SubmitProblem.CapoOutOfRange -> R.string.problem_capo_out_of_range
        SubmitProblem.NoDescription -> R.string.problem_no_description
        SubmitProblem.DescriptionTooLong -> R.string.problem_description_too_long
        SubmitProblem.SummaryTooLong -> R.string.problem_summary_too_long
        SubmitProblem.NothingChanged -> R.string.problem_nothing_changed
        SubmitProblem.TabNotLoaded -> R.string.problem_tab_not_loaded
        SubmitProblem.NoSong -> R.string.problem_no_song
    }
)

/** Shown before submitting: what's still missing (most with a way to fix it), the tab's details, and the submit button */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReviewTabSheet(
    state: CreateTabUiState,
    versionDescription: String,
    onFixProblem: (SubmitProblem) -> Unit,
    onSubmit: () -> Unit,
    onRetrySong: () -> Unit = {},
    onSignIn: () -> Unit,
    onDismiss: () -> Unit,
    onKeepPrivateChange: (Boolean) -> Unit = {},
    onMakeNewVersion: () -> Unit = {},
) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        ReviewTabContent(
            state = state,
            versionDescription = versionDescription,
            onFixProblem = onFixProblem,
            onSubmit = onSubmit,
            onRetrySong = onRetrySong,
            onSignIn = onSignIn,
            onKeepPrivateChange = onKeepPrivateChange,
            onMakeNewVersion = onMakeNewVersion,
        )
    }
}

/** What [ReviewTabSheet] shows */
@Composable
internal fun ReviewTabContent(
    state: CreateTabUiState,
    versionDescription: String,
    onFixProblem: (SubmitProblem) -> Unit,
    onSubmit: () -> Unit,
    onRetrySong: () -> Unit = {},
    onSignIn: () -> Unit,
    onKeepPrivateChange: (Boolean) -> Unit,
    onMakeNewVersion: () -> Unit = {},
) {
    val isFix = state.mode == CreateTabMode.SuggestFix
    Column(modifier = Modifier.verticalScroll(rememberScrollState()).padding(start = 24.dp, end = 24.dp, bottom = 24.dp)) {
        val submits = isFix || state.isResubmission || (state.mode != CreateTabMode.EditOwn && !state.keepPrivate)
        val title = when {
            state.publishes -> R.string.title_review_tab_to_publish
            submits -> R.string.title_review_tab
            else -> R.string.title_review_tab_to_save
        }
        Text(stringResource(id = title), style = MaterialTheme.typography.titleLarge)
        if (state.songName.isNotEmpty()) {
            Text(
                text = "${state.songName} · ${state.artistName}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp)
            )
            if (state.songIsNew) {
                Text(
                    text = stringResource(id = if (state.publishes) R.string.message_new_song_published_with_tab else R.string.message_new_song_added_with_tab),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        Column(modifier = Modifier.padding(vertical = 12.dp)) {
            if (state.problems.isEmpty()) {
                ReviewRow(icon = Icons.Default.CheckCircle, tint = MaterialTheme.colorScheme.primary, text = stringResource(id = R.string.message_review_ready))
            }
            state.problems.forEach { problem ->
                ReviewRow(icon = Icons.Default.Warning, tint = MaterialTheme.colorScheme.error, text = problem.message()) {
                    if (problem != SubmitProblem.SongNotLoaded && problem != SubmitProblem.TabNotLoaded) {
                        TextButton(onClick = { onFixProblem(problem) }) {
                            Text(stringResource(id = R.string.action_fix_problem))
                        }
                    } else if (state.songLoadFailed) {
                        TextButton(onClick = onRetrySong) {
                            Text(stringResource(id = R.string.generic_action_try_again))
                        }
                    }
                }
            }
        }

        HorizontalDivider()
        Column(modifier = Modifier.padding(vertical = 12.dp)) {
            DetailText(stringResource(id = R.string.tab_type_detail, if (state.canChangeType) state.kind.label() else tabKindLabel(state.type, state.instrumentId)))
            if (state.difficulty != TabDifficulty.NotSet) {
                DetailText(stringResource(id = R.string.tab_difficulty, state.difficulty.label()))
            }
            state.tuning?.let { tuning -> DetailText(stringResource(id = R.string.tab_tuning, "${tuning.label()} (${tuning})")) }
            DetailText(stringResource(id = R.string.tab_capo, capoText(state.capo)))
            if (versionDescription.isNotBlank()) {
                Text(
                    text = versionDescription,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        }

        if (state.mode == CreateTabMode.NewTab || state.mode == CreateTabMode.NewVersion) {
            KeepPrivateSwitch(keepPrivate = state.keepPrivate, isAdmin = state.isAdmin, enabled = state.canChangePrivacy, onChange = onKeepPrivateChange)
        }

        if (state.isBigFix) BigFixCard(publishes = state.publishes, onMakeNewVersion = onMakeNewVersion)

        RightsNotice()

        if (state.replacesEarlierFix) InfoCard(stringResource(id = R.string.message_replaces_earlier_fix))
        if (!state.isSignedIn) {
            SignInToSubmitCard(onSignIn = onSignIn)
        } else {
            val submitting = state.submissionStatus is LoadingState.Loading
            Button(
                onClick = onSubmit,
                enabled = state.canSubmit && !submitting && state.submissionStatus !is LoadingState.Success,
                modifier = Modifier.fillMaxWidth()
            ) {
                if (submitting) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                } else {
                    Text(
                        stringResource(
                            id = when {
                                state.publishes -> if (isFix) R.string.action_publish_fix else R.string.action_publish
                                isFix -> R.string.action_submit_fix
                                state.isResubmission -> R.string.action_submit_for_review
                                state.mode == CreateTabMode.EditOwn -> R.string.action_save_changes
                                state.keepPrivate -> R.string.action_save_private_tab
                                else -> R.string.action_submit_for_review
                            }
                        )
                    )
                }
            }
        }
    }
}

/** A line of the review with an icon, and an optional [action] button at its end */
@Composable
private fun ReviewRow(icon: ImageVector, tint: Color, text: String, action: @Composable () -> Unit = {}) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
        Text(text = text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f).padding(horizontal = 12.dp))
        action()
    }
}

/** Says that the fix may be too big to be approved (or, if it [publishes] without review, that it replaces the tab), and offers to make it a new version instead */
@Composable
private fun BigFixCard(publishes: Boolean, onMakeNewVersion: () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(MaterialTheme.colorScheme.secondaryContainer),
        modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(stringResource(id = R.string.title_big_fix), style = MaterialTheme.typography.titleMedium)
            Text(
                text = stringResource(id = if (publishes) R.string.message_big_fix_publish else R.string.message_big_fix),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(top = 4.dp, bottom = 12.dp),
            )
            Button(onClick = onMakeNewVersion) { Text(stringResource(id = R.string.action_make_new_version)) }
        }
    }
}

/** Asks for only tabs the user may share, with a link to the website's copyright policy */
@Composable
private fun RightsNotice() {
    val context = LocalContext.current
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
        Text(
            text = stringResource(id = R.string.create_tab_rights_notice),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f)
        )
        TextButton(onClick = { context.openWebPage(AppLinks.COPYRIGHT_POLICY) }) {
            Text(text = stringResource(id = R.string.create_tab_copyright_policy), style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** One of the tab's details in the review */
@Composable
private fun DetailText(text: String) {
    Text(text = text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(vertical = 2.dp))
}

/** Preview of the review with one problem left */
@Preview(showBackground = true)
@Composable
private fun ReviewTabContentPreview() {
    AppTheme {
        ReviewTabContent(
            state = CreateTabUiState(
                songName = "Wonderwall",
                artistName = "Oasis",
                capo = 2,
                isSignedIn = true,
                problems = listOf(SubmitProblem.NoDifficulty),
            ),
            versionDescription = "Played with a capo on 2",
            onFixProblem = {},
            onSubmit = {},
            onSignIn = {},
            onKeepPrivateChange = {},
        )
    }
}

/** Preview of the review of an admin's tab, which is published without review */
@Preview(showBackground = true)
@Composable
private fun ReviewPublishPreview() {
    AppTheme {
        ReviewTabContent(
            state = CreateTabUiState(
                songName = "Wonderwall",
                artistName = "Oasis",
                capo = 2,
                isSignedIn = true,
                keepPrivate = false,
                isAdmin = true,
                problems = emptyList(),
            ),
            versionDescription = "Played with a capo on 2",
            onFixProblem = {},
            onSubmit = {},
            onSignIn = {},
            onKeepPrivateChange = {},
        )
    }
}

/** Preview of the review of a fix that's better as a new version */
@Preview(showBackground = true)
@Composable
private fun ReviewBigFixPreview() {
    AppTheme {
        ReviewTabContent(
            state = CreateTabUiState(
                mode = CreateTabMode.SuggestFix,
                songName = "Wonderwall",
                artistName = "Oasis",
                isSignedIn = true,
                problems = emptyList(),
                isBigFix = true,
            ),
            versionDescription = "",
            onFixProblem = {},
            onSubmit = {},
            onSignIn = {},
            onKeepPrivateChange = {},
        )
    }
}

/** Whether a new tab is kept to the user, or submitted for review (published at once for an [isAdmin]) so everyone can find it */
@Composable
private fun KeepPrivateSwitch(keepPrivate: Boolean, isAdmin: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = keepPrivate, enabled = enabled, role = Role.Switch, onValueChange = onChange)
            .padding(vertical = 8.dp)
    ) {
        Icon(Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(20.dp))
        Column(modifier = Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(stringResource(id = R.string.label_keep_private), style = MaterialTheme.typography.bodyLarge)
            Text(
                text = stringResource(
                    id = when {
                        isAdmin -> if (keepPrivate) R.string.description_keep_private_on_publish else R.string.message_publish_tab
                        keepPrivate -> R.string.description_keep_private_on
                        else -> R.string.description_keep_private_off
                    }
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        // the row handles the toggle, so the switch itself is just shown
        Switch(checked = keepPrivate, onCheckedChange = null, enabled = enabled)
    }
}
