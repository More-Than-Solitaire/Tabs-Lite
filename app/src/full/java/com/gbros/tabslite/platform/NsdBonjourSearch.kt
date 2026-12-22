package com.gbros.tabslite.platform

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import androidx.annotation.RequiresApi
import com.gbros.tabslite.data.cast.AppleTvs
import com.gbros.tabslite.data.cast.BonjourSearch
import com.gbros.tabslite.data.cast.BonjourService
import com.gbros.tabslite.utilities.AppLog
import com.gbros.tabslite.utilities.TAG
import kotlinx.coroutines.channels.SendChannel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import java.net.Inet4Address
import java.net.InetAddress

/** Searches the Wi-Fi for the Tabs Lite app on Apple TVs with Android's network service discovery */
class NsdBonjourSearch(context: Context) : BonjourSearch {
    /** The application context, which outlives every screen */
    private val app = context.applicationContext

    override fun services(): Flow<List<BonjourService>> = callbackFlow {
        val nsd = app.getSystemService(NsdManager::class.java)
        if (nsd == null) {
            close()
            return@callbackFlow
        }
        // some phones' Wi-Fi drops the answers without it
        val lock = app.getSystemService(WifiManager::class.java)?.createMulticastLock("tabslite-bonjour")
        lock?.acquire()
        val found = FoundServices(channel)
        val resolver = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) WatchingResolver(nsd, found) else QueueResolver(nsd, found)
        val listener = object : NsdManager.DiscoveryListener {
            override fun onServiceFound(service: NsdServiceInfo) = resolver.add(service)

            override fun onServiceLost(service: NsdServiceInfo) {
                resolver.remove(service.serviceName)
                found.remove(service.serviceName)
            }

            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                AppLog.w(TAG, "Couldn't search for Apple TVs: error $errorCode")
            }

            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
            override fun onDiscoveryStarted(serviceType: String) = Unit
            override fun onDiscoveryStopped(serviceType: String) = Unit
        }
        try {
            nsd.discoverServices(AppleTvs.SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener)
        } catch (ex: RuntimeException) {
            // no local network permission, or too many searches: the picker finds nothing
            AppLog.w(TAG, "Couldn't search for Apple TVs", ex)
        }
        awaitClose {
            ignoringUnregistered { nsd.stopServiceDiscovery(listener) }
            resolver.close()
            if (lock?.isHeld == true) lock.release()
        }
    }.conflate()
}

/** The services found so far, by name, sent to [out] on each change */
private class FoundServices(private val out: SendChannel<List<BonjourService>>) {
    /** The services in the order they were found; the callbacks come on several threads */
    private val services = linkedMapOf<String, BonjourService>()

    /** Adds the resolved [info], or takes its new address; does nothing while it has none */
    fun put(info: NsdServiceInfo, addresses: List<InetAddress>) = synchronized(services) {
        // an IPv6 address may be of a kind only one of the phone's networks reaches
        val host = (addresses.firstOrNull { it is Inet4Address } ?: addresses.firstOrNull())?.hostAddress ?: return@synchronized
        val service = BonjourService(info.serviceName, host, info.port, info.attributes["id"]?.decodeToString())
        if (services.put(info.serviceName, service) != service) out.trySend(services.values.toList())
    }

    /** Removes the service [name], which is gone */
    fun remove(name: String) = synchronized(services) {
        if (services.remove(name) != null) out.trySend(services.values.toList())
    }
}

/** Finds the address of each service discovered */
private interface Resolver {
    /** Finds the address of [service] */
    fun add(service: NsdServiceInfo)

    /** The service [name] is gone */
    fun remove(name: String)

    /** Stops resolving */
    fun close()
}

/** Follows each service's address, on Android 14 and later */
@RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
private class WatchingResolver(private val nsd: NsdManager, private val found: FoundServices) : Resolver {
    /** What follows each service, by its name */
    private val watching = mutableMapOf<String, NsdManager.ServiceInfoCallback>()

    override fun add(service: NsdServiceInfo) = synchronized(watching) {
        if (service.serviceName in watching) return@synchronized
        val callback = object : NsdManager.ServiceInfoCallback {
            override fun onServiceUpdated(info: NsdServiceInfo) = found.put(info, info.hostAddresses)
            override fun onServiceLost() = found.remove(service.serviceName)
            override fun onServiceInfoCallbackUnregistered() = Unit
            override fun onServiceInfoCallbackRegistrationFailed(errorCode: Int) {
                AppLog.w(TAG, "Couldn't look up an Apple TV: error $errorCode")
            }
        }
        watching[service.serviceName] = callback
        nsd.registerServiceInfoCallback(service, { it.run() }, callback)
    }

    override fun remove(name: String) = synchronized(watching) {
        watching.remove(name)?.let { ignoringUnregistered { nsd.unregisterServiceInfoCallback(it) } }
        Unit
    }

    override fun close() = synchronized(watching) {
        watching.values.forEach { ignoringUnregistered { nsd.unregisterServiceInfoCallback(it) } }
        watching.clear()
    }
}

/** Looks services up once each, one at a time, as Android before 14 fails a second lookup while one runs */
@Suppress("DEPRECATION") // the replacement needs Android 14
private class QueueResolver(private val nsd: NsdManager, private val found: FoundServices) : Resolver {
    /** The services to look up; the first is being looked up now */
    private val queue = ArrayDeque<NsdServiceInfo>()

    override fun add(service: NsdServiceInfo): Unit = synchronized(queue) {
        queue.addLast(service)
        if (queue.size == 1) resolve(service)
    }

    /** Looks up [service], then the next one waiting */
    private fun resolve(service: NsdServiceInfo): Unit = nsd.resolveService(service, object : NsdManager.ResolveListener {
        override fun onServiceResolved(info: NsdServiceInfo) {
            found.put(info, listOfNotNull(info.host))
            next()
        }

        override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) {
            AppLog.w(TAG, "Couldn't look up an Apple TV: error $errorCode")
            next()
        }
    })

    /** Goes on with the next service, if one waits */
    private fun next(): Unit = synchronized(queue) {
        queue.removeFirstOrNull()
        queue.firstOrNull()?.let { resolve(it) } ?: Unit
    }

    override fun remove(name: String) = Unit

    override fun close() = synchronized(queue) { queue.clear() }
}

/** Runs [stop]; Android throws for a listener whose registration failed, which has nothing to stop */
private inline fun ignoringUnregistered(stop: () -> Unit) {
    try {
        stop()
    } catch (ex: IllegalArgumentException) {
        AppLog.i("tabslite.NsdBonjourSearch", "Nothing to stop: ${ex.message}")
    }
}
