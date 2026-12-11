package com.gbros.tabslite.ui.common

import android.content.Context
import android.net.Uri
import android.os.Build

/**
 * Where users email the maintainers
 */
const val SUPPORT_EMAIL = "support@tabslite.com"

/**
 * A mailto link to support, with the app version and device below where the user writes. Pro's
 * priority support tags its subject with "[Pro]" so it can be answered first.
 *
 * @param subject the email's subject
 * @param accountReference a short reference to the signed in account (never its full ID or email),
 * or null to leave it out
 * @param about what the email is about (e.g. "Tab: 123"), added to the details, or null
 * @param message what the user already wrote, put above the details, or null to leave it empty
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
