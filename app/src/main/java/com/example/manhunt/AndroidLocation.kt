package com.example.manhunt

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.SystemClock
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import androidx.core.os.CancellationSignal
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.withTimeoutOrNull

internal fun Location.ageMillis(): Long =
    (SystemClock.elapsedRealtimeNanos() - elapsedRealtimeNanos) / 1_000_000L

internal fun Location.isUsable(maxAge: Long, maxAccuracy: Float): Boolean =
    hasAccuracy() && accuracy in 0f..maxAccuracy &&
        ageMillis() in 0..maxAge && latitude in -90.0..90.0 && longitude in -180.0..180.0

internal fun Context.activeLocationProviders(manager: LocationManager): List<String> {
    if (!hasGameLocationPermission() || !LocationManagerCompat.isLocationEnabled(manager)) return emptyList()
    val fine = hasPreciseGameLocation()
    return manager.getProviders(true).filter {
        it == LocationManager.NETWORK_PROVIDER ||
            (fine && it == LocationManager.GPS_PROVIDER) ||
            (Build.VERSION.SDK_INT >= 31 && it == LocationManager.FUSED_PROVIDER)
    }
}

@SuppressLint("MissingPermission")
internal fun Context.recentLocation(maxAge: Long, maxAccuracy: Float): Location? {
    val manager = getSystemService(LocationManager::class.java)
    return activeLocationProviders(manager)
        .mapNotNull { provider ->
            try {
                manager.getLastKnownLocation(provider)?.takeIf { it.isUsable(maxAge, maxAccuracy) }
            } catch (_: IllegalArgumentException) {
                null
            } catch (_: SecurityException) {
                null
            }
        }
        .minByOrNull { it.accuracy }
}

@SuppressLint("MissingPermission")
internal suspend fun Context.requestLocation(timeoutMillis: Long, maxAccuracy: Float): Location? {
    val manager = getSystemService(LocationManager::class.java)
    val providers = activeLocationProviders(manager)
    if (providers.isEmpty()) return null
    recentLocation(10_000, maxAccuracy)?.let { return it }

    return withTimeoutOrNull(timeoutMillis) {
        callbackFlow {
            val signals = providers.map { provider ->
                CancellationSignal().also { signal ->
                    try {
                        LocationManagerCompat.getCurrentLocation(
                            manager, provider, signal, ContextCompat.getMainExecutor(this@requestLocation)
                        ) { fix ->
                            if (fix?.isUsable(20_000, maxAccuracy) == true) trySend(fix)
                        }
                    } catch (_: IllegalArgumentException) {
                        signal.cancel()
                    } catch (_: SecurityException) {
                        signal.cancel()
                    }
                }
            }
            awaitClose { signals.forEach(CancellationSignal::cancel) }
        }.firstOrNull()
    }
}
