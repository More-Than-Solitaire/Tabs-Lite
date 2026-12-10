package com.gbros.tabslite.platform

import android.app.Activity
import com.gbros.tabslite.data.UiHost

/**
 * A [UiHost] on Android: the activity that system UI (the account picker, the purchase sheet) is
 * shown over
 */
class ActivityUiHost(val activity: Activity) : UiHost

/**
 * The activity behind a [UiHost] the Android UI created
 */
internal val UiHost.activity: Activity
    get() = (this as? ActivityUiHost)?.activity ?: throw IllegalArgumentException("Not an Android UI host: $this")
