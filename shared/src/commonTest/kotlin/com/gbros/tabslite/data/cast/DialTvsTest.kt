package com.gbros.tabslite.data.cast

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.respondError
import io.ktor.client.engine.mock.toByteArray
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
import kotlinx.coroutines.plus
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import kotlinx.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** Tests of [DialTvs], and of [LanCastTransport] casting to a Fire TV through it */
@OptIn(ExperimentalCoroutinesApi::class)
class DialTvsTest {
    /** What the search hears; a test emits the devices' answers */
    private val heard = MutableSharedFlow<DialAnswer>(extraBufferCapacity = 64)

    /** Each request to a device: method, URL, Origin and body */
    private val requests = mutableListOf<List<String?>>()

    /** The status of the app's page on the Fire TV: 404 if it's not installed */
    private var appStatus = HttpStatusCode.OK

    /** The status of launching the app */
    private var launchStatus = HttpStatusCode.Created

    /** Where the Fire TV says its apps are */
    private var applicationUrl = "http://192.168.1.20:8009/apps/"

    /** How many of the next requests for the description fail, as when Wi-Fi drops them */
    private var lostRequests = 0

    /** Run with each launch's payload, as the launched app */
    private var onLaunch: suspend (String) -> Unit = {}

    /** The Fire TV's HTTP server, answering on the test's clock */
    private fun TestScope.http() = HttpClient(MockEngine) {
        engine {
            dispatcher = UnconfinedTestDispatcher(testScheduler)
            addHandler { request ->
                val body = request.body.toByteArray().decodeToString()
                requests += listOf(request.method.value, request.url.toString(), request.headers[HttpHeaders.Origin], body)
                if (lostRequests > 0) {
                    lostRequests--
                    throw IOException("lost")
                }
                when {
                    request.url.encodedPath == "/description.xml" -> respond(
                        "<root><device><friendlyName>Pat &amp; Sam's Fire TV</friendlyName></device></root>",
                        headers = headersOf("Application-URL", applicationUrl),
                    )
                    request.url.encodedPath == "/apps/TabsLite" && request.method == HttpMethod.Get -> respond("", appStatus)
                    request.url.encodedPath == "/apps/TabsLite" && request.method == HttpMethod.Post -> {
                        onLaunch(body)
                        respond("", launchStatus, headersOf(HttpHeaders.Location, "http://192.168.1.20:8009/apps/TabsLite/run"))
                    }
                    request.url.encodedPath == "/apps/TabsLite/run" -> respond("")
                    else -> respondError(HttpStatusCode.NotFound)
                }
            }
        }
        install(HttpTimeout)
        followRedirects = false
        expectSuccess = false
    }

    /** The Fire TV's answer to a search */
    private val fireTv = DialAnswer("http://192.168.1.20:60000/description.xml", "192.168.1.20")

    /** The TVs under test, searching in the test's background scope */
    private fun TestScope.tvs() = DialTvs(
        object : DialSearch {
            override fun answers() = heard
        },
        { http() },
        backgroundScope + UnconfinedTestDispatcher(testScheduler),
    )

    @Test
    fun listsATvThatHasTheAppOnceByItsName() = runTest {
        val tvs = tvs()
        tvs.discover(true)
        heard.emit(fireTv)
        heard.emit(fireTv)
        advanceTimeBy(1_000)
        assertEquals(listOf(CastDevice(fireTv.location, "Pat & Sam's Fire TV", CastDeviceKind.DIAL)), tvs.devices.value)
        // the device's description once, then its app
        assertEquals(listOf("http://192.168.1.20:60000/description.xml", "http://192.168.1.20:8009/apps/TabsLite"), requests.map { it[1] })
    }

    @Test
    fun knowsARokuByItsMaker() {
        assertTrue(DialTvs.isRoku("<device><friendlyName>Den</friendlyName><manufacturer> Roku </manufacturer></device>"))
        assertTrue(!DialTvs.isRoku("<device><friendlyName>My Roku</friendlyName><manufacturer>Amazon</manufacturer></device>"))
        assertTrue(!DialTvs.isRoku("<device/>"))
    }

