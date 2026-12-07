package mx.edu.uttt.rutitas.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class BackendBookingIntentValidatorTest {

    private val validRequest = CreateBackendBookingRequestDto(
        seats = 2,
        pickupPointId = "pickup-1",
        acceptedConditionsVersion = 4L
    )

    private val body = """{"seats":2,"pickupPointId":"pickup-1","acceptedConditionsVersion":4}"""

    private val fingerprint =
        BackendBookingFingerprint.createBooking("trip-1", validRequest)

    @Test
    fun validIntent_isAccepted() {
        val result = BackendBookingIntentValidator.validate(
            "trip-1", body, fingerprint
        )

        assertEquals(2, result.seats)
        assertEquals("pickup-1", result.pickupPointId)
        assertEquals(4L, result.acceptedConditionsVersion)
    }

    @Test
    fun modifiedSeats_areRejected() {
        val changed = body.replace(
            """"seats":2""",
            """"seats":3"""
        )

        assertThrows(IllegalStateException::class.java) {
            BackendBookingIntentValidator.validate(
                "trip-1", changed, fingerprint
            )
        }
    }

    @Test
    fun extraFields_areRejected() {
        val changed = body.dropLast(1) + ""","admin":true}"""

        assertThrows(IllegalArgumentException::class.java) {
            BackendBookingIntentValidator.validate(
                "trip-1", changed, fingerprint
            )
        }
    }

    @Test
    fun changedResource_isRejected() {
        assertThrows(IllegalStateException::class.java) {
            BackendBookingIntentValidator.validate(
                "trip-2", body, fingerprint
            )
        }
    }

    @Test
    fun canonicalC08FingerprintAcceptsEquivalentWhitespace() {
        val whitespaceChanged = "{ \"seats\":2,\"pickupPointId\":\"pickup-1\",\"acceptedConditionsVersion\":4}"

        assertEquals(
            validRequest,
            BackendBookingIntentValidator.validate("trip-1", whitespaceChanged, fingerprint)
        )
    }

    @Test
    fun duplicateJsonKeysAreRejectedBeforeModelConversion() {
        val duplicate = """{"seats":1,"seats":2,"pickupPointId":"pickup-1","acceptedConditionsVersion":4}"""

        assertThrows(IllegalArgumentException::class.java) {
            BackendBookingIntentValidator.validate("trip-1", duplicate, fingerprint)
        }
    }
}
