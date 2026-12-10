package mx.edu.uttt.rutitas.network

import com.google.gson.Gson
import com.google.gson.JsonParseException
import mx.edu.uttt.rutitas.data.BackendSessionBinding
import mx.edu.uttt.rutitas.data.BackendSessionState
import mx.edu.uttt.rutitas.data.SecureTokenStore
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Tag
import java.io.IOException
import java.time.Duration
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeParseException

/**
 * Eliminacion programada de cuenta, contrato 0.4.0-local-implementation
 * (BACKEND-DELETE-001 / ANDROID-DELETE-001). Solo DTO y pruebas simuladas:
 * las acciones siguen deshabilitadas en todas las variantes hasta acreditar el
 * flujo conectado (Mark y Seguridad).
 *
 * Reglas del contrato que Android respeta:
 * - Nunca reintenta automaticamente DELETE ni la cancelacion.
 * - Una respuesta perdida, 503 o timeout es resultado indeterminado, no exito.
 * - La credencial de recuperacion vive solo en memoria, dura como maximo 300 s,
 *   no se registra y se consume al intentar cancelar (aunque la respuesta se pierda).
 * - La recuperacion responde igual para cuentas inexistentes o no elegibles.
 */
interface AccountDeletionApiService {
    @DELETE("users/me")
    suspend fun scheduleMyAccountDeletion(
        @Header("Authorization") authorization: String,
        @Tag binding: BackendSessionBinding
    ): Response<ResponseBody>

    @POST("auth/deletion/recovery")
    suspend fun authenticateForDeletionRecovery(
        @Body body: RecoveryAuthenticationRequestDto
    ): Response<ResponseBody>

    @GET("users/me/deletion")
    suspend fun getMyAccountDeletionStatus(
        @Header("Authorization") recoveryAuthorization: String
    ): Response<ResponseBody>

    @POST("users/me/deletion/cancel")
    suspend fun cancelMyAccountDeletion(
        @Header("Authorization") recoveryAuthorization: String
    ): Response<ResponseBody>
}

data class DeletionStatusDto(
    val status: String,
    val requestedAtUtc: String,
    val deleteAfterUtc: String,
    val recoveryAllowed: Boolean
)

class RecoveryAuthenticationRequestDto(val email: String, val password: String) {
    override fun toString(): String = "RecoveryAuthenticationRequestDto([redacted])"
}

class RecoveryAuthenticationResponseDto(
    val recoveryToken: String?,
    val tokenType: String?,
    val expiresIn: Int?
) {
    override fun toString(): String = "RecoveryAuthenticationResponseDto([redacted])"
}

data class DeletionCancellationResponseDto(
    val status: String?,
    val deletionCancelled: Boolean?,
    val requiresLogin: Boolean?
)

/** Estado validado: deleteAfter es exactamente requestedAt + 7 dias. */
data class DeletionStatus(
    val pending: Boolean,
    val requestedAt: Instant,
    val deleteAfter: Instant,
    val recoveryAllowed: Boolean
)

/** Credencial restringida en memoria. No se serializa ni se imprime. */
class RecoveryCredential internal constructor(
    private val token: String,
    internal val expiresAtMillis: Long
) {
    @Volatile internal var consumed: Boolean = false
        private set

    internal fun header(): String = "Bearer $token"
    internal fun consume() { consumed = true }
    override fun toString(): String = "RecoveryCredential([redacted])"
}

sealed interface DeletionOutcome {
    data object Disabled : DeletionOutcome
    data class Scheduled(val status: DeletionStatus) : DeletionOutcome
    data class Status(val status: DeletionStatus) : DeletionOutcome
    data class RecoveryGranted(val credential: RecoveryCredential) : DeletionOutcome
    /** Cuenta activa otra vez; se requiere un login nuevo. */
    data object Cancelled : DeletionOutcome
    /** El plazo vencio o el borrado irreversible empezo. */
    data object Gone : DeletionOutcome
    /** No se puede confirmar el resultado: no reintentar; verificar con login o recuperacion. */
    data object Indeterminate : DeletionOutcome
    data class Rejected(val message: String, val retryAfterSeconds: Long? = null) : DeletionOutcome
}

