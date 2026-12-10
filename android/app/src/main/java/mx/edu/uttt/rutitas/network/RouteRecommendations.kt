package mx.edu.uttt.rutitas.network

import com.google.gson.Gson
import com.google.gson.JsonParseException
import mx.edu.uttt.rutitas.data.BackendSessionBinding
import mx.edu.uttt.rutitas.data.BackendSessionState
import mx.edu.uttt.rutitas.data.SecureTokenStore
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Tag
import java.io.IOException
import java.io.InterruptedIOException
import java.time.Duration
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * ML04 — Recomendador de rutas (contrato 0.1.0-lab, Backend feature/backend-ml04-cutoff).
 *
 * POST /api/v1/recommendations/routes con JWT. EXPERIMENTAL: Backend lo expone solo en un
 * laboratorio local aislado con viajes sinteticos publicos (X-Rutitas-Source: synthetic-public-fixtures).
 * La IA solo ORDENA candidatos que Backend ya considero elegibles; Android nunca envia candidatos,
 * nunca decide elegibilidad y nunca presenta el resultado como servicio productivo.
 *
 * Android valida la respuesta antes de mostrarla (falla cerrada): version de algoritmo presente y con
 * formato seguro (campo dinamico, a peticion de Seguridad/IA; hoy Backend publica content-rules-v1),
 * maximo 50 resultados, ids unicos, puntajes 0..100, distancias y diferencias finitas y no negativas,
 * y asientos disponibles >= asientos solicitados. Un solo intento, sin reintentos.
 * Deshabilitado por bandera (RECOMMENDATIONS_ENABLED=false) en todas las variantes.
 */
interface RouteRecommendationApiService {
    @POST("recommendations/routes")
    suspend fun recommendRoutes(
        @Header("Authorization") authorization: String,
        @Body request: RecommendationRequestDto,
        @Tag binding: BackendSessionBinding
    ): Response<ResponseBody>
}

data class GeoPointDto(val latitude: Double, val longitude: Double)

data class RecommendationRequestDto(
    val origin: GeoPointDto,
    val destination: GeoPointDto,
    val desiredDeparture: String,
    val requiredSeats: Int
)

/** Gson ignora la nulabilidad de Kotlin: todo llega como opcional y se valida aparte. */
data class TripRecommendationDto(
    val tripId: String?,
    val score: Double?,
    val pickupDistanceKm: Double?,
    val dropoffDistanceKm: Double?,
    val departureDifferenceMinutes: Double?,
    val availableSeats: Int?,
    val reasons: List<String>?,
    val algorithmVersion: String?
)

data class RecommendationResponseDto(
    val recommendations: List<TripRecommendationDto>?,
    val algorithmVersion: String?
)

/** Recomendacion validada, lista para la interfaz. */
data class RouteRecommendation(
    val tripId: String,
    val score: Double,
    val pickupDistanceKm: Double,
    val dropoffDistanceKm: Double,
    val departureDifferenceMinutes: Double,
    val availableSeats: Int,
    val reasons: List<String>
)

data class RecommendationResult(
    val items: List<RouteRecommendation>,
    val algorithmVersion: String,
    val syntheticSource: Boolean
) {
    /** El modelo entrenado sintetico ordeno los resultados (si no, motor por reglas). */
    val trainedModel: Boolean get() = algorithmVersion == RouteRecommendationRules.MODEL_VERSION
}

sealed interface RecommendationOutcome {
    data object Disabled : RecommendationOutcome
    data class InvalidInput(val message: String) : RecommendationOutcome
    data class Success(val result: RecommendationResult) : RecommendationOutcome
    data object SessionInvalid : RecommendationOutcome
    data object SessionChanged : RecommendationOutcome
    data class Failed(val message: String) : RecommendationOutcome
}

