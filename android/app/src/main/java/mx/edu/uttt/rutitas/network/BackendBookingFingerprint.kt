package mx.edu.uttt.rutitas.network

import java.security.MessageDigest

/**
 * Fingerprint candidato OpenAPI 0.3.
 *
 * Implementacion limitada a CREATE_BOOKING y CANCEL_BOOKING.
 * No emite credenciales ni realiza solicitudes HTTP.
 */
object BackendBookingFingerprint {

    private val idPattern = Regex("^[A-Za-z0-9_-]{1,64}$")

    fun canonicalCreateBooking(
        tripId: String,
        request: CreateBackendBookingRequestDto
    ): String {
        require(idPattern.matches(tripId)) { "ID de viaje invalido." }
        require(idPattern.matches(request.pickupPointId)) {
            "ID de abordaje invalido."
        }

        val payload = "{\"acceptedConditionsVersion\":" +
            request.acceptedConditionsVersion +
            ",\"pickupPointId\":\"" + request.pickupPointId +
            "\",\"seats\":" + request.seats + "}"

        return "{\"contract\":\"0.3\"," +
            "\"method\":\"POST\"," +
            "\"operation\":\"CREATE_BOOKING\"," +
            "\"path\":\"/api/v1/trips/$tripId/bookings\"," +
            "\"payload\":$payload," +
            "\"resourceId\":\"$tripId\"}"
    }

    fun canonicalCancelBooking(bookingId: String): String {
        require(idPattern.matches(bookingId)) {
            "ID de reserva invalido."
        }

        return "{\"contract\":\"0.3\"," +
            "\"method\":\"POST\"," +
            "\"operation\":\"CANCEL_BOOKING\"," +
            "\"path\":\"/api/v1/bookings/$bookingId/cancel\"," +
            "\"payload\":null," +
            "\"resourceId\":\"$bookingId\"}"
    }

    fun sha256(canonical: String): String {
        val bytes = MessageDigest.getInstance("SHA-256")
            .digest(canonical.toByteArray(Charsets.UTF_8))

        return bytes.joinToString("") {
            "%02x".format(it.toInt() and 0xff)
        }
    }

    fun createBooking(
        tripId: String,
        request: CreateBackendBookingRequestDto
    ): String = sha256(canonicalCreateBooking(tripId, request))

    fun cancelBooking(
        bookingId: String
    ): String = sha256(canonicalCancelBooking(bookingId))
}