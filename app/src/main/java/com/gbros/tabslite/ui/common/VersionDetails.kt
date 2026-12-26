package com.gbros.tabslite.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.gbros.tabslite.R
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.ui.tab.chordsInstrument

/** A version's number, and which part of the song it is if it says */
@Composable
fun versionTitle(version: Tab): String {
    val title = stringResource(R.string.tab_version_number, version.version)
    return if (version.part.isBlank()) title else "$title · ${version.part}"
}

/** [versionTitle] in the version menu, whose Chords section has those for every instrument, each numbered from 1: with the instrument unless it's guitar */
@Composable
fun versionMenuTitle(version: Tab): String {
    val instrument = version.chordsInstrument ?: return versionTitle(version)
    return "${versionTitle(version)} · ${stringResource(instrument.nameRes)}"
}

/** What tells this version apart from the others: whichever of its capo, key and difficulty it has */
@Composable
fun versionDetails(version: Tab): String = listOfNotNull(
    if (version.capo > 0) stringResource(R.string.song_version_capo, version.capo) else null,
    version.tonalityName.ifBlank { null },
    difficultyLabel(version.difficulty),
).joinToString(" · ")

/** What a menu of versions says about this one: its difficulty and the first line of its description, whichever it has. Its capo and key are left out, since transposing changes them. */
@Composable
fun versionMenuDetails(version: Tab): String = listOfNotNull(
    difficultyLabel(version.difficulty),
    version.versionDescription.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() },
).joinToString(" · ")

/** A tab's stored difficulty in the user's language (as it's stored if it isn't one the app knows); null if it has none */
@Composable
fun difficultyLabel(difficulty: String): String? = when (difficulty.lowercase()) {
    "" -> null
    "novice" -> stringResource(R.string.difficulty_novice)
    "intermediate" -> stringResource(R.string.difficulty_intermediate)
    "advanced" -> stringResource(R.string.difficulty_advanced)
    else -> difficulty.replaceFirstChar { it.uppercase() }
}
