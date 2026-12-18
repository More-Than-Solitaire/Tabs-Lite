package com.gbros.tabslite.data

import com.gbros.tabslite.utilities.AppLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.random.Random

/** If it can't be saved (e.g. the device storage is full), the one made up is used until the app closes. */
class DeviceId(
    /** Reads the saved ID, or null if there isn't one */
    private val load: suspend () -> String?,
    /** Saves a newly made up ID */
    private val save: suspend (String) -> Unit,
    /** Where [generate] gets the digits of a new ID */
    private val random: Random = Random,
) {

    /** Keeps concurrent [get] calls from making up different IDs */
    private val lock = Mutex()
    /** The ID once it's been loaded or made up this run */
    private var current: String? = null

    /** The device ID, made up and saved if there isn't a valid one yet */
    suspend fun get(): String = lock.withLock {
        current ?: (loadSaved() ?: generate(random).also { trySave(it) }).also { current = it }
    }

    /** The saved ID, or null if there's none, it isn't valid or it can't be read */
    private suspend fun loadSaved(): String? = try {
        load()?.takeIf { isValid(it) }
    } catch (ex: CancellationException) {
        throw ex
    } catch (ex: Exception) {
        AppLog.w(TAG, "Couldn't read the saved device ID: ${ex.message}", ex)
        null
    }

    /** Saves [id], logging rather than throwing if that fails */
    private suspend fun trySave(id: String) {
        try {
            save(id)
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: Exception) {
            AppLog.w(TAG, "Couldn't save the device ID; using it for this run only: ${ex.message}", ex)
        }
    }

    companion object {
        /** Log tag */
        private const val TAG = "tabslite.DeviceId"
        /** How many hex digits a device ID has */
        private const val LENGTH = 16
        /** The digits a device ID is made of */
        private const val HEX_DIGITS = "0123456789abcdef"

        /** A new random device ID: 16 lowercase hex digits */
        fun generate(random: Random = Random): String =
            CharArray(LENGTH) { HEX_DIGITS[random.nextInt(HEX_DIGITS.length)] }.concatToString()

        /** Whether [id] is 16 lowercase hex digits, as [generate] makes */
        fun isValid(id: String): Boolean = id.length == LENGTH && id.all { it in HEX_DIGITS }
    }
}
