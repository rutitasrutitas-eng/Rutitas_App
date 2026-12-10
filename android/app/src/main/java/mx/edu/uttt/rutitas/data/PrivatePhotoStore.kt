package mx.edu.uttt.rutitas.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.util.AtomicFile
import androidx.exifinterface.media.ExifInterface
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.max

/**
 * Guarda las fotos sensibles (credencial, documentos) SOLO en el almacenamiento privado de la app:
 *  - no aparecen en la galería ni las puede leer otra app,
 *  - se corrige la rotación y se eliminan los metadatos EXIF (ubicación GPS, modelo del teléfono),
 *  - se reducen a un tamaño razonable,
 *  - se pueden borrar individualmente o junto con la cuenta.
 */
@Singleton
class PrivatePhotoStore @Inject constructor(@ApplicationContext private val context: Context) {
    private companion object {
        val diskLock = Any()
        val validKey = Regex("[A-Za-z0-9_-]{1,100}")

        val profileKeyPattern = Regex("""^profile_(-?\d+)$""")
        val cameraTempName = Regex("""tmp_\d+\.jpg""")

        /** Turnos de escritura (ANDROID-071.15): la operación más reciente gana. */
        val writeTickets = java.util.concurrent.atomic.AtomicLong(0L)
        /** Protegido por diskLock: último turno guardado o borrado por llave. */
        val lastWriteTicket = mutableMapOf<String, Long>()
        val driverKeyPattern = Regex("""^user_(-?\d+)_[A-Za-z0-9_-]+$""")
    }
    private val dir: File get() = File(context.filesDir, "private_photos").apply { mkdirs() }

    private data class PhotoGuard(val version: Long, val blocked: Boolean)

    private fun guardFile(userId: Long): AtomicFile {
        val guardDir = File(context.filesDir, "photo_guards").apply { mkdirs() }
        return AtomicFile(File(guardDir, "guard_${userId}.state"))
    }

    private fun readGuard(userId: Long): PhotoGuard {
        val raw = try {
            guardFile(userId).openRead().bufferedReader().use { it.readText() }
        } catch (_: java.io.FileNotFoundException) {
            return PhotoGuard(0L, false)
        } catch (_: Exception) {
            return PhotoGuard(Long.MAX_VALUE, true)
        }

        val parts = raw.trim().split('|')
        val version = parts.firstOrNull()?.toLongOrNull()
        val blocked = when (parts.getOrNull(1)) {
            "true" -> true
            "false" -> false
            else -> null
        }

        return if (parts.size == 2 && version != null &&
            version >= 0L && blocked != null
        ) {
            PhotoGuard(version, blocked)
        } else {
            PhotoGuard(Long.MAX_VALUE, true)
        }
    }

    private fun writeGuard(userId: Long, state: PhotoGuard) {
        val atomic = guardFile(userId)
        var stream: FileOutputStream? = null

        try {
            stream = atomic.startWrite()
            stream.write(
                "${state.version}|${state.blocked}".toByteArray(Charsets.UTF_8)
            )
            atomic.finishWrite(stream)
            stream = null
        } catch (error: Exception) {
            if (stream != null) atomic.failWrite(stream)
            throw error
        }
    }

    /**
     * Borra un temporal de cámara (cache/photos/tmp_<número>.jpg) que no se va a guardar.
     * No toca archivos fuera de esa carpeta, con otro nombre, ni Uri del selector de fotos.
     */
    fun discardTemporary(source: Any) {
        if (source !is File) return
        try {
            val tempDir = File(context.cacheDir, "photos").canonicalFile
            val file = source.canonicalFile
            if (file.parentFile == tempDir && cameraTempName.matches(file.name)) file.delete()
        } catch (_: java.io.IOException) {
            // Sin ruta verificable no se borra nada.
        }
    }

    /** Turno para una operación de guardado; tomarlo al iniciar la operación. */
    fun newWriteTicket(): Long = writeTickets.incrementAndGet()

    fun accountPhotoVersion(userId: Long): Long = synchronized(diskLock) {
        readGuard(userId).version
    }

