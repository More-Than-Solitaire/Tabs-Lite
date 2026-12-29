package com.gbros.tabslite

import com.gbros.tabslite.data.tab.DraftSummary
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.testing.SampleApp

/** A [SampleApp] with nothing in it yet. This is what puts it in the framework, and only the debug one is compiled with it. */
fun createSampleApp(onTabSaved: (Tab) -> Unit, onDraftsChanged: (List<DraftSummary>) -> Unit): SampleApp = SampleApp(onTabSaved, onDraftsChanged)
