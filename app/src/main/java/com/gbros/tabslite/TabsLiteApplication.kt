package com.gbros.tabslite

import android.app.Application
import com.gbros.tabslite.platform.AccessibilityCrashGuard
import com.gbros.tabslite.platform.EditionServices

/** The app's [Application]: owns the [AndroidAppContainer] and starts the edition's diagnostics */
class TabsLiteApplication: Application() {
    /**
     * The app's long-lived objects and background work
     */
    val container by lazy { AndroidAppContainer(this) }

    override fun onCreate() {
        super.onCreate()
        AccessibilityCrashGuard.install()
        // before anything opens the database (container is lazy)
        forgetOldInstallIfRestored(this)
        EditionServices.initDiagnostics(this)
    }
}
