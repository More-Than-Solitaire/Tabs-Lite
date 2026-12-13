package com.gbros.tabslite

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.KeyboardShortcutGroup
import android.view.Menu
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import com.gbros.tabslite.data.AccountRepository
import com.gbros.tabslite.data.ThemeSelection
import com.gbros.tabslite.ui.theme.AppTheme
import com.gbros.tabslite.utilities.HardwareKeyInterceptingLayout
import com.gbros.tabslite.utilities.KeyboardShortcutHelp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class HomeActivity : ComponentActivity() {
    /**
     * Links that open the app while it's running, for the navigation graph to handle
     */
    private val newIntents = MutableSharedFlow<Intent>(extraBufferCapacity = 1)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()  // enabled by default on Android 15+ (API 35+), but this is for lower Android versions

        appContainer.startBackgroundWork()
        // a recreated activity (after rotating, a theme change, or the process being restored)
        // still has the intent it was first opened with, whose link was handled then, as was one
        // reopened from Recents
        if (savedInstanceState == null && intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0) {
            handleEmailSignInLink(intent)
        }
        val appTheme = appContainer.settings.observe { settings -> settings.appTheme }

        val composeView = ComposeView(this).apply {
            setContent {
                AppTheme(theme = appTheme.collectAsState(ThemeSelection.System).value) {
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
        // touch mode handling swallows the first one. Its focus also stops Android 8.1 and older
        // from focusing (and so opening) the search bar by itself; see HardwareKeyInterceptingLayout
        val rootLayout = HardwareKeyInterceptingLayout(this).apply {
            addView(composeView, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        }
        setContentView(rootLayout)
        rootLayout.requestFocus()
    }

    /**
     * List the keyboard shortcuts of the screens showing in Android's keyboard shortcuts helper (Meta+/)
     */
    override fun onProvideKeyboardShortcuts(data: MutableList<KeyboardShortcutGroup>?, menu: Menu?, deviceId: Int) {
        super.onProvideKeyboardShortcuts(data, menu, deviceId)
        data?.addAll(KeyboardShortcutHelp.groups(this))
    }

    override fun onStart() {
        super.onStart()
        // retry downloads that failed while the system blocked the app's network in the background
        appContainer.onAppForeground()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleEmailSignInLink(intent)
        newIntents.tryEmit(intent)
    }

    /**
     * Finish signing in if this activity was opened by an emailed sign-in link
     */
    private fun handleEmailSignInLink(intent: Intent?) {
        val link = intent?.data?.toString() ?: return
        if (!appContainer.account.isEmailSignInLink(link)) return

        // in the app's scope, so rotating while it signs in doesn't cancel it
        val app = applicationContext
        appContainer.appScope.launch {
            val message = when (val result = appContainer.account.completeEmailSignIn(link)) {
                AccountRepository.EmailLinkResult.SignedIn -> app.getString(R.string.account_email_sign_in_succeeded)
                // the navigation graph opens the account screen, which asks for the address
                AccountRepository.EmailLinkResult.NeedsEmail -> return@launch
                is AccountRepository.EmailLinkResult.Failed -> app.getString(R.string.account_email_sign_in_failed, result.message)
            }
            withContext(Dispatchers.Main) { Toast.makeText(app, message, Toast.LENGTH_LONG).show() }
        }
    }
}

/**
 * Restart the app from the home screen in a new process, e.g. so it opens the saved database once
 * storage has been freed
 */
fun restartApp(context: Context) {
    val intent = Intent.makeRestartActivityTask(ComponentName(context, HomeActivity::class.java))
    context.startActivity(intent)
    Runtime.getRuntime().exit(0)
}
