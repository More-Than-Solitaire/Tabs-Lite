package com.gbros.tabslite.platform

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import com.gbros.tabslite.data.cast.DialAnswer
import com.gbros.tabslite.data.cast.DialSearch
import com.gbros.tabslite.utilities.AppLog
import com.gbros.tabslite.utilities.TAG
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.HttpTimeout
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.SocketTimeoutException

/** The HTTP client for [com.gbros.tabslite.data.cast.DialTvs]: CIO, as Android refuses OkHttp the plain HTTP that DIAL is */
internal fun dialHttpClient(): HttpClient = HttpClient(CIO) {
    install(HttpTimeout)
    // a device on the network mustn't send the phone's requests elsewhere
    followRedirects = false
    expectSuccess = false
}

/** Searches the Wi-Fi for DIAL devices, such as Fire TVs and Rokus, with SSDP */
class DialDiscovery(context: Context) : DialSearch {
    /** The application context, which outlives every screen */
    private val app = context.applicationContext

    override fun answers(): Flow<DialAnswer> = flow {
        // some phones' Wi-Fi drops the answers without it
        val lock = app.getSystemService(WifiManager::class.java)?.createMulticastLock("tabslite-dial")
        lock?.acquire()
        try {
            var failedBefore = false
            while (true) {
                try {
                    DatagramSocket().use { socket -> search(socket) }
                } catch (ex: IOException) {
                    // no Wi-Fi, or no local network permission, which may come while the picker is still open
                    if (!failedBefore) AppLog.w(TAG, "Couldn't search for DIAL devices", ex)
                    failedBefore = true
                    delay(SEARCH_INTERVAL_MS)
                }
            }
        } finally {
            if (lock?.isHeld == true) lock.release()
        }
    }.flowOn(Dispatchers.IO)

    /** Searches with [socket] and emits the answers until cancelled; throws [IOException] if the network fails */
    private suspend fun FlowCollector<DialAnswer>.search(socket: DatagramSocket) {
        lan(app)?.bindSocket(socket)
        socket.soTimeout = RECEIVE_TIMEOUT_MS
        var searchedAt = 0L
        while (true) {
            currentCoroutineContext().ensureActive()
            val now = System.nanoTime() / 1_000_000
            if (searchedAt == 0L || now - searchedAt >= SEARCH_INTERVAL_MS) {
                searchedAt = now
                socket.send(DatagramPacket(SEARCH, SEARCH.size, InetAddress.getByName(SSDP_ADDRESS), SSDP_PORT))
            }
            receive(socket)?.let { emit(it) }
        }
    }

    /** The next answer that has a location, or null if none came in a moment */
    private fun receive(socket: DatagramSocket): DialAnswer? {
        val packet = DatagramPacket(ByteArray(MAX_ANSWER_BYTES), MAX_ANSWER_BYTES)
        try {
            socket.receive(packet)
        } catch (_: SocketTimeoutException) {
            return null
        }
        val location = location(String(packet.data, 0, packet.length, Charsets.UTF_8)) ?: return null
        return DialAnswer(location, packet.address.hostAddress ?: return null)
    }

    internal companion object {
        /** SSDP's multicast address */
        private const val SSDP_ADDRESS = "239.255.255.250"

        /** SSDP's port */
        private const val SSDP_PORT = 1900

        /** What DIAL devices answer to, wherever they are on the network */
        private const val DIAL_SERVICE = "urn:dial-multiscreen-org:service:dial:1"

        /** How often to search again, in ms, since multicast on Wi-Fi often gets lost */
        private const val SEARCH_INTERVAL_MS = 3_000L

        /** How long to wait for an answer before checking whether to stop, in ms */
        private const val RECEIVE_TIMEOUT_MS = 500

        /** The most of an answer that's read, in bytes */
        private const val MAX_ANSWER_BYTES = 4096

        /** The search; devices answer within MX seconds */
        private val SEARCH = listOf(
            "M-SEARCH * HTTP/1.1", "HOST: $SSDP_ADDRESS:$SSDP_PORT", "MAN: \"ssdp:discover\"", "MX: 2", "ST: $DIAL_SERVICE", "", "",
        ).joinToString("\r\n").toByteArray()

        /** The LOCATION header of an SSDP [answer] from a DIAL device, or null if it isn't one */
        fun location(answer: String): String? {
            val lines = answer.lineSequence()
            if (!lines.first().startsWith("HTTP/1.1 200")) return null
            val headers = lines.drop(1).filter { ':' in it }.associate { it.substringBefore(':').trim().lowercase() to it.substringAfter(':').trim() }
            return headers["location"]?.takeIf { headers["st"] == DIAL_SERVICE }
        }
    }
}

/** The Wi-Fi or Ethernet network, as the default one may be a VPN or mobile data; null if there's none */
internal fun lan(context: Context): Network? = context.getSystemService(ConnectivityManager::class.java)?.let { connectivity ->
    @Suppress("DEPRECATION") // the replacement is a callback, and the network is needed once
    connectivity.allNetworks.firstOrNull { network ->
        val capabilities = connectivity.getNetworkCapabilities(network)
        capabilities != null && !capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN) &&
            (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) || capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET))
    }
}
