package com.gbros.tabslite.platform

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.mediarouter.app.MediaRouteButton
import com.google.android.gms.cast.framework.CastButtonFactory

/**
 * The Cast button: its dialog lists the TVs on the network and starts the session
 * ([GoogleCastTransport] follows it)
 */
@Composable
fun CastMediaRouteButton(modifier: Modifier = Modifier) {
    AndroidView(
        modifier = modifier,
        factory = { context ->
            MediaRouteButton(context).also { CastButtonFactory.setUpMediaRouteButton(context.applicationContext, it) }
        },
    )
}
