package com.gbros.tabslite.platform

import android.content.Context
import androidx.core.content.ContextCompat
import androidx.mediarouter.media.MediaRouteSelector
import androidx.mediarouter.media.MediaRouter
import com.gbros.tabslite.data.cast.CastConnection
import com.gbros.tabslite.data.cast.CastDevice
import com.gbros.tabslite.data.cast.CastDeviceKind
import com.google.android.gms.cast.CastMediaControlIntent
import com.gbros.tabslite.data.cast.CastProtocol
import com.gbros.tabslite.data.cast.CastTransport
import com.gbros.tabslite.utilities.AppLog
import com.gbros.tabslite.utilities.ErrorReports
import com.gbros.tabslite.utilities.TAG
import com.google.android.gms.cast.framework.CastContext
import com.google.android.gms.cast.framework.CastSession
import com.google.android.gms.cast.framework.SessionManager
import com.google.android.gms.cast.framework.SessionManagerListener
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors

/**
 * The phone's end of the Cast channel, over the Cast sender SDK: lists the Cast TVs for the picker, follows the session
 * picking one starts, which launches the TV app (Cast Connect), and carries the messages
 */
class GoogleCastTransport(private val context: Context) : CastTransport {
    override val available: Boolean by lazy {
        GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(context) == ConnectionResult.SUCCESS
    }

    /** The connection to the TV */
    private val _connection = MutableStateFlow<CastConnection>(CastConnection.Disconnected)
    override val connection: StateFlow<CastConnection> = _connection.asStateFlow()

    /** The Cast TVs MediaRouter has found that can run Tabs Lite's receiver */
    private val _devices = MutableStateFlow<List<CastDevice>>(emptyList())
    override val devices: StateFlow<List<CastDevice>> = _devices.asStateFlow()

    /** The routes that can run Tabs Lite's Cast application */
    private val selector by lazy {
        MediaRouteSelector.Builder().addControlCategory(CastMediaControlIntent.categoryForCast(CAST_APPLICATION_ID)).build()
    }

    /** Keeps [devices] up to date with the routes MediaRouter knows */
    private val routes = object : MediaRouter.Callback() {
        override fun onRouteAdded(router: MediaRouter, route: MediaRouter.RouteInfo) = refreshDevices(router)
        override fun onRouteRemoved(router: MediaRouter, route: MediaRouter.RouteInfo) = refreshDevices(router)
        override fun onRouteChanged(router: MediaRouter, route: MediaRouter.RouteInfo) = refreshDevices(router)
    }

    /** Sets [devices] to [router]'s Cast routes */
    private fun refreshDevices(router: MediaRouter) {
        _devices.value = router.routes
            .filter { !it.isDefault && it.isEnabled && it.matchesSelector(selector) }
            .map { CastDevice(it.id, it.name, CastDeviceKind.GOOGLE_CAST) }
    }

    /** On the main thread, as MediaRouter needs; active discovery only while the picker is open, as it costs battery */
    override fun discover(on: Boolean) = ContextCompat.getMainExecutor(context).execute {
        if (!available) return@execute
        val router = MediaRouter.getInstance(context)
        router.removeCallback(routes)
        router.addCallback(selector, routes, if (on) MediaRouter.CALLBACK_FLAG_PERFORM_ACTIVE_SCAN else 0)
        refreshDevices(router)
    }

    /** The TV's messages, as they arrive */
    private val _incoming = MutableSharedFlow<String>(extraBufferCapacity = 64)
    override val incoming: Flow<String> = _incoming.asSharedFlow()

    /** The Cast SDK's session manager, once [start] has it */
    @Volatile
    private var sessionManager: SessionManager? = null

    /** The session messages are sent on, or null if there's none */
    @Volatile
    private var session: CastSession? = null

    /** Follows the Cast SDK's sessions into [connection] */
    private val listener = object : SessionManagerListener<CastSession> {
        override fun onSessionStarting(session: CastSession) {
            // the TV app is launched next
            _connection.value = CastConnection.Connecting(session.startingTvName)
        }

        override fun onSessionStarted(session: CastSession, sessionId: String) = attach(session)
        override fun onSessionResuming(session: CastSession, sessionId: String) {
            // also how a suspended session comes back, which is still reconnecting
            _connection.update { it as? CastConnection.Reconnecting ?: CastConnection.Connecting(session.startingTvName) }
        }

        override fun onSessionResumed(session: CastSession, wasSuspended: Boolean) = attach(session)
        override fun onSessionStartFailed(session: CastSession, error: Int) = fail(error)
        override fun onSessionResumeFailed(session: CastSession, error: Int) = fail(error)
        override fun onSessionEnding(session: CastSession) = Unit
        override fun onSessionEnded(session: CastSession, error: Int) = detach(session)
        override fun onSessionSuspended(session: CastSession, reason: Int) {
            // the connection may come back; messages can't be sent meanwhile
            _connection.value = CastConnection.Reconnecting(session.tvName)
        }
    }

