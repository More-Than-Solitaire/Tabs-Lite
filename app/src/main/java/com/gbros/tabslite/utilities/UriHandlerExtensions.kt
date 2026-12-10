package com.gbros.tabslite.utilities

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.compose.ui.platform.UriHandler
import androidx.core.net.toUri

/**
 * Open a URI, logging instead of crashing if the device can't open it. This happens when no app
 * can handle the link (AndroidUriHandler wraps ActivityNotFoundException in an
 * IllegalArgumentException), or when the default handler for the link is an activity that isn't
 * exported (SecurityException).
 */
fun UriHandler.tryOpenUri(uri: String) {
    try {
        openUri(uri)
    } catch (ex: IllegalArgumentException) {
        Log.w(TAG, "No app can open '$uri'", ex)
    } catch (ex: SecurityException) {
        Log.w(TAG, "Not allowed to open '$uri'", ex)
    }
}

/** How to report copyright infringement (DMCA notices), and the rules for submitting tabs */
const val COPYRIGHT_POLICY_URL = "https://tabslite.com/dmca"

/**
 * Open one of tabslite.com's own pages (the privacy policy, the copyright policy, the web account
 * page) in a browser. The app claims every tabslite.com link, so [tryOpenUri] would open the app
 * again where those links are verified. The selector, a plain `https:` link with no host, only
 * matches browsers, and the browser it picks is then given the real address.
 */
fun Context.openWebPage(url: String) {
    val intent = Intent(Intent.ACTION_VIEW, url.toUri()).apply {
        addCategory(Intent.CATEGORY_BROWSABLE)
        selector = Intent(Intent.ACTION_VIEW, "https:".toUri()).addCategory(Intent.CATEGORY_BROWSABLE)
    }
    try {
        startActivity(intent)
    } catch (ex: ActivityNotFoundException) {
        Log.w(TAG, "No browser can open '$url'", ex)
    } catch (ex: SecurityException) {
        Log.w(TAG, "Not allowed to open '$url'", ex)
    }
}

/**
 * Opens links with [uriHandler], logging instead of crashing when one can't be opened (see
 * [tryOpenUri]). Provide it as `LocalUriHandler` around text with links.
 */
class SafeUriHandler(private val uriHandler: UriHandler) : UriHandler {
    override fun openUri(uri: String) = uriHandler.tryOpenUri(uri)
}
