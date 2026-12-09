package mx.edu.uttt.rutitas.ui.components

import mx.edu.uttt.rutitas.data.SessionOwner
import java.io.File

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
    /** Se entrega a la pantalla junto con la sesión que inició la operación. */
    data class Deliver(val owner: SessionOwner, val tempPath: String?) : PhotoDecision

    /** No se entrega nada; [tempPath] es el temporal que hay que borrar, si existe. */
    data class Discard(val tempPath: String?, val reason: Reason) : PhotoDecision

    enum class Reason { CANCELLED, EMPTY, SESSION_CHANGED, NO_PENDING, KIND_MISMATCH }
}

/**
 * Liga cada captura o selección a la sesión que la inició (ANDROID-071.15).
 *
 * - Solo admite una operación pendiente a la vez.
 * - Al volver el resultado, se entrega únicamente si la sesión original sigue
 *   vigente (misma cuenta y misma generación); si no, se descarta y se indica
 *   qué temporal borrar.
 * - Si el estado pendiente se perdió (por ejemplo, el proceso murió), el
 *   resultado se descarta porque ya no se puede verificar su sesión.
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

    /** El lanzamiento falló: libera la operación y devuelve el temporal a borrar. */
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
        listOf(it.kind.name, it.owner.userId, it.owner.generation, it.tempPath ?: "")
    } ?: emptyList()

    companion object {
        /** Restaura el estado; si viene incompleto o alterado, queda sin operación pendiente. */
        fun restore(saved: List<Any>): PhotoRequestTracker {
            if (saved.size != 4) return PhotoRequestTracker()
            val kind = (saved[0] as? String)?.let { name ->
                PhotoSourceKind.entries.firstOrNull { it.name == name }
            }
            val userId = saved[1] as? Long
            val generation = saved[2] as? Long
            val path = (saved[3] as? String)?.takeIf { it.isNotEmpty() }
            if (kind == null || userId == null || generation == null) return PhotoRequestTracker()
            if (kind == PhotoSourceKind.CAMERA && path == null) return PhotoRequestTracker()
            return PhotoRequestTracker(PendingPhoto(kind, SessionOwner(userId, generation), path))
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
    fun isFree(): Boolean = holder == null
}

/** Limpieza de temporales de cámara (tmp_*.jpg) que quedaron huérfanos. */
internal object PhotoTempCleanup {
    const val STALE_MILLIS = 30L * 60L * 1000L

    /** Borra temporales con antigüedad mayor a [maxAgeMillis]; devuelve cuántos borró. */
    fun deleteStale(dir: File, nowMillis: Long, maxAgeMillis: Long): Int {
        val files = dir.listFiles() ?: return 0
        var deleted = 0
        files.filter { it.isFile && it.name.startsWith("tmp_") && it.name.endsWith(".jpg") }
            .filter { nowMillis - it.lastModified() >= maxAgeMillis }
            .forEach { if (it.delete()) deleted++ }
        return deleted
    }
}
