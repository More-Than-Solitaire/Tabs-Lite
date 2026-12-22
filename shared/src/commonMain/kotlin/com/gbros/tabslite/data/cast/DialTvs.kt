package com.gbros.tabslite.data.cast

import com.gbros.tabslite.utilities.AppLog
import com.gbros.tabslite.utilities.TAG
import io.ktor.client.HttpClient
import io.ktor.client.plugins.timeout
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.delete
import io.ktor.client.request.header
import io.ktor.client.request.prepareGet
import io.ktor.client.request.preparePost
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.Url
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import io.ktor.utils.io.readRemaining
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.io.readByteArray
import kotlin.concurrent.Volatile

/** A TV refused to launch the app, or is gone */
class DialException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** A device's answer to a search for DIAL: its description's URL ([location]) and the IP [address] that sent it */
data class DialAnswer(val location: String, val address: String)

/** Searches the Wi-Fi for DIAL devices (SSDP), which needs the platform's sockets */
interface DialSearch {
    /** The answers as they arrive, the same device's more than once; searches for as long as it's collected */
    fun answers(): Flow<DialAnswer>
}

/**
 * The TVs on the network that have the Tabs Lite app and can launch it with DIAL (Fire TV, Roku). Anything on the Wi-Fi can answer
 * a search, so a device may only point to itself, and only a little of what it answers is read.
 */
