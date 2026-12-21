package com.gbros.tabslite.platform

import android.content.Context
import com.gbros.tabslite.data.cast.CastProtocol
import com.google.android.gms.cast.LaunchOptions
import com.google.android.gms.cast.framework.CastOptions
import com.google.android.gms.cast.framework.OptionsProvider
import com.google.android.gms.cast.framework.SessionProvider
import com.google.android.gms.cast.tv.CastReceiverOptions
import com.google.android.gms.cast.tv.ReceiverOptionsProvider

/** The Cast application registered for Tabs Lite; its Android TV app is Cast Connect's receiver */
internal const val CAST_APPLICATION_ID = "57B97574"

/**
 * Phone side, named in the manifest: Cast sessions launch the Android TV app (Cast Connect). Don't `setSupportedNamespaces`:
 * the Cast dialog would then only show TVs already running something that speaks it, so none where Tabs Lite isn't open.
 */
class TabsLiteCastOptionsProvider : OptionsProvider {
    override fun getCastOptions(context: Context): CastOptions = CastOptions.Builder()
        .setReceiverApplicationId(CAST_APPLICATION_ID)
        .setLaunchOptions(LaunchOptions.Builder().setAndroidReceiverCompatible(true).build())
        .build()

    override fun getAdditionalSessionProviders(context: Context): List<SessionProvider>? = null
}

/** TV side: the namespace the phone's messages arrive on. Named in the manifest. */
class TabsLiteCastReceiverOptionsProvider : ReceiverOptionsProvider {
    override fun getOptions(context: Context): CastReceiverOptions = CastReceiverOptions.Builder(context)
        .setCustomNamespaces(listOf(CastProtocol.NAMESPACE))
        .build()
}
