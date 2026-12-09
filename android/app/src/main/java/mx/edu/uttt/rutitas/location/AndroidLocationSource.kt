package mx.edu.uttt.rutitas.location

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.Looper
import android.os.SystemClock
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

/** Lecturas de LocationManager, sin dependencias adicionales. */
class AndroidLocationSource(context: Context) : LocationSource {

    private val appContext = context.applicationContext
    private val manager =
        appContext.getSystemService(Context.LOCATION_SERVICE) as? LocationManager

    override fun permission(): LocationPermission = when {
        granted(Manifest.permission.ACCESS_FINE_LOCATION) -> LocationPermission.PRECISE
        granted(Manifest.permission.ACCESS_COARSE_LOCATION) -> LocationPermission.APPROXIMATE
        else -> LocationPermission.NONE
    }

    override fun isEnabled(): Boolean =
        manager?.let(LocationManagerCompat::isLocationEnabled) ?: false

    // DeviceLocationProvider comprueba el permiso y controla SecurityException.
    @SuppressLint("MissingPermission")
    override fun fixes(permission: LocationPermission): Flow<LocationFix> = callbackFlow {
        val locationManager = manager
        val providers = locationManager?.let { usableProviders(it, permission) }.orEmpty()
        if (locationManager == null || providers.isEmpty()) {
            close()
            return@callbackFlow
        }

        val listener = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                trySend(location.toFix())
            }

            // Obligatorios en API 26 a 29, donde no tienen implementacion por defecto.
            override fun onProviderEnabled(provider: String) = Unit
            override fun onProviderDisabled(provider: String) = Unit

            @Deprecated("Android ya no lo invoca desde API 29")
            override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
        }

        try {
            providers.forEach {
                locationManager.requestLocationUpdates(
                    it, 0L, 0f, listener, Looper.getMainLooper()
                )
            }
        } catch (e: SecurityException) {
            locationManager.removeUpdates(listener)
            throw e
        }

        awaitClose { locationManager.removeUpdates(listener) }
    }

    private fun usableProviders(
        locationManager: LocationManager,
        permission: LocationPermission
    ): List<String> {
        val candidates = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                add(LocationManager.FUSED_PROVIDER)
            }
            // Antes de Android 12, GPS exige el permiso preciso.
            if (permission == LocationPermission.PRECISE ||
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
            ) {
                add(LocationManager.GPS_PROVIDER)
            }
            add(LocationManager.NETWORK_PROVIDER)
        }
        return candidates.filter {
            it in locationManager.allProviders && locationManager.isProviderEnabled(it)
        }
    }

    private fun granted(permission: String): Boolean =
        ContextCompat.checkSelfPermission(appContext, permission) ==
            PackageManager.PERMISSION_GRANTED

    private fun Location.toFix(): LocationFix = LocationFix(
        latitude = latitude,
        longitude = longitude,
        accuracyMeters = if (hasAccuracy()) accuracy else null,
        ageMillis = ((SystemClock.elapsedRealtimeNanos() - elapsedRealtimeNanos) / 1_000_000L)
            .coerceAtLeast(0L),
        simulated = isSimulated()
    )

    @Suppress("DEPRECATION")
    private fun Location.isSimulated(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) isMock else isFromMockProvider
}