    fun save(
        key: String,
        source: Any,
        expectedVersion: Long,
        ticket: Long? = null
    ): File? = synchronized(diskLock) {
        if (!validKey.matches(key)) return@synchronized null
        // Una operación más antigua nunca sobrescribe una foto guardada o borrada después.
        val myTicket = ticket ?: writeTickets.incrementAndGet()
        if ((lastWriteTicket[key] ?: 0L) > myTicket) return@synchronized null
        val ownerId = profileKeyPattern.matchEntire(key)?.groupValues?.get(1)?.toLongOrNull()
            ?: driverKeyPattern.matchEntire(key)?.groupValues?.get(1)?.toLongOrNull()
        if (ownerId != null) {
            val guard = readGuard(ownerId)
            if (guard.blocked || expectedVersion != guard.version) {
                return@synchronized null
            }
        }

        val bitmap = try {
            decode(source)
        } catch (e: Exception) {
            null
        } ?: return null

        val dest = File(dir, "$key.jpg")
        val atomic = AtomicFile(dest)

        var stream: FileOutputStream? = null

        try {
            stream = atomic.startWrite()

            val compressed = bitmap.compress(
                Bitmap.CompressFormat.JPEG, 85, stream
            )

            if (!compressed) {
                throw java.io.IOException("No se pudo comprimir la imagen.")
            }

            atomic.finishWrite(stream)
            stream = null
            lastWriteTicket[key] = myTicket

            if (source is File &&
                source.canonicalPath != dest.canonicalPath) {
                source.delete()
            }

            dest
        } catch (e: Exception) {
            if (stream != null) {
                atomic.failWrite(stream)
            }
            null
        } finally {
            bitmap.recycle()
        }
    }

    /** Bloquea nuevas fotos y elimina los archivos del usuario bajo diskLock. */
    fun blockAccountPhotos(userId: Long) = synchronized(diskLock) {
        val current = readGuard(userId)
        check(current.version < Long.MAX_VALUE - 1L) {
            "Version de fotos no disponible."
        }
        writeGuard(userId, PhotoGuard(current.version + 1L, true))
        deleteAtomic(File(dir, "profile_${userId}.jpg"))
        deleteForUser(userId)
    }

    /** Recuperacion explicita de una cuenta DEMO. */
    fun unblockAccountPhotos(userId: Long) = synchronized(diskLock) {
        val current = readGuard(userId)
        check(current.version != Long.MAX_VALUE) {
            "Estado de fotos no disponible."
        }
        writeGuard(userId, current.copy(blocked = false))
    }

    fun fileFor(key: String): File? = synchronized(diskLock) {
        if (!validKey.matches(key)) return@synchronized null
        val ownerId = profileKeyPattern.matchEntire(key)
            ?.groupValues?.get(1)?.toLongOrNull()
            ?: driverKeyPattern.matchEntire(key)
                ?.groupValues?.get(1)?.toLongOrNull()
        if (ownerId != null && readGuard(ownerId).blocked) {
            return@synchronized null
        }
        File(dir, "$key.jpg").takeIf { it.isFile }
    }

    fun delete(key: String) = synchronized(diskLock) {
        if (validKey.matches(key)) {
            deleteAtomic(File(dir, "$key.jpg"))
            // Un guardado iniciado antes del borrado no debe recrear la foto.
            lastWriteTicket[key] = writeTickets.incrementAndGet()
        }
    }

    /** Solo fotos de conductor con nombre perteneciente al usuario. La foto de perfil se gestiona aparte. */
    fun deleteForUser(userId: Long) = synchronized(diskLock) {
        val prefix = "user_${userId}_"
        val allowed = Regex(
            """^${Regex.escape(prefix)}[A-Za-z0-9_-]+\.jpg(?:\.new|\.bak)?$"""
        )

        dir.listFiles()
            ?.asSequence()
            ?.filter { it.isFile && allowed.matches(it.name) }
            ?.map { file ->
                file.name
                    .removeSuffix(".new")
                    .removeSuffix(".bak")
            }
            ?.distinct()
            ?.forEach { baseName ->
                deleteAtomic(File(dir, baseName))
            }
    }

    /** Exclusivamente para reinicialización explícita de datos de prueba; NO usar en baja de cuenta. */
    fun deleteAll() = synchronized(diskLock) {
        dir.listFiles()?.forEach { it.delete() }
    }

    /**
     * android.util.AtomicFile.delete() solo borra el archivo y su .bak antes de Android 11;
     * desde Android 11 tambien borra el .new. Se borran los tres en todas las versiones
     * para que una baja o un cambio de cuenta no deje copias temporales de fotos
     * (hallazgo en Huawei STK-LX3, Android 10).
     */
    private fun deleteAtomic(base: File) {
        AtomicFile(base).delete()
        File(base.path + ".new").delete()
        File(base.path + ".bak").delete()
    }

    private fun open(source: Any): InputStream? = when (source) {
        is File -> source.inputStream()
        is Uri -> context.contentResolver.openInputStream(source)
        else -> null
    }

    private fun decode(source: Any): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        open(source)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / sample > 2000) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        val bmp = open(source)?.use { BitmapFactory.decodeStream(it, null, opts) } ?: return null
        val orientation = try {
            open(source)?.use { ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL) }
                ?: ExifInterface.ORIENTATION_NORMAL
        } catch (e: Exception) { ExifInterface.ORIENTATION_NORMAL }
        val m = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> m.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> m.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> m.postRotate(270f)
        }
        return if (m.isIdentity) bmp else Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
    }
}
