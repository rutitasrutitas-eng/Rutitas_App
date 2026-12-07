package mx.edu.uttt.rutitas.repository

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import mx.edu.uttt.rutitas.BuildConfig
import mx.edu.uttt.rutitas.data.BackendBookingIntentStore
import mx.edu.uttt.rutitas.data.BackendSessionState
import mx.edu.uttt.rutitas.data.PendingBackendBookingIntent
import mx.edu.uttt.rutitas.network.BackendBookingDto
import mx.edu.uttt.rutitas.network.BackendBookingFingerprint
import mx.edu.uttt.rutitas.network.BackendIdempotencyIssueRequestDto
import mx.edu.uttt.rutitas.network.BackendRecurringApiService
import mx.edu.uttt.rutitas.network.CreateBackendBookingRequestDto
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Repositorio candidato para reservas recurrentes.
 *
 * No modifica Room, no usa reservas DEMO y no habilita
 * operaciones HTTP hasta contar con autorizacion Testing.
 */
@Singleton
class BackendBookingRepository @Inject constructor(
    private val api: BackendRecurringApiService,
    private val store: BackendBookingIntentStore,
    private val session: BackendSessionState
) {
    private val mutex = Mutex()

    // Barrera activa hasta confirmar host y autorizacion.
    private val candidateNetworkEnabled = false

    private val environment: String
        get() = BuildConfig.BACKEND_BASE_URL

    private fun currentAccountId(): String {
        val accountId = session.user.value?.id
        check(!accountId.isNullOrBlank()) {
            "Se requiere una sesion Backend verificada."
        }
        return accountId
    }

    private fun requireAuthorizedCandidateNetwork() {
        check(candidateNetworkEnabled) {
            "Backend recurrente no habilitado para Android Testing."
        }
        check(BuildConfig.DEBUG) {
            "La integracion candidata no admite builds de produccion."
        }
    }

    /**
     * Prepara y cifra una unica intencion.
     * No requiere conectividad.
     */
    suspend fun prepareBooking(
        tripId: String,
        request: CreateBackendBookingRequestDto
    ): PendingBackendBookingIntent = mutex.withLock {
        val accountId = currentAccountId()

        val bodyJson = JSONObject().apply {
            put("seats", request.seats)
            put("pickupPointId", request.pickupPointId)
            put(
                "acceptedConditionsVersion",
                request.acceptedConditionsVersion
            )
        }.toString()

        val fingerprint = BackendBookingFingerprint.createBooking(
            tripId,
            request
        )

        store.prepare(
            accountId = accountId,
            environment = environment,
            resourceId = tripId,
            fingerprint = fingerprint,
            bodyJson = bodyJson
        )
    }

    /**
     * Consulta una intencion existente sin borrarla.
     */
    suspend fun pendingBooking():
        PendingBackendBookingIntent? = mutex.withLock {
        store.loadForAccount(
            currentAccountId(),
            environment
        )
    }

    /**
     * Emite la credencial una sola vez por intencion preparada.
     * Sin reintentos automaticos.
     */
    suspend fun issueCredential(): Unit = mutex.withLock {
        requireAuthorizedCandidateNetwork()

        val accountId = currentAccountId()
        val pending = requireNotNull(
            store.loadForAccount(accountId, environment)
        )

        check(pending.state == "PREPARED")
        check(pending.idempotencyKey == null)
        check(pending.operation == "CREATE_BOOKING")

        val response = api.issueIdempotencyKey(
            BackendIdempotencyIssueRequestDto(
                intentId = pending.intentId,
                operation = pending.operation,
                fingerprint = pending.fingerprint,
                resourceId = pending.resourceId
            )
        )

        check(response.isSuccessful) {
            "Emision no confirmada. Requiere revision manual."
        }

        val result = requireNotNull(response.body()) {
            "Respuesta de emision sin contenido."
        }

        check(result.intentId == pending.intentId) {
            "La credencial no corresponde a la intencion."
        }

        store.attachIssuedKey(
            accountId = accountId,
            environment = environment,
            intentId = pending.intentId,
            key = result.idempotencyKey
        )
    }

    /**
     * Marca incertidumbre ANTES de enviar HTTP.
     *
     * No borra automaticamente una intencion ni reintenta
     * envios cuyo resultado sea desconocido.
     */
    suspend fun submitPreparedBooking(): BackendBookingDto =
        mutex.withLock {
            requireAuthorizedCandidateNetwork()

            val accountId = currentAccountId()

            val pending = requireNotNull(
                store.loadForAccount(accountId, environment)
            )

            check(pending.state == "CREDENTIALED") {
                "La intencion requiere reconciliacion."
            }

            val key = requireNotNull(pending.idempotencyKey)
            val body = requireNotNull(pending.bodyJson)

            val request =
                mx.edu.uttt.rutitas.network.BackendBookingIntentValidator
                    .validate(
                        tripId = pending.resourceId,
                        bodyJson = body,
                        expectedFingerprint = pending.fingerprint
                    )

            store.markSubmissionUncertain(
                accountId = accountId,
                environment = environment,
                intentId = pending.intentId
            )

            val response = api.createBookingTyped(
                tripId = pending.resourceId,
                key = key,
                body = request
            )

            check(response.isSuccessful) {
                "Resultado de reserva no confirmado. Reconciliar."
            }

            requireNotNull(response.body()) {
                "Respuesta de reserva sin contenido. Reconciliar."
            }
        }
}