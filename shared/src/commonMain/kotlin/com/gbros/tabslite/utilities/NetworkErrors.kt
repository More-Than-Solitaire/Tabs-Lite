package com.gbros.tabslite.utilities

import io.ktor.client.network.sockets.ConnectTimeoutException
import io.ktor.client.network.sockets.SocketTimeoutException
import io.ktor.client.plugins.HttpRequestTimeoutException
import io.ktor.util.network.UnresolvedAddressException

/**
 * Which network failures mean the device is offline or the server can't be reached. This is the
 * only place that knows the network exception types (Ktor's own for timeouts, and the platform's,
 * e.g. `java.net` ones from the Android engine), so the code that makes requests doesn't.
 */
object NetworkErrors {
    /**
     * Whether [error] means the server's name couldn't be resolved: usually no internet at all
     */
    fun isUnknownHost(error: Throwable): Boolean = error is UnresolvedAddressException || PlatformNetworkErrors.isUnknownHost(error)

    /**
     * Whether [error] means the device is offline or the server didn't answer in time
     */
    fun isOffline(error: Throwable): Boolean = when (error) {
        is UnresolvedAddressException,
        is SocketTimeoutException,
        is ConnectTimeoutException,
        is HttpRequestTimeoutException,
        -> true
        else -> PlatformNetworkErrors.isOffline(error)
    }
}

/**
 * The platform's own network exceptions
 */
internal expect object PlatformNetworkErrors {
    fun isUnknownHost(error: Throwable): Boolean

    fun isOffline(error: Throwable): Boolean
}
