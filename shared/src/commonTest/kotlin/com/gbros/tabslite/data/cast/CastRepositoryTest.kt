package com.gbros.tabslite.data.cast

import com.gbros.tabslite.testing.withRecordedReports
import com.gbros.tabslite.testing.FakeCastTransport
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Tests of [CastRepository] */
@OptIn(ExperimentalCoroutinesApi::class)
class CastRepositoryTest {
    /** A fake transport whose TV is named Den TV */
    private val transport = FakeCastTransport("Den TV")

    /** A [CastRepository] on [transport] in the test's background scope, sending seeks at most every 100 ms */
    private fun TestScope.repository() = CastRepository(transport, backgroundScope + UnconfinedTestDispatcher(testScheduler), seekIntervalMs = 100)

    @Test
    fun followsTheConnection() = runTest {
        val cast = repository()
        advanceUntilIdle()
        assertEquals(CastUiState.Idle, cast.uiState.value)
        cast.connect("tv-1")
        advanceUntilIdle()
        assertEquals(CastUiState.Connected("Den TV"), cast.uiState.value)
        assertEquals("tv-1", transport.connectedTo)
        transport.tvDisconnects()
        advanceUntilIdle()
        assertEquals(CastUiState.Idle, cast.uiState.value)
    }

    @Test
    fun aFailedConnectionIsAnError() = runTest {
        val cast = repository()
        transport.failNextConnectWith = "No route"
        cast.connect("tv-1")
        advanceUntilIdle()
        assertEquals(CastUiState.Error("No route"), cast.uiState.value)
    }

    @Test
    fun commandsAreOnlySentWhileConnected() = runTest {
        val cast = repository()
        cast.send(CastCommand.Transpose(1))
        advanceUntilIdle()
        assertEquals(emptyList(), transport.commands)
        cast.connect("tv-1")
        advanceUntilIdle()
        cast.send(CastCommand.OpenTab("5"))
        cast.send(CastCommand.Transpose(1))
        assertEquals(listOf(CastCommand.OpenTab("5"), CastCommand.Transpose(1)), transport.commands)
    }

    @Test
    fun followsTheTvState() = runTest {
        val cast = repository()
        cast.connect("tv-1")
        advanceUntilIdle()
        assertNull(cast.tvState.value)
        transport.tvSends(CastTvMessage.State(tabId = "5", progress = 0.2f))
        advanceUntilIdle()
        assertEquals(0.2f, cast.tvState.value?.progress)
        transport.tvSends(CastTvMessage.State(tabId = "5", progress = 0.6f, autoscroll = true))
        advanceUntilIdle()
        assertEquals(CastTvMessage.State(tabId = "5", progress = 0.6f, autoscroll = true), cast.tvState.value)
        transport.tvDisconnects()
        advanceUntilIdle()
        assertNull(cast.tvState.value)
    }

    @Test
    fun ignoresWhatItDoesNotUnderstand() = runTest {
        val cast = repository()
        cast.connect("tv-1")
        advanceUntilIdle()
        transport.tvSends(CastTvMessage.State(tabId = "5"))
        transport.tvSendsRaw("garbage")
        transport.tvSendsRaw("""{"v":9,"message":{"type":"Hologram"}}""")
        advanceUntilIdle()
        assertEquals("5", cast.tvState.value?.tabId)
    }

    @Test
    fun passesOnNeedsContent() = runTest {
        val cast = repository()
        val received = mutableListOf<CastTvMessage>()
        backgroundScope.launchCollect(cast, received)
        cast.connect("tv-1")
        advanceUntilIdle()
        transport.tvSends(CastTvMessage.NeedsContent("9"))
        advanceUntilIdle()
        assertEquals(listOf<CastTvMessage>(CastTvMessage.NeedsContent("9")), received)
    }

    @Test
    fun seeksAreThrottledToTheLatest() = runTest {
        val cast = repository()
        cast.connect("tv-1")
        advanceUntilIdle()
        cast.seekTo(0.1f)
        advanceTimeBy(1)
        cast.seekTo(0.2f)
        cast.seekTo(0.3f)
        cast.seekTo(2f)
        advanceTimeBy(50)
        assertEquals(listOf<CastCommand>(CastCommand.SeekTo(0.1f)), transport.commands)
        advanceTimeBy(100)
        assertEquals(listOf<CastCommand>(CastCommand.SeekTo(0.1f), CastCommand.SeekTo(1f)), transport.commands)
    }

    @Test
    fun aSeekCarriesTheContentPosition() = runTest {
        val cast = repository()
        cast.connect("tv-1")
        advanceUntilIdle()
        cast.seekTo(0.25f, position = 7.5f)
        advanceTimeBy(1)
        assertEquals(listOf<CastCommand>(CastCommand.SeekTo(0.25f, 7.5f)), transport.commands)
    }

