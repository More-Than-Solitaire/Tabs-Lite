package com.gbros.tabslite.data.cast

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Tests of [PagePeerChannel], with the test posting as the page's script does */
@OptIn(ExperimentalCoroutinesApi::class)
class PagePeerChannelTest {
    /** A page whose script is the test */
    private class FakePage : ScriptPage {
        /** What [load] was given; null before */
        var listener: ScriptPageListener? = null

        /** Each script run, in order */
        val scripts = mutableListOf<String>()

        /** Whether [close] was called */
        var closed = false

        override fun load(html: String, listener: ScriptPageListener) {
            this.listener = listener
        }

        override fun run(script: String) {
            scripts += script
        }

        override fun close() {
            closed = true
        }

        /** Posts what the script would, with [value] as it is in the JSON */
        fun posts(type: String, value: String = "") = listener!!.onPosted("""{"type":"$type","value":"$value"}""")
    }

    /** The page under [channel] */
    private val page = FakePage()

    /** The [PagePeerChannel] under test */
    private val channel = PagePeerChannel(page)

    @Test
    fun theOfferHasTheCandidatesFoundMeanwhile() = runTest {
        val offer = async(UnconfinedTestDispatcher(testScheduler)) { channel.createOffer() }
        page.posts("sdp", "offer")
        page.posts("offered")
        assertFalse(offer.isCompleted)
        page.posts("sdp", "offer with candidates\\r\\n")
        page.posts("gathered")
        assertEquals("offer with candidates\r\n", offer.await())
        assertEquals(0, currentTime)
    }

    @Test
    fun theOfferDoesNotWaitForeverForCandidates() = runTest {
        val offer = async(UnconfinedTestDispatcher(testScheduler)) { channel.createOffer() }
        page.posts("sdp", "offer")
        page.posts("offered")
        assertEquals("offer", offer.await())
        assertEquals(2_000, currentTime)
    }

    @Test
    fun aFailedStepThrows() = runTest {
        val offer = async(UnconfinedTestDispatcher(testScheduler)) { assertFailsWith<IllegalStateException> { channel.createOffer() } }
        page.posts("failed", "no network")
        assertTrue("no network" in offer.await().message.orEmpty())
        assertFailsWith<IllegalStateException> { channel.acceptAnswer("answer") }
    }

    @Test
    fun aWebViewThatGoesAwayEndsIt() = runTest {
        val offer = async(UnconfinedTestDispatcher(testScheduler)) { assertFailsWith<IllegalStateException> { channel.createOffer() } }
        page.listener!!.onGone()
        offer.await()
        assertEquals(PeerChannelState.CLOSED, channel.state.value)
    }

    /** Has the channel load its page, without waiting for the offer */
    private suspend fun load() = kotlinx.coroutines.withTimeoutOrNull(1) { channel.createOffer() }

    @Test
    fun followsTheConnection() = runTest {
        load()
        page.posts("link", "connected")
        assertEquals(PeerChannelState.CONNECTING, channel.state.value)
        page.posts("open")
        assertEquals(PeerChannelState.OPEN, channel.state.value)
        page.posts("link", "disconnected")
        assertEquals(PeerChannelState.INTERRUPTED, channel.state.value)
        page.posts("link", "connected")
        assertEquals(PeerChannelState.OPEN, channel.state.value)
        page.posts("link", "failed")
        page.posts("link", "connected")
        assertEquals(PeerChannelState.CLOSED, channel.state.value)
    }

    @Test
    fun carriesMessagesBothWaysWhileOpen() = runTest {
        load()
        val received = mutableListOf<String>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { channel.incoming.toList(received) }
        assertFalse(channel.send("too early"))
        page.posts("accepted")
        channel.acceptAnswer("v=0\r\n")
        page.posts("open")
        // nothing in a tab may end the string and run as a script
        assertTrue(channel.send("""{"title":"</script>');alert(1)//"}""" + "\u2028"))
        page.posts("message", "from the TV")
        assertEquals(listOf("""accept("v=0\r\n")""", """send("{\"title\":\"</script>');alert(1)//\"}\u2028")""".replace("\u2028", "\\u2028")), page.scripts)
        assertEquals(listOf("from the TV"), received)
    }

    @Test
    fun closingClosesTheConnectionAndThePage() = runTest {
        load()
        page.posts("open")
        channel.close()
        assertEquals(PeerPage.CLOSE, page.scripts.single())
        assertTrue(page.closed)
        assertEquals(PeerChannelState.CLOSED, channel.state.value)
        assertFalse(channel.send("too late"))
    }
}
