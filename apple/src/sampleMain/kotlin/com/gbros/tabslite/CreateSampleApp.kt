package com.gbros.tabslite

import com.gbros.tabslite.data.Settings
import com.gbros.tabslite.data.tab.DraftSummary
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.data.tag.SongTag
import com.gbros.tabslite.testing.SampleApp

/** A [SampleApp] with nothing in it yet. This is what puts it in the framework, and only the debug one is compiled with it. */
fun createSampleApp(
    edition: Edition,
    onTabSaved: (Tab) -> Unit,
    onDraftsChanged: (List<DraftSummary>) -> Unit,
    onTagsChanged: (List<SongTag>, Map<Int, Set<String>>) -> Unit,
    onSettingsChanged: (Settings) -> Unit,
    onPlayHistoryCleared: () -> Unit,
): SampleApp = SampleApp(edition, onTabSaved, onDraftsChanged, onTagsChanged, onSettingsChanged, onPlayHistoryCleared)
