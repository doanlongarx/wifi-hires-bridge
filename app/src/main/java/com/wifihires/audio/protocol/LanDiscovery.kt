package com.wifihires.audio.protocol

import android.content.Context
import android.net.wifi.WifiManager
import android.util.Log
import com.wifihires.audio.model.DiscoveredReceiver
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface

object NetworkUtils {
    fun getLocalIpv4Addresses(): List<String> {
        val result = mutableListOf<String>()
        try {
            val ifaces = NetworkInterface.getNetworkInterfaces() ?: return emptyList()
            for (iface in ifaces) {
                if (!iface.isUp || iface.isLoopback) continue
                for (addr in iface.inetAddresses) {
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        addr.hostAddress?.let { result.add(it) }
                    }
                }
            }
        } catch (_: Exception) {
        }
        return result
    }

    fun getBroadcastAddresses(): List<InetAddress> {
        val result = linkedSetOf<InetAddress>()
        try {
            val ifaces = NetworkInterface.getNetworkInterfaces() ?: return listOf(InetAddress.getByName("255.255.255.255"))
            for (iface in ifaces) {
                if (!iface.isUp || iface.isLoopback) continue
                for (ia in iface.interfaceAddresses) {
                    val bcast = ia.broadcast
                    if (bcast is Inet4Address) {
                        result.add(bcast)
                    }
                }
            }
        } catch (_: Exception) {
        }
        try {
            result.add(InetAddress.getByName("255.255.255.255"))
        } catch (_: Exception) {
        }
        return result.toList()
    }
}

class LanDiscoveryBroadcaster(
    private val scope: CoroutineScope,
    private val infoProvider: () -> BeaconInfo
) {
    data class BeaconInfo(
        val deviceName: String,
        val port: Int,
        val dacName: String,
        val maxBitDepth: Int,
        val maxSampleRateHz: Int,
        val supportsDoP: Boolean
    )

    private var job: Job? = null

    fun start() {
        stop()
        job = scope.launch(Dispatchers.IO) {
            var socket: DatagramSocket? = null
            try {
                socket = DatagramSocket().apply { broadcast = true }
                while (isActive) {
                    val info = infoProvider()
                    val data = WifiAudioProtocol.encodeDiscoveryBeacon(
                        deviceName = info.deviceName,
                        port = info.port,
                        dacName = info.dacName,
                        maxBitDepth = info.maxBitDepth,
                        maxSampleRateHz = info.maxSampleRateHz,
                        supportsDoP = info.supportsDoP
                    )
                    for (addr in NetworkUtils.getBroadcastAddresses()) {
                        try {
                            val packet = DatagramPacket(data, data.size, addr, WifiAudioProtocol.PORT_DISCOVERY)
                            socket.send(packet)
                        } catch (_: Exception) {
                        }
                    }
                    delay(1200L)
                }
            } catch (e: Exception) {
                Log.w("LanDiscovery", "Broadcaster stopped: ${e.message}")
            } finally {
                try { socket?.close() } catch (_: Exception) {}
            }
        }
    }

    fun stop() {
        job?.cancel()
        job = null
    }
}

class LanDiscoveryListener(
    private val context: Context,
    private val scope: CoroutineScope,
    private val onReceiversUpdated: (List<DiscoveredReceiver>) -> Unit
) {
    private var job: Job? = null
    private val map = linkedMapOf<String, DiscoveredReceiver>()

    fun start() {
        stop()
        job = scope.launch(Dispatchers.IO) {
            val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            val lock = try {
                wifiManager?.createMulticastLock("WifiHiResDiscovery")?.apply {
                    setReferenceCounted(false)
                    acquire()
                }
            } catch (_: Exception) {
                null
            }
            var socket: DatagramSocket? = null
            try {
                socket = DatagramSocket(null).apply {
                    reuseAddress = true
                    broadcast = true
                    bind(InetSocketAddress(WifiAudioProtocol.PORT_DISCOVERY))
                    soTimeout = 1500
                }
                val buf = ByteArray(2048)
                val localIps = NetworkUtils.getLocalIpv4Addresses().toSet()
                while (isActive) {
                    val now = System.currentTimeMillis()
                    try {
                        val packet = DatagramPacket(buf, buf.size)
                        socket.receive(packet)
                        val ip = packet.address?.hostAddress ?: continue
                        if (ip in localIps) continue
                        val parsed = WifiAudioProtocol.decodeDiscoveryBeacon(buf, packet.length, ip, now)
                        if (parsed != null) {
                            synchronized(map) {
                                map[ip] = parsed
                                map.entries.removeAll { now - it.value.lastSeenMs > 8000L }
                                onReceiversUpdated(map.values.sortedBy { it.name })
                            }
                        }
                    } catch (_: java.net.SocketTimeoutException) {
                        synchronized(map) {
                            val removed = map.entries.removeAll { now - it.value.lastSeenMs > 8000L }
                            if (removed) {
                                onReceiversUpdated(map.values.sortedBy { it.name })
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                Log.w("LanDiscovery", "Listener stopped: ${e.message}")
            } finally {
                try { socket?.close() } catch (_: Exception) {}
                try { if (lock?.isHeld == true) lock.release() } catch (_: Exception) {}
            }
        }
    }

    fun stop() {
        job?.cancel()
        job = null
    }
}
