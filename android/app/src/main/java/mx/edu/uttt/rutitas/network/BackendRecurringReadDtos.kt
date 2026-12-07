package mx.edu.uttt.rutitas.network

import com.google.gson.JsonObject

/**
 * Lectura del contrato recurrente OpenAPI 0.3.0-candidate.
 * Solo consulta: no crea ni modifica recursos.
 *
 * Los objetos complejos permanecen como JsonObject hasta
 * confirmar sus esquemas completos y respuestas del host.
 */
data class BackendRecurringPickupPointDto(
    val pickupPointId: String,
    val location: JsonObject,
    val order: Int
)

data class BackendPublishedRouteReadDto(
    val publishedRouteId: String,
    val origin: JsonObject,
    val destination: JsonObject,
    val recurring: Boolean,
    val days: List<String>,
    val departureLocalTime: String,
    val timeZoneId: String,
    val defaultCapacity: Int,
    val status: String,
    val version: Long,
    val pickupPoints: List<BackendRecurringPickupPointDto>
)

data class BackendTripInstanceReadDto(
    val tripInstanceId: String,
    val publishedRouteId: String,
    val serviceDate: String,
    val departureAtUtc: String,
    val timeZoneId: String,
    val capacity: Int,
    val availableSeats: Int,
    val occupiedSeats: Int,
    val status: String,
    val bookingEnabled: Boolean,
    val bookingDisabledReason: String?,
    val version: Long,
    val conditionsVersion: Long,
    val departureLocalTime: String,
    val origin: JsonObject,
    val destination: JsonObject,
    val pickupPoints: List<BackendRecurringPickupPointDto>
)

data class BackendPublishedRoutePageReadDto(
    val items: List<BackendPublishedRouteReadDto>,
    val page: Int,
    val pageSize: Int,
    val total: Long,
    val totalPages: Long
)

data class BackendTripPageReadDto(
    val items: List<BackendTripInstanceReadDto>,
    val page: Int,
    val pageSize: Int,
    val total: Long,
    val totalPages: Long
)