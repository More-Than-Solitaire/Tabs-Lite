package com.gbros.tabslite

import android.app.Application
import com.gbros.tabslite.platform.EditionServices

class TabsLiteApplication: Application() {
    /**
     * The app's long-lived objects and background work
     */
    val container by lazy { AndroidAppContainer(this) }

    override fun onCreate() {
        super.onCreate()
        // Sentry's error reports and metrics in the full edition; nothing in foss
        EditionServices.initDiagnostics(this)
    }
}
