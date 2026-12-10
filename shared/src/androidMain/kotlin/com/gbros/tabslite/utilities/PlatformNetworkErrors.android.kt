package com.gbros.tabslite.utilities

import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

internal actual object PlatformNetworkErrors {
    actual fun isUnknownHost(error: Throwable): Boolean = error is UnknownHostException

    actual fun isOffline(error: Throwable): Boolean = when (error) {
        is UnknownHostException,
        is ConnectException,
        is SocketTimeoutException,
        -> true
        else -> false
    }
}
