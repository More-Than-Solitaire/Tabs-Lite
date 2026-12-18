package com.gbros.tabslite.data.cast

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.modules.SerializersModule
import kotlinx.serialization.modules.polymorphic

/**
 * Unknown fields and message types are ignored, so a newer app can add to the protocol without breaking an older one.
 * Bump [VERSION] only for a change older apps can't ignore: they treat every message of a newer version as unknown.
 */
object CastProtocol {
    /** The Cast namespace the phone and the TV send their messages on */
    const val NAMESPACE = "urn:x-cast:com.gbros.tabslite"
    /** The protocol version every message is wrapped with */
    const val VERSION = 1

    /** The longest message Google Cast carries (`Cast.MAX_MESSAGE_LENGTH`), counted in bytes to be safe */
    const val MAX_MESSAGE_BYTES = 65_536

    /** Writes and reads the messages; unknown fields are ignored and unknown types decode to `Unknown` */
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        classDiscriminator = "type"
        serializersModule = SerializersModule {
            polymorphic(CastCommand::class) { defaultDeserializer { CastCommand.Unknown.serializer() } }
            polymorphic(CastTvMessage::class) { defaultDeserializer { CastTvMessage.Unknown.serializer() } }
        }
    }

    /** A message wrapped with its protocol version [v] */
    @Serializable
    private class Envelope<T>(val v: Int = VERSION, val message: T)

    /** [command] as the text to send */
    fun encode(command: CastCommand): String =
        json.encodeToString(Envelope.serializer(CastCommand.serializer()), Envelope(message = command))

    /** [message] as the text to send */
    fun encode(message: CastTvMessage): String =
        json.encodeToString(Envelope.serializer(CastTvMessage.serializer()), Envelope(message = message))

    /** The command in [text], or null if it isn't one of ours */
    fun decodeCommand(text: String): CastCommand? = decode(text, CastCommand.serializer(), CastCommand.Unknown)

    /** The message in [text], or null if it isn't one of ours */
    fun decodeTvMessage(text: String): CastTvMessage? = decode(text, CastTvMessage.serializer(), CastTvMessage.Unknown)

    /** The message in [text], [unknown] if it's from a newer protocol version, or null if it isn't one of ours */
    private fun <T> decode(text: String, serializer: KSerializer<T>, unknown: T): T? = try {
        val envelope = json.parseToJsonElement(text)
        val version = envelope.jsonObject["v"]?.jsonPrimitive?.int ?: VERSION
        if (version > VERSION) unknown else json.decodeFromJsonElement(Envelope.serializer(serializer), envelope).message
    } catch (_: IllegalArgumentException) {
        null // SerializationException is one
    }
}
