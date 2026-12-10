package mx.edu.uttt.rutitas.location

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.withTimeoutOrNull
import mx.edu.uttt.rutitas.network.MapsCoordinateDto

enum class LocationPermission { NONE, APPROXIMATE, PRECISE }

data class LocationFix(
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Float?,
    val ageMillis: Long,
    /** El sistema indica que la lectura viene de una app o emulador de ubicacion. */
    val simulated: Boolean
)

interface LocationSource {
    fun permission(): LocationPermission
    fun isEnabled(): Boolean

    /** Lecturas nuevas mientras se recolecta; termina si no hay proveedor utilizable. */
    fun fixes(permission: LocationPermission): Flow<LocationFix>
}

sealed interface DeviceLocationResult {
    data class Available(
        val position: MapsCoordinateDto,
        val accuracyMeters: Float?,
        val permission: LocationPermission,
        val simulated: Boolean
    ) : DeviceLocationResult

    object PermissionRequired : DeviceLocationResult
    object LocationDisabled : DeviceLocationResult
    object TimedOut : DeviceLocationResult
    object Unavailable : DeviceLocationResult
}

/**
 * Obtiene una sola ubicacion actual cuando la persona la solicita.
 * No usa segundo plano, no la guarda, no la envia y no la sustituye por una zona DEMO.
 */
class DeviceLocationProvider(
    private val source: LocationSource,
    private val timeoutMillis: Long = 15_000L,
    private val maxAgeMillis: Long = 60_000L
) {
    suspend fun current(): DeviceLocationResult {
        val permission = source.permission()
        if (permission == LocationPermission.NONE) {
            return DeviceLocationResult.PermissionRequired
        }
        if (!source.isEnabled()) return DeviceLocationResult.LocationDisabled

        return try {
            withTimeoutOrNull(timeoutMillis) {
                val fix = source.fixes(permission).firstOrNull(::isUsable)
                if (fix == null) {
                    DeviceLocationResult.Unavailable
                } else {
                    DeviceLocationResult.Available(
                        position = MapsCoordinateDto(fix.latitude, fix.longitude),
                        accuracyMeters = fix.accuracyMeters,
                        permission = permission,
                        simulated = fix.simulated
                    )
                }
            } ?: DeviceLocationResult.TimedOut
        } catch (_: SecurityException) {
            // El permiso puede retirarse entre la comprobacion y la lectura.
            DeviceLocationResult.PermissionRequired
        }
    }

    private fun isUsable(fix: LocationFix): Boolean =
        fix.ageMillis in 0L..maxAgeMillis &&
            fix.latitude.isFinite() && fix.latitude in -90.0..90.0 &&
            fix.longitude.isFinite() && fix.longitude in -180.0..180.0
}
