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
private const val CAST_APPLICATION_ID = "57B97574"

/**
 * Phone side: Cast sessions launch the Android TV app (Cast Connect) and talk on
 * [CastProtocol.NAMESPACE]. Named in the manifest.
 *
 * Don't list the namespace here (`setSupportedNamespaces`): the Cast dialog then only shows TVs that are
 * already running something that speaks it, so never one where Tabs Lite isn't open yet.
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
