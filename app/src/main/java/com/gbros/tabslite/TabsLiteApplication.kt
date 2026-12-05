package com.gbros.tabslite

import android.app.Application
import com.gbros.tabslite.utilities.UsageMetrics
import dagger.hilt.android.HiltAndroidApp

@HiltAndroidApp
class TabsLiteApplication: Application() {
    override fun onCreate() {
        super.onCreate()
        UsageMetrics.init(this)
    }
}
