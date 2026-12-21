package com.gbros.tabslite.data.cast

import com.gbros.tabslite.utilities.secureRandomBytes
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** No TV is showing the code (mistyped, or it expired) */
class CastCodeNotFoundException(message: String) : Exception(message)

/**
 * Hands a WebRTC offer to the TV page showing a code, and returns its answer. The TV page (`web/src/data/castPeer.ts`)
 * and the backend's rules for `castPairings` follow the same document, so change all three together.
 */
interface CastSignaling {
    /**
     * Gives [offer] (as [SessionDescription.encode] writes it) to the TV showing [code] and waits for its answer, which
     * is returned as written. Throws [CastCodeNotFoundException] if no TV shows it.
     */
    suspend fun exchange(code: String, offer: String): String
}

/** Hands a WebRTC offer to a TV app the phone launches ([DialTvs]), and returns its answer */
interface CastLaunchSignaling {
    /**
     * Stores [offer] (as [SessionDescription.encode] writes it) under a new unguessable ID, runs [launch] with that ID, which
     * must get it to the TV app, and waits for the app's answer, returned as written. Throws what [launch] throws.
     */
    suspend fun offer(offer: String, launch: suspend (launchId: String) -> Unit): String
}

/** The TV app's side of [CastLaunchSignaling] */
interface CastAnswerSignaling {
    /** The phone's offer stored under [launchId]; throws [CastCodeNotFoundException] if there's none (any more) */
    suspend fun offer(launchId: String): String

    /** Gives the phone the TV's [answer] (as [SessionDescription.encode] writes it) to the offer under [launchId] */
    suspend fun answer(launchId: String, answer: String)
}

/** The IDs phones store offers under for a TV app to answer. Whoever knows one can answer it, so they can't be guessed. */
object CastLaunchId {
    /** 32 hex digits (128 random bits); the backend's rules check the same shape */
    private val PATTERN = Regex("[0-9a-f]{32}")

    /** A new ID, from the system's secure random numbers */
    fun new(): String = secureRandomBytes(16).toHexString()

    /** Whether [text], which any app on the TV may have sent, has the shape of an ID */
    fun isValid(text: String): Boolean = PATTERN.matches(text)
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