object RouteRecommendationRules {
    const val RULES_VERSION = "content-rules-v1"
    const val MODEL_VERSION = "synthetic-logreg-v1"
    /** algorithmVersion es dinamico: se acepta cualquier identificador con formato seguro. */
    val VERSION_PATTERN = Regex("[A-Za-z0-9._-]{1,64}")
    const val MAX_RESULTS = 50
    const val MIN_SEATS = 1
    const val MAX_SEATS = 4
    const val MAX_DAYS_AHEAD = 30L
    const val MIN_DISTANCE_KM = 0.05
    const val SYNTHETIC_SOURCE = "synthetic-public-fixtures"

    /** Razones conocidas del contrato, en lenguaje del usuario. Las desconocidas no se muestran. */
    val REASONS = mapOf(
        "route_order_compatible" to "Va en el mismo sentido que tu viaje",
        "scheduled_trip" to "Viaje programado",
        "seats_available" to "Hay lugares disponibles",
        "pickup_within_1_km" to "Te recoge a menos de 1 km",
        "dropoff_within_1_km" to "Te deja a menos de 1 km de tu destino",
        "departure_within_15_min" to "Sale a menos de 15 min de tu hora",
        "synthetic_model_rank" to "Ordenado por el modelo de IA (datos sintéticos)"
    )

    fun haversineKm(a: GeoPointDto, b: GeoPointDto): Double {
        val r = 6371.0
        val dLat = Math.toRadians(b.latitude - a.latitude)
        val dLng = Math.toRadians(b.longitude - a.longitude)
        val h = sin(dLat / 2).pow(2) + cos(Math.toRadians(a.latitude)) * cos(Math.toRadians(b.latitude)) * sin(dLng / 2).pow(2)
        return 2 * r * asin(sqrt(h))
    }

    fun validCoordinate(p: GeoPointDto): Boolean =
        p.latitude.isFinite() && p.longitude.isFinite() && p.latitude in -90.0..90.0 && p.longitude in -180.0..180.0
}

object RouteRecommendationMessages {
    const val DISABLED = "Las sugerencias de viaje todavía no están disponibles en esta versión."
    const val INVALID_SEATS = "Elige de 1 a 4 asientos."
    const val INVALID_DEPARTURE = "Elige una hora de salida futura, dentro de los próximos 30 días."
    const val INVALID_POINTS = "Revisa el origen y el destino: deben ser distintos y válidos."
    const val SESSION = "Tu sesión ya no es válida. Inicia sesión de nuevo."
    const val INVALID_RESPONSE = "No pudimos mostrar las sugerencias porque la respuesta no es válida."
}

