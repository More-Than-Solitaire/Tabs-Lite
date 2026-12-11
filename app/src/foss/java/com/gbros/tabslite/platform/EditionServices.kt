package com.gbros.tabslite.platform

import android.app.Application
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.core.net.toUri
import androidx.navigation.NavController
import com.gbros.tabslite.Edition
import com.gbros.tabslite.data.AccountAuth
import com.gbros.tabslite.data.AccountFunctions
import com.gbros.tabslite.data.EntitlementSource
import com.gbros.tabslite.data.GoogleSignIn
import com.gbros.tabslite.data.NoAccountAuth
import com.gbros.tabslite.data.NoAccountFunctions
import com.gbros.tabslite.data.NoEntitlements
import com.gbros.tabslite.data.NoGoogleSignIn
import com.gbros.tabslite.data.NoProPurchases
import com.gbros.tabslite.data.ProPurchases
import com.gbros.tabslite.data.proxy.ProxyRemotePlaylistStore
import com.gbros.tabslite.data.proxy.ProxyTabsBackend
import com.gbros.tabslite.data.sync.RemotePlaylistStore
import com.gbros.tabslite.ui.common.supportEmailUri
import com.gbros.tabslite.utilities.AppLog
import com.gbros.tabslite.utilities.FeedbackSender
import com.gbros.tabslite.utilities.TabsBackend
import kotlinx.coroutines.CoroutineScope

/**
 * What the free software (foss) edition is built with: public data read through tabslite.com's API
 * and ultimate-guitar.com, no accounts, and no error reports or metrics. The full flavor has a file
 * of the same name with the same API, so the code in `main` builds with either.
 */
object EditionServices {
    val edition = Edition.FOSS

    val backend: TabsBackend by lazy { ProxyTabsBackend() }

    fun auth(context: Context): AccountAuth = NoAccountAuth

    fun googleSignIn(context: Context): GoogleSignIn = NoGoogleSignIn

    fun entitlements(): EntitlementSource = NoEntitlements

    fun accountFunctions(): AccountFunctions = NoAccountFunctions

    fun purchases(context: Context, scope: CoroutineScope): ProPurchases = NoProPurchases

    fun remotePlaylists(): RemotePlaylistStore = ProxyRemotePlaylistStore()

    /**
     * Feedback is an email to support. The screens already send it that way in this edition, so
     * this only opens the email app if something sends feedback through the container.
     */
    fun feedback(context: Context): FeedbackSender = FeedbackSender { feedback, _ ->
        val intent = Intent(Intent.ACTION_SENDTO, supportEmailUri(context, subject = "Tabs Lite feedback", message = feedback.message).toUri())
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            context.startActivity(intent)
        } catch (ex: ActivityNotFoundException) {
            AppLog.w(TAG, "No email app to send feedback with", ex)
        }
    }

    /**
     * Nothing to do: nothing is cached on the device's storage but the app's database
     */
    fun keepCacheInMemory() = Unit

    /**
     * Nothing to do: this edition sends no error reports or metrics
     */
    fun initDiagnostics(app: Application) = Unit

    /**
     * Nothing to do: there's no performance tracing
     */
    fun reportFullyDisplayed() = Unit

    /**
     * Nothing to do: screens aren't reported
     */
    fun trackScreens(navController: NavController): () -> Unit = {}

    private const val TAG = "EditionServices"
}