class DialTvs(
    /** Finds the DIAL devices on the network */
    private val search: DialSearch,
    /** Makes the client that talks to them over plain HTTP, once a device is found; it must not follow redirects or throw for error statuses, and needs the HttpTimeout plugin */
    newHttpClient: () -> HttpClient,
    /** Where the search runs */
    private val scope: CoroutineScope,
) {
    /** Loading an HTTP engine reads the disk, so it waits for the first device */
    private val http by lazy(newHttpClient)

    /** Backs [devices] */
    private val _devices = MutableStateFlow<List<CastDevice>>(emptyList())

    /** The TVs found that have the app, in the order they were found */
    val devices: StateFlow<List<CastDevice>> = _devices.asStateFlow()

    /** The app's URL on each TV found, by device ID */
    private val apps = MutableStateFlow<Map<String, Url>>(emptyMap())

    /** What to delete to stop the app on each TV it was launched on, by device ID */
    private val running = MutableStateFlow<Map<String, Url>>(emptyMap())

    /** The search under way, or null */
    @Volatile private var searching: Job? = null

    /** Searches while [on]; TVs found before that don't answer again within [FORGET_AFTER_MS] leave [devices] */
    fun discover(on: Boolean) {
        searching?.cancel()
        searching = if (!on) null else scope.launch {
            // how often each device was asked, and those whose last request failed
            val asked = mutableMapOf<String, Int>()
            val failed = MutableStateFlow<Set<String>>(emptySet())
            val found = MutableStateFlow<Set<String>>(emptySet())
            launch {
                delay(FORGET_AFTER_MS)
                _devices.update { devices -> devices.filter { it.id in found.value } }
            }
            search.answers().collect { answer ->
                val location = answer.location
                val times = asked[location] ?: 0
                // devices answer every search, so one whose request got lost is asked again then
                if (if (times == 0) asked.size < MAX_DEVICES else times < MAX_TRIES && location in failed.value) {
                    asked[location] = times + 1
                    failed.update { it - location }
                    launch {
                        val device = try {
                            findApp(answer)
                        } catch (ex: CancellationException) {
                            throw ex
                        } catch (ex: Exception) {
                            // some other device's broken answer, or a TV that missed the request or just went away
                            AppLog.i(TAG, "A DIAL device couldn't be asked for the app: ${ex.message}")
                            failed.update { it + location }
                            null
                        } ?: return@launch
                        found.update { it + location }
                        _devices.update { devices -> if (devices.any { it.id == device.id }) devices.map { if (it.id == device.id) device else it } else devices + device }
                    }
                }
            }
        }
    }

    /** The TV that sent [answer], after noting where its app is; null if it doesn't have the app. Throws if it can't be asked. */
    private suspend fun findApp(answer: DialAnswer): CastDevice? {
        val url = Url(answer.location).takeIf { it.host == answer.address } ?: return null
        val (base, description) = http.prepareGet(url) { limitTime() }.execute { response ->
            response.headers["Application-URL"] to response.text()
        }
        val app = base?.let { Url(it.trimEnd('/') + "/" + APP_NAME) }?.takeIf { it.host == answer.address } ?: return null
        if (http.prepareGet(app) { limitTime(); fromTabsLite() }.execute { it.status } != HttpStatusCode.OK) return null
        apps.update { it + (answer.location to app) }
        return CastDevice(answer.location, friendlyName(description) ?: "TV", if (isRoku(description)) CastDeviceKind.ROKU else CastDeviceKind.DIAL)
    }

    /** Launches the app on the TV [deviceId] with [payload], or gives it to the running one; throws [DialException] if the TV won't */
    suspend fun launch(deviceId: String, payload: String) {
        val app = apps.value[deviceId] ?: throw DialException("The TV isn't there any more")
        try {
            http.preparePost(app) {
                limitTime()
                fromTabsLite()
                contentType(ContentType.Text.Plain)
                setBody(payload)
            }.execute { response ->
                if (!response.status.isSuccess()) throw DialException("The TV refused to launch the app (${response.status.value})")
                val instance = response.headers[HttpHeaders.Location]?.let(::Url)?.takeIf { it.host == app.host }
                running.update { if (instance == null) it - deviceId else it + (deviceId to instance) }
            }
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: DialException) {
            throw ex
        } catch (ex: Exception) {
            throw DialException("The TV couldn't be reached", ex)
        }
    }

    /** Closes the app on the TV [deviceId] if [launch] started it; one that can't be closed is left open */
    suspend fun stop(deviceId: String) {
        val instance = running.value[deviceId] ?: return
        running.update { it - deviceId }
        try {
            http.delete(instance) { limitTime(); fromTabsLite() }
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: Exception) {
            AppLog.w(TAG, "Couldn't close the app on the TV", ex)
        }
    }

    /** Gives up on a device that doesn't answer soon, as one on the same Wi-Fi does */
    private fun HttpRequestBuilder.limitTime() = timeout {
        connectTimeoutMillis = 3_000
        requestTimeoutMillis = 10_000
    }

    /** The app the request comes from, which the TV app's `whisperplay.xml` allows */
    private fun HttpRequestBuilder.fromTabsLite() = header(HttpHeaders.Origin, "package:com.gbros.tabslite")

    companion object {
        /** The app's DIAL name, as in the Fire TV app's `whisperplay.xml` and the Roku app's `manifest` */
        const val APP_NAME = "TabsLite"

        /** How long TVs found earlier stay listed without answering a new search, in ms */
        internal const val FORGET_AFTER_MS = 8_000L

        /** The most devices one search asks, so something on the network can't keep the phone busy */
        private const val MAX_DEVICES = 50

        /** How often one search asks a device whose requests fail */
        private const val MAX_TRIES = 3

        /** The most of a device's description that's read, in bytes */
        private const val MAX_DESCRIPTION_BYTES = 64L * 1024

        /** The device's name in its UPnP description, untrimmed; the limit keeps a hostile description from taking seconds to match */
        private val FRIENDLY_NAME = Regex("<friendlyName>([^<]{1,200})</friendlyName>")

        /** Who made the device, in its UPnP description; limited like [FRIENDLY_NAME] */
        private val MANUFACTURER = Regex("<manufacturer>([^<]{1,200})</manufacturer>")

        /** Whether the device with the UPnP [description] is a Roku, whoever sells the TV it's in */
        internal fun isRoku(description: String): Boolean = MANUFACTURER.find(description)?.groupValues?.get(1)?.contains("roku", ignoreCase = true) == true

        /** The body, up to [MAX_DESCRIPTION_BYTES] */
        private suspend fun HttpResponse.text(): String = bodyAsChannel().readRemaining(MAX_DESCRIPTION_BYTES).readByteArray().decodeToString()

        /** The name in the UPnP [description], or null if it has none */
        internal fun friendlyName(description: String): String? = FRIENDLY_NAME.find(description)?.groupValues?.get(1)?.trim()?.ifEmpty { null }
            ?.replace("&lt;", "<")?.replace("&gt;", ">")?.replace("&quot;", "\"")?.replace("&apos;", "'")?.replace("&#39;", "'")?.replace("&amp;", "&")
    }
}
