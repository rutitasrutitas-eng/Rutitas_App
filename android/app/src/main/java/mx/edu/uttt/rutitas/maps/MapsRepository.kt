package mx.edu.uttt.rutitas.maps

import com.google.gson.JsonParseException
import com.google.gson.stream.MalformedJsonException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import mx.edu.uttt.rutitas.data.BackendSessionBinding
import mx.edu.uttt.rutitas.data.BackendSessionState
import mx.edu.uttt.rutitas.data.SecureTokenStore
import mx.edu.uttt.rutitas.network.MapsCoordinateDto
import mx.edu.uttt.rutitas.network.MapsDirectionsRequestDto
import mx.edu.uttt.rutitas.network.MapsMockValidator
import retrofit2.Response
import java.io.EOFException
import java.io.IOException
import java.io.InterruptedIOException
import java.time.Instant
import java.time.OffsetDateTime
import java.time.format.DateTimeParseException
import java.util.concurrent.atomic.AtomicLong

/**
 * Consultas MAPS-001 vinculadas a la sesion Backend existente.
 *
 * - Cada llamada hace como maximo una solicitud; no hay reintentos automaticos.
 * - Retry-After detiene las solicitudes siguientes hasta que venza.
 * - Si el proveedor no coincide con [mode], falla en lugar de simular.
 */
class MapsRepository(
    private val api: MapsApiService,
    private val session: BackendSessionState,
    private val tokenStore: SecureTokenStore,
    val mode: MapsMode,
    private val monotonicMillis: () -> Long = { System.nanoTime() / 1_000_000L },
    private val now: () -> Instant = Instant::now,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO
) {
    private val startedAt = monotonicMillis()
    /** Milisegundos desde [startedAt] hasta los que no se permite enviar. */
    private val blockedUntil = AtomicLong(0L)

    suspend fun search(
        query: String,
        limit: Int = 5,
        countryCode: String = "MX",
        near: MapsCoordinateDto? = null
    ): MapsResult<List<MapsPlace>> {
        val text = query.trim()
        return execute(
            validate = {
                MapsMockValidator.search(
                    text, limit, countryCode, near?.latitude, near?.longitude
                )
            },
            call = { binding ->
                api.search(
                    binding.authorizationHeader(), binding, text, limit, countryCode,
                    near?.latitude, near?.longitude
                )
            },
            map = MapsResponseMapper::search
        )
    }

    suspend fun geocode(
        address: String,
        countryCode: String = "MX"
    ): MapsResult<MapsPlace> {
        val text = address.trim()
        return execute(
            validate = { MapsMockValidator.geocode(text, countryCode) },
            call = { binding ->
                api.geocode(binding.authorizationHeader(), binding, text, countryCode)
            },
            map = MapsResponseMapper::place
        )
    }

    suspend fun reverseGeocode(position: MapsCoordinateDto): MapsResult<MapsPlace> =
        execute(
            validate = { MapsMockValidator.coordinate(position) },
            call = { binding ->
                api.reverseGeocode(
                    binding.authorizationHeader(), binding,
                    position.latitude, position.longitude
                )
            },
            map = MapsResponseMapper::place
        )

    suspend fun directions(request: MapsDirectionsRequestDto): MapsResult<MapsRoute> =
        execute(
            validate = {
                MapsMockValidator.directions(request)
                request.departAt?.let(::requireDateTime)
            },
            call = { binding ->
                api.directions(binding.authorizationHeader(), binding, request)
            },
            map = MapsResponseMapper::route
        )

    private suspend fun <W : Any, T> execute(
        validate: () -> Unit,
        call: suspend (BackendSessionBinding) -> Response<W>,
        map: (W, MapsSource) -> T
    ): MapsResult<T> = withContext(dispatcher) {
        val source = mode.source
            ?: return@withContext MapsResult.Failure(MapsFailure.Disabled)

        try {
            validate()
        } catch (_: IllegalArgumentException) {
            return@withContext MapsResult.Failure(MapsFailure.InvalidRequest)
        }

        remainingBlockSeconds()?.let {
            return@withContext MapsResult.Failure(MapsFailure.RateLimited(it))
        }

        val binding = try {
            session.bind(tokenStore.read())
        } catch (_: IllegalStateException) {
            return@withContext MapsResult.Failure(MapsFailure.SessionRequired)
        }

        val response = try {
            call(binding)
        } catch (_: JsonParseException) {
            return@withContext failure(binding, MapsFailure.InvalidResponse)
        } catch (_: MalformedJsonException) {
            return@withContext failure(binding, MapsFailure.InvalidResponse)
        } catch (_: EOFException) {
            return@withContext failure(binding, MapsFailure.InvalidResponse)
        } catch (_: InterruptedIOException) {
            return@withContext failure(binding, MapsFailure.Timeout)
        } catch (_: IOException) {
            return@withContext failure(binding, MapsFailure.Network)
        }

        if (!response.isSuccessful) {
            response.errorBody()?.close()
            val reason = httpFailure(response.code(), response.headers()["Retry-After"])
            // Un 401 ya invalida la sesion; no debe ocultarse como cambio de cuenta.
            return@withContext if (reason == MapsFailure.SessionRequired) {
                MapsResult.Failure(reason)
            } else {
                failure(binding, reason)
            }
        }

        if (!isCurrent(binding)) {
            return@withContext MapsResult.Failure(MapsFailure.SessionChanged)
        }

        try {
            val body = response.body() ?: throw MapsContractException("Respuesta vacia")
            MapsResult.Success(map(body, source))
        } catch (_: MapsContractException) {
            MapsResult.Failure(MapsFailure.InvalidResponse)
        }
    }

    private fun httpFailure(code: Int, retryAfterHeader: String?): MapsFailure {
        val retryAfter = MapsRetryAfter.seconds(retryAfterHeader, now())
        return when (code) {
            400 -> MapsFailure.InvalidRequest
            401 -> MapsFailure.SessionRequired
            403 -> MapsFailure.Forbidden
            404 -> MapsFailure.NotFound
            413 -> MapsFailure.PayloadTooLarge
            429 -> {
                val seconds = retryAfter ?: MapsRetryAfter.DEFAULT_SECONDS
                block(seconds)
                MapsFailure.RateLimited(seconds)
            }
            502 -> MapsFailure.ProviderError
            503 -> {
                retryAfter?.let(::block)
                MapsFailure.Unavailable(retryAfter)
            }
            504 -> MapsFailure.Timeout
            else -> MapsFailure.Unexpected(code)
        }
    }

    private fun failure(
        binding: BackendSessionBinding,
        reason: MapsFailure
    ): MapsResult.Failure = MapsResult.Failure(
        if (isCurrent(binding)) reason else MapsFailure.SessionChanged
    )

    private fun isCurrent(binding: BackendSessionBinding): Boolean =
        session.isCurrent(binding) && binding.matchesToken(tokenStore.read())

    private fun elapsed(): Long = monotonicMillis() - startedAt

    private fun block(seconds: Long) {
        val until = elapsed() + seconds * 1_000L
        blockedUntil.accumulateAndGet(until) { current, next -> maxOf(current, next) }
    }

    private fun remainingBlockSeconds(): Long? {
        val remaining = blockedUntil.get() - elapsed()
        return if (remaining <= 0L) null else (remaining + 999L) / 1_000L
    }

    private fun requireDateTime(value: String) {
        try {
            OffsetDateTime.parse(value)
        } catch (e: DateTimeParseException) {
            throw IllegalArgumentException("Invalid departure time", e)
        }
    }
}
