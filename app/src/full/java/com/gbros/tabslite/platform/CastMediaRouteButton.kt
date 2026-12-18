package com.gbros.tabslite.platform

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.os.Build
import android.os.Bundle
import android.view.ContextThemeWrapper
import android.view.View
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.mediarouter.app.MediaRouteButton
import androidx.mediarouter.app.MediaRouteChooserDialog
import androidx.mediarouter.app.MediaRouteChooserDialogFragment
import androidx.mediarouter.app.MediaRouteControllerDialog
import androidx.mediarouter.app.MediaRouteControllerDialogFragment
import androidx.mediarouter.app.MediaRouteDialogFactory
import com.google.android.gms.cast.framework.CastButtonFactory

/**
 * The Cast button, whose dialog starts the session [GoogleCastTransport] follows; on Android 17+ it first asks for the
 * local network permission, needed to find TVs. [tint] recolors the Cast library's white or black icon.
 */
@Composable
fun CastMediaRouteButton(modifier: Modifier = Modifier, tint: Color = LocalContentColor.current) {
    // the button and its dialogs are views, which would follow the activity's theme rather than the app's
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val shown = remember { ShownButton() }
    // without the permission the dialog still opens, and says it found nothing
    val askForLocalNetwork = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { shown.button?.showDialog() }
    key(dark) {
        AndroidView(
            modifier = modifier,
            factory = { context ->
                CastRouteButton(ContextThemeWrapper(context, themeFor(dark))) {
                    val needed = needsLocalNetworkPermission(context)
                    if (needed) askForLocalNetwork.launch(Manifest.permission.ACCESS_LOCAL_NETWORK)
                    needed
                }.also {
                    shown.button = it
                    it.dialogFactory = ThemedDialogFactory(dark)
                    CastButtonFactory.setUpMediaRouteButton(context.applicationContext, it)
                }
            },
            update = { it.tint(tint) },
        )
    }
}

/** Draws the button through a layer that paints everything (the icon, and the ripple when tapped) in [color] */
private fun MediaRouteButton.tint(color: Color) {
    setLayerType(View.LAYER_TYPE_HARDWARE, Paint().apply { colorFilter = PorterDuffColorFilter(color.toArgb(), PorterDuff.Mode.SRC_IN) })
}

/** The button on screen, so its dialog can open once the permission is answered */
private class ShownButton(var button: MediaRouteButton? = null)

/** A [MediaRouteButton] whose taps go to [interceptClick] first, which returns true to keep the dialog closed for now */
private class CastRouteButton(context: Context, private val interceptClick: () -> Boolean) : MediaRouteButton(context) {
    override fun performClick(): Boolean = interceptClick() || super.performClick()
}

/** Whether this is Android 17 or later and the local network permission isn't granted */
private fun needsLocalNetworkPermission(context: Context): Boolean =
    Build.VERSION.SDK_INT >= 37 &&
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_LOCAL_NETWORK) != PackageManager.PERMISSION_GRANTED

/** The AppCompat theme, dark or light, for the button and its dialogs */
private fun themeFor(dark: Boolean): Int =
    if (dark) androidx.appcompat.R.style.Theme_AppCompat else androidx.appcompat.R.style.Theme_AppCompat_Light

/** The Cast dialogs, light or dark like the app */
private class ThemedDialogFactory(private val dark: Boolean) : MediaRouteDialogFactory() {
    /** The dialog fragments' arguments, holding whether they're dark */
    private val arguments get() = Bundle().apply { putBoolean(ARG_DARK, dark) }

    override fun onCreateChooserDialogFragment() = ThemedChooserDialogFragment().also { it.arguments = arguments }

    override fun onCreateControllerDialogFragment() = ThemedControllerDialogFragment().also { it.arguments = arguments }
}

/** The dialog fragments' argument holding whether they're dark */
private const val ARG_DARK = "dark"

/** This context in the dialog theme a fragment's [arguments] ask for */
private fun Context.themed(arguments: Bundle?): Context = ContextThemeWrapper(this, themeFor(arguments?.getBoolean(ARG_DARK) == true))

/** The Cast dialog listing TVs, in the app's light or dark theme; public with no constructor arguments, so Android can recreate it */
class ThemedChooserDialogFragment : MediaRouteChooserDialogFragment() {
    override fun onCreateChooserDialog(context: Context, savedInstanceState: Bundle?): MediaRouteChooserDialog =
        super.onCreateChooserDialog(context.themed(arguments), savedInstanceState)
}

/** The Cast dialog of a session, in the app's light or dark theme; public with no constructor arguments, so Android can recreate it */
class ThemedControllerDialogFragment : MediaRouteControllerDialogFragment() {
    override fun onCreateControllerDialog(context: Context, savedInstanceState: Bundle?): MediaRouteControllerDialog =
        super.onCreateControllerDialog(context.themed(arguments), savedInstanceState)
}
