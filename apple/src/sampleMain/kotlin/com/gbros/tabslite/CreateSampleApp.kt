package com.gbros.tabslite

import com.gbros.tabslite.data.AccountUser
import com.gbros.tabslite.testing.SampleApp

/** A [SampleApp] with nothing in it yet, showing tabs in [defaultFontSize] points (the iPhone app's size if it's null). This is what puts it in the framework, and only the debug one is compiled with it. */
fun createSampleApp(edition: Edition, account: AccountUser, defaultFontSize: Float?): SampleApp = SampleApp(edition, account, defaultFontSize)
