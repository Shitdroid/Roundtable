package com.shitdroid.roundtable

import java.net.Inet4Address
import java.net.NetworkInterface

object NetworkUtils {
    private val HOTSPOT_PREFIXES = listOf(
        "192.168.43.",
        "192.168.49.",
        "192.168.137.",
        "172.20.",
    )

    /**
     * Returns private IPv4 addresses of active, non-loopback interfaces.
     * Hotspot-style addresses are returned first, since they are the most
     * reliable way for guests to reach this phone.
     */
    fun localIpv4Addresses(): List<String> {
        val result = mutableListOf<String>()
        val interfaces = try {
            NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
        } catch (_: Exception) {
            emptyList()
        }
        for (networkInterface in interfaces) {
            try {
                if (!networkInterface.isUp || networkInterface.isLoopback) continue
                for (address in networkInterface.inetAddresses.toList()) {
                    if (address is Inet4Address && !address.isLoopbackAddress && address.isSiteLocalAddress) {
                        val host = address.hostAddress ?: continue
                        result += host
                    }
                }
            } catch (_: Exception) {
                // Skip interfaces that disappear while we enumerate them.
            }
        }
        val distinct = result.distinct()
        return distinct.sortedWith(compareByDescending<String> { isHotspotAddress(it) }
            .thenBy { it })
    }

    fun isHotspotAddress(address: String): Boolean =
        HOTSPOT_PREFIXES.any { address.startsWith(it) }
}
