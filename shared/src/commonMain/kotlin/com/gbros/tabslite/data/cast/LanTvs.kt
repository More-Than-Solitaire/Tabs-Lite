package com.gbros.tabslite.data.cast

import com.gbros.tabslite.data.SettingsRepository
import io.ktor.http.Url
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

/** Where a TV app takes connections: its IP address and port */
data class LanAddress(val host: String, val port: Int)

/** The TVs of one [kind] that [LanCastTransport] casts to: where they are, and how the app gets opened there */
interface LanTvs {
    /** What the TVs are */
    val kind: CastDeviceKind

    /** The TVs to list, all of [kind] */
    val devices: StateFlow<List<CastDevice>>

    /** How long to keep looking for a TV picked before asking for the app to be opened, in ms; 0 to ask at once */
    val findTimeoutMs: Long

    /** How long the app may take to open once asked for, in ms */
    val openTimeoutMs: Long

    /** Searches for TVs while [on], so [devices] is current */
    fun discover(on: Boolean)

    /** Runs [block] while searching, whether or not [discover] is on, so [address] is current */
    suspend fun <T> whileSearching(block: suspend () -> T): T

    /** Where the app on [deviceId] takes connections, or null if that isn't known now; it may not answer there */
    fun address(deviceId: String): LanAddress?

    /** Opens the app on [deviceId]; false if only the user can, on the TV. Throws [DialException] if the TV refuses. */
    suspend fun open(deviceId: String): Boolean

    /** Closes the app on [deviceId] if [open] opened it */
    suspend fun close(deviceId: String)

    /** A session with [device] started */
    suspend fun connected(device: CastDevice) = Unit

    /** Stops listing [deviceId] when it isn't found, if it was saved */
    suspend fun forget(deviceId: String) = Unit
}

/** The TVs of one [kind] (Roku, Fire TV) that [tvs] finds and launches the app on */
class LaunchedTvs(
    /** Finds and launches the app on TVs of every kind */
    private val tvs: DialTvs,
    override val kind: CastDeviceKind,
    /** Where [devices] is kept current */
    scope: CoroutineScope,
    /** Whether [discover] searches; only one of those sharing [tvs] should, as each search replaces the last */
    private val searches: Boolean,
) : LanTvs {
    override val devices: StateFlow<List<CastDevice>> = tvs.devices
        .map { found -> found.filter { it.kind == kind } }
        .stateIn(scope, SharingStarted.Eagerly, emptyList())
    override val findTimeoutMs = 0L

    // a cold start on a Fire TV Stick takes a while
    override val openTimeoutMs = 60_000L

    override fun discover(on: Boolean) {
        if (searches) tvs.discover(on)
    }

    override suspend fun <T> whileSearching(block: suspend () -> T): T = block()

    /** A TV's ID is the address of its description */
    override fun address(deviceId: String) = LanAddress(Url(deviceId).host, PORT)

    override suspend fun open(deviceId: String): Boolean {
        tvs.launch(deviceId, LAUNCH_PAYLOAD)
        return true
    }

    override suspend fun close(deviceId: String) = tvs.stop(deviceId)

    companion object {
        /** The port the TV apps take connections on (`CastPort` in `roku/src/source/lib/Cast.brs`, `SocketLineServer` on Fire TV) */
        const val PORT = 8791

        /** What the app is launched with; it takes phones however it was started, so this only says why */
        private const val LAUNCH_PAYLOAD = "source=cast"
    }
}

/** A Tabs Lite TV app advertised on the network */
data class BonjourService(
    /** The TV's name */
    val name: String,
    /** The TV's IP address */
    val host: String,
    /** The port the app takes connections on */
    val port: Int,
    /** The `id` in its TXT record, which stays the same for as long as the app is installed; null if it has none */
    val id: String?,
)

/** Searches the Wi-Fi for TV apps with Bonjour (mDNS), which needs the platform's API */
fun interface BonjourSearch {
    /** Every app of [AppleTvs.SERVICE_TYPE] found so far, again on each change; searches for as long as it's collected */
    fun services(): Flow<List<BonjourService>>
}

/** An Apple TV that was cast to, by the [id] and [name] its app gave */
@Serializable
data class SavedTv(val id: String, val name: String)

/** The Apple TVs that were cast to, kept on this phone */
interface SavedTvs {
    /** The TVs, in the order they were first cast to */
    val tvs: Flow<List<SavedTv>>

    /** Adds [tv], or takes its new name */
    suspend fun save(tv: SavedTv)

    /** Removes the TV [id] */
    suspend fun forget(id: String)
}

