package mx.edu.uttt.rutitas.network

import com.google.gson.JsonObject
import mx.edu.uttt.rutitas.recurring.c08.C08Fingerprint

/**
 * Fingerprint candidato OpenAPI 0.3.
 *
 * Implementacion limitada a CREATE_BOOKING y CANCEL_BOOKING.
 * No emite credenciales ni realiza solicitudes HTTP.
 */
object BackendBookingFingerprint {

    fun canonicalCreateBooking(
        tripId: String,
        request: CreateBackendBookingRequestDto
    ): String = C08Fingerprint.canonical(
        operation = "CREATE_BOOKING",
        resourceId = tripId,
        body = bookingBody(request)
    )

    fun canonicalCancelBooking(bookingId: String): String =
        C08Fingerprint.canonical("CANCEL_BOOKING", bookingId, null)

    private fun bookingBody(
        request: CreateBackendBookingRequestDto
    ): ByteArray = JsonObject().apply {
        addProperty("seats", request.seats)
        addProperty("pickupPointId", request.pickupPointId)
        addProperty(
            "acceptedConditionsVersion",
            request.acceptedConditionsVersion
        )
    }.toString().toByteArray(Charsets.UTF_8)

    fun createBooking(
        tripId: String,
        request: CreateBackendBookingRequestDto
    ): String = C08Fingerprint.compute(
        "CREATE_BOOKING",
        tripId,
        bookingBody(request)
    )

    fun cancelBooking(
        bookingId: String
    ): String = C08Fingerprint.compute("CANCEL_BOOKING", bookingId, null)
}
