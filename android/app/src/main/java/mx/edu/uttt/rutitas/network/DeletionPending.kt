package mx.edu.uttt.rutitas.network

import android.content.Context
import android.content.SharedPreferences
import okhttp3.Interceptor
import okhttp3.Response
import java.io.IOException
import java.security.MessageDigest

/**
 * DELETE-001 V2, opcion A (solo laboratorio): marca de "eliminacion por confirmar".
 *
 * No guarda el identificador de la cuenta en texto claro: solo una huella SHA-256 con un prefijo de la app
 * (CodeQL java/android/cleartext-storage-shared-prefs). Con la huella se puede saber si la cuenta ACTUAL tiene
 * una eliminacion pendiente, pero no de que cuenta se trata. El JWT tampoco se copia aqui: sigue cifrado con
 * Android Keystore en SecureTokenStore y expira en su vencimiento original. La marca no se borra al cerrar
 * sesion ni al vencer el JWT: el resultado sigue siendo incierto hasta que Backend responda 204.
 */
interface DeletionPendingMarker {
    fun isPending(accountId: String): Boolean
    /** Marca la cuenta. Devuelve false si no se pudo guardar en disco (la marca se conserva en memoria). */
    fun mark(accountId: String): Boolean
    /** Borra la marca SOLO de esa cuenta. Devuelve false si no se pudo borrar (la cuenta sigue bloqueada). */
    fun clearIf(accountId: String): Boolean
}

/** Sin marca: comportamiento cuando la eliminacion esta deshabilitada. */
object NoDeletionPendingMarker : DeletionPendingMarker {
    override fun isPending(accountId: String): Boolean = false
    override fun mark(accountId: String): Boolean = true
    override fun clearIf(accountId: String): Boolean = true
}

/** Huella no reversible del identificador de cuenta (hex de SHA-256 con prefijo de dominio). */
internal fun hashAccountForPendingMarker(accountId: String): String =
    MessageDigest.getInstance("SHA-256")
        .digest("rutitas-delete-pending-v1:$accountId".toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it.toInt() and 0xff) }

/**
 * Una marca INDEPENDIENTE por cuenta (clave "pending_<huella>"), para que la marca de una cuenta B nunca
 * sobrescriba ni borre la de una cuenta A. Solo huellas: sin identificadores ni JWT en texto claro.
 *
 * Fail-closed:
 * - Si no se puede guardar la marca, se conserva en memoria y la cuenta queda bloqueada en este proceso.
 * - Si no se puede leer, la cuenta se trata como pendiente (bloqueada).
 * - Si no se puede borrar, la cuenta sigue bloqueada.
 * La marca unica de la version anterior ("account_digest") se migra al formato por cuenta.
 */
class SharedPreferencesDeletionPendingMarker(private val prefs: SharedPreferences) : DeletionPendingMarker {

    constructor(context: Context) : this(context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE))

    /** Marcas que no se pudieron guardar en disco: siguen bloqueando en memoria. */
    private val unsaved = mutableSetOf<String>()

    init { migrateLegacySingleMarker() }

    @Synchronized
    override fun isPending(accountId: String): Boolean {
        if (accountId.isBlank()) return false
        val key = keyFor(hashAccountForPendingMarker(accountId))
        if (key in unsaved) return true
        return try { prefs.getBoolean(key, false) } catch (_: RuntimeException) { true }
    }

    @Synchronized
    override fun mark(accountId: String): Boolean {
        require(accountId.isNotBlank())
        val key = keyFor(hashAccountForPendingMarker(accountId))
        val saved = try { prefs.edit().putBoolean(key, true).commit() } catch (_: RuntimeException) { false }
        if (saved) unsaved.remove(key) else unsaved.add(key)
        return saved
    }

    @Synchronized
    override fun clearIf(accountId: String): Boolean {
        if (accountId.isBlank()) return true
        val key = keyFor(hashAccountForPendingMarker(accountId))
        val stored = try { prefs.contains(key) } catch (_: RuntimeException) { true }
        val removed = !stored || (try { prefs.edit().remove(key).commit() } catch (_: RuntimeException) { false })
        if (removed) unsaved.remove(key)
        return removed
    }

    private fun migrateLegacySingleMarker() {
        val legacy = try { prefs.getString(LEGACY_KEY, null) } catch (_: RuntimeException) { null } ?: return
        if (!HEX64.matches(legacy)) return
        val key = keyFor(legacy)
        val saved = try { prefs.edit().putBoolean(key, true).remove(LEGACY_KEY).commit() } catch (_: RuntimeException) { false }
        if (!saved) unsaved.add(key)
    }

    private fun keyFor(digest: String) = KEY_PREFIX + digest

    internal companion object {
        const val PREFS_NAME = "rutitas_deletion_pending"
        const val KEY_PREFIX = "pending_"
        const val LEGACY_KEY = "account_digest"
        private val HEX64 = Regex("^[0-9a-f]{64}$")
    }
}

/** La solicitud no salio del dispositivo: hay una eliminacion de cuenta por confirmar. */
class DeletionPendingBlockedException :
    IOException("Funciones pausadas mientras se confirma la eliminación de tu cuenta.")

/**
 * Mientras la cuenta ACTUAL tenga una eliminacion por confirmar, solo deja salir:
 * - el DELETE /users/me con X-Confirm-Account-Deletion: true (reintento manual), y
 * - POST /auth/login y /auth/register (no autenticados).
 * Todo lo demas se bloquea antes de llegar a la red. Otra cuenta no se ve afectada.
 */
class DeletionPendingGuardInterceptor(
    private val marker: DeletionPendingMarker,
    private val currentAccount: () -> String?
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val account = currentAccount()
        if (account == null || !marker.isPending(account)) return chain.proceed(request)

        val path = request.url.encodedPath
        val confirmedDelete = request.method == "DELETE" && path.endsWith("/users/me") &&
            request.header(ACCOUNT_DELETION_CONFIRM_HEADER) == "true"
        val publicAuth = request.method == "POST" &&
            (path.endsWith("/auth/login") || path.endsWith("/auth/register"))

        if (!confirmedDelete && !publicAuth) throw DeletionPendingBlockedException()
        return chain.proceed(request)
    }
}
