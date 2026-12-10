package com.example.falldetector.device

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.CancellationSignal
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import com.example.falldetector.alert.LocationInfo
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/**
 * One-shot location lookup at the moment of a fall. Never tracks continuously.
 * Returns [LocationInfo.Unavailable] (with a reason) instead of throwing.
 */
class LocationProvider(
    private val context: Context,
    private val consentStore: ConsentStore,
    private val currentFixTimeoutMs: Long = 10_000,
) {

    fun hasPermission(): Boolean =
        granted(Manifest.permission.ACCESS_FINE_LOCATION) || granted(Manifest.permission.ACCESS_COARSE_LOCATION)

    /** True only when the user opted in AND the OS permission is granted. */
    fun isSharingEnabled(): Boolean = consentStore.locationConsent && hasPermission()

    @SuppressLint("MissingPermission") // Checked by hasPermission(); SecurityException also handled.
    suspend fun locate(): LocationInfo {
        if (!consentStore.locationConsent) return LocationInfo.Unavailable(LocationInfo.Reason.NO_CONSENT)
        if (!hasPermission()) return LocationInfo.Unavailable(LocationInfo.Reason.PERMISSION_DENIED)
        val manager = ContextCompat.getSystemService(context, LocationManager::class.java)
            ?: return LocationInfo.Unavailable(LocationInfo.Reason.ERROR)

        return try {
            val enabled = LocationManagerCompat.isLocationEnabled(manager)
            val current = if (enabled) {
                currentProvider(manager)?.let { provider ->
                    withTimeoutOrNull(currentFixTimeoutMs) { currentLocation(manager, provider) }
                }
            } else {
                null
            }
            current?.toInfo(LocationInfo.Source.CURRENT)
                ?: lastKnown(manager)?.toInfo(LocationInfo.Source.LAST_KNOWN)
                ?: LocationInfo.Unavailable(
                    if (enabled) LocationInfo.Reason.NO_FIX else LocationInfo.Reason.LOCATION_DISABLED,
                )
        } catch (e: SecurityException) {
            LocationInfo.Unavailable(LocationInfo.Reason.PERMISSION_DENIED)
        } catch (e: Exception) {
            LocationInfo.Unavailable(LocationInfo.Reason.ERROR)
        }
    }

    private fun currentProvider(manager: LocationManager): String? {
        val candidates = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) add(LocationManager.FUSED_PROVIDER)
            if (granted(Manifest.permission.ACCESS_FINE_LOCATION)) add(LocationManager.GPS_PROVIDER)
            add(LocationManager.NETWORK_PROVIDER)
        }
        return candidates.firstOrNull { provider ->
            runCatching { manager.isProviderEnabled(provider) }.getOrDefault(false)
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun currentLocation(manager: LocationManager, provider: String): Location? =
        suspendCancellableCoroutine { cont ->
            val signal = CancellationSignal()
            cont.invokeOnCancellation { signal.cancel() }
            LocationManagerCompat.getCurrentLocation(
                manager,
                provider,
                signal,
                ContextCompat.getMainExecutor(context),
            ) { location -> if (cont.isActive) cont.resume(location) }
        }

    @SuppressLint("MissingPermission")
    private fun lastKnown(manager: LocationManager): Location? =
        runCatching { manager.allProviders }.getOrDefault(emptyList())
            .mapNotNull { runCatching { manager.getLastKnownLocation(it) }.getOrNull() }
            .maxByOrNull { it.time }

    private fun Location.toInfo(source: LocationInfo.Source) = LocationInfo.Available(
        latitude = latitude,
        longitude = longitude,
        accuracyM = if (hasAccuracy()) accuracy else null,
        fixTimeMs = time,
        provider = provider,
        source = source,
    )

    private fun granted(permission: String) =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
}