    @Test
    fun asksATvThatMissedTheRequestAgainAtTheNextAnswer() = runTest {
        lostRequests = 1
        val tvs = tvs()
        tvs.discover(true)
        heard.emit(fireTv)
        advanceTimeBy(1_000)
        assertTrue(tvs.devices.value.isEmpty())
        heard.emit(fireTv)
        advanceTimeBy(1_000)
        assertEquals(1, tvs.devices.value.size)
    }

    @Test
    fun givesUpOnADeviceThatKeepsFailing() = runTest {
        lostRequests = 100
        val tvs = tvs()
        tvs.discover(true)
        repeat(10) {
            heard.emit(fireTv)
            advanceTimeBy(100)
        }
        assertEquals(3, requests.size)
    }

    @Test
    fun readsADeviceNameWithoutTheSpaceAroundIt() {
        assertEquals("Den TV", DialTvs.friendlyName("<friendlyName>\n  Den TV </friendlyName>"))
        assertEquals(null, DialTvs.friendlyName("<friendlyName>  </friendlyName>"))
        assertEquals(null, DialTvs.friendlyName("<friendlyName>" + " ".repeat(60_000)))
    }

    @Test
    fun leavesOutATvWithoutTheApp() = runTest {
        appStatus = HttpStatusCode.NotFound
        val tvs = tvs()
        tvs.discover(true)
        heard.emit(fireTv)
        advanceTimeBy(1_000)
        assertTrue(tvs.devices.value.isEmpty())
    }

    @Test
    fun aDeviceCantSendThePhoneToAnotherHost() = runTest {
        val tvs = tvs()
        tvs.discover(true)
        heard.emit(DialAnswer("http://192.168.1.1/description.xml", "192.168.1.66"))
        advanceTimeBy(1_000)
        assertTrue(requests.isEmpty())

        applicationUrl = "http://192.168.1.1/apps"
        heard.emit(fireTv)
        advanceTimeBy(1_000)
        assertEquals(1, requests.size)
        assertTrue(tvs.devices.value.isEmpty())
    }

    @Test
    fun aBrokenAnswerDoesntEndTheSearch() = runTest {
        val tvs = tvs()
        tvs.discover(true)
        heard.emit(DialAnswer("not a url", "192.168.1.66"))
        heard.emit(fireTv)
        advanceTimeBy(1_000)
        assertEquals(1, tvs.devices.value.size)
    }

    @Test
    fun aTvThatDoesntAnswerTheNextSearchLeavesTheList() = runTest {
        val tvs = tvs()
        tvs.discover(true)
        heard.emit(fireTv)
        advanceTimeBy(1_000)
        tvs.discover(false)
        advanceTimeBy(60_000)
        assertEquals(1, tvs.devices.value.size)

        tvs.discover(true)
        advanceTimeBy(DialTvs.FORGET_AFTER_MS - 1)
        assertEquals(1, tvs.devices.value.size)
        advanceTimeBy(2)
        assertTrue(tvs.devices.value.isEmpty())
    }

    @Test
    fun launchesWithThePayloadAndClosesTheApp() = runTest {
        val tvs = tvs()
        tvs.discover(true)
        heard.emit(fireTv)
        advanceTimeBy(1_000)
        requests.clear()
        tvs.launch(fireTv.location, "the-id")
        tvs.stop(fireTv.location)
        tvs.stop(fireTv.location)  // nothing is running any more
        val origin = "package:com.gbros.tabslite"
        assertEquals<List<List<String?>>>(
            listOf(
                listOf("POST", "http://192.168.1.20:8009/apps/TabsLite", origin, "the-id"),
                listOf("DELETE", "http://192.168.1.20:8009/apps/TabsLite/run", origin, ""),
            ),
            requests,
        )
    }

    @Test
    fun aRefusedLaunchFails() = runTest {
        launchStatus = HttpStatusCode.Forbidden
        val tvs = tvs()
        tvs.discover(true)
        heard.emit(fireTv)
        advanceTimeBy(1_000)
        assertFailsWith<DialException> { tvs.launch(fireTv.location, "the-id") }
        assertFailsWith<DialException> { tvs.launch("gone", "the-id") }
    }