object AccountDeletionMessages {
    const val DISABLED = "La eliminacion de cuenta todavia no esta disponible en esta version."
    const val SESSION = "Inicia sesion de nuevo para continuar."
    const val RECOVERY_FAILED = "No fue posible verificar la cuenta. Revisa tus datos e intentalo de nuevo."
    const val RECOVERY_EXPIRED = "La verificacion expiro. Vuelve a ingresar tu contrasena."
    const val TRY_LATER = "El servicio no esta disponible por ahora. Intenta mas tarde."
}

class AccountDeletionRepository(
    private val api: AccountDeletionApiService,
    private val session: BackendSessionState,
    private val tokenStore: SecureTokenStore,
    val enabled: Boolean,
    private val monotonicMillis: () -> Long = { System.nanoTime() / 1_000_000L }
) {
    private val gson = Gson()

    /** DELETE /users/me. Un solo intento; 202 cierra la sesion local. */
    suspend fun schedule(): DeletionOutcome {
        if (!enabled) return DeletionOutcome.Disabled
        val binding = try {
            session.bind(tokenStore.read())
        } catch (_: IllegalStateException) {
            return DeletionOutcome.Rejected(AccountDeletionMessages.SESSION)
        }
        val response = try {
            api.scheduleMyAccountDeletion(binding.authorizationHeader(), binding)
        } catch (_: IOException) {
            return DeletionOutcome.Indeterminate
        }
        return when (response.code()) {
            202 -> {
                val status = parseStatus(response) ?: return DeletionOutcome.Indeterminate
                if (!status.pending) return DeletionOutcome.Indeterminate
                synchronized(tokenStore) {
                    if (session.isCurrent(binding)) {
                        tokenStore.clear()
                        session.clear()
                    }
                }
                DeletionOutcome.Scheduled(status)
            }
            503 -> DeletionOutcome.Indeterminate.also { response.errorBody()?.close() }
            409 -> DeletionOutcome.Indeterminate.also { response.errorBody()?.close() }
            401 -> DeletionOutcome.Rejected(AccountDeletionMessages.SESSION).also { response.errorBody()?.close() }
            else -> rejected(response)
        }
    }

    /** POST /auth/deletion/recovery. Respuesta generica ante cualquier rechazo. */
    suspend fun authenticateForRecovery(email: String, password: String): DeletionOutcome {
        if (!enabled) return DeletionOutcome.Disabled
        val response = try {
            api.authenticateForDeletionRecovery(RecoveryAuthenticationRequestDto(email.trim(), password))
        } catch (_: IOException) {
            return DeletionOutcome.Rejected(AccountDeletionMessages.TRY_LATER)
        }
        if (response.code() != 200) {
            return when (response.code()) {
                400, 401 -> DeletionOutcome.Rejected(AccountDeletionMessages.RECOVERY_FAILED)
                    .also { response.errorBody()?.close() }
                else -> rejected(response)
            }
        }
        val dto = try {
            response.body()?.use { gson.fromJson(it.charStream(), RecoveryAuthenticationResponseDto::class.java) }
        } catch (_: JsonParseException) {
            null
        }
        val token = dto?.recoveryToken
        val lifetime = dto?.expiresIn
        if (token.isNullOrBlank() || token.length > MAX_TOKEN_LENGTH ||
            token.any { it.isWhitespace() || it.isISOControl() } ||
            dto?.tokenType != "Bearer" ||
            lifetime == null || lifetime !in 1..MAX_RECOVERY_SECONDS
        ) {
            return DeletionOutcome.Rejected(AccountDeletionMessages.TRY_LATER)
        }
        return DeletionOutcome.RecoveryGranted(
            RecoveryCredential(token, monotonicMillis() + lifetime * 1_000L)
        )
    }

    /** GET /users/me/deletion. No consume la credencial. */
    suspend fun status(credential: RecoveryCredential): DeletionOutcome {
        if (!enabled) return DeletionOutcome.Disabled
        unusable(credential)?.let { return it }
        val response = try {
            api.getMyAccountDeletionStatus(credential.header())
        } catch (_: IOException) {
            return DeletionOutcome.Rejected(AccountDeletionMessages.TRY_LATER)
        }
        return when (response.code()) {
            200 -> parseStatus(response)?.let { DeletionOutcome.Status(it) }
                ?: DeletionOutcome.Rejected(BackendErrorHandler.INVALID_RESPONSE)
            410 -> DeletionOutcome.Gone.also { response.errorBody()?.close() }
            401 -> DeletionOutcome.Rejected(AccountDeletionMessages.RECOVERY_EXPIRED).also { response.errorBody()?.close() }
            else -> rejected(response)
        }
    }

    /** POST /users/me/deletion/cancel. La credencial se consume antes de enviar. */
    suspend fun cancel(credential: RecoveryCredential): DeletionOutcome {
        if (!enabled) return DeletionOutcome.Disabled
        unusable(credential)?.let { return it }
        credential.consume()
        val response = try {
            api.cancelMyAccountDeletion(credential.header())
        } catch (_: IOException) {
            return DeletionOutcome.Indeterminate
        }
        return when (response.code()) {
            200 -> {
                val dto = try {
                    response.body()?.use { gson.fromJson(it.charStream(), DeletionCancellationResponseDto::class.java) }
                } catch (_: JsonParseException) {
                    null
                }
                if (dto?.status == "active" && dto.deletionCancelled == true && dto.requiresLogin == true) {
                    DeletionOutcome.Cancelled
                } else {
                    DeletionOutcome.Indeterminate
                }
            }
            410 -> DeletionOutcome.Gone.also { response.errorBody()?.close() }
            401 -> DeletionOutcome.Rejected(AccountDeletionMessages.RECOVERY_EXPIRED).also { response.errorBody()?.close() }
            409, 503 -> DeletionOutcome.Indeterminate.also { response.errorBody()?.close() }
            else -> rejected(response)
        }
    }

    private fun unusable(credential: RecoveryCredential): DeletionOutcome? =
        if (credential.consumed || monotonicMillis() >= credential.expiresAtMillis) {
            DeletionOutcome.Rejected(AccountDeletionMessages.RECOVERY_EXPIRED)
        } else {
            null
        }

    private fun rejected(response: Response<ResponseBody>): DeletionOutcome {
        response.errorBody()?.close()
        response.body()?.close()
        val retryAfter = response.headers()["Retry-After"]?.trim()?.toLongOrNull()?.takeIf { it >= 0 }
        return DeletionOutcome.Rejected(BackendErrorHandler.messageFor(response.code(), retryAfter), retryAfter)
    }

    @Suppress("SENSELESS_COMPARISON")
    private fun parseStatus(response: Response<ResponseBody>): DeletionStatus? {
        val dto = try {
            response.body()?.use { gson.fromJson(it.charStream(), DeletionStatusDto::class.java) }
        } catch (_: JsonParseException) {
            null
        } ?: return null
        if (dto.status == null || dto.requestedAtUtc == null || dto.deleteAfterUtc == null) return null
        val requested = utc(dto.requestedAtUtc) ?: return null
        val deleteAfter = utc(dto.deleteAfterUtc) ?: return null
        if (Duration.between(requested, deleteAfter) != Duration.ofDays(7)) return null
        return when (dto.status) {
            "pending_deletion" -> DeletionStatus(true, requested, deleteAfter, dto.recoveryAllowed)
            "deleting" -> if (dto.recoveryAllowed) null else DeletionStatus(false, requested, deleteAfter, false)
            else -> null
        }
    }

    private fun utc(value: String): Instant? = try {
        OffsetDateTime.parse(value).takeIf { it.offset == ZoneOffset.UTC }?.toInstant()
    } catch (_: DateTimeParseException) {
        null
    }

    private companion object {
        const val MAX_RECOVERY_SECONDS = 300
        const val MAX_TOKEN_LENGTH = 4096
    }
}
