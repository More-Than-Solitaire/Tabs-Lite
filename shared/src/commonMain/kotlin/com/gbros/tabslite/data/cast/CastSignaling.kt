package com.gbros.tabslite.data.cast

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** No TV is showing the code (mistyped, or it expired) */
class CastCodeNotFoundException(message: String) : Exception(message)

/**
 * Hands a WebRTC offer to the TV page showing a code, and returns its answer. The TV page (`web/src/data/castPairing.ts`)
 * and the backend's rules for `castPairings` follow the same document, so change all three together.
 */
interface CastSignaling {
    /**
     * Gives [offer] (as [SessionDescription.encode] writes it) to the TV showing [code] and waits for its answer, which
     * is returned as written. Throws [CastCodeNotFoundException] if no TV shows it.
     */
    suspend fun exchange(code: String, offer: String): String
}

/** A WebRTC session description as the signaling document holds it: the JSON of a browser's `RTCSessionDescriptionInit` */
@Serializable
data class SessionDescription(
    /** `offer` or `answer` */
    val type: String,
    /** The SDP, with every ICE candidate in it */
    val sdp: String,
) {
    /** The JSON the TV page parses */
    fun encode(): String = json.encodeToString(serializer(), this)

    companion object {
        /** Reads what the other side wrote; ignores fields browsers may add */
        private val json = Json { ignoreUnknownKeys = true }

        /** The description in [text], or null if it isn't one */
        fun decode(text: String): SessionDescription? = try {
            json.decodeFromString(serializer(), text)
        } catch (_: IllegalArgumentException) {
            null // SerializationException is one
        }
    }
}

/** The codes TV pages show */
object CastCode {
    /** Digits and capitals that can't be mistaken for each other (no 0/O, 1/I/L) */
    const val ALPHABET = "23456789ABCDEFGHJKMNPQRSTUVWXYZ"

    /** How many characters a code has */
    const val LENGTH = 6

    /** [typed] as a code: capitals, without spaces or dashes; null if it can't be one */
    fun normalize(typed: String): String? {
        val code = typed.uppercase().filter { it.isLetterOrDigit() }
        return code.takeIf { it.length == LENGTH && it.all { c -> c in ALPHABET } }
    }
}
