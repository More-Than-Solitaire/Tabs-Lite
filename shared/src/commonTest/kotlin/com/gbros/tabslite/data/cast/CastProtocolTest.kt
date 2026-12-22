package com.gbros.tabslite.data.cast

import com.gbros.tabslite.data.AutoscrollMode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Tests of [CastProtocol] */
class CastProtocolTest {
    @Test
    fun everyCommandSurvivesARoundTrip() {
        val commands = listOf(
            CastCommand.OpenTab("123", transpose = -2, instrument = "ukulele", tuning = "GCEA", simplify = true),
            CastCommand.Transpose(3),
            CastCommand.Simplify(true),
            CastCommand.Simplify(true, level = 0, customization = """{"added":["DOM7"]}"""),
            CastCommand.Autoscroll(running = true, speed = 1.5f, mode = AutoscrollMode.FollowChords),
            CastCommand.ScrollBy(pages = 1f),
            CastCommand.ScrollBy(lines = -3),
            CastCommand.SeekTo(0.4f),
            CastCommand.SeekTo(0.4f, position = 12.25f),
            CastCommand.Zoom(18f),
            CastCommand.UseFlats(true),
            CastCommand.PinChords(listOf("Am", "F#m7")),
            CastCommand.Stop,
            CastCommand.ContentFallback("9", "[ch]C[/ch] line\n\"quoted\""),
        )
        for (command in commands) {
            assertEquals(command, CastProtocol.decodeCommand(CastProtocol.encode(command)), command.toString())
        }
    }

    @Test
    fun everyTvMessageSurvivesARoundTrip() {
        val messages = listOf(
            CastTvMessage.NeedsContent("42"),
            CastTvMessage.State("42", "Song", 2, true, true, 0.25f, 16f, 0.4f, useFlats = true, chords = listOf("Em7", "Bb"), position = 3.5f),
            CastTvMessage.State(),
        )
        for (message in messages) {
            assertEquals(message, CastProtocol.decodeTvMessage(CastProtocol.encode(message)), message.toString())
        }
    }

    @Test
    fun messagesCarryTheVersionAndType() {
        val text = CastProtocol.encode(CastCommand.Stop)
        assertTrue("\"v\":${CastProtocol.VERSION}" in text, text)
        assertTrue("\"type\"" in text, text)
    }

    @Test
    fun unknownFieldsAreIgnored() {
        val text = """{"v":1,"extra":1,"message":{"type":"com.gbros.tabslite.data.cast.CastCommand.Transpose","steps":4,"future":"x"}}"""
        assertEquals(CastCommand.Transpose(4), CastProtocol.decodeCommand(text))
    }

    @Test
    fun aSeekFromAnOlderPhoneHasNoPosition() {
        val text = """{"v":1,"message":{"type":"com.gbros.tabslite.data.cast.CastCommand.SeekTo","percent":0.5}}"""
        assertEquals(CastCommand.SeekTo(0.5f), CastProtocol.decodeCommand(text))
    }

    @Test
    fun missingOptionalFieldsTakeTheirDefaults() {
        val text = """{"v":1,"message":{"type":"com.gbros.tabslite.data.cast.CastCommand.OpenTab","tabId":"7"}}"""
        assertEquals(CastCommand.OpenTab("7"), CastProtocol.decodeCommand(text))
    }

    @Test
    fun unknownTypesBecomeUnknown() {
        val text = """{"v":3,"message":{"type":"Hologram","depth":1}}"""
        assertEquals(CastCommand.Unknown, CastProtocol.decodeCommand(text))
        assertEquals(CastTvMessage.Unknown, CastProtocol.decodeTvMessage(text))
    }

    @Test
    fun aNewerVersionIsUnknownEvenIfItCouldBeRead() {
        val newer = CastProtocol.VERSION + 1
        val command = """{"v":$newer,"message":{"type":"com.gbros.tabslite.data.cast.CastCommand.Transpose","steps":4}}"""
        assertEquals(CastCommand.Unknown, CastProtocol.decodeCommand(command))
        val state = """{"v":$newer,"message":{"type":"com.gbros.tabslite.data.cast.CastTvMessage.State"}}"""
        assertEquals(CastTvMessage.Unknown, CastProtocol.decodeTvMessage(state))
    }

    @Test
    fun readsWhatTheReceiverPageSendsWithoutTheApp() {
        // as web/public/startcast.html writes it
        assertEquals(CastTvMessage.NotInstalled, CastProtocol.decodeTvMessage("""{"v":1,"message":{"type":"NotInstalled"}}"""))
    }

    @Test
    fun garbageDecodesToNull() {
        assertNull(CastProtocol.decodeCommand("not json"))
        assertNull(CastProtocol.decodeTvMessage("{\"v\":1}"))
    }
}
