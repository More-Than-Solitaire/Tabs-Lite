package com.gbros.tabslite

import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.map
import com.gbros.tabslite.data.DataAccess
import com.gbros.tabslite.data.Preference
import com.gbros.tabslite.data.ThemeSelection
import com.gbros.tabslite.ui.theme.AppTheme
import com.gbros.tabslite.utilities.AccountManager
import com.gbros.tabslite.utilities.HardwareKeyInterceptingLayout
import com.gbros.tabslite.utilities.TAG
import com.gbros.tabslite.view.homescreen.StorageFullScreen
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch

@AndroidEntryPoint
class HomeActivity : ComponentActivity() {
    /**
     * Links that open the app while it's running, for the navigation graph to handle
     */
    private val newIntents = MutableSharedFlow<Intent>(extraBufferCapacity = 1)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()  // enabled by default on Android 15+ (API 35+), but this is for lower Android versions

        // With no free storage the database can't even be opened (SQLite needs to create its -shm
        // file), and every screen depends on it, so explain the problem instead of crashing
        if (filesDir.usableSpace < MIN_FREE_STORAGE_BYTES) {
            Log.w(TAG, "Device storage is full (${filesDir.usableSpace} bytes free). Not opening the database.")
            setContent {
                AppTheme {
                    StorageFullScreen(onTryAgain = ::recreate)
                }
            }
            return
        }

        appContainer.startBackgroundWork()
        val dataAccess = appContainer.dataAccess
        handleEmailSignInLink(intent, dataAccess)
        val darkModePref = dataAccess.getLivePreference(Preference.APP_THEME).map { themePref ->
            return@map ThemeSelection.valueOf(themePref?.value ?: ThemeSelection.System.name)
        }

        val composeView = ComposeView(this).apply {
            setContent {
                AppTheme(theme = darkModePref.observeAsState(ThemeSelection.System).value) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(color = MaterialTheme.colorScheme.background)
                    ) {
                        TabsLiteNavGraph(newIntents)
                    }
                }
            }
        }

        // wrap the content so Bluetooth page turner presses can be intercepted before Android's
        // touch mode handling swallows the first one
        val rootLayout = HardwareKeyInterceptingLayout(this).apply {
            addView(composeView, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        }
        setContentView(rootLayout)
        rootLayout.requestFocus()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // the storage full screen is showing and the database can't be opened. Keep the link so
        // onCreate handles it once there's space and the user taps Try again (which recreates).
        if (filesDir.usableSpace < MIN_FREE_STORAGE_BYTES) {
            setIntent(intent)
            return
        }
        handleEmailSignInLink(intent, appContainer.dataAccess)
        newIntents.tryEmit(intent)
    }

    /**
     * Finish signing in if this activity was opened by an emailed sign-in link
     */
    private fun handleEmailSignInLink(intent: Intent?, dataAccess: DataAccess) {
        val link = intent?.data?.toString()
        if (!AccountManager.isEmailSignInLink(link)) return

        lifecycleScope.launch {
            val message = when (val result = AccountManager.completeEmailSignIn(dataAccess, link!!)) {
                AccountManager.EmailLinkResult.SignedIn -> getString(R.string.account_email_sign_in_succeeded)
                // the navigation graph opens the account screen, which asks for the address
                AccountManager.EmailLinkResult.NeedsEmail -> return@launch
                is AccountManager.EmailLinkResult.Failed -> getString(R.string.account_email_sign_in_failed, result.message)
            }
            Toast.makeText(this@HomeActivity, message, Toast.LENGTH_LONG).show()
        }
    }

    companion object {
        /**
         * Below this much free space, the database can't reliably be opened
         */
        private const val MIN_FREE_STORAGE_BYTES = 1024L * 1024L
    }
}

