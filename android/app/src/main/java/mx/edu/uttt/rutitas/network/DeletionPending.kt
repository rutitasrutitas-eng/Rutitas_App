package mx.edu.uttt.rutitas.network

import android.content.Context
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
    fun mark(accountId: String)
    /** Borra la marca solo si pertenece a esa cuenta. */
    fun clearIf(accountId: String)
}

/** Sin marca: comportamiento cuando la eliminacion esta deshabilitada. */
object NoDeletionPendingMarker : DeletionPendingMarker {
    override fun isPending(accountId: String): Boolean = false
    override fun mark(accountId: String) = Unit
    override fun clearIf(accountId: String) = Unit
}

/** Huella no reversible del identificador de cuenta (hex de SHA-256 con prefijo de dominio). */
internal fun hashAccountForPendingMarker(accountId: String): String =
    MessageDigest.getInstance("SHA-256")
        .digest("rutitas-delete-pending-v1:$accountId".toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it.toInt() and 0xff) }

class SharedPreferencesDeletionPendingMarker(context: Context) : DeletionPendingMarker {
    private val prefs = context.getSharedPreferences("rutitas_deletion_pending", Context.MODE_PRIVATE)

    @Synchronized
    override fun isPending(accountId: String): Boolean =
        accountId.isNotBlank() && prefs.getString(KEY, null) == hashAccountForPendingMarker(accountId)

    @Synchronized
    override fun mark(accountId: String) {
        require(accountId.isNotBlank())
        val hashed = hashAccountForPendingMarker(accountId)
        prefs.edit().putString(KEY, hashed).commit()
    }

    @Synchronized
    override fun clearIf(accountId: String) {
        if (isPending(accountId)) prefs.edit().remove(KEY).commit()
    }

    private companion object { const val KEY = "account_digest" }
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