/** The Apple TVs kept in [settings] */
class SettingsSavedTvs(private val settings: SettingsRepository) : SavedTvs {
    override val tvs: Flow<List<SavedTv>> = settings.observe { it.savedAppleTvs }

    override suspend fun save(tv: SavedTv) {
        val saved = settings.current().savedAppleTvs
        val changed = if (saved.any { it.id == tv.id }) saved.map { if (it.id == tv.id) tv else it } else (saved + tv).takeLast(MAX_SAVED)
        if (changed != saved) settings.setSavedAppleTvs(changed)
    }

    override suspend fun forget(id: String) = settings.setSavedAppleTvs(settings.current().savedAppleTvs.filter { it.id != id })

    private companion object {
        /** The most TVs kept, so the picker stays short */
        const val MAX_SAVED = 10
    }
}

/**
 * The Apple TVs with the app. An Apple TV only answers while the app is open, and nothing can open it from outside, so TVs
 * cast to before are listed from [saved], and one picked while the app is closed is waited for.
 */
class AppleTvs(
    /** Finds the TVs the app is open on */
    private val search: BonjourSearch,
    /** The TVs cast to before */
    private val saved: SavedTvs,
    /** Where the search runs */
    scope: CoroutineScope,
) : LanTvs {
    override val kind = CastDeviceKind.APPLE_TV
    override val findTimeoutMs = SETTLE_MS
    override val openTimeoutMs = 120_000L

    /** Backs [devices] */
    private val _devices = MutableStateFlow<List<CastDevice>>(emptyList())
    override val devices: StateFlow<List<CastDevice>> = _devices.asStateFlow()

    /** Whether the picker is open */
    private val picking = MutableStateFlow(false)

    /** How many [whileSearching] blocks run: a new session's may start before the last one's has ended */
    private val waiting = MutableStateFlow(0)

    /** The apps the latest search found */
    private val found = MutableStateFlow<List<BonjourService>>(emptyList())

    init {
        scope.launch {
            combine(picking, waiting) { picking, waiting -> picking || waiting > 0 }.distinctUntilChanged().collectLatest { if (it) search() }
        }
    }

    /** Searches until cancelled, keeping [found] and [devices] current */
    private suspend fun search() = coroutineScope {
        found.value = emptyList()
        // before that, a saved TV that isn't found yet may still be open
        val settled = MutableStateFlow(false)
        launch {
            delay(SETTLE_MS)
            settled.value = true
        }
        launch {
            search.services().collect { services ->
                found.value = services.filter { it.id?.matches(ID) == true }.distinctBy { it.id }.take(MAX_FOUND)
            }
        }
        combine(saved.tvs, found, settled) { saved, found, settled -> list(saved, found, settled) }.collect { _devices.value = it }
    }

    /** The [saved] TVs, then the others [found]; a saved one is only known to need opening once the search has [settled] */
    private fun list(saved: List<SavedTv>, found: List<BonjourService>, settled: Boolean): List<CastDevice> =
        saved.map { tv ->
            val open = found.firstOrNull { it.id == tv.id }
            CastDevice(tv.id, open?.shownName ?: tv.name, kind, saved = true, needsOpening = open == null && settled)
        } + found.filter { app -> saved.none { it.id == app.id } }.map { CastDevice(it.id.orEmpty(), it.shownName, kind) }

    override fun discover(on: Boolean) {
        picking.value = on
    }

    override suspend fun <T> whileSearching(block: suspend () -> T): T {
        waiting.update { it + 1 }
        try {
            return block()
        } finally {
            waiting.update { it - 1 }
        }
    }

    override fun address(deviceId: String): LanAddress? = found.value.firstOrNull { it.id == deviceId }?.let { LanAddress(it.host, it.port) }

    override suspend fun open(deviceId: String): Boolean = false

    override suspend fun close(deviceId: String) = Unit

    override suspend fun connected(device: CastDevice) = 
        saved.save(SavedTv(device.id, found.value.firstOrNull { it.id == device.id }?.shownName ?: device.name))

    override suspend fun forget(deviceId: String) = saved.forget(deviceId)

    companion object {
        /** The Bonjour service the TV app advertises; the TV app's Info.plist lists it too */
        const val SERVICE_TYPE = "_tabslite._tcp"

        /** How long an open app may take to be found, in ms */
        internal const val SETTLE_MS = 3_000L

        /** The most TVs listed from one search, as anything on the network can advertise */
        private const val MAX_FOUND = 20

        /** The longest name shown, in characters */
        private const val MAX_NAME = 60

        /** What the TV app's IDs look like (a UUID) */
        private val ID = Regex("[0-9A-Za-z-]{8,64}")

        /** The service's name, cut to a length that fits */
        private val BonjourService.shownName: String get() = name.take(MAX_NAME)
    }
}
