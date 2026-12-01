package com.dps.droidpadmacos.system

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.ConnectivityManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import java.io.Closeable
import java.net.NetworkInterface
import java.util.Collections

/** Discovery supplies ports only; connections always target 127.0.0.1. */
class LocalAdbDiscovery(context: Context, private val onPort: (Boolean, Int) -> Unit) : Closeable {
    private val manager = context.getSystemService(NsdManager::class.java)
    private val connectivity = context.getSystemService(ConnectivityManager::class.java)
    private val listeners = mutableListOf<NsdManager.DiscoveryListener>()
    private val handler = Handler(Looper.getMainLooper())
    private val queue = ArrayDeque<Pair<Boolean, NsdServiceInfo>>()
    private val resolvedNames = mutableMapOf<Boolean, String>()
    private var resolving = false
    @Volatile private var closed = false

    @Suppress("DEPRECATION")
    fun start() {
        listOf(true to "_adb-tls-pairing._tcp.", false to "_adb-tls-connect._tcp.").forEach { (pairing, type) ->
            val listener = object : NsdManager.DiscoveryListener {
                override fun onDiscoveryStarted(serviceType: String) { }
                override fun onDiscoveryStopped(serviceType: String) { }
                override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) { }
                override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) { }
                override fun onServiceLost(service: NsdServiceInfo) {
                    handler.post {
                        if (!closed && resolvedNames[pairing] == service.serviceName) {
                            resolvedNames.remove(pairing)
                            onPort(pairing, 0)
                        }
                    }
                }
                override fun onServiceFound(service: NsdServiceInfo) {
                    handler.post { if (!closed) { queue.addLast(pairing to service); resolveNext() } }
                }
            }
            listeners += listener
            try { manager.discoverServices(type, NsdManager.PROTOCOL_DNS_SD, listener) }
            catch (_: Exception) { listeners.remove(listener) }
        }
    }

    @Suppress("DEPRECATION")
    private fun resolveNext() {
        if (closed || resolving || queue.isEmpty()) return
        val (pairing, service) = queue.removeFirst()
        resolving = true
        val listener = object : NsdManager.ResolveListener {
            override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) {
                handler.post { resolving = false; resolveNext() }
            }
            override fun onServiceResolved(info: NsdServiceInfo) {
                handler.post {
                    val local = try {
                        val hosts = if (Build.VERSION.SDK_INT >= 34) info.hostAddresses else listOfNotNull(info.host)
                        val addresses = connectivity.allNetworks.flatMap { network ->
                            connectivity.getLinkProperties(network)?.linkAddresses.orEmpty().map { it.address }
                        }
                        hosts.any { host -> host.isLoopbackAddress || addresses.any { it.address.contentEquals(host.address) } }
                    } catch (_: Exception) { false }
                    if (!closed && local && info.port in 1..65535) {
                        resolvedNames[pairing] = info.serviceName
                        onPort(pairing, info.port)
                    }
                    resolving = false
                    resolveNext()
                }
            }
        }
        try { manager.resolveService(service, listener) }
        catch (_: Exception) { resolving = false; resolveNext() }
    }

    override fun close() {
        closed = true
        queue.clear()
        listeners.forEach { try { manager.stopServiceDiscovery(it) } catch (_: Exception) { } }
        listeners.clear()
    }
}
