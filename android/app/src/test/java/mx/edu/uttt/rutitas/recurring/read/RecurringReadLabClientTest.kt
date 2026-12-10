package mx.edu.uttt.rutitas.recurring.read

import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class RecurringReadLabClientTest {
    private fun client(s: MockWebServer) = RecurringReadLabClient(s.url("/api/v1/").newBuilder().host("127.0.0.1").build(), "synthetic-bearer")
    private fun reply(body: String, status: Int = 200) = MockResponse().setResponseCode(status).setBody(body)
    private fun page(item: String, total: Int = 1) = """{"items":[$item],"page":1,"pageSize":20,"total":$total,"totalPages":1}"""
    private val trip = """{"tripInstanceId":"trip-1","publishedRouteId":"pub-1","departureAtUtc":"2026-12-08T12:00:00Z","capacity":4,"occupiedSeats":2,"availableSeats":2,"status":"SCHEDULED","bookingEnabled":true,"conditionsVersion":4,"pricePerSeat":{"amountMinor":1000,"currency":"MXN"},"pickupPoints":[{"pickupPointId":"pickup-1","location":{"name":"Synthetic"}}]}"""
    private val booking = """{"bookingId":"booking-1","tripInstanceId":"trip-1","seats":2,"status":"CONFIRMED","acceptedConditions":{"seats":2,"conditionsVersion":4,"pickupPoint":{"pickupPointId":"pickup-1"},"pricePerSeat":{"amountMinor":1000,"currency":"MXN"},"total":{"amountMinor":2000,"currency":"MXN"}}}"""
    @Test fun visiblePublications() = MockWebServer().use { s ->
        s.enqueue(reply(page("""{"publishedRouteId":"pub-1","origin":{"name":"A"},"destination":{"name":"B"},"status":"PUBLISHED","version":1}""")))
        val result = client(s).publications()
        assertTrue(result is LabRead.Ok)
        assertEquals("pub-1", (result as LabRead.Ok).value.items.single().id)
        val req = s.takeRequest(); assertEquals("GET", req.method)
        assertEquals("/api/v1/published-routes?scope=visible&page=1&pageSize=20", req.path)
        assertEquals("Bearer synthetic-bearer", req.getHeader("Authorization"))
    }
    @Test fun tripsAndCapacity() = MockWebServer().use { s ->
        s.enqueue(reply(page(trip)))
        val result = client(s).trips("pub-1", LocalDate.parse("2026-12-07"), LocalDate.parse("2026-12-08")) as LabRead.Ok
        val row = result.value.items.single(); assertEquals(2, row.availableSeats); assertTrue(row.bookingEnabled); assertEquals(4L, row.conditionsVersion)
        assertEquals("/api/v1/published-routes/pub-1/trips?from=2026-12-07&to=2026-12-08&page=1&pageSize=20", s.takeRequest().path)
    }
    @Test fun detailMustMatchRequestedId() = MockWebServer().use { s ->
        s.enqueue(reply(trip)); s.enqueue(reply(trip))
        val c = client(s); assertTrue(c.tripDetail("trip-1") is LabRead.Ok); assertSame(LabRead.Unavailable, c.tripDetail("trip-2"))
    }
    @Test fun confirmedBookingsAndMoney() = MockWebServer().use { s ->
        s.enqueue(reply(page(booking))); val result = client(s).myBookings() as LabRead.Ok
        assertEquals(2000, result.value.items.single().totalMinor); assertEquals("CONFIRMED", result.value.items.single().status)
        assertEquals("/api/v1/bookings/me?page=1&pageSize=20", s.takeRequest().path)
    }
    @Test fun rejectsInconsistentSeatsAndMoney() = MockWebServer().use { s ->
        s.enqueue(reply(trip.replace("\"availableSeats\":2", "\"availableSeats\":3")))
        s.enqueue(reply(page(booking.replace("\"amountMinor\":2000", "\"amountMinor\":1000"))))
        val c = client(s); assertSame(LabRead.Unavailable, c.tripDetail("trip-1")); assertSame(LabRead.Unavailable, c.myBookings())
    }
    @Test fun emptySuccessIsNotDeniedOrUnavailable() = MockWebServer().use { s ->
        s.enqueue(reply("""{"items":[],"page":1,"pageSize":20,"total":0,"totalPages":0}"""))
        s.enqueue(reply("""{"code":"UNAUTHENTICATED"}""",401)); s.enqueue(reply("{}",503))
        val c = client(s); assertTrue((c.myBookings() as LabRead.Ok).value.items.isEmpty())
        assertEquals(401,(c.myBookings() as LabRead.Denied).status); assertSame(LabRead.Unavailable,c.myBookings())
    }
    @Test fun rejectsDuplicatesAndWrongPage() = MockWebServer().use { s ->
        s.enqueue(reply(page("$booking,$booking",2))); s.enqueue(reply(page(booking).replace("\"page\":1", "\"page\":2")))
        val c = client(s); assertSame(LabRead.Unavailable,c.myBookings()); assertSame(LabRead.Unavailable,c.myBookings())
    }
    @Test fun neverFollowsRedirect() = MockWebServer().use { s ->
        s.enqueue(MockResponse().setResponseCode(302).addHeader("Location", s.url("/other")))
        assertSame(LabRead.Unavailable,client(s).myBookings()); assertEquals(1,s.requestCount)
    }
    @Test fun rejectsInvalidInputsBeforeNetwork() = MockWebServer().use { s ->
        val c = client(s)
        assertThrows(IllegalArgumentException::class.java) { c.tripDetail("../private") }
        assertThrows(IllegalArgumentException::class.java) { c.myBookings(size=101) }
        assertThrows(IllegalArgumentException::class.java) { c.trips("pub-1",LocalDate.parse("2026-12-01"),LocalDate.parse("2027-01-01")) }
        assertThrows(IllegalArgumentException::class.java) { RecurringReadLabClient("https://example.invalid/api/v1/".toHttpUrl(),"synthetic") }
        assertEquals(0,s.requestCount)
    }
}
