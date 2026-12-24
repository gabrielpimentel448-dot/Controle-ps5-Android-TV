package com.gamepad.universal

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

data class DiscoveredPhilcoTv(
    val ip: String,
    val port: Int,
    val tvNumber: String,
    val pairCode: String
)

class PhoneAutoWifiEngine(private val context: Context) {

    private val running = AtomicBoolean(false)
    private val executor = Executors.newSingleThreadExecutor()
    private var multicastLock: WifiManager.MulticastLock? = null

    @Suppress("DEPRECATION")
    fun getLocalWifiIp(): String {
        val cm = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val lp: LinkProperties? = cm?.activeNetwork?.let { cm.getLinkProperties(it) }
        lp?.linkAddresses?.forEach { la ->
            val addr = la.address
            if (addr is Inet4Address && !addr.isLoopbackAddress) addr.hostAddress?.let { return it }
        }
        try {
            val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            val ipInt = wm?.connectionInfo?.ipAddress ?: 0
            if (ipInt != 0) {
                return String.format("%d.%d.%d.%d", ipInt and 0xff, ipInt shr 8 and 0xff, ipInt shr 16 and 0xff, ipInt shr 24 and 0xff)
            }
        } catch (_: Exception) {}
        try {
            val ifaces = NetworkInterface.getNetworkInterfaces()
            while (ifaces.hasMoreElements()) {
                val iface = ifaces.nextElement()
                if (!iface.isUp || iface.isLoopback) continue
                val addrs = iface.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (addr is Inet4Address && !addr.isLoopbackAddress) addr.hostAddress?.let { return it }
                }
            }
        } catch (_: Exception) {}
        return "127.0.0.1"
    }

    fun hasInternet(): Boolean {
        val cm = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val caps = cm?.activeNetwork?.let { cm.getNetworkCapabilities(it) }
        return caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
    }

    fun startAutoDiscoverTv(onFound: (DiscoveredPhilcoTv) -> Unit) {
        if (!running.compareAndSet(false, true)) return
        try {
            val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            multicastLock = wm?.createMulticastLock("gameuniverse_auto_wifi")?.apply {
                setReferenceCounted(false)
                acquire()
            }
        } catch (_: Exception) {}

        executor.execute {
            while (running.get()) {
                try {
                    val localIp = getLocalWifiIp()
                    val parts = localIp.split(".")
                    val subnetBcast = if (parts.size == 4 && localIp != "127.0.0.1") "${parts[0]}.${parts[1]}.${parts[2]}.255" else "255.255.255.255"

                    DatagramSocket(null).apply {
                        reuseAddress = true
                        broadcast = true
                        soTimeout = 2500
                        bind(InetSocketAddress(5001))
                    }.use { sock ->
                        val probe = "DISCOVER_GAMEPAD_V8".toByteArray(Charsets.UTF_8)
                        for (b in linkedSetOf("255.255.255.255", subnetBcast)) {
                            runCatching { sock.send(DatagramPacket(probe, probe.size, InetAddress.getByName(b), 5001)) }
                        }
                        val buf = ByteArray(512)
                        val resp = DatagramPacket(buf, buf.size)
                        sock.receive(resp)
                        val msg = String(resp.data, 0, resp.length, Charsets.UTF_8).trim()
                        if (msg.startsWith("PHILCO_TV_V8_PRO_OK")) {
                            val tokens = msg.split("|")
                            val ip = if (tokens.size >= 2 && tokens[1].isNotBlank()) tokens[1] else resp.address.hostAddress ?: return@use
                            val port = tokens.getOrNull(2)?.toIntOrNull() ?: 5000
                            val tvNum = tokens.getOrNull(3)?.ifBlank { "TV-40" } ?: "TV-40"
                            val code = tokens.getOrNull(4)?.filter { it.isDigit() } ?: ""
                            onFound(DiscoveredPhilcoTv(ip, port, tvNum, code))
                            running.set(false)
                            return@execute
                        }
                    }
                } catch (_: Exception) {}
                try { Thread.sleep(2000) } catch (_: InterruptedException) { break }
            }
        }
    }

    fun stop() {
        running.set(false)
        try { if (multicastLock?.isHeld == true) multicastLock?.release() } catch (_: Exception) {}
        executor.shutdownNow()
    }
}
