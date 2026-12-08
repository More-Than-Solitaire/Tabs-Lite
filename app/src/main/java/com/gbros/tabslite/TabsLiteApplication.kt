package com.gbros.tabslite

import android.app.Application
import com.gbros.tabslite.utilities.UsageMetrics

class TabsLiteApplication: Application() {
    /**
     * The app's long-lived objects and background work
     */
    val container by lazy { AppContainer(this) }

    override fun onCreate() {
        super.onCreate()
        UsageMetrics.init(this)
    }

    override fun onLowMemory() {
        super.onLowMemory()
        container.onLowMemory()
    }
}
