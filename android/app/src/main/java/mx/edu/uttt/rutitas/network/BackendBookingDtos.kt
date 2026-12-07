package mx.edu.uttt.rutitas.network

import com.google.gson.JsonObject

/**
 * Contrato candidato de reservas recurrentes.
 * Uso exclusivo del Backend de Testing autorizado.
 */
data class CreateBackendBookingRequestDto(
    val seats: Int,
    val pickupPointId: String,
    val acceptedConditionsVersion: Long
) {
    init {
        require(seats in 1..4) {
            "La reserva debe solicitar entre 1 y 4 asientos."
        }
        require(pickupPointId.isNotBlank()) {
            "El punto de abordaje es obligatorio."
        }
        require(acceptedConditionsVersion in 1..9007199254740991L) {
            "La version de condiciones no es valida."
        }
    }
}

data class BackendBookingDto(
    val bookingId: String,
    val tripInstanceId: String,
    val seats: Int,
    val status: String,
    val createdAtUtc: String,
    val cancelledAtUtc: String?,
    val acceptedConditions: JsonObject
)