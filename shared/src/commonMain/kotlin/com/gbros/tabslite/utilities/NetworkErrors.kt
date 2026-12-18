package com.gbros.tabslite.utilities

import io.ktor.client.network.sockets.ConnectTimeoutException
import io.ktor.client.network.sockets.SocketTimeoutException
import io.ktor.client.plugins.HttpRequestTimeoutException
import io.ktor.util.network.UnresolvedAddressException

/** The only place that knows the network exception types, so the code that makes requests doesn't. */
object NetworkErrors {
    fun isUnknownHost(error: Throwable): Boolean = error is UnresolvedAddressException || PlatformNetworkErrors.isUnknownHost(error)

    fun isOffline(error: Throwable): Boolean = when (error) {
        is UnresolvedAddressException,
        is SocketTimeoutException,
        is ConnectTimeoutException,
        is HttpRequestTimeoutException,
        -> true
        else -> PlatformNetworkErrors.isOffline(error)
    }
}

internal expect object PlatformNetworkErrors {
    fun isUnknownHost(error: Throwable): Boolean

    fun isOffline(error: Throwable): Boolean
}
