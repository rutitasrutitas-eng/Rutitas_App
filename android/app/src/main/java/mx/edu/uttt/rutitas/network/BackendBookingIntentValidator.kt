package mx.edu.uttt.rutitas.network

import com.google.gson.JsonParser
import mx.edu.uttt.rutitas.recurring.c08.C08Fingerprint

/**
 * Valida que el contenido guardado corresponda exactamente
 * al fingerprint de CREATE_BOOKING.
 *
 * No emite claves ni realiza operaciones HTTP.
 */
object BackendBookingIntentValidator {

    fun validate(
        tripId: String,
        bodyJson: String,
        expectedFingerprint: String
    ): CreateBackendBookingRequestDto {
        require(expectedFingerprint.matches(Regex("[a-f0-9]{64}"))) {
            "Fingerprint invalido."
        }

        val rawBody = bodyJson.toByteArray(Charsets.UTF_8)
        // Validate UTF-8/JSON depth/duplicate keys through the shared C08 parser
        // before Gson converts the request into a model.
        C08Fingerprint.canonical("CREATE_BOOKING", tripId, rawBody)

        val body = JsonParser.parseString(bodyJson).asJsonObject

        require(
            body.keySet() == setOf(
                "seats",
                "pickupPointId",
                "acceptedConditionsVersion"
            )
        ) {
            "El cuerpo no coincide con el contrato."
        }

        fun integerField(name: String): Long {
            val value = body.get(name)

            require(value.isJsonPrimitive && value.asJsonPrimitive.isNumber) {
                "Campo numerico invalido: $name"
            }

            val raw = value.asString

            require(raw.matches(Regex("(0|[1-9][0-9]*)"))) {
                "Formato numerico no admitido: $name"
            }

            return raw.toLongOrNull()
                ?: throw IllegalArgumentException("Numero fuera de rango.")
        }

        val pickup = body.get("pickupPointId")

        require(pickup.isJsonPrimitive && pickup.asJsonPrimitive.isString) {
            "Punto de abordaje invalido."
        }

        val seats = integerField("seats")
        require(seats in 1L..4L)

        val request = CreateBackendBookingRequestDto(
            seats = seats.toInt(),
            pickupPointId = pickup.asString,
            acceptedConditionsVersion = integerField(
                "acceptedConditionsVersion"
            )
        )

        val rawFingerprint = C08Fingerprint.compute(
            "CREATE_BOOKING",
            tripId,
            rawBody
        )
        check(rawFingerprint == expectedFingerprint) {
            "La representacion canonica del cuerpo no coincide."
        }

        val actual = BackendBookingFingerprint.createBooking(
            tripId,
            request
        )

        check(actual == expectedFingerprint) {
            "La intencion y su fingerprint no coinciden."
        }

        return request
    }
}
