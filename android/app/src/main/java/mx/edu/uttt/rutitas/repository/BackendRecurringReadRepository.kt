package mx.edu.uttt.rutitas.repository

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import mx.edu.uttt.rutitas.BuildConfig
import mx.edu.uttt.rutitas.data.BackendSessionBinding
import mx.edu.uttt.rutitas.data.BackendSessionState
import mx.edu.uttt.rutitas.data.SecureTokenStore
import mx.edu.uttt.rutitas.network.BackendPublishedRoutePageReadDto
import mx.edu.uttt.rutitas.network.BackendRecurringApiService
import mx.edu.uttt.rutitas.network.BackendTripInstanceReadDto
import mx.edu.uttt.rutitas.network.BackendTripPageReadDto
import com.google.gson.JsonElement
import com.google.gson.JsonParser
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import okhttp3.ResponseBody
import retrofit2.Response
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Consultas del contrato recurrente 0.3.0-candidate.
 *
 * No usa Room ni las rutas DEMO.
 * Las operaciones HTTP permanecen bloqueadas hasta contar
 * con un host recurrente de Testing autorizado.
 */
@Singleton
class BackendRecurringReadRepository @Inject constructor(
    private val api: BackendRecurringApiService,
    private val session: BackendSessionState,
    private val tokenStore: SecureTokenStore,
    private val readAccess: CandidateRecurringReadAccess
) {
    private val mutex = Mutex()

    companion object {
        private const val MAX_DATE_RANGE_DAYS = 29L
        private const val MAX_RESPONSE_BYTES = 1_048_576L
    }

    private fun currentBinding(expectedSessionRevision: Long? = null): BackendSessionBinding =
        session.bind(tokenStore.read(), expectedSessionRevision)

    private fun requireTestingAccess(binding: BackendSessionBinding) {
        check(BuildConfig.DEBUG && !BuildConfig.DEMO_MODE) {
            "Las consultas recurrentes solo se admiten en Testing."
        }

        check(session.isCurrent(binding) && binding.matchesToken(tokenStore.read())) {
            "Se requiere una sesion Backend vigente."
        }

        check(readAccess.isEnabled()) {
            "El servicio recurrente aun no esta disponible para Android Testing."
        }
        check(session.isCurrent(binding) && binding.matchesToken(tokenStore.read())) {
            "La sesion cambio antes de iniciar la consulta."
        }
    }

    private fun <T : Any> requireSuccess(
        response: Response<T>,
        operation: String
    ): T {
        check(response.isSuccessful) {
            "No se pudo completar $operation (HTTP ${response.code()})."
        }

        return requireNotNull(response.body()) {
            "Respuesta vacia en $operation."
        }
    }

    suspend fun publications(
        expectedSessionRevision: Long? = null,
        scope: String = "visible"
    ): BackendPublishedRoutePageReadDto =
        mutex.withLock {
            require(scope == "visible" || scope == "mine") { "Alcance de consulta invalido." }
            val binding = currentBinding(expectedSessionRevision)
            requireTestingAccess(binding)

            requireSuccess(
                api.listPublications(
                    authorization = binding.authorizationHeader(),
                    binding = binding,
                    scope = scope
                ),
                "consulta de publicaciones"
            ).also { requireTestingAccess(binding) }
        }

    suspend fun trips(
        publicationId: String,
        from: String,
        to: String,
        expectedSessionRevision: Long? = null
    ): BackendTripPageReadDto = mutex.withLock {
        require(publicationId.matches(Regex("[A-Za-z0-9_-]{1,64}"))) {
            "Identificador de publicacion invalido."
        }
        val fromDate = runCatching { LocalDate.parse(from) }.getOrElse {
            throw IllegalArgumentException("Fecha inicial invalida.", it)
        }
        val toDate = runCatching { LocalDate.parse(to) }.getOrElse {
            throw IllegalArgumentException("Fecha final invalida.", it)
        }
        val days = ChronoUnit.DAYS.between(fromDate, toDate)
        require(days in 0..MAX_DATE_RANGE_DAYS) {
            "El rango de consulta debe abarcar como maximo 30 dias."
        }

        val binding = currentBinding(expectedSessionRevision)
        requireTestingAccess(binding)

        requireSuccess(
            api.listTrips(
                publicationId = publicationId,
                from = fromDate.toString(),
                to = toDate.toString(),
                authorization = binding.authorizationHeader(),
                binding = binding
            ),
            "consulta de viajes"
        ).also { requireTestingAccess(binding) }
    }

    suspend fun tripDetail(
        tripId: String,
        expectedSessionRevision: Long? = null
    ): BackendTripInstanceReadDto = mutex.withLock {
        require(tripId.matches(Regex("[A-Za-z0-9_-]{1,64}"))) {
            "Identificador de viaje invalido."
        }

        val binding = currentBinding(expectedSessionRevision)
        requireTestingAccess(binding)

        val trip = requireSuccess(
            api.getTrip(
                tripId = tripId,
                authorization = binding.authorizationHeader(),
                binding = binding
            ),
            "detalle del viaje"
        )

        requireTestingAccess(binding)

        check(trip.tripInstanceId == tripId) {
            "El Backend devolvio un viaje diferente al solicitado."
        }

        trip
    }

    /** GET /published-routes/{id}; body remains candidate JSON until its schema is ratified. */
    suspend fun publicationDetail(
        publicationId: String,
        expectedSessionRevision: Long? = null
    ): GuardedCandidateJson = mutex.withLock {
        requireValidId(publicationId, "publicacion")
        val binding = currentBinding(expectedSessionRevision)
        requireTestingAccess(binding)
        val response = api.getPublication(
            id = publicationId,
            authorization = binding.authorizationHeader(),
            binding = binding
        )
        val result = parseCandidateJson(response, "detalle de publicacion")
        requireTestingAccess(binding)
        result
    }

    /** GET /bookings/me; data is not logged or exposed through toString(). */
    suspend fun myBookings(
        expectedSessionRevision: Long? = null
    ): GuardedCandidateJson = mutex.withLock {
        val binding = currentBinding(expectedSessionRevision)
        requireTestingAccess(binding)
        val response = api.getMyBookings(
            authorization = binding.authorizationHeader(),
            binding = binding
        )
        val result = parseCandidateJson(response, "reservaciones propias")
        requireTestingAccess(binding)
        result
    }

    /** GET /trips/{id}/bookings; response schema and minimization remain contract-gated. */
    suspend fun tripBookings(
        tripId: String,
        expectedSessionRevision: Long? = null
    ): GuardedCandidateJson = mutex.withLock {
        requireValidId(tripId, "viaje")
        val binding = currentBinding(expectedSessionRevision)
        requireTestingAccess(binding)
        val response = api.getTripBookings(
            tripId = tripId,
            authorization = binding.authorizationHeader(),
            binding = binding
        )
        val result = parseCandidateJson(response, "reservaciones del viaje")
        requireTestingAccess(binding)
        result
    }

    private fun requireValidId(id: String, name: String) {
        require(id.matches(Regex("[A-Za-z0-9_-]{1,64}"))) {
            "Identificador de $name invalido."
        }
    }

    private fun parseCandidateJson(
        response: Response<ResponseBody>,
        operation: String
    ): GuardedCandidateJson {
        check(response.isSuccessful) {
            response.errorBody()?.close()
            "No se pudo completar $operation (HTTP ${response.code()})."
        }
        val body = requireNotNull(response.body()) { "Respuesta vacia en $operation." }
        body.use {
            val source = it.source()
            check(!source.request(MAX_RESPONSE_BYTES + 1L) ||
                source.buffer.size <= MAX_RESPONSE_BYTES
            ) { "Respuesta demasiado grande para $operation." }
            val bytes = source.buffer.readByteArray()
            check(bytes.size.toLong() <= MAX_RESPONSE_BYTES) {
                "Respuesta demasiado grande para $operation."
            }
            val text = Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes))
                .toString()
            return GuardedCandidateJson(JsonParser.parseString(text))
        }
    }
}

/** Hilt binds the production/lab implementation closed; tests can inject an isolated allow policy. */
fun interface CandidateRecurringReadAccess {
    fun isEnabled(): Boolean
}

/** Wrapper intentionally avoids logging the response payload by default. */
class GuardedCandidateJson internal constructor(val value: JsonElement) {
    override fun toString(): String = "GuardedCandidateJson(payload=[redacted])"
}
