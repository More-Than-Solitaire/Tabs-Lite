package com.gbros.tabslite.utilities

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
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
        AppLog.w(TAG, "No app can open a '${uri.uriScheme()}' link", ex)
    } catch (ex: SecurityException) {
        AppLog.w(TAG, "Not allowed to open a '${uri.uriScheme()}' link", ex)
    }
}

/**
 * The scheme of this URI (`mailto`, `https`), the only part that's safe to log: the rest can hold
 * private values, such as the account ID in the feedback email's link
 */
internal fun String.uriScheme(): String {
    val scheme = substringBefore(':', missingDelimiterValue = "")
    return if (scheme.isNotEmpty() && scheme.all { it.isLetterOrDigit() || it in "+-." }) scheme else "unknown"
}

/**
 * The web pages the app links to
 */
object AppLinks {
    /** How to report copyright infringement (DMCA notices), and the rules for submitting tabs */
    const val COPYRIGHT_POLICY = "https://tabslite.com/dmca"
    const val PRIVACY_POLICY = "https://tabslite.com/privacy"

    /** The website's account page, where Pro can be bought with the same account */
    const val WEB_ACCOUNT = "https://tabslite.com/account"
    const val DONATE = "https://github.com/sponsors/More-Than-Solitaire"

    /** The app's page on Google Play, where reviews are left */
    fun playStoreListing(packageName: String) = "https://play.google.com/store/apps/details?id=$packageName"

    /** Google Play's page for managing the subscription to [productId] */
    fun playSubscription(productId: String, packageName: String) =
        "https://play.google.com/store/account/subscriptions?sku=$productId&package=$packageName"
}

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
        AppLog.w(TAG, "No browser can open a '${url.uriScheme()}' link", ex)
    } catch (ex: SecurityException) {
        AppLog.w(TAG, "Not allowed to open a '${url.uriScheme()}' link", ex)
    }
}

/**
 * Open the file at [uri] (a content URI this app can read) as [mimeType] in another app, letting
 * that app read it
 *
 * @return whether there was an app to open it
 */
fun Context.viewFile(uri: String, mimeType: String): Boolean {
    val intent = Intent(Intent.ACTION_VIEW)
        .setDataAndType(uri.toUri(), mimeType)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    return try {
        startActivity(intent)
        true
    } catch (ex: ActivityNotFoundException) {
        AppLog.w(TAG, "No app can open a $mimeType file", ex)
        false
    } catch (ex: SecurityException) {
        AppLog.w(TAG, "Not allowed to open a $mimeType file", ex)
        false
    }
}

/**
 * Opens links with [uriHandler], logging instead of crashing when one can't be opened (see
 * [tryOpenUri]). Provide it as `LocalUriHandler` around text with links.
 */
class SafeUriHandler(private val uriHandler: UriHandler) : UriHandler {
    override fun openUri(uri: String) = uriHandler.tryOpenUri(uri)
}
