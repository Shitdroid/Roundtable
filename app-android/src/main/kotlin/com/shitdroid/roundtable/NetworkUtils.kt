package com.shitdroid.roundtable

import java.net.Inet4Address
import java.net.NetworkInterface

object NetworkUtils {
    /**
     * Returns private IPv4 addresses of active, non-loopback interfaces.
     * Addresses are sorted for stable display; no interface type is preferred.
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
        return result.distinct().sorted()
    }
}
