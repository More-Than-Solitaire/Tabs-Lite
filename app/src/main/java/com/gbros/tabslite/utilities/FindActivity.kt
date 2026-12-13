package com.gbros.tabslite.utilities

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper

/**
 * The activity this context belongs to, through any wrappers (a themed context, a dialog's); null
 * if there isn't one
 */
internal tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
