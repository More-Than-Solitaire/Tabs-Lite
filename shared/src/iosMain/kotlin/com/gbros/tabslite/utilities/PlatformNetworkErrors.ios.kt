package com.gbros.tabslite.utilities

import io.ktor.client.engine.darwin.DarwinHttpRequestException
import platform.Foundation.NSURLErrorCannotConnectToHost
import platform.Foundation.NSURLErrorCannotFindHost
import platform.Foundation.NSURLErrorDNSLookupFailed
import platform.Foundation.NSURLErrorDomain
import platform.Foundation.NSURLErrorInternationalRoamingOff
import platform.Foundation.NSURLErrorNetworkConnectionLost
import platform.Foundation.NSURLErrorNotConnectedToInternet
import platform.Foundation.NSURLErrorTimedOut

/**
 * The Darwin engine reports network failures as a [DarwinHttpRequestException] wrapping the
 * NSURLSession error
 */
internal actual object PlatformNetworkErrors {
    /** The NSURLSession error codes [isUnknownHost] matches */
    private val UNKNOWN_HOST = setOf(NSURLErrorCannotFindHost, NSURLErrorDNSLookupFailed, NSURLErrorNotConnectedToInternet)

    /** The NSURLSession error codes [isOffline] matches */
    private val OFFLINE = UNKNOWN_HOST + setOf(
        NSURLErrorTimedOut,
        NSURLErrorCannotConnectToHost,
        NSURLErrorNetworkConnectionLost,
        NSURLErrorInternationalRoamingOff,
    )

    actual fun isUnknownHost(error: Throwable): Boolean = urlErrorCode(error) in UNKNOWN_HOST

    actual fun isOffline(error: Throwable): Boolean = urlErrorCode(error) in OFFLINE

    /** The code of the NSURLErrorDomain error [error] wraps, or null if it doesn't wrap one */
    private fun urlErrorCode(error: Throwable): Long? {
        val origin = (error as? DarwinHttpRequestException)?.origin ?: return null
        return if (origin.domain == NSURLErrorDomain) origin.code else null
    }
}