    @Test
    fun aSessionHasAnIdThatOutlivesReconnectingAndGoesToTheTv() = withRecordedReports { reports ->
        runTest {
            val ids = mutableListOf("first", "second")
            val cast = CastRepository(transport, backgroundScope + UnconfinedTestDispatcher(testScheduler), newSessionId = { ids.removeAt(0) })
            advanceUntilIdle()
            assertNull(cast.sessionId)

            cast.connect("tv-1")
            advanceUntilIdle()
            assertEquals("first", cast.sessionId)
            assertEquals("first", reports.tags[CastRepository.SESSION_TAG])
            cast.open(CastCommand.OpenTab("5"))
            assertEquals(CastCommand.OpenTab("5", session = "first"), transport.commands.last())

            // the same session while the link is down
            transport.linkDrops()
            advanceUntilIdle()
            transport.linkReturns()
            advanceUntilIdle()
            assertEquals("first", cast.sessionId)

            transport.tvDisconnects()
            advanceUntilIdle()
            assertNull(cast.sessionId)
            assertNull(reports.tags[CastRepository.SESSION_TAG])

            cast.connect("tv-1")
            advanceUntilIdle()
            assertEquals("second", cast.sessionId)
        }
    }

    @Test
    fun sessionIdsAreSixteenHexDigits() {
        repeat(20) { assertTrue(Regex("[0-9a-f]{16}").matches(CastRepository.randomSessionId())) }
    }

    @Test
    fun aDroppedLinkIsReconnectingAndKeepsTheRequestedTab() = runTest {
        val cast = repository()
        cast.connect("tv-1")
        advanceUntilIdle()
        cast.open(CastCommand.OpenTab("5"))
        transport.tvSends(CastTvMessage.State(tabId = "5"))
        advanceUntilIdle()
        transport.linkDrops()
        advanceUntilIdle()
        assertEquals(CastUiState.Reconnecting("Den TV"), cast.uiState.value)
        assertNull(cast.tvState.value)
        transport.linkReturns()
        advanceUntilIdle()
        assertEquals("5", cast.requestedTabId)
        transport.tvDisconnects()
        advanceUntilIdle()
        assertNull(cast.requestedTabId)
    }

    @Test
    fun anotherTvPickedWhileReconnectingGetsASessionOfItsOwn() = runTest {
        val cast = repository()
        cast.connect("tv-1")
        advanceUntilIdle()
        cast.open(CastCommand.OpenTab("5"))
        transport.tvSends(CastTvMessage.State(tabId = "5"))
        advanceUntilIdle()
        val first = cast.sessionId
        transport.linkDrops()
        advanceUntilIdle()

        transport.holdNextConnect = true
        cast.connect("tv-2")
        advanceUntilIdle()
        assertNull(cast.requestedTabId)
        transport.tvAppOpens()
        advanceUntilIdle()
        // the new TV has no tab yet, which isn't the old one's being closed
        transport.tvSends(CastTvMessage.State())
        advanceUntilIdle()

        assertEquals(CastUiState.Connected("Den TV"), cast.uiState.value)
        assertTrue(cast.sessionId != null && cast.sessionId != first)
    }

    @Test
    fun theRemoteStaysPulledUpThroughAReconnectButNotIntoTheNextSession() = runTest {
        val cast = repository()
        cast.connect("tv-1")
        advanceUntilIdle()
        cast.remoteExpanded = true
        transport.linkDrops()
        advanceUntilIdle()
        transport.linkReturns()
        advanceUntilIdle()
        assertTrue(cast.remoteExpanded)
        transport.tvDisconnects()
        advanceUntilIdle()
        assertFalse(cast.remoteExpanded)
    }

    @Test
    fun aTabTooLongForCastIsntSent() = runTest {
        val cast = repository()
        cast.connect("tv-1")
        advanceUntilIdle()
        assertEquals(true, cast.sendContent(CastCommand.ContentFallback("5", "short")))
        assertEquals(1, transport.sent.size)
        assertEquals(false, cast.sendContent(CastCommand.ContentFallback("5", "x".repeat(70_000))))
        assertEquals(1, transport.sent.size)
    }

    @Test
    fun stopTellsTheTvThenDisconnects() = runTest {
        val cast = repository()
        cast.connect("tv-1")
        advanceUntilIdle()
        cast.stop()
        advanceUntilIdle()
        assertEquals(listOf<CastCommand>(CastCommand.Stop), transport.commands)
        assertEquals(CastUiState.Idle, cast.uiState.value)
    }
}

/** Launches collecting [cast]'s TV messages into [into] */
private fun kotlinx.coroutines.CoroutineScope.launchCollect(cast: CastRepository, into: MutableList<CastTvMessage>) {
    this.launch(kotlinx.coroutines.Dispatchers.Unconfined) { cast.tvMessages.collect { into += it } }
}
