package mx.edu.uttt.rutitas.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class BackendBookingFingerprintTest {

    @Test
    fun createBooking_matchesBackendVector() {
        val request = CreateBackendBookingRequestDto(
            seats = 2,
            pickupPointId = "pickup-1",
            acceptedConditionsVersion = 4L
        )

        assertEquals(
            "e0162256b28b188e7f47b70c7fa4858597b18a9e1722e4ce3ba0231c4b14a951",
            BackendBookingFingerprint.createBooking("trip-1", request)
        )
    }

    @Test
    fun cancelBooking_matchesBackendVector() {
        assertEquals(
            "5bd96e98a243924092d14fdb04a5141807f04d5e56338c11e7b88147374fcf0c",
            BackendBookingFingerprint.cancelBooking("booking-1")
        )
    }

    @Test
    fun differentTrip_changesFingerprint() {
        val request = CreateBackendBookingRequestDto(
            seats = 2,
            pickupPointId = "pickup-1",
            acceptedConditionsVersion = 4L
        )

        assertEquals(
            "c09502e7632a9899527a7aae644f62b2ffa18c416511dec4b2370a60f9375155",
            BackendBookingFingerprint.createBooking("trip-2", request)
        )
    }

    @Test
    fun invalidResource_isRejected() {
        assertThrows(IllegalArgumentException::class.java) {
            BackendBookingFingerprint.cancelBooking("booking/1")
        }
    }

    @Test
    fun bookingFingerprintDelegatesToC08Canonicalization() {
        val request = CreateBackendBookingRequestDto(
            seats = 2,
            pickupPointId = "pickup-1",
            acceptedConditionsVersion = 4L
        )
        val bytes = """{"seats":2,"pickupPointId":"pickup-1","acceptedConditionsVersion":4}"""
            .toByteArray(Charsets.UTF_8)

        assertEquals(
            mx.edu.uttt.rutitas.recurring.c08.C08Fingerprint.compute(
                "CREATE_BOOKING", "trip-1", bytes
            ),
            BackendBookingFingerprint.createBooking("trip-1", request)
        )
    }
}