    /** A line the Fire TV app took; [tvLeaves] ends it from the TV */
    private class TvLine : LineConnection {
        /** What the TV sends */
        private val fromTv = Channel<String>(Channel.UNLIMITED)
        override val lines: Flow<String> = fromTv.receiveAsFlow()
        override suspend fun send(line: String) = true
        override fun close() = Unit

        /** The app on the TV closed */
        fun tvLeaves() = fromTv.close()
    }

    /** The connections the Fire TV app took; it takes them while [appOpen] */
    private val lines = mutableListOf<TvLine>()

    /** Whether the app is on the Fire TV's screen */
    private var appOpen = false

    /** A phone casting to the Fire TVs it finds, as the full edition does */
    private fun TestScope.phone(): LanCastTransport {
        val scope = backgroundScope + UnconfinedTestDispatcher(testScheduler)
        val connector = LineConnector { host, port ->
            assertEquals("192.168.1.20" to LaunchedTvs.PORT, host to port)
            if (appOpen) TvLine().also { lines += it } else null
        }
        return LanCastTransport(LaunchedTvs(tvs(), CastDeviceKind.DIAL, scope, searches = true), connector, scope)
    }

    /** Searches until [this] lists the Fire TV */
    private suspend fun LanCastTransport.findFireTv(test: TestScope) {
        discover(true)
        heard.emit(fireTv)
        test.advanceTimeBy(1_000)
        assertEquals(listOf(CastDeviceKind.DIAL), devices.value.map { it.kind })
    }

    @Test
    fun pickingAFireTvLaunchesItsAppAndConnects() = runTest {
        val phone = phone()
        phone.findFireTv(this)
        phone.connect(fireTv.location)
        assertEquals("POST", requests.last()[0])
        advanceTimeBy(10_000)
        assertIs<CastConnection.Connecting>(phone.connection.value)
        // the app has started
        appOpen = true
        advanceTimeBy(1_000)
        assertEquals(CastConnection.Connected("Pat & Sam's Fire TV", CastDeviceKind.DIAL), phone.connection.value)

        phone.disconnect()
        advanceTimeBy(1_000)
        assertEquals("DELETE", requests.last()[0])
        assertEquals(CastConnection.Disconnected, phone.connection.value)
    }

    @Test
    fun getsADroppedFireTvBackAndLeavesItsAppOpenWhenAsked() = runTest {
        val phone = phone()
        phone.findFireTv(this)
        onLaunch = { appOpen = true }
        phone.connect(fireTv.location)
        advanceTimeBy(1_000)
        appOpen = false
        lines.single().tvLeaves()
        advanceTimeBy(1_000)
        assertIs<CastConnection.Reconnecting>(phone.connection.value)
        appOpen = true
        advanceTimeBy(1_000)
        assertIs<CastConnection.Connected>(phone.connection.value)

        phone.disconnect(stopTvApp = false)
        advanceTimeBy(1_000)
        assertTrue(requests.none { it[0] == "DELETE" })
    }

    @Test
    fun failsWhenTheTvRefusesOrTheAppNeverOpens() = runTest {
        val phone = phone()
        phone.findFireTv(this)
        launchStatus = HttpStatusCode.ServiceUnavailable
        phone.connect(fireTv.location)
        advanceTimeBy(1_000)
        val refused = assertIs<CastConnection.Failed>(phone.connection.value)
        assertEquals(CastFailure.OTHER to CastDeviceKind.DIAL, refused.reason to refused.kind)

        launchStatus = HttpStatusCode.Created
        phone.connect(fireTv.location)
        advanceTimeBy(59_000)
        assertIs<CastConnection.Connecting>(phone.connection.value)
        advanceTimeBy(2_000)
        assertEquals(CastFailure.TIMED_OUT, assertIs<CastConnection.Failed>(phone.connection.value).reason)
    }

    @Test
    fun aTvThatIsntListedAnyMoreFails() = runTest {
        val phone = phone()
        phone.connect("gone")
        assertEquals(CastDeviceKind.DIAL, assertIs<CastConnection.Failed>(phone.connection.value).kind)
    }
}
