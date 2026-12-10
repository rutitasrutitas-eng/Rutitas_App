package mx.edu.uttt.rutitas.repository

import com.google.gson.Gson
import com.google.gson.JsonParseException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import mx.edu.uttt.rutitas.BuildConfig
import mx.edu.uttt.rutitas.data.BackendSessionBinding
import mx.edu.uttt.rutitas.data.BackendSessionState
import mx.edu.uttt.rutitas.data.SecureTokenStore
import mx.edu.uttt.rutitas.network.BackendPublishedRoutePageReadDto
import mx.edu.uttt.rutitas.network.BackendPublishedRouteReadDto
import mx.edu.uttt.rutitas.network.BackendRecurringApiService
import mx.edu.uttt.rutitas.network.BackendRecurringReadValidation
import mx.edu.uttt.rutitas.network.BackendHttpStatusException
import mx.edu.uttt.rutitas.network.ensureArgument
import mx.edu.uttt.rutitas.network.ensureState
import mx.edu.uttt.rutitas.network.BackendBookingPageReadDto
import mx.edu.uttt.rutitas.network.BackendDriverBookingPageReadDto
import mx.edu.uttt.rutitas.network.BackendTripInstanceReadDto
import mx.edu.uttt.rutitas.network.BackendTripPageReadDto
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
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

    private val gson = Gson()

    private fun currentBinding(expectedSessionRevision: Long? = null): BackendSessionBinding =
        session.bind(tokenStore.read(), expectedSessionRevision)

    private fun requireTestingAccess(binding: BackendSessionBinding) {
        ensureState(BuildConfig.DEBUG) {
            "Las consultas recurrentes solo se admiten en builds de depuracion."
        }

        ensureState(session.isCurrent(binding) && binding.matchesToken(tokenStore.read())) {
            "Se requiere una sesion Backend vigente."
        }

        ensureState(readAccess.isEnabled()) {
            "El servicio recurrente aun no esta disponible para Android Testing."
        }
        ensureState(session.isCurrent(binding) && binding.matchesToken(tokenStore.read())) {
            "La sesion cambio antes de iniciar la consulta."
        }
    }

    suspend fun publications(
        expectedSessionRevision: Long? = null,
        scope: String = "visible",
        page: Int = 1,
        pageSize: Int = 20
    ): BackendPublishedRoutePageReadDto =
        mutex.withLock {
            ensureArgument(scope == "visible" || scope == "mine") { "Alcance de consulta invalido." }
            requireValidPage(page, pageSize)
            val binding = currentBinding(expectedSessionRevision)
            requireTestingAccess(binding)

            parseBoundedResponse(
                api.listPublications(
                    authorization = binding.authorizationHeader(),
                    binding = binding,
                    scope = scope,
                    page = page,
                    pageSize = pageSize
                ),
                "consulta de publicaciones",
                BackendPublishedRoutePageReadDto::class.java
            ).also { requireTestingAccess(binding) }
        }

    suspend fun trips(
        publicationId: String,
        from: String,
        to: String,
        expectedSessionRevision: Long? = null,
        page: Int = 1,
        pageSize: Int = 20
    ): BackendTripPageReadDto = mutex.withLock {
        ensureArgument(publicationId.matches(Regex("[A-Za-z0-9_-]{1,64}"))) {
            "Identificador de publicacion invalido."
        }
        val fromDate = runCatching { LocalDate.parse(from) }.getOrElse {
            throw IllegalArgumentException("Fecha inicial invalida.", it)
        }
        val toDate = runCatching { LocalDate.parse(to) }.getOrElse {
            throw IllegalArgumentException("Fecha final invalida.", it)
        }
        val days = ChronoUnit.DAYS.between(fromDate, toDate)
        ensureArgument(days in 0..MAX_DATE_RANGE_DAYS) {
            "El rango de consulta debe abarcar como maximo 30 dias."
        }
        requireValidPage(page, pageSize)

        val binding = currentBinding(expectedSessionRevision)
        requireTestingAccess(binding)

        parseBoundedResponse(
            api.listTrips(
                publicationId = publicationId,
                from = fromDate.toString(),
                to = toDate.toString(),
                page = page,
                pageSize = pageSize,
                authorization = binding.authorizationHeader(),
                binding = binding
            ),
            "consulta de viajes",
            BackendTripPageReadDto::class.java
        ).also { requireTestingAccess(binding) }
    }

    suspend fun tripDetail(
        tripId: String,
        expectedSessionRevision: Long? = null
    ): BackendTripInstanceReadDto = mutex.withLock {
        ensureArgument(tripId.matches(Regex("[A-Za-z0-9_-]{1,64}"))) {
            "Identificador de viaje invalido."
        }

        val binding = currentBinding(expectedSessionRevision)
        requireTestingAccess(binding)

        val trip = parseBoundedResponse(
            api.getTrip(
                tripId = tripId,
                authorization = binding.authorizationHeader(),
                binding = binding
            ),
            "detalle del viaje",
            BackendTripInstanceReadDto::class.java
        )

        requireTestingAccess(binding)

        ensureState(trip.tripInstanceId == tripId) {
            "El Backend devolvio un viaje diferente al solicitado."
        }

        trip
    }

    /** GET /published-routes/{id}; uses the candidate PublishedRoute projection. */
    suspend fun publicationDetail(
        publicationId: String,
        expectedSessionRevision: Long? = null
    ): BackendPublishedRouteReadDto = mutex.withLock {
        requireValidId(publicationId, "publicacion")
        val binding = currentBinding(expectedSessionRevision)
        requireTestingAccess(binding)
        val result = parseBoundedResponse(api.getPublication(
            id = publicationId,
            authorization = binding.authorizationHeader(),
            binding = binding
        ), "detalle de publicacion", BackendPublishedRouteReadDto::class.java)
        requireTestingAccess(binding)
        ensureState(result.publishedRouteId == publicationId) {
            "El Backend devolvio una publicacion diferente a la solicitada."
        }
        result
    }

    /** GET /bookings/me; typed page, no automatic persistence or payload logging. */
    suspend fun myBookings(
        expectedSessionRevision: Long? = null,
        page: Int = 1,
        pageSize: Int = 20
    ): BackendBookingPageReadDto = mutex.withLock {
        requireValidPage(page, pageSize)
        val binding = currentBinding(expectedSessionRevision)
        requireTestingAccess(binding)
        val response = api.getMyBookings(
            authorization = binding.authorizationHeader(),
            binding = binding,
            page = page,
            pageSize = pageSize
        )
        val result = parseBoundedResponse(response, "reservaciones propias", BackendBookingPageReadDto::class.java)
        requireTestingAccess(binding)
        result
    }

    /** GET /trips/{id}/bookings; only the contract's minimized owner projection. */
    suspend fun tripBookings(
        tripId: String,
        expectedSessionRevision: Long? = null,
        page: Int = 1,
        pageSize: Int = 20
    ): BackendDriverBookingPageReadDto = mutex.withLock {
        requireValidId(tripId, "viaje")
        requireValidPage(page, pageSize)
        val binding = currentBinding(expectedSessionRevision)
        requireTestingAccess(binding)
        val response = api.getTripBookings(
            tripId = tripId,
            authorization = binding.authorizationHeader(),
            binding = binding,
            page = page,
            pageSize = pageSize
        )
        val result = parseBoundedResponse(response, "reservaciones del viaje", BackendDriverBookingPageReadDto::class.java)
        requireTestingAccess(binding)
        result
    }

    private fun requireValidId(id: String, name: String) {
        ensureArgument(id.matches(Regex("[A-Za-z0-9_-]{1,64}"))) {
            "Identificador de $name invalido."
        }
    }

    private fun requireValidPage(page: Int, pageSize: Int) {
        ensureArgument(page >= 1) { "La pagina debe ser mayor o igual a 1." }
        ensureArgument(pageSize in 1..100) { "El tamano de pagina debe estar entre 1 y 100." }
    }

    private fun <T : Any> parseBoundedResponse(
        response: Response<ResponseBody>,
        operation: String,
        type: Class<T>
    ): T {
        if (!response.isSuccessful) {
            response.errorBody()?.close()
            throw BackendHttpStatusException(
                statusCode = response.code(),
                operation = operation,
                retryAfterSeconds = response.headers()["Retry-After"]?.trim()?.toLongOrNull()?.takeIf { it >= 0 }
            )
        }
        val body = response.body() ?: throw JsonParseException("Respuesta vacia en $operation.")
        body.use {
            val source = it.source()
            source.request(MAX_RESPONSE_BYTES + 1L)
            ensureState(source.buffer.size <= MAX_RESPONSE_BYTES) {
                "Respuesta demasiado grande para $operation."
            }
            val bytes = source.buffer.readByteArray()
            val text = Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes))
                .toString()
            return validated(
                gson.fromJson(text, type) ?: throw JsonParseException("Respuesta vacia en $operation.")
            )
        }
    }

    /** Campos requeridos del contrato v03 candidato; ver BackendRecurringReadValidation. */
    @Suppress("UNCHECKED_CAST")
    private fun <T : Any> validated(value: T): T = when (value) {
        is BackendPublishedRoutePageReadDto -> BackendRecurringReadValidation.publications(value)
        is BackendPublishedRouteReadDto -> BackendRecurringReadValidation.publication(value)
        is BackendTripPageReadDto -> BackendRecurringReadValidation.trips(value)
        is BackendTripInstanceReadDto -> BackendRecurringReadValidation.trip(value)
        is BackendBookingPageReadDto -> BackendRecurringReadValidation.myBookings(value)
        is BackendDriverBookingPageReadDto -> BackendRecurringReadValidation.driverBookings(value)
        else -> value
    } as T
}

/** Hilt binds the production/lab implementation closed; tests can inject an isolated allow policy. */
fun interface CandidateRecurringReadAccess {
    fun isEnabled(): Boolean
}
