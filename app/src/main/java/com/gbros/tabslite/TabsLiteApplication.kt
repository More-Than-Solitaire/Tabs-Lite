package com.gbros.tabslite

import android.app.Application
import com.gbros.tabslite.utilities.UsageMetrics
import dagger.hilt.android.HiltAndroidApp

@HiltAndroidApp
class TabsLiteApplication: Application() {
    /**
     * The app's long-lived objects and background work
     */
    val container by lazy { AppContainer(this) }

    override fun onCreate() {
        super.onCreate()
        UsageMetrics.init(this)
    }
}
