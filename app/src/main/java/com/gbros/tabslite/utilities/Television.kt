package com.gbros.tabslite.utilities

import android.app.UiModeManager
import android.content.Context
import android.content.res.Configuration
import androidx.compose.runtime.compositionLocalOf

/**
 * Whether the app is running on a TV (Android TV, Google TV), where it's used from across a room
 * with a remote: a D-pad, no touch, bigger text.
 */
fun Context.isTelevision(): Boolean =
    getSystemService(UiModeManager::class.java)?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION

/**
 * Whether the screens are being shown on a TV. Provided by `HomeActivity`; false elsewhere,
 * including in previews and tests unless they provide it.
 */
val LocalIsTv = compositionLocalOf { false }
