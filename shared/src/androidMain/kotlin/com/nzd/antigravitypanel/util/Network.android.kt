package com.nzd.antigravitypanel.util

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.nzd.antigravitypanel.requireContext

actual fun isOnWifiNetwork(): Boolean {
    return runCatching {
        val manager = requireContext().getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return@runCatching false
        val network = manager.activeNetwork ?: return@runCatching false
        val caps = manager.getNetworkCapabilities(network) ?: return@runCatching false
        val online = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        val wifiOrEthernet = caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
        online && wifiOrEthernet
    }.getOrDefault(false)
}
