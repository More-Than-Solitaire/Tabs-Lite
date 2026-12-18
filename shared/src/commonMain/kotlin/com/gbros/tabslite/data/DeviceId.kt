package com.gbros.tabslite.data

import com.gbros.tabslite.utilities.AppLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.random.Random

/** If it can't be saved (e.g. the device storage is full), the one made up is used until the app closes. */
class DeviceId(
    private val load: suspend () -> String?,
    private val save: suspend (String) -> Unit,
    private val random: Random = Random,
) {

    private val lock = Mutex()
    private var current: String? = null

    suspend fun get(): String = lock.withLock {
        current ?: (loadSaved() ?: generate(random).also { trySave(it) }).also { current = it }
    }

    private suspend fun loadSaved(): String? = try {
        load()?.takeIf { isValid(it) }
    } catch (ex: CancellationException) {
        throw ex
    } catch (ex: Exception) {
        AppLog.w(TAG, "Couldn't read the saved device ID: ${ex.message}", ex)
        null
    }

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
        private const val TAG = "tabslite.DeviceId"
        private const val LENGTH = 16
        private const val HEX_DIGITS = "0123456789abcdef"

        fun generate(random: Random = Random): String =
            CharArray(LENGTH) { HEX_DIGITS[random.nextInt(HEX_DIGITS.length)] }.concatToString()

        fun isValid(id: String): Boolean = id.length == LENGTH && id.all { it in HEX_DIGITS }
    }
}
