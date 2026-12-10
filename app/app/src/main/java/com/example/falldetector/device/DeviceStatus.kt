package com.example.falldetector.device

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import androidx.core.content.ContextCompat
import com.example.falldetector.alert.BatteryInfo
import com.example.falldetector.alert.NetworkInfo

/** Battery and network snapshots; null when the system service is unavailable. */
object DeviceStatus {

    fun battery(context: Context): BatteryInfo? = runCatching {
        val manager = ContextCompat.getSystemService(context, BatteryManager::class.java) ?: return null
        BatteryInfo(
            levelPercent = manager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY).takeIf { it in 0..100 },
            charging = manager.isCharging,
        )
    }.getOrNull()

    fun network(context: Context): NetworkInfo? = runCatching {
        val manager = ContextCompat.getSystemService(context, ConnectivityManager::class.java) ?: return null
        val caps = manager.activeNetwork?.let(manager::getNetworkCapabilities)
            ?: return NetworkInfo(connected = false, type = "none", validated = false)
        val type = when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "wifi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "cellular"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "ethernet"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "vpn"
            else -> "other"
        }
        NetworkInfo(
            connected = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET),
            type = type,
            validated = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED),
        )
    }.getOrNull()
}
