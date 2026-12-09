package mx.edu.uttt.rutitas.network

/**
 * Lectura del contrato recurrente OpenAPI 0.3.0-candidate.
 * Solo consulta: no crea ni modifica recursos.
 *
 * DTOs reflejan el esquema candidato de lectura; disponibilidad del host
 * y ratificación de los contratos permanecen independientes.
 */
data class BackendRecurringLocationDto(
    val name: String,
    val lat: Double,
    val lng: Double
)

data class BackendRecurringPickupPointDto(
    val pickupPointId: String,
    val location: BackendRecurringLocationDto,
    val order: Int
)

/** Money shape from openapi-recurring-v03-candidate.yaml (minor units; MXN only). */
data class BackendRecurringMoneyDto(
    val amountMinor: Int,
    val currency: String
)

data class BackendRecurringDriverPublicDto(
    val driverPublicId: String,
    val displayName: String,
    val rating: Double? = null
) {
    override fun toString(): String = "BackendRecurringDriverPublicDto([redacted])"
}

data class BackendRecurringVehiclePublicDto(
    val vehiclePublicId: String,
    val make: String,
    val model: String,
    val color: String,
    val enabledPassengerSeats: Int
) {
    override fun toString(): String = "BackendRecurringVehiclePublicDto([redacted])"
}

data class BackendPublishedRouteReadDto(
    val publishedRouteId: String,
    val origin: BackendRecurringLocationDto,
    val destination: BackendRecurringLocationDto,
    val recurring: Boolean,
    val days: List<String>,
    val departureLocalTime: String,
    val timeZoneId: String,
    val defaultCapacity: Int,
    val status: String,
    val version: Long,
    val pickupPoints: List<BackendRecurringPickupPointDto>,
    val catalogRouteId: String? = null,
    // Owner projection fields are present only when scope=mine or the actor owns the resource.
    val defaultPricePerSeat: BackendRecurringMoneyDto? = null,
    val defaultOperationalDurationMinutes: Int? = null,
    val defaultWaitMinutes: Int? = null,
    val projection: String? = null,
    val editableFields: List<String>? = null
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
    val origin: BackendRecurringLocationDto,
    val destination: BackendRecurringLocationDto,
    val pickupPoints: List<BackendRecurringPickupPointDto>,
    val operationalDurationMinutes: Int? = null,
    val waitMinutes: Int? = null,
    val pricePerSeat: BackendRecurringMoneyDto? = null,
    val driver: BackendRecurringDriverPublicDto? = null,
    val vehicle: BackendRecurringVehiclePublicDto? = null,
    val estimatedArrivalAtUtc: String? = null,
    val projection: String? = null,
    val replacesTripInstanceId: String? = null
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

data class BackendAcceptedConditionsReadDto(
    val conditionsVersion: Long,
    val departureAtUtc: String,
    val origin: BackendRecurringLocationDto,
    val destination: BackendRecurringLocationDto,
    val pickupPoint: BackendRecurringPickupPointDto,
    val pricePerSeat: BackendRecurringMoneyDto,
    val total: BackendRecurringMoneyDto,
    val seats: Int,
    val driver: BackendRecurringDriverPublicDto,
    val vehicle: BackendRecurringVehiclePublicDto,
    val acceptedAtUtc: String
) {
    override fun toString(): String = "BackendAcceptedConditionsReadDto([redacted])"
}

data class BackendBookingReadDto(
    val bookingId: String,
    val tripInstanceId: String,
    val seats: Int,
    val status: String,
    val createdAtUtc: String,
    val cancelledAtUtc: String?,
    val acceptedConditions: BackendAcceptedConditionsReadDto
) {
    override fun toString(): String = "BackendBookingReadDto([redacted])"
}

/** The contract minimizes this projection; do not log or persist passenger identity fields. */
data class BackendDriverBookingReadDto(
    val bookingId: String,
    val tripInstanceId: String,
    val seats: Int,
    val status: String,
    val createdAtUtc: String,
    val cancelledAtUtc: String?,
    val passengerId: String? = null,
    val passengerDisplayName: String? = null,
    val pickupPointId: String? = null
) {
    override fun toString(): String = "BackendDriverBookingReadDto([redacted])"
}

data class BackendBookingPageReadDto(
    val items: List<BackendBookingReadDto>,
    val page: Int,
    val pageSize: Int,
    val total: Long,
    val totalPages: Long
)

data class BackendDriverBookingPageReadDto(
    val items: List<BackendDriverBookingReadDto>,
    val page: Int,
    val pageSize: Int,
    val total: Long,
    val totalPages: Long
)
