package com.powerboot.app.core

import java.net.Inet4Address
import java.net.NetworkInterface

/** IPv4 addresses a PC on the same Wi-Fi/hotspot can use to reach the phone. */
object BootNetworkAddresses {
    fun localIpv4Addresses(): List<String> {
        val addresses = LinkedHashSet<String>()
        runCatching {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return@runCatching
            for (networkInterface in interfaces) {
                if (!networkInterface.isUp) continue
                val name = networkInterface.name.lowercase()
                if (name == "lo" || name.startsWith("rmnet") || name.startsWith("ccmni") ||
                    name.startsWith("tun") || name.startsWith("dummy")
                ) {
                    continue
                }
                for (address in networkInterface.inetAddresses) {
                    if (address is Inet4Address && !address.isLoopbackAddress &&
                        !address.isLinkLocalAddress && !address.isMulticastAddress
                    ) {
                        address.hostAddress?.let { addresses += it }
                    }
                }
            }
        }
        return addresses.toList()
    }
}
