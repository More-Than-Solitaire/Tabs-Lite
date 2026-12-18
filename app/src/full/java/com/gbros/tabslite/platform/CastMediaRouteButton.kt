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
 * The Cast button: its dialog lists the TVs on the network and starts the session
 * ([GoogleCastTransport] follows it). Android 17 only lets the app find them once the user allows it
 * to use the local network, so that's asked for first.
 *
 * @param tint The icon's color. The Cast library's own icon is white or black, so it's recolored to match the
 * icons around it.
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

private class ShownButton(var button: MediaRouteButton? = null)

/**
 * @param interceptClick Called when the button is tapped; true if it dealt with the tap, so the dialog doesn't open yet
 */
private class CastRouteButton(context: Context, private val interceptClick: () -> Boolean) : MediaRouteButton(context) {
    override fun performClick(): Boolean = interceptClick() || super.performClick()
}

private fun needsLocalNetworkPermission(context: Context): Boolean =
    Build.VERSION.SDK_INT >= 37 &&
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_LOCAL_NETWORK) != PackageManager.PERMISSION_GRANTED

private fun themeFor(dark: Boolean): Int =
    if (dark) androidx.appcompat.R.style.Theme_AppCompat else androidx.appcompat.R.style.Theme_AppCompat_Light

/** The Cast dialogs, light or dark like the app */
private class ThemedDialogFactory(private val dark: Boolean) : MediaRouteDialogFactory() {
    private val arguments get() = Bundle().apply { putBoolean(ARG_DARK, dark) }

    override fun onCreateChooserDialogFragment() = ThemedChooserDialogFragment().also { it.arguments = arguments }

    override fun onCreateControllerDialogFragment() = ThemedControllerDialogFragment().also { it.arguments = arguments }
}

private const val ARG_DARK = "dark"

private fun Context.themed(arguments: Bundle?): Context = ContextThemeWrapper(this, themeFor(arguments?.getBoolean(ARG_DARK) == true))

/** Public, with no constructor arguments, so that Android can recreate it after the phone rotates */
class ThemedChooserDialogFragment : MediaRouteChooserDialogFragment() {
    override fun onCreateChooserDialog(context: Context, savedInstanceState: Bundle?): MediaRouteChooserDialog =
        super.onCreateChooserDialog(context.themed(arguments), savedInstanceState)
}

/** Public, with no constructor arguments, so that Android can recreate it after the phone rotates */
class ThemedControllerDialogFragment : MediaRouteControllerDialogFragment() {
    override fun onCreateControllerDialog(context: Context, savedInstanceState: Bundle?): MediaRouteControllerDialog =
        super.onCreateControllerDialog(context.themed(arguments), savedInstanceState)
}