class RouteRecommendationRepository(
    private val api: RouteRecommendationApiService,
    private val session: BackendSessionState,
    private val tokenStore: SecureTokenStore,
    val enabled: Boolean,
    private val now: () -> OffsetDateTime = { OffsetDateTime.now() }
) {
    private val gson = Gson()

    suspend fun recommend(
        origin: GeoPointDto,
        destination: GeoPointDto,
        desiredDeparture: OffsetDateTime,
        requiredSeats: Int
    ): RecommendationOutcome {
        if (!enabled) return RecommendationOutcome.Disabled

        if (requiredSeats !in RouteRecommendationRules.MIN_SEATS..RouteRecommendationRules.MAX_SEATS) {
            return RecommendationOutcome.InvalidInput(RouteRecommendationMessages.INVALID_SEATS)
        }
        val current = now()
        if (!desiredDeparture.isAfter(current) ||
            desiredDeparture.isAfter(current.plusDays(RouteRecommendationRules.MAX_DAYS_AHEAD))
        ) {
            return RecommendationOutcome.InvalidInput(RouteRecommendationMessages.INVALID_DEPARTURE)
        }
        if (!RouteRecommendationRules.validCoordinate(origin) || !RouteRecommendationRules.validCoordinate(destination) ||
            RouteRecommendationRules.haversineKm(origin, destination) < RouteRecommendationRules.MIN_DISTANCE_KM
        ) {
            return RecommendationOutcome.InvalidInput(RouteRecommendationMessages.INVALID_POINTS)
        }

        val binding = try {
            session.bind(tokenStore.read())
        } catch (_: IllegalStateException) {
            return RecommendationOutcome.SessionInvalid
        }

        val request = RecommendationRequestDto(
            origin, destination,
            desiredDeparture.format(DateTimeFormatter.ISO_OFFSET_DATE_TIME),
            requiredSeats
        )
        val response = try {
            api.recommendRoutes(binding.authorizationHeader(), request, binding)
        } catch (_: InterruptedIOException) {
            return RecommendationOutcome.Failed(BackendErrorHandler.TIMEOUT)
        } catch (_: IOException) {
            return RecommendationOutcome.Failed(BackendErrorHandler.OFFLINE)
        }

        if (!session.isCurrent(binding)) {
            response.body()?.close(); response.errorBody()?.close()
            return RecommendationOutcome.SessionChanged
        }

        if (response.code() != 200) {
            response.body()?.close(); response.errorBody()?.close()
            val retryAfter = response.headers()["Retry-After"]?.trim()?.toLongOrNull()?.takeIf { it >= 0 }
            return if (response.code() == 401) RecommendationOutcome.SessionInvalid
            else RecommendationOutcome.Failed(BackendErrorHandler.messageFor(response.code(), retryAfter))
        }

        val source = response.headers()["X-Rutitas-Source"]
        val dto = try {
            response.body()?.use { body ->
                if (body.contentLength() > MAX_BODY_BYTES) null
                else gson.fromJson(body.charStream(), RecommendationResponseDto::class.java)
            }
        } catch (_: JsonParseException) {
            null
        } catch (_: IOException) {
            null
        }
        val result = dto?.let { validate(it, requiredSeats, source) }
            ?: return RecommendationOutcome.Failed(RouteRecommendationMessages.INVALID_RESPONSE)
        return RecommendationOutcome.Success(result)
    }

    /** Falla cerrada: cualquier dato fuera de contrato invalida toda la respuesta. */
    internal fun validate(dto: RecommendationResponseDto, requiredSeats: Int, source: String?): RecommendationResult? {
        val version = dto.algorithmVersion ?: return null
        if (!RouteRecommendationRules.VERSION_PATTERN.matches(version)) return null
        val list = dto.recommendations ?: return null
        if (list.size > RouteRecommendationRules.MAX_RESULTS) return null
        val seen = HashSet<String>()
        val items = list.map { item ->
            val id = item.tripId?.takeIf { it.isNotBlank() && it.length <= 128 } ?: return null
            if (!seen.add(id)) return null
            val score = item.score?.takeIf { it.isFinite() && it in 0.0..100.0 } ?: return null
            val pickup = item.pickupDistanceKm?.takeIf { it.isFinite() && it >= 0 } ?: return null
            val dropoff = item.dropoffDistanceKm?.takeIf { it.isFinite() && it >= 0 } ?: return null
            val diff = item.departureDifferenceMinutes?.takeIf { it.isFinite() && it >= 0 } ?: return null
            val seats = item.availableSeats?.takeIf { it in requiredSeats..RouteRecommendationRules.MAX_SEATS } ?: return null
            if (item.algorithmVersion != version) return null
            val reasons = (item.reasons ?: return null).mapNotNull { RouteRecommendationRules.REASONS[it] }
            RouteRecommendation(id, score, pickup, dropoff, diff, seats, reasons)
        }
        return RecommendationResult(items, version, source == RouteRecommendationRules.SYNTHETIC_SOURCE)
    }

    private companion object {
        const val MAX_BODY_BYTES = 256L * 1024L
    }
}

/** Utilidad para la interfaz: diferencia legible de minutos. */
fun departureDifferenceLabel(minutes: Double): String {
    val m = Duration.ofSeconds((minutes * 60).toLong()).toMinutes()
    return if (m < 60) "$m min de diferencia" else "${m / 60} h ${m % 60} min de diferencia"
}
