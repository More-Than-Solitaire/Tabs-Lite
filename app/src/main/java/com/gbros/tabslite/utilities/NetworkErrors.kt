package com.gbros.tabslite.utilities

import io.ktor.client.network.sockets.ConnectTimeoutException
import io.ktor.client.network.sockets.SocketTimeoutException
import io.ktor.client.plugins.HttpRequestTimeoutException
import io.ktor.util.network.UnresolvedAddressException
import java.net.ConnectException
import java.net.UnknownHostException

/**
 * Which network failures mean the device is offline or the server can't be reached. This is the
 * only place that knows the platform's exception types (the OkHttp engine throws `java.net` ones,
 * and Ktor its own for timeouts), so the code that makes requests doesn't.
 */
internal object NetworkErrors {
    /**
     * Whether [error] means the server's name couldn't be resolved: usually no internet at all
     */
    fun isUnknownHost(error: Throwable): Boolean = error is UnknownHostException || error is UnresolvedAddressException

    /**
     * Whether [error] means the device is offline or the server didn't answer in time
     */
    fun isOffline(error: Throwable): Boolean = when (error) {
        is UnknownHostException,
        is UnresolvedAddressException,
        is ConnectException,
        is java.net.SocketTimeoutException,
        is SocketTimeoutException,
        is ConnectTimeoutException,
        is HttpRequestTimeoutException,
        -> true
        else -> false
    }
}
