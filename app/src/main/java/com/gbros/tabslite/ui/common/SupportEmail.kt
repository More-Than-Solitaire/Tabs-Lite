package com.gbros.tabslite.ui.common

import android.content.Context
import android.net.Uri
import android.os.Build

/** Where users email the maintainers */
const val SUPPORT_EMAIL = "support@tabslite.com"

/**
 * A mailto link to support with [subject], and the app version, device, [about] and [accountReference] (a short
 * reference, never the full ID or email) below [message]; null ones are left out.
 */
fun supportEmailUri(context: Context, subject: String, accountReference: String? = null, about: String? = null, message: String? = null): String {
    val appVersion = try {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName
    } catch (_: Exception) {
        null
    }
    val details = buildString {
        if (message != null) append(message)
        append("\n\n---\n")
        if (about != null) append("$about\n")
        append("App version: ${appVersion ?: "unknown"}\n")
        append("Device: ${Build.MANUFACTURER} ${Build.MODEL} (Android ${Build.VERSION.RELEASE})\n")
        if (accountReference != null) append("Account: $accountReference\n")
    }
    return "mailto:$SUPPORT_EMAIL?subject=${Uri.encode(subject)}&body=${Uri.encode(details)}"
}
