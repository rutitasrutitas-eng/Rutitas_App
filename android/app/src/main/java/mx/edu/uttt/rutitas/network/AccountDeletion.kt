package mx.edu.uttt.rutitas.network

import mx.edu.uttt.rutitas.data.BackendSessionBinding
import mx.edu.uttt.rutitas.data.BackendSessionState
import mx.edu.uttt.rutitas.data.SecureTokenStore
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.DELETE
import retrofit2.http.Header
import retrofit2.http.Tag
import java.io.IOException

/**
 * DELETE-001 V2: eliminacion inmediata y definitiva de cuenta (OpenAPI v0.5.2, DEC-DELETE-002).
 *
 * Sustituye al contrato 0.4 (eliminacion programada con 7 dias de gracia y recuperacion),
 * que queda retirado: no existe periodo de gracia, recuperacion ni cancelacion.
 *
 * Reglas que Android respeta:
 * - Solo se envia la solicitud despues de la confirmacion explicita del usuario
 *   (encabezado X-Confirm-Account-Deletion: true).
 * - Un solo intento. Nunca reintenta automaticamente.
 * - "Cuenta eliminada" se muestra UNICAMENTE con HTTP 204.
 * - 401 o 503, timeout o conexion perdida no acreditan el borrado: se cierra la sesion
 *   local por seguridad y se regresa al login sin afirmar que la cuenta se elimino.
 * - 400, 409 y 429 no modifican la cuenta: la sesion se conserva.
 * - Con 204 se limpian tokens, sesion y los datos locales de esa cuenta.
 *
 * La accion sigue deshabilitada (ACCOUNT_DELETION_ENABLED=false) en todas las variantes
 * hasta acreditar el flujo conectado con Backend y Seguridad.
 */
const val ACCOUNT_DELETION_CONFIRM_HEADER = "X-Confirm-Account-Deletion"

interface AccountDeletionApiService {
    @DELETE("users/me")
    suspend fun deleteMyAccountImmediately(
        @Header("Authorization") authorization: String,
        @Header(ACCOUNT_DELETION_CONFIRM_HEADER) confirmation: String,
        @Tag binding: BackendSessionBinding
    ): Response<ResponseBody>
}

/** Limpieza de datos locales de la cuenta eliminada (fotos privadas, caches, intenciones). */
fun interface LocalAccountDataCleaner {
    fun clearAccountData(accountId: String)
}

sealed interface DeletionOutcome {
    /** La funcion no esta habilitada en esta variante; no se envio nada. */
    data object Disabled : DeletionOutcome
    /** El usuario no confirmo; no se envio nada. */
    data object NotConfirmed : DeletionOutcome
    /** Ya hay una eliminacion en curso; no se envia otra. */
    data object InProgress : DeletionOutcome
    /** HTTP 204: Backend acredito el borrado. Unico resultado que permite decir "Cuenta eliminada". */
    data object Deleted : DeletionOutcome
    /** 503, timeout, conexion perdida o respuesta inesperada: no se sabe si se borro. */
    data object Uncertain : DeletionOutcome
    /** 401 o sin sesion local: la sesion no es valida. No acredita borrado. */
    data object SessionInvalid : DeletionOutcome
    /** 400: confirmacion ausente o invalida. La cuenta no cambio. */
    data object InvalidConfirmation : DeletionOutcome
    /** 409: estado o datos que impiden completar el borrado. La cuenta no cambio. */
    data object Conflict : DeletionOutcome
    /** 429: limite de solicitudes. La cuenta no cambio. */
    data class RateLimited(val retryAfterSeconds: Long?) : DeletionOutcome
    /** Otro error HTTP con mensaje seguro. */
    data class Failed(val message: String) : DeletionOutcome
}

object AccountDeletionMessages {
    const val TITLE = "Eliminar cuenta"
    const val CONFIRM_BODY = "¿Estás seguro de que deseas eliminar tu cuenta? Esta acción es permanente e irreversible. " +
        "Se eliminarán tu cuenta y los datos personales asociados. No podrás recuperar tu información."
    const val CANCEL = "Cancelar"
    const val CONFIRM = "Eliminar definitivamente"
    const val PROCESSING = "Eliminando tu cuenta…"
    const val DELETED = "Tu cuenta ha sido eliminada correctamente."
    const val UNCERTAIN = "No pudimos confirmar la eliminación de tu cuenta. Por seguridad cerramos tu sesión. " +
        "Inicia sesión para verificar el estado de tu cuenta."
    const val SESSION = "Tu sesión ya no es válida. Inicia sesión de nuevo."
    const val CONFLICT = "No fue posible eliminar tu cuenta en este momento. Tu cuenta no se modificó. Intenta más tarde."
    const val INVALID_CONFIRMATION = "Debes confirmar la eliminación para continuar."
    const val DISABLED = "La eliminación de cuenta todavía no está disponible en esta versión."
    const val IN_PROGRESS = "Ya estamos procesando la eliminación de tu cuenta."
}

class AccountDeletionRepository(
    private val api: AccountDeletionApiService,
    private val session: BackendSessionState,
    private val tokenStore: SecureTokenStore,
    val enabled: Boolean,
    private val localCleaner: LocalAccountDataCleaner = LocalAccountDataCleaner { }
) {
    private val lock = Any()
    private var inFlight = false

    /** DELETE /users/me con confirmacion explicita. Un solo intento, sin reintentos. */
    suspend fun deleteImmediately(userConfirmed: Boolean): DeletionOutcome {
        if (!enabled) return DeletionOutcome.Disabled
        if (!userConfirmed) return DeletionOutcome.NotConfirmed

        val binding = try {
            session.bind(tokenStore.read())
        } catch (_: IllegalStateException) {
            return DeletionOutcome.SessionInvalid
        }

        synchronized(lock) {
            if (inFlight) return DeletionOutcome.InProgress
            inFlight = true
        }
        try {
            val response = try {
                api.deleteMyAccountImmediately(binding.authorizationHeader(), "true", binding)
            } catch (_: IOException) {
                endLocalSession(binding)
                return DeletionOutcome.Uncertain
            }
            response.body()?.close()
            response.errorBody()?.close()
            val retryAfter = response.headers()["Retry-After"]?.trim()?.toLongOrNull()?.takeIf { it >= 0 }

            return when (val code = response.code()) {
                204 -> {
                    endLocalSession(binding)
                    localCleaner.clearAccountData(binding.accountId)
                    DeletionOutcome.Deleted
                }
                400 -> DeletionOutcome.InvalidConfirmation
                401 -> {
                    endLocalSession(binding)
                    DeletionOutcome.SessionInvalid
                }
                409 -> DeletionOutcome.Conflict
                429 -> DeletionOutcome.RateLimited(retryAfter)
                503 -> {
                    endLocalSession(binding)
                    DeletionOutcome.Uncertain
                }
                in 200..299 -> {
                    // Un 2xx distinto de 204 no esta en el contrato: no se afirma el borrado.
                    endLocalSession(binding)
                    DeletionOutcome.Uncertain
                }
                else -> DeletionOutcome.Failed(BackendErrorHandler.messageFor(code, retryAfter))
            }
        } finally {
            synchronized(lock) { inFlight = false }
        }
    }

    /** Cierra la sesion local solo si sigue siendo la misma cuenta y revision que inicio la solicitud. */
    private fun endLocalSession(binding: BackendSessionBinding) {
        synchronized(tokenStore) {
            if (session.isCurrent(binding)) {
                tokenStore.clear()
                session.clear()
            }
        }
    }
}
