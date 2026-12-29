package com.gbros.tabslite

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.KeyboardShortcutGroup
import android.view.Menu
import android.view.ViewGroup
import android.widget.Toast
import androidx.fragment.app.FragmentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.data.TvSignIn
import com.gbros.tabslite.platform.EditionServices
import com.gbros.tabslite.utilities.LocalIsTv
import com.gbros.tabslite.utilities.openWebPage
import com.gbros.tabslite.utilities.focusRing
import com.gbros.tabslite.utilities.isTelevision
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import com.gbros.tabslite.data.AccountRepository
import com.gbros.tabslite.data.ThemeSelection
import com.gbros.tabslite.ui.common.stringRes
import com.gbros.tabslite.ui.theme.AppTheme
import com.gbros.tabslite.ui.theme.useDarkTheme
import com.gbros.tabslite.utilities.HardwareKeyInterceptingLayout
import com.gbros.tabslite.utilities.KeyboardFocus
import com.gbros.tabslite.utilities.KeyboardShortcutHelp
import com.gbros.tabslite.utilities.SteadySystemBarsLayout
import com.gbros.tabslite.utilities.goBackInApp
import androidx.compose.ui.focus.onFocusChanged
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The activity that hosts [TabsLiteNavGraph] and handles the links that open the app */
class HomeActivity : FragmentActivity() {
    /**
     * Links that open the app while it's running, for the navigation graph; a channel, so a link
     * that arrives before the graph is composed waits for it
     */
    private val newIntents = Channel<Intent>(Channel.BUFFERED)
    /** [newIntents], as [TabsLiteNavGraph] collects them */
    private val newIntentsFlow = newIntents.receiveAsFlow()

    private companion object {
        /** How much bigger text is on a TV than the user's setting */
        const val TV_FONT_SCALE = 1.25f

        /**
         * The app theme setting last shown, so a recreated activity (after rotating, or a theme change) draws
         * its first frame without waiting for the setting to load again; null until it's first loaded
         */
        @Volatile
        var lastTheme: ThemeSelection? = null

        /** The light theme's navigation bar scrim behind 3-button navigation, as [enableEdgeToEdge] uses by default */
        val LIGHT_SCRIM = Color.argb(0xe6, 0xFF, 0xFF, 0xFF)
        /** The dark theme's navigation bar scrim behind 3-button navigation, as [enableEdgeToEdge] uses by default */
        val DARK_SCRIM = Color.argb(0x80, 0x1b, 0x1b, 0x1b)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // enabled by default on Android 15+ (API 35+), but this is for lower Android versions. The bar styles
        // follow the app theme once its setting has loaded (see setContent below)
        enableEdgeToEdge()

        appContainer.startBackgroundWork()
        // a recreated activity (rotation, a theme change, a restored process) or one reopened from
        // Recents still has the intent it was first opened with, whose link was handled then
        if (savedInstanceState == null && intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0) {
            handleEmailSignInLink(intent)
            openOnWebsiteWithoutAccounts(intent)
        }
        val isTv = isTelevision()
        val appTheme = appContainer.settings.observe { settings -> settings.appTheme }

        val composeView = ComposeView(this).apply {
            setContent {
                // nothing is drawn until the setting has loaded (only on the first start), so the screens
                // never show a frame in the system's theme when the app's is forced the other way
                val theme = appTheme.collectAsState<ThemeSelection, ThemeSelection?>(lastTheme).value
                    ?: return@setContent
                lastTheme = theme
                val darkTheme = useDarkTheme(theme)
                // enableEdgeToEdge's default bar styles follow the system's night mode, not the app's theme,
                // which would draw light icons on a light status bar when the app is forced light
                DisposableEffect(darkTheme) {
                    enableEdgeToEdge(
                        statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { darkTheme },
                        navigationBarStyle = SystemBarStyle.auto(LIGHT_SCRIM, DARK_SCRIM) { darkTheme },
                    )
                    onDispose { }
                }
                // on a TV, read from across the room: text is a quarter bigger than the user's setting
                val density = LocalDensity.current
                val screenDensity = remember(density, isTv) {
                    if (isTv) Density(density.density, density.fontScale * TV_FONT_SCALE) else density
                }
                CompositionLocalProvider(LocalIsTv provides isTv, LocalDensity provides screenDensity) {
                    AppTheme(theme = theme, strongFocus = isTv) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(color = MaterialTheme.colorScheme.background)
                                .onFocusChanged { KeyboardFocus.contentHasFocus = it.hasFocus }
                                // a TV may cut off the edges of the picture
                                .then(if (isTv) Modifier.padding(horizontal = 24.dp, vertical = 14.dp).focusRing(MaterialTheme.colorScheme.primary) else Modifier)
                        ) {
                            // text straight on the background, which would be black in the dark theme too
                            CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
                                TabsLiteNavGraph(newIntentsFlow)
                            }
                        }
                    }
                }
            }
        }

        // so a page turner's first press isn't swallowed by leaving touch mode, and (with its focus) Android
        // 8.1 and older don't open the search bar by themselves; see HardwareKeyInterceptingLayout
        val rootLayout = HardwareKeyInterceptingLayout(this, holdsFocus = !isTv, onEscape = onBackPressedDispatcher::goBackInApp).apply {
            val steadyLayout = SteadySystemBarsLayout(context).apply { addView(composeView) }
            addView(steadyLayout, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        }
        setContentView(rootLayout)
        if (isTv) composeView.requestFocus() else rootLayout.requestFocus()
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

    override fun onStop() {
        super.onStop()
        // the system may stop the app at any time once it's in the background
        appContainer.onAppBackground()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleEmailSignInLink(intent)
        openOnWebsiteWithoutAccounts(intent)
        newIntents.trySend(intent)
    }

    /**
     * The app opens tabslite.com's /tv links in every edition, but one without accounts can't sign a TV in: send
     * the link the TV shows on to the website, which can
     */
    private fun openOnWebsiteWithoutAccounts(intent: Intent) {
        val link = intent.dataString ?: return
        if (!appContainer.edition.accountsAvailable && TvSignIn.isApproveLink(link)) openWebPage(link)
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
                is AccountRepository.EmailLinkResult.Failed ->
                    app.getString(R.string.account_email_sign_in_failed, app.getString(result.error.stringRes()))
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
