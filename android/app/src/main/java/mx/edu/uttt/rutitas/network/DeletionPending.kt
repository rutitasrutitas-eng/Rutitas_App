package mx.edu.uttt.rutitas.network

import android.content.Context
import okhttp3.Interceptor
import okhttp3.Response
import java.io.IOException

/**
 * DELETE-001 V2, opcion A (solo laboratorio): marca de "eliminacion por confirmar".
 *
 * Guarda UNICAMENTE el identificador de la cuenta (no es un secreto). El JWT no se copia aqui:
 * sigue cifrado con Android Keystore en SecureTokenStore y expira en su vencimiento original.
 * La marca no se borra al cerrar sesion ni al vencer el JWT: el resultado sigue siendo incierto
 * hasta que Backend responda 204.
 */
interface DeletionPendingMarker {
    fun pendingAccount(): String?
    fun mark(accountId: String)
    /** Borra la marca solo si pertenece a esa cuenta. */
    fun clearIf(accountId: String)
}

/** Sin marca: comportamiento cuando la eliminacion esta deshabilitada. */
object NoDeletionPendingMarker : DeletionPendingMarker {
    override fun pendingAccount(): String? = null
    override fun mark(accountId: String) = Unit
    override fun clearIf(accountId: String) = Unit
}

class SharedPreferencesDeletionPendingMarker(context: Context) : DeletionPendingMarker {
    private val prefs = context.getSharedPreferences("rutitas_deletion_pending", Context.MODE_PRIVATE)

    @Synchronized
    override fun pendingAccount(): String? = prefs.getString(KEY, null)?.takeIf { it.isNotBlank() }

    @Synchronized
    override fun mark(accountId: String) {
        require(accountId.isNotBlank())
        prefs.edit().putString(KEY, accountId).commit()
    }

    @Synchronized
    override fun clearIf(accountId: String) {
        if (prefs.getString(KEY, null) == accountId) prefs.edit().remove(KEY).commit()
    }

    private companion object { const val KEY = "account_id" }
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
        val pending = marker.pendingAccount()
        if (pending == null || pending != currentAccount()) return chain.proceed(request)

        val path = request.url.encodedPath
        val confirmedDelete = request.method == "DELETE" && path.endsWith("/users/me") &&
            request.header(ACCOUNT_DELETION_CONFIRM_HEADER) == "true"
        val publicAuth = request.method == "POST" &&
            (path.endsWith("/auth/login") || path.endsWith("/auth/register"))

        if (!confirmedDelete && !publicAuth) throw DeletionPendingBlockedException()
        return chain.proceed(request)
    }
}