    /** On the main thread, the only one the SDK starts on */
    override fun start() = ContextCompat.getMainExecutor(context).execute {
        if (available) {
            try {
                CastContext.getSharedInstance(context, Executors.newSingleThreadExecutor())
                    .addOnSuccessListener { castContext ->
                        sessionManager = castContext.sessionManager.also {
                            it.addSessionManagerListener(listener, CastSession::class.java)
                            it.currentCastSession?.let(::attach)  // a session that outlived the process
                        }
                        discover(false)
                    }
                    .addOnFailureListener { ErrorReports.unexpected(TAG, "Cast SDK failed to start", it, what = "cast.init") }
            } catch (ex: RuntimeException) {
                ErrorReports.unexpected(TAG, "Cast SDK failed to start", ex, what = "cast.init")
            }
        }
    }

    /** Makes [session] the one messages go on, and the connection Connected */
    private fun attach(session: CastSession) {
        this.session = session
        session.setMessageReceivedCallbacks(CastProtocol.NAMESPACE) { _, _, text -> _incoming.tryEmit(text) }
        _connection.value = CastConnection.Connected(session.tvName)
    }

    /** The TV's name, or "TV" if it isn't known */
    private val CastSession.tvName: String get() = castDevice?.friendlyName ?: "TV"

    /** Before the session has started its device may not be known yet, but the route picked in the Cast dialog is */
    private val CastSession.startingTvName: String
        get() = castDevice?.friendlyName ?: MediaRouter.getInstance(context).selectedRoute.name.takeIf { it.isNotBlank() } ?: "TV"

    /** Forgets [ended] if it's the current session, and makes the connection Disconnected */
    private fun detach(ended: CastSession) {
        if (session === ended) {
            try {
                ended.removeMessageReceivedCallbacks(CastProtocol.NAMESPACE)
            } catch (ex: java.io.IOException) {
                AppLog.w(TAG, "Couldn't remove the Cast message callback", ex)
            }
            session = null
        }
        _connection.value = CastConnection.Disconnected
    }

    /** Makes the connection Failed with the Cast SDK's [error] code */
    private fun fail(error: Int) {
        AppLog.w(TAG, "Cast session failed to start (code $error)")
        _connection.value = CastConnection.Failed("Cast error $error")
    }

    override suspend fun connect(deviceId: String) {
        val route = MediaRouter.getInstance(context).routes.firstOrNull { it.id == deviceId }
        if (route == null) {
            _connection.value = CastConnection.Failed("TV not found")
        } else if (sessionManager == null) {
            // routes are listed without the SDK, but nothing would ever report how the session went
            _connection.value = CastConnection.Failed("The Cast SDK hasn't started")
        } else {
            _connection.value = CastConnection.Connecting(route.name)
            route.select()
        }
    }

    /** On the main thread, as the SDK throws anywhere else, and not every command comes from there */
    override suspend fun send(message: String) = withContext(Dispatchers.Main.immediate) {
        val current = session ?: return@withContext
        try {
            current.sendMessage(CastProtocol.NAMESPACE, message)
                .setResultCallback { status ->
                    if (!status.isSuccess) AppLog.w(TAG, "Cast message not sent (code ${status.statusCode})")
                }
        } catch (ex: IllegalStateException) {
            // the session ended a moment ago, and its listener hasn't been told yet
            AppLog.w(TAG, "Cast message not sent", ex)
        }
    }

    override fun disconnect(stopTvApp: Boolean) {
        ContextCompat.getMainExecutor(context).execute {
            sessionManager?.endCurrentSession(stopTvApp)
            // a start that failed, or never got as far as a session, has none to end, and would show again after another transport's session
            _connection.update { if (it is CastConnection.Failed || it is CastConnection.Connecting) CastConnection.Disconnected else it }
        }
    }
}
