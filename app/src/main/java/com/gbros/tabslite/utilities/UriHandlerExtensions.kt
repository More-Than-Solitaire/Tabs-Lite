package com.gbros.tabslite.utilities

import android.util.Log
import androidx.compose.ui.platform.UriHandler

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
