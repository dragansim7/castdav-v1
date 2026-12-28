package com.example.util

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import java.net.Inet4Address
import java.net.NetworkInterface
import java.util.Locale

object NetworkUtils {

    /**
     * Returns the best non-loopback LAN IPv4 address, strongly preferring wlan0/Wi-Fi interfaces.
     * Returns null when offline or only loopback/cellular interfaces are present.
     */
    fun getLocalLanIpv4(): String? {
        return try {
            val interfaces = NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
            var wifiCandidate: String? = null
            var privateCandidate: String? = null
            var fallbackCandidate: String? = null

            for (iface in interfaces) {
                if (!iface.isUp || iface.isLoopback || iface.isVirtual) continue
                val name = iface.name.lowercase(Locale.ROOT)
                // Skip cellular/tunnel interfaces when looking for LAN Wi-Fi
                if (name.startsWith("rmnet") || name.startsWith("ccmni") ||
                    name.startsWith("tun") || name.startsWith("tap") || name.startsWith("ppp")
                ) {
                    continue
                }

                for (addr in iface.inetAddresses.toList()) {
                    if (addr !is Inet4Address || addr.isLoopbackAddress || addr.isLinkLocalAddress) {
                        continue
                    }
                    val ip = addr.hostAddress ?: continue
                    if (ip == "127.0.0.1" || ip == "0.0.0.0") continue

                    when {
                        name == "wlan0" || name.startsWith("wlan") || name.startsWith("ap") -> {
                            if (wifiCandidate == null) wifiCandidate = ip
                        }
                        isPrivateIpv4(ip) -> {
                            if (privateCandidate == null) privateCandidate = ip
                        }
                        else -> {
                            if (fallbackCandidate == null) fallbackCandidate = ip
                        }
                    }
                }
            }
            wifiCandidate ?: privateCandidate ?: fallbackCandidate
        } catch (_: Exception) {
            null
        }
    }

    fun observeLanIpChanges(context: Context): Flow<String?> = callbackFlow {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        trySend(getLocalLanIpv4())
        if (cm == null) {
            awaitClose { }
            return@callbackFlow
        }

        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                trySend(getLocalLanIpv4())
            }

            override fun onLost(network: Network) {
                trySend(getLocalLanIpv4())
            }

            override fun onCapabilitiesChanged(
                network: Network,
                networkCapabilities: NetworkCapabilities,
            ) {
                trySend(getLocalLanIpv4())
            }

            override fun onLinkPropertiesChanged(
                network: Network,
                linkProperties: android.net.LinkProperties,
            ) {
                trySend(getLocalLanIpv4())
            }
        }

        val request = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .addTransportType(NetworkCapabilities.TRANSPORT_ETHERNET)
            .build()

        runCatching { cm.registerNetworkCallback(request, callback) }
        awaitClose {
            runCatching { cm.unregisterNetworkCallback(callback) }
        }
    }

    private fun isPrivateIpv4(ip: String): Boolean {
        val parts = ip.split('.').mapNotNull { it.toIntOrNull() }
        if (parts.size != 4) return false
        return parts[0] == 10 ||
            (parts[0] == 192 && parts[1] == 168) ||
            (parts[0] == 172 && parts[1] in 16..31)
    }

    fun formatBytes(bytes: Long): String {
        if (bytes < 1024L) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
        val mb = kb / 1024.0
        if (mb < 1024.0) return String.format(Locale.US, "%.1f MB", mb)
        val gb = mb / 1024.0
        return String.format(Locale.US, "%.2f GB", gb)
    }

    fun formatUptime(startedAtMillis: Long, nowMillis: Long): String {
        if (startedAtMillis <= 0L) return "00:00:00"
        val totalSeconds = ((nowMillis - startedAtMillis) / 1000L).coerceAtLeast(0L)
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return String.format(Locale.US, "%02d:%02d:%02d", hours, minutes, seconds)
    }
}
