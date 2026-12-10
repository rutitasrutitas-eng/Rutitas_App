package mx.edu.uttt.rutitas.ui.components

import mx.edu.uttt.rutitas.data.SessionOwner
import java.io.File
import java.io.IOException

/** Origen de la foto: cámara del sistema o selector de fotos. */
enum class PhotoSourceKind { CAMERA, PICKER }

/** Operación pendiente: quién la inició y, para la cámara, el archivo temporal. */
data class PendingPhoto(
    val kind: PhotoSourceKind,
    val owner: SessionOwner,
    val tempPath: String?
)

/** Qué hacer con el resultado que regresa de la cámara o del selector. */
sealed interface PhotoDecision {
    /** Si la decisión cerró la operación pendiente de esta pantalla (y su candado). */
    val consumedPending: Boolean

    /** Se entrega a la pantalla junto con la sesión que inició la operación. */
    data class Deliver(val owner: SessionOwner, val tempPath: String?) : PhotoDecision {
        override val consumedPending: Boolean get() = true
    }

    /** No se entrega nada; [tempPath] es el temporal que hay que borrar, si existe. */
    data class Discard(val tempPath: String?, val reason: Reason) : PhotoDecision {
        override val consumedPending: Boolean
            get() = reason != Reason.NO_PENDING && reason != Reason.KIND_MISMATCH
    }

    enum class Reason { CANCELLED, EMPTY, SESSION_CHANGED, NO_PENDING, KIND_MISMATCH }
}

/**
 * Liga cada captura o selección a la sesión que la inició (ANDROID-071.15).
 *
 * - Solo admite una operación pendiente a la vez.
 * - El resultado se entrega únicamente si la sesión original sigue vigente:
 *   misma cuenta, misma generación y misma instancia de proceso.
 * - Si el estado pendiente se perdió o no se puede verificar, se descarta.
 * - Un resultado de otro tipo o sin operación pendiente no toca la operación
 *   en curso ni su candado.
 *
 * No depende de Android, para probarlo en la JVM.
 */
class PhotoRequestTracker(initial: PendingPhoto? = null) {

    var pending: PendingPhoto? = initial
        private set

    /** Registra el inicio; falla si ya hay una operación o no hay sesión. */
    fun begin(kind: PhotoSourceKind, owner: SessionOwner?, tempPath: String?): Boolean {
        if (pending != null || owner == null) return false
        pending = PendingPhoto(kind, owner, tempPath)
        return true
    }

    /** El lanzamiento falló o no se pudo verificar: libera y devuelve el temporal a borrar. */
    fun abort(): String? {
        val path = pending?.tempPath
        pending = null
        return path
    }

    fun complete(
        kind: PhotoSourceKind,
        delivered: Boolean,
        nonEmpty: Boolean,
        isCurrent: (SessionOwner) -> Boolean
    ): PhotoDecision {
        val current = pending ?: return PhotoDecision.Discard(null, PhotoDecision.Reason.NO_PENDING)
        if (current.kind != kind) {
            return PhotoDecision.Discard(null, PhotoDecision.Reason.KIND_MISMATCH)
        }
        pending = null
        return when {
            !delivered -> PhotoDecision.Discard(current.tempPath, PhotoDecision.Reason.CANCELLED)
            !nonEmpty -> PhotoDecision.Discard(current.tempPath, PhotoDecision.Reason.EMPTY)
            !isCurrent(current.owner) ->
                PhotoDecision.Discard(current.tempPath, PhotoDecision.Reason.SESSION_CHANGED)
            else -> PhotoDecision.Deliver(current.owner, current.tempPath)
        }
    }

    /** Estado para guardar al recrear la Activity (solo tipos simples). */
    fun snapshot(): List<Any> = pending?.let {
        listOf(it.kind.name, it.owner.userId, it.owner.generation, it.owner.instanceId, it.tempPath ?: "")
    } ?: emptyList()

    companion object {
        /**
         * Restaura el estado. Si viene incompleto, alterado o con un temporal que no
         * pertenece a [tempDir], queda sin operación pendiente y el resultado se descartará.
         */
        fun restore(saved: List<Any>, tempDir: File): PhotoRequestTracker {
            if (saved.size != 5) return PhotoRequestTracker()
            val kind = (saved[0] as? String)?.let { name ->
                PhotoSourceKind.entries.firstOrNull { it.name == name }
            }
            val userId = saved[1] as? Long
            val generation = saved[2] as? Long
            val instanceId = (saved[3] as? String)?.takeIf { it.isNotBlank() }
            val path = (saved[4] as? String)?.takeIf { it.isNotEmpty() }
            if (kind == null || userId == null || generation == null || instanceId == null) {
                return PhotoRequestTracker()
            }
            when (kind) {
                PhotoSourceKind.CAMERA ->
                    if (path == null || !PhotoTempFiles.isCameraTemp(path, tempDir)) return PhotoRequestTracker()
                PhotoSourceKind.PICKER -> if (path != null) return PhotoRequestTracker()
            }
            return PhotoRequestTracker(
                PendingPhoto(kind, SessionOwner(userId, generation, instanceId), path)
            )
        }
    }
}

/** Una sola captura o selección a la vez en toda la app. */
internal object PhotoLaunchLock {
    private var holder: Any? = null

    @Synchronized
    fun tryAcquire(token: Any): Boolean {
        if (holder != null && holder !== token) return false
        holder = token
        return true
    }

    @Synchronized
    fun release(token: Any) {
        if (holder === token) holder = null
    }

    @Synchronized
    fun isHeldBy(token: Any): Boolean = holder === token
}

/** Temporales de cámara: solo cache/photos/tmp_<número>.jpg se consideran propios. */
internal object PhotoTempFiles {
    /** Antigüedad mínima para limpiar huérfanos sin tocar guardados en curso. */
    const val STALE_MILLIS = 30L * 60L * 1000L

    private val name = Regex("tmp_\\d+\\.jpg")

    fun newName(nanoTime: Long): String = "tmp_${nanoTime}.jpg"

    fun isCameraTemp(path: String, tempDir: File): Boolean = try {
        val file = File(path).canonicalFile
        file.parentFile == tempDir.canonicalFile && name.matches(file.name)
    } catch (_: IOException) {
        false
    }

    /** Borra [path] solo si es un temporal propio; nunca otros archivos. */
    fun deleteIfCameraTemp(path: String?, tempDir: File): Boolean =
        path != null && isCameraTemp(path, tempDir) && File(path).delete()

    /** Borra temporales propios con antigüedad mayor a [maxAgeMillis]. */
    fun deleteStale(tempDir: File, nowMillis: Long, maxAgeMillis: Long = STALE_MILLIS): Int {
        require(maxAgeMillis >= STALE_MILLIS) { "La limpieza no puede tocar temporales recientes" }
        val files = tempDir.listFiles() ?: return 0
        return files.count { f ->
            f.isFile && isCameraTemp(f.path, tempDir) &&
                nowMillis - f.lastModified() >= maxAgeMillis && f.delete()
        }
    }
}
