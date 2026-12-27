package com.nearserver.app.core.util

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import java.net.Inet4Address
import java.net.NetworkInterface

/**
 * Helpers for finding the device's address on the local network.
 *
 * Crucially, when both Wi-Fi and mobile data are active the server must advertise the
 * **Wi-Fi** address — a cellular address (often 10.x via CGNAT) is unreachable from
 * other devices on the LAN.
 */
object NetworkUtils {

    // Interface names that belong to cellular / tethering-upstream links; never
    // advertise these for a LAN server.
    private val CELLULAR_PREFIXES = listOf("rmnet", "ccmni", "pdp", "rev_rmnet", "clat", "ppp")

    /**
     * Best LAN address to advertise: the Wi-Fi network's IPv4, then Ethernet's, then a
     * filtered interface scan (excluding cellular). Returns null if nothing suitable.
     */
    fun getLanIpAddress(context: Context): String? {
        transportIpv4(context, NetworkCapabilities.TRANSPORT_WIFI)?.let { return it }
        transportIpv4(context, NetworkCapabilities.TRANSPORT_ETHERNET)?.let { return it }
        return scanInterfacesIpv4()
    }

    /** True when the device currently has a Wi-Fi or Ethernet (LAN-capable) link. */
    fun isOnLan(context: Context): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return false
        return cm.allNetworks.any { network ->
            cm.getNetworkCapabilities(network)?.let { caps ->
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
            } == true
        }
    }

    /** IPv4 bound to the network that has the given [transport], or null. */
    private fun transportIpv4(context: Context, transport: Int): String? {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return null
        for (network in cm.allNetworks) {
            val caps = cm.getNetworkCapabilities(network) ?: continue
            if (!caps.hasTransport(transport)) continue
            val linkProps = cm.getLinkProperties(network) ?: continue
            linkProps.linkAddresses.forEach { linkAddress ->
                val addr = linkAddress.address
                if (addr is Inet4Address && !addr.isLoopbackAddress) {
                    return addr.hostAddress
                }
            }
        }
        return null
    }

    /** Fallback: enumerate interfaces, prefer wlan/eth, never return a cellular link. */
    private fun scanInterfacesIpv4(): String? {
        return try {
            val candidates = NetworkInterface.getNetworkInterfaces().asSequence()
                .filter { it.isUp && !it.isLoopback && !it.isVirtual }
                .filterNot { iface -> CELLULAR_PREFIXES.any { iface.name.startsWith(it) } }
                .flatMap { iface -> iface.inetAddresses.asSequence().map { iface.name to it } }
                .filter { (_, addr) -> addr is Inet4Address && addr.isSiteLocalAddress }
                .toList()

            // Prefer a Wi-Fi / Ethernet-looking interface if present.
            (candidates.firstOrNull { it.first.startsWith("wlan") || it.first.startsWith("eth") }
                ?: candidates.firstOrNull())
                ?.second?.hostAddress
        } catch (e: Exception) {
            null
        }
    }
}
