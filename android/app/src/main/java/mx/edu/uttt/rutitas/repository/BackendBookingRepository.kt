package mx.edu.uttt.rutitas.repository

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import mx.edu.uttt.rutitas.BuildConfig
import mx.edu.uttt.rutitas.data.BackendBookingIntentStore
import mx.edu.uttt.rutitas.data.BackendSessionBinding
import mx.edu.uttt.rutitas.data.BackendSessionState
import mx.edu.uttt.rutitas.data.PendingBackendBookingIntent
import mx.edu.uttt.rutitas.data.SecureTokenStore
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
    private val session: BackendSessionState,
    private val tokenStore: SecureTokenStore
) {
    private val mutex = Mutex()

    // Barrera activa hasta confirmar host y autorizacion.
    private val candidateNetworkEnabled = false

    private val environment: String
        get() = BuildConfig.RECURRING_BASE_URL

    private fun currentBinding(expectedSessionRevision: Long? = null): BackendSessionBinding =
        session.bind(tokenStore.read(), expectedSessionRevision)

    private fun requireCurrent(binding: BackendSessionBinding) {
        check(
            session.isCurrent(binding) &&
                binding.matchesToken(tokenStore.read())
        ) {
            "La sesion cambio durante la operacion."
        }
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
        request: CreateBackendBookingRequestDto,
        expectedSessionRevision: Long? = null
    ): PendingBackendBookingIntent = mutex.withLock {
        val binding = currentBinding(expectedSessionRevision)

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
            accountId = binding.accountId,
            environment = environment,
            resourceId = tripId,
            fingerprint = fingerprint,
            bodyJson = bodyJson
        ).also { requireCurrent(binding) }
    }

    /**
     * Consulta una intencion existente sin borrarla.
     */
    suspend fun pendingBooking(
        expectedSessionRevision: Long? = null
    ): PendingBackendBookingIntent? = mutex.withLock {
        val binding = currentBinding(expectedSessionRevision)
        store.loadForAccount(binding.accountId, environment)
            .also { requireCurrent(binding) }
    }

    /**
     * Emite la credencial una sola vez por intencion preparada.
     * Sin reintentos automaticos.
     */
    suspend fun issueCredential(): Unit = mutex.withLock {
        requireAuthorizedCandidateNetwork()

        val binding = currentBinding()
        val pending = requireNotNull(
            store.loadForAccount(binding.accountId, environment)
        )

        check(pending.state == "PREPARED")
        check(pending.idempotencyKey == null)
        check(pending.operation == "CREATE_BOOKING")

        val response = api.issueIdempotencyKey(
            authorization = binding.authorizationHeader(),
            binding = binding,
            body = BackendIdempotencyIssueRequestDto(
                intentId = pending.intentId,
                operation = pending.operation,
                fingerprint = pending.fingerprint,
                resourceId = requireNotNull(pending.resourceId)
            )
        )

        requireCurrent(binding)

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
            accountId = binding.accountId,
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

            val binding = currentBinding()

            val pending = requireNotNull(
                store.loadForAccount(binding.accountId, environment)
            )

            check(pending.state == "CREDENTIALED") {
                "La intencion requiere reconciliacion."
            }

            val key = requireNotNull(pending.idempotencyKey)
            val body = requireNotNull(pending.bodyJson)

            val request =
                mx.edu.uttt.rutitas.network.BackendBookingIntentValidator
                    .validate(
                        tripId = requireNotNull(pending.resourceId),
                        bodyJson = body,
                        expectedFingerprint = pending.fingerprint
                    )

            store.markSubmissionUncertain(
                accountId = binding.accountId,
                environment = environment,
                intentId = pending.intentId
            )

            requireCurrent(binding)

            val response = api.createBookingTyped(
                tripId = requireNotNull(pending.resourceId),
                authorization = binding.authorizationHeader(),
                binding = binding,
                key = key,
                body = request
            )

            requireCurrent(binding)

            check(response.isSuccessful) {
                "Resultado de reserva no confirmado. Reconciliar."
            }

            requireNotNull(response.body()) {
                "Respuesta de reserva sin contenido. Reconciliar."
            }
        }
}
