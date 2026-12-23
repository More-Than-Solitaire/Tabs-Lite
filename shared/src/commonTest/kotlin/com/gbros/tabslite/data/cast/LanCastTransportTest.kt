package com.gbros.tabslite.data.cast

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.HttpTimeout
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** Tests of [LanCastTransport], with the Roku's web server and the app on it faked */
@OptIn(ExperimentalCoroutinesApi::class)
class LanCastTransportTest {
    /** What the search hears */
    private val heard = MutableSharedFlow<DialAnswer>(extraBufferCapacity = 8)

    /** The requests to the Roku's web server, as method and path */
    private val requests = mutableListOf<String>()

    /** The connections the app on the Roku took, the latest last */
    private val connections = mutableListOf<FakeLine>()

    /** Whether the app on the Roku is open */
    private var appOpen = false

    /** Whether launching the app opens it */
    private var launches = true

    /** Run as the app takes a connection */
    private var onConnect: () -> Unit = {}

    /** The status of launching the app */
    private var launchStatus = HttpStatusCode.Created

    /** A connection to the app, whose lines a test sends with [tv] */
    private class FakeLine : LineConnection {
        /** Lines from the TV; closing it ends the connection */
        val tv = Channel<String>(Channel.UNLIMITED)

        /** What the phone sent */
        val sent = mutableListOf<String>()

        /** Whether the phone closed it */
        var closed = false
        override val lines: Flow<String> = tv.receiveAsFlow()
        override suspend fun send(line: String): Boolean {
            sent += line
            return !closed
        }

        override fun close() {
            closed = true
        }
    }

    /** The transport under test, after it has found the Roku */
    private suspend fun TestScope.transport(): LanCastTransport {
        val scope = backgroundScope + UnconfinedTestDispatcher(testScheduler)
        val http = HttpClient(MockEngine) {
            engine {
                dispatcher = UnconfinedTestDispatcher(testScheduler)
                addHandler { request ->
                    requests += "${request.method.value} ${request.url.encodedPath}"
                    when {
                        request.url.encodedPath == "/" -> respond(
                            "<root><device><friendlyName>Den</friendlyName><manufacturer>Roku</manufacturer></device></root>",
                            headers = headersOf("Application-URL", "http://192.168.1.30:8060/dial"),
                        )
                        request.method == HttpMethod.Post -> {
                            if (launches && launchStatus == HttpStatusCode.Created) appOpen = true
                            respond("", launchStatus, headersOf(HttpHeaders.Location, "http://192.168.1.30:8060/dial/TabsLite/run"))
                        }
                        else -> respond("")
                    }
                }
            }
            install(HttpTimeout)
            expectSuccess = false
        }
        val tvs = DialTvs(object : DialSearch { override fun answers() = heard }, { http }, scope)
        val transport = LanCastTransport(
            LaunchedTvs(tvs, CastDeviceKind.ROKU, scope, searches = false),
            { host, port ->
                assertEquals("192.168.1.30" to LaunchedTvs.PORT, host to port)
                if (appOpen) FakeLine().also { connections += it; onConnect() } else null
            },
            scope,
        )
        tvs.discover(true)
        heard.emit(DialAnswer(ROKU, "192.168.1.30"))
        advanceTimeBy(100)
        assertEquals(listOf(CastDevice(ROKU, "Den", CastDeviceKind.ROKU)), transport.devices.value)
        requests.clear()
        return transport
    }

    @Test
    fun launchesTheAppThenConnects() = runTest {
        val transport = transport()
        transport.connect(ROKU)
        assertEquals(CastConnection.Connected("Den", CastDeviceKind.ROKU), transport.connection.value)
        assertEquals(listOf("POST /dial/TabsLite"), requests)

        val received = mutableListOf<String>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { transport.incoming.collect { received += it } }
        connections.single().tv.apply {
            send("")
            send("state")
        }
        assertEquals(listOf("state"), received)

        // the launched app is closed again at the end
        transport.disconnect()
        assertEquals("DELETE /dial/TabsLite/run", requests.last())
        assertTrue(connections.single().closed)
        assertEquals(CastConnection.Disconnected, transport.connection.value)
    }

    @Test
    fun leavesAnAppThatWasOpenAlready() = runTest {
        appOpen = true
        val transport = transport()
        transport.connect(ROKU)
        assertIs<CastConnection.Connected>(transport.connection.value)
        transport.disconnect()
        assertTrue(requests.isEmpty())
    }

    @Test
    fun sendsOnlyAscii() = runTest {
        appOpen = true
        val transport = transport()
        transport.connect(ROKU)
        transport.send("""{"title":"Déjà vu 🎸"}""")
        assertEquals("""{"title":"D\u00e9j\u00e0 vu \ud83c\udfb8"}""", connections.single().sent.single())
    }

    @Test
    fun getsADroppedConnectionBack() = runTest {
        appOpen = true
        val transport = transport()
        transport.connect(ROKU)
        appOpen = false
        connections.single().tv.close()
        advanceTimeBy(1_000)
        assertEquals(CastConnection.Reconnecting("Den"), transport.connection.value)
        appOpen = true
        advanceTimeBy(1_000)
        assertIs<CastConnection.Connected>(transport.connection.value)
        assertEquals(2, connections.size)
    }

    @Test
    fun doesNotTakeTheTvBackFromAnotherPhone() = runTest {
        appOpen = true
        val transport = transport()
        transport.connect(ROKU)
        val received = mutableListOf<String>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { transport.incoming.collect { received += it } }
        // a song's name isn't the message
        val state = CastProtocol.encode(CastTvMessage.State(tabId = "song", title = "Replaced"))
        connections.single().tv.send(state)
        connections.single().tv.send(CastProtocol.encode(CastTvMessage.Replaced))
        advanceTimeBy(20_000)

        assertEquals(CastConnection.Disconnected, transport.connection.value)
        assertEquals(1, connections.size)
        assertTrue(connections.single().closed)
        assertEquals(listOf(state), received)
    }

    @Test
    fun endsASessionWhoseTvIsGone() = runTest {
        appOpen = true
        val transport = transport()
        transport.connect(ROKU)
        appOpen = false
        connections.single().tv.close()
        advanceTimeBy(20_000)
        assertEquals(CastConnection.Disconnected, transport.connection.value)
    }

    @Test
    fun aSessionEndedWhileConnectingStaysEnded() = runTest {
        appOpen = true
        val transport = transport()
        // the phone disconnects as the TV takes the connection
        onConnect = { transport.disconnect() }
        transport.connect(ROKU)
        advanceTimeBy(1_000)
        assertEquals(CastConnection.Disconnected, transport.connection.value)
        assertTrue(connections.single().closed)
    }

    @Test
    fun saysWhyItCouldNotConnect() = runTest {
        val transport = transport()
        launches = false
        transport.connect(ROKU)
        assertIs<CastConnection.Connecting>(transport.connection.value)
        advanceTimeBy(65_000)
        assertEquals(CastFailure.TIMED_OUT, assertIs<CastConnection.Failed>(transport.connection.value).reason)

        launchStatus = HttpStatusCode.NotFound
        transport.connect(ROKU)
        assertEquals(CastDeviceKind.ROKU, assertIs<CastConnection.Failed>(transport.connection.value).kind)
    }

    private companion object {
        /** The Roku's description, which is its device ID */
        const val ROKU = "http://192.168.1.30:8060/"
    }
}
