package com.gbros.tabslite.utilities

import io.ktor.client.network.sockets.ConnectTimeoutException
import io.ktor.client.network.sockets.SocketTimeoutException
import io.ktor.client.plugins.HttpRequestTimeoutException
import io.ktor.util.network.UnresolvedAddressException

/** The only place that knows the network exception types, so the code that makes requests doesn't. */
object NetworkErrors {
    /** Whether [error] means the server's address couldn't be found (or, on iOS, there's no internet) */
    fun isUnknownHost(error: Throwable): Boolean = error is UnresolvedAddressException || PlatformNetworkErrors.isUnknownHost(error)

    /** Whether [error] means the device is offline, or the server couldn't be reached or didn't answer in time */
    fun isOffline(error: Throwable): Boolean = when (error) {
        is UnresolvedAddressException,
        is SocketTimeoutException,
        is ConnectTimeoutException,
        is HttpRequestTimeoutException,
        -> true
        else -> PlatformNetworkErrors.isOffline(error)
    }
}

/** The platform's own network exceptions, for [NetworkErrors] */
internal expect object PlatformNetworkErrors {
    /** [NetworkErrors.isUnknownHost] for the platform's own exceptions */
    fun isUnknownHost(error: Throwable): Boolean

    /** [NetworkErrors.isOffline] for the platform's own exceptions */
    fun isOffline(error: Throwable): Boolean
}
