package mx.edu.uttt.rutitas.network

import com.google.gson.Gson
import com.google.gson.JsonParseException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

/** ANDROID-071.20: respuestas incompletas se rechazan antes de llegar a la pantalla. */
class BackendRecurringReadValidationTest {

    private val gson = Gson()
    private val location = """{"name":"Origen","lat":19.0,"lng":-99.0}"""
    private val pickup = """{"pickupPointId":"p1","location":$location,"order":0}"""

    private fun publication(extra: String = "") =
        """{"publishedRouteId":"r1","origin":$location,"destination":$location,"recurring":true,"days":["MON"],"departureLocalTime":"08:00","timeZoneId":"America/Mexico_City","defaultCapacity":3,"status":"PUBLISHED","version":1,"pickupPoints":[$pickup]$extra}"""

    private fun trip() =
        """{"tripInstanceId":"t1","publishedRouteId":"r1","serviceDate":"2026-12-10","departureAtUtc":"2026-12-10T14:00:00Z","timeZoneId":"America/Mexico_City","capacity":3,"availableSeats":2,"occupiedSeats":1,"status":"SCHEDULED","bookingEnabled":true,"version":1,"conditionsVersion":1,"departureLocalTime":"08:00","origin":$location,"destination":$location,"pickupPoints":[]}"""

    private fun page(items: String, page: Int = 1, size: Int = 20) =
        """{"items":[$items],"page":$page,"pageSize":$size,"total":1,"totalPages":1}"""

    private fun publications(json: String) =
        BackendRecurringReadValidation.publications(gson.fromJson(json, BackendPublishedRoutePageReadDto::class.java))

    @Test fun completePagesPass() {
        assertEquals(1, publications(page(publication())).items.size)
        assertEquals(1, BackendRecurringReadValidation.trips(gson.fromJson(page(trip()), BackendTripPageReadDto::class.java)).items.size)
        val driver = """{"bookingId":"b1","tripInstanceId":"t1","seats":1,"status":"CONFIRMED","createdAtUtc":"2026-12-09T00:00:00Z","cancelledAtUtc":null}"""
        assertEquals(1, BackendRecurringReadValidation.driverBookings(gson.fromJson(page(driver), BackendDriverBookingPageReadDto::class.java)).items.size)
    }

    @Test fun missingItemsIsInvalid() {
        assertThrows(JsonParseException::class.java) {
            publications("""{"page":1,"pageSize":20,"total":0,"totalPages":0}""")
        }
    }

    @Test fun nullItemOrMoreItemsThanPageSizeIsInvalid() {
        assertThrows(JsonParseException::class.java) { publications(page("null")) }
        assertThrows(JsonParseException::class.java) { publications(page(publication() + "," + publication(), size = 1)) }
        assertThrows(JsonParseException::class.java) { publications(page(publication(), page = 0)) }
    }

    @Test fun missingRequiredPublicationFieldsAreInvalid() {
        listOf("publishedRouteId", "origin", "status", "days", "pickupPoints").forEach { field ->
            val broken = publication().replace(Regex("\"$field\":(\\[[^\\]]*\\]|\\{[^}]*\\}|\"[^\"]*\"),?"), "")
            assertThrows("Sin $field", JsonParseException::class.java) { publications(page(broken)) }
        }
    }

    @Test fun outOfRangeCoordinatesAreInvalid() {
        val broken = publication().replaceFirst("\"lat\":19.0", "\"lat\":190.0")
        assertThrows(JsonParseException::class.java) { publications(page(broken)) }
    }

    @Test fun bookingWithoutAcceptedConditionsIsInvalid() {
        val booking = """{"bookingId":"b1","tripInstanceId":"t1","seats":1,"status":"CONFIRMED","createdAtUtc":"2026-12-09T00:00:00Z","cancelledAtUtc":null}"""
        assertThrows(JsonParseException::class.java) {
            BackendRecurringReadValidation.myBookings(gson.fromJson(page(booking), BackendBookingPageReadDto::class.java))
        }
    }

    @Test fun invalidResponseMapsToSafeMessage() {
        val error = assertThrows(JsonParseException::class.java) { publications(page("null")) }
        assertEquals(BackendErrorHandler.INVALID_RESPONSE, BackendErrorHandler.from(error).message)
    }
}
