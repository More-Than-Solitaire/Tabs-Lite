package com.gbros.tabslite.data.cast

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.plus
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** Tests of [LanCastTransport] with [AppleTvs], with the network and the app on the TV faked */
@OptIn(ExperimentalCoroutinesApi::class)
class AppleTvCastTest {
    /** The apps advertised on the network */
    private val advertised = MutableStateFlow<List<BonjourService>>(emptyList())

    /** Whether a search runs */
    private var searching = false

    /** Whether the app answers where it's advertised, as it doesn't once tvOS has suspended it */
    private var answers = true

    /** The connections the TV took, the latest last */
    private val connections = mutableListOf<FakeLine>()

    /** The TVs the phone keeps */
    private val saved = object : SavedTvs {
        override val tvs = MutableStateFlow<List<SavedTv>>(emptyList())
        override suspend fun save(tv: SavedTv) = tvs.update { saved -> saved.filter { it.id != tv.id } + tv }
        override suspend fun forget(id: String) = tvs.update { saved -> saved.filter { it.id != id } }
    }

    /** A connection to the TV that a test ends by closing [tv] */
    private class FakeLine : LineConnection {
        /** Lines from the TV */
        val tv = Channel<String>(Channel.UNLIMITED)
        override val lines: Flow<String> = tv.receiveAsFlow()
        override suspend fun send(line: String) = true
        override fun close() = Unit
    }

    /** The transport under test */
    private fun TestScope.transport(): LanCastTransport {
        val scope = backgroundScope + UnconfinedTestDispatcher(testScheduler)
        val search = BonjourSearch { advertised.onStart { searching = true }.onCompletion { searching = false } }
        return LanCastTransport(
            AppleTvs(search, saved, scope),
            { host, port -> if (answers && advertised.value.any { it.host == host && it.port == port }) FakeLine().also { connections += it } else null },
            scope,
        )
    }

    @Test
    fun listsAndSavesATvTheAppIsOpenOn() = runTest {
        val transport = transport()
        assertFalse(searching)
        transport.discover(true)
        assertTrue(searching)
        advertised.value = listOf(DEN)
        assertEquals(listOf(CastDevice(ID, "Den", CastDeviceKind.APPLE_TV)), transport.devices.value)

        transport.connect(ID)
        assertEquals(CastConnection.Connected("Den", CastDeviceKind.APPLE_TV), transport.connection.value)
        assertEquals(listOf(SavedTv(ID, "Den")), saved.tvs.value)
        transport.discover(false)
        assertFalse(searching)
    }

    @Test
    fun onlySaysASavedTvNeedsOpeningOnceItHasLookedForIt() = runTest {
        saved.tvs.value = listOf(SavedTv(ID, "Den"))
        val transport = transport()
        transport.discover(true)
        assertEquals(listOf(CastDevice(ID, "Den", CastDeviceKind.APPLE_TV, saved = true)), transport.devices.value)
        advanceTimeBy(AppleTvs.SETTLE_MS + 1)
        assertTrue(transport.devices.value.single().needsOpening)
        // renamed since
        advertised.value = listOf(DEN.copy(name = "Office"))
        assertEquals(listOf(CastDevice(ID, "Office", CastDeviceKind.APPLE_TV, saved = true)), transport.devices.value)
    }

    @Test
    fun waitsForTheAppToBeOpenedWithThePickerClosed() = runTest {
        saved.tvs.value = listOf(SavedTv(ID, "Den"))
        val transport = transport()
        transport.discover(true)
        transport.connect(ID)
        assertEquals(CastConnection.Connecting("Den"), transport.connection.value)
        transport.discover(false)
        advanceTimeBy(5_000)
        assertEquals(CastConnection.Connecting("Den", waitingForApp = true), transport.connection.value)
        assertTrue(searching)

        advertised.value = listOf(DEN)
        advanceTimeBy(1_000)
        assertEquals(CastConnection.Connected("Den", CastDeviceKind.APPLE_TV), transport.connection.value)
        assertFalse(searching)
    }

    @Test
    fun waitsForAnAppThatIsStillAdvertisedButSuspended() = runTest {
        advertised.value = listOf(DEN)
        answers = false
        val transport = transport()
        transport.discover(true)
        transport.connect(ID)
        advanceTimeBy(5_000)
        assertEquals(CastConnection.Connecting("Den", waitingForApp = true), transport.connection.value)
        answers = true
        advanceTimeBy(1_000)
        assertIs<CastConnection.Connected>(transport.connection.value)
    }

    @Test
    fun givesUpWaitingAfterTwoMinutes() = runTest {
        saved.tvs.value = listOf(SavedTv(ID, "Den"))
        val transport = transport()
        transport.discover(true)
        transport.connect(ID)
        transport.discover(false)
        advanceTimeBy(130_000)
        val failed = assertIs<CastConnection.Failed>(transport.connection.value)
        assertEquals(CastFailure.TIMED_OUT to CastDeviceKind.APPLE_TV, failed.reason to failed.kind)
        assertFalse(searching)
    }

    @Test
    fun cancellingStopsWaiting() = runTest {
        saved.tvs.value = listOf(SavedTv(ID, "Den"))
        val transport = transport()
        transport.discover(true)
        transport.connect(ID)
        transport.discover(false)
        advanceTimeBy(5_000)
        transport.disconnect()
        assertEquals(CastConnection.Disconnected, transport.connection.value)
        assertFalse(searching)
        advertised.value = listOf(DEN)
        advanceTimeBy(5_000)
        assertTrue(connections.isEmpty())
    }

    @Test
    fun findsATvAgainAtANewAddress() = runTest {
        advertised.value = listOf(DEN)
        val transport = transport()
        transport.discover(true)
        transport.connect(ID)
        transport.discover(false)
        advertised.value = listOf(DEN.copy(port = 50_002))
        connections.single().tv.close()
        advanceTimeBy(2_000)
        assertIs<CastConnection.Connected>(transport.connection.value)
        assertEquals(2, connections.size)
    }

    @Test
    fun aForgottenTvIsOnlyListedWhileItsFound() = runTest {
        saved.tvs.value = listOf(SavedTv(ID, "Den"))
        val transport = transport()
        transport.discover(true)
        transport.forget(ID)
        assertTrue(transport.devices.value.isEmpty())
        advertised.value = listOf(DEN)
        assertEquals(listOf(ID), transport.devices.value.map { it.id })
    }

    @Test
    fun leavesOutServicesWithoutAUsableId() = runTest {
        advertised.value = listOf(DEN.copy(id = null), DEN.copy(id = "<b>"), DEN, DEN.copy(name = "Copy"))
        val transport = transport()
        transport.discover(true)
        assertEquals(listOf("Den"), transport.devices.value.map { it.name })
    }

    private companion object {
        /** The app's ID on the TV */
        const val ID = "5f0c1a52-9f6e-4c39-8f6b-0c6a4f1f7d11"

        /** The app on the TV, as it's advertised */
        val DEN = BonjourService("Den", "192.168.1.40", 50_001, ID)
    }
}
