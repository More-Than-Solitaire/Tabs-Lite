package com.gbros.tabslite.data.cast

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.modules.SerializersModule
import kotlinx.serialization.modules.polymorphic

/**
 * The JSON the phone and the TV send each other, over the Cast namespace [NAMESPACE]. Every message
 * is wrapped with the protocol [VERSION]; unknown fields and unknown message types are ignored
 * (they decode to `Unknown`), so a newer app can add to the protocol without breaking an older one.
 * Bump [VERSION] only for a change older apps can't ignore.
 */
object CastProtocol {
    const val NAMESPACE = "urn:x-cast:com.gbros.tabslite"
    const val VERSION = 1

    /** The longest message Google Cast carries (`Cast.MAX_MESSAGE_LENGTH`), counted in bytes to be safe */
    const val MAX_MESSAGE_BYTES = 65_536

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        classDiscriminator = "type"
        serializersModule = SerializersModule {
            polymorphic(CastCommand::class) { defaultDeserializer { CastCommand.Unknown.serializer() } }
            polymorphic(CastTvMessage::class) { defaultDeserializer { CastTvMessage.Unknown.serializer() } }
        }
    }

    @Serializable
    private class Envelope<T>(val v: Int = VERSION, val message: T)

    fun encode(command: CastCommand): String =
        json.encodeToString(Envelope.serializer(CastCommand.serializer()), Envelope(message = command))

    fun encode(message: CastTvMessage): String =
        json.encodeToString(Envelope.serializer(CastTvMessage.serializer()), Envelope(message = message))

    /** The command in [text], or null if it isn't one of ours */
    fun decodeCommand(text: String): CastCommand? = decode(text, CastCommand.serializer())

    /** The message in [text], or null if it isn't one of ours */
    fun decodeTvMessage(text: String): CastTvMessage? = decode(text, CastTvMessage.serializer())

    private fun <T> decode(text: String, serializer: KSerializer<T>): T? = try {
        json.decodeFromString(Envelope.serializer(serializer), text).message
    } catch (_: IllegalArgumentException) {
        null // SerializationException is one
    }
}
