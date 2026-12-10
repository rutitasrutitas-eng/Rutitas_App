package mx.edu.uttt.rutitas.network

import java.io.File
import java.io.IOException

/**
 * DELETE-ANDROID-OBS-01: limpieza local acotada a la cuenta Backend eliminada.
 *
 * Inventario de datos locales de una cuenta Backend en este dispositivo:
 * - token y sesion: los limpia AccountDeletionRepository solo si la sesion sigue siendo la misma;
 * - intencion de reserva pendiente: se borra solo si pertenece a esa cuenta (clearIfOwnedBy);
 * - temporales de camara (cache/photos/tmp_<numero>.jpg): se borran solo si ya no hay
 *   otra sesion activa, porque podrian pertenecer a la cuenta que entro despues;
 * - foto de perfil Backend: vive en el servidor y en memoria (bytes del ViewModel), no en disco.
 *
 * Ya NO se vacia todo context.cacheDir: ahi tambien viven la cache de imagenes de Coil y
 * archivos que no son de la cuenta. Las fotos privadas de files/private_photos pertenecen a
 * cuentas locales (DEMO/Room) con su propio bloqueo por usuario y nunca se tocan aqui.
 */
class BackendAccountLocalDataCleaner(
    private val photoTempDir: File,
    private val clearBookingIntent: (accountId: String) -> Boolean,
    private val anotherSessionActive: () -> Boolean
) : LocalAccountDataCleaner {

    data class Report(
        val bookingIntentCleared: Boolean,
        val cameraTempsDeleted: Int,
        val cameraTempsSkippedForActiveSession: Boolean
    )

    override fun clearAccountData(accountId: String) {
        clean(accountId)
    }

    fun clean(accountId: String): Report {
        if (accountId.isBlank()) return Report(false, 0, false)

        val bookingCleared = runCatching { clearBookingIntent(accountId) }.getOrDefault(false)

        if (anotherSessionActive()) {
            return Report(bookingCleared, 0, cameraTempsSkippedForActiveSession = true)
        }
        return Report(bookingCleared, deleteCameraTemps(), cameraTempsSkippedForActiveSession = false)
    }

    private fun deleteCameraTemps(): Int {
        val dir = try {
            photoTempDir.canonicalFile
        } catch (_: IOException) {
            return 0
        }
        var deleted = 0
        dir.listFiles()?.forEach { file ->
            val canonical = try {
                file.canonicalFile
            } catch (_: IOException) {
                return@forEach
            }
            if (canonical.parentFile == dir && canonical.isFile &&
                CAMERA_TEMP.matches(canonical.name) && canonical.delete()
            ) {
                deleted++
            }
        }
        return deleted
    }

    private companion object {
        val CAMERA_TEMP = Regex("""tmp_\d+\.jpg""")
    }
}
