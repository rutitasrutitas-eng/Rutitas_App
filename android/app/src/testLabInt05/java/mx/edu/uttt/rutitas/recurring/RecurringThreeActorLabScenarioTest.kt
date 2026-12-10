package mx.edu.uttt.rutitas.recurring

import mx.edu.uttt.rutitas.recurring.booking.BookingCommand
import mx.edu.uttt.rutitas.recurring.booking.BookingLabClient
import mx.edu.uttt.rutitas.recurring.booking.BookingIssuance
import mx.edu.uttt.rutitas.recurring.booking.BookingResult
import mx.edu.uttt.rutitas.recurring.driver.DriverIssuance
import mx.edu.uttt.rutitas.recurring.driver.DriverLocation
import mx.edu.uttt.rutitas.recurring.driver.DriverPickup
import mx.edu.uttt.rutitas.recurring.driver.DriverPublicationDraft
import mx.edu.uttt.rutitas.recurring.driver.DriverTripSchedule
import mx.edu.uttt.rutitas.recurring.driver.DriverWriteResult
import mx.edu.uttt.rutitas.recurring.driver.RecurringDriverLabClient
import mx.edu.uttt.rutitas.recurring.read.LabRead
import mx.edu.uttt.rutitas.recurring.read.RecurringReadLabClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.UUID

/** Three-actor integration contract using MockWebServer only; it never calls the recurring host. */
class RecurringThreeActorLabScenarioTest {
    private val publishIntent = UUID.fromString("10000000-0000-4000-8000-000000000001")
    private val tripIntent = UUID.fromString("10000000-0000-4000-8000-000000000002")
    private val passengerOneIntent = UUID.fromString("20000000-0000-4000-8000-000000000001")
    private val passengerTwoIntent = UUID.fromString("30000000-0000-4000-8000-000000000001")
    private val clock = Clock.fixed(Instant.parse("2026-12-07T07:00:00Z"), ZoneOffset.UTC)

    private fun issued(id: UUID, key: String) = MockResponse().setBody(
        """{"intentId":"$id","idempotencyKey":"$key","issuedAtUtc":"2026-12-07T07:00:00Z","admissionExpiresAtUtc":"2026-12-08T07:00:00Z"}"""
    )
    private fun saved(status: Int, json: String) = MockResponse().setResponseCode(status)
        .addHeader("Idempotency-Replayed", "false").setBody(json)
    private val publication = """{"publishedRouteId":"pub-1","version":1,"status":"PUBLISHED","projection":"OWNER","recurring":false,"days":[],"departureLocalTime":"10:00","defaultCapacity":3,"defaultPricePerSeat":{"amountMinor":1200,"currency":"MXN"},"defaultOperationalDurationMinutes":60,"defaultWaitMinutes":5,"pickupPoints":[{"pickupPointId":"pickup-1","location":{"name":"Punto LAB","lat":19.5,"lng":-99.0},"order":0}]}"""
    private val trip = """{"tripInstanceId":"trip-1","publishedRouteId":"pub-1","departureAtUtc":"2026-12-08T16:00:00Z","capacity":3,"occupiedSeats":2,"availableSeats":1,"status":"SCHEDULED","bookingEnabled":true,"conditionsVersion":1,"pricePerSeat":{"amountMinor":1200,"currency":"MXN"},"pickupPoints":[{"pickupPointId":"pickup-1","location":{"name":"Punto LAB","lat":19.5,"lng":-99.0}}]}"""

    private fun confirmedBooking(id: String) =
        """{"bookingId":"$id","tripInstanceId":"trip-1","seats":1,"status":"CONFIRMED","acceptedConditions":{"seats":1,"conditionsVersion":1,"pickupPoint":{"pickupPointId":"pickup-1"}}}"""

    private fun passengerBookings(id: String) =
        """{"items":[{"bookingId":"$id","tripInstanceId":"trip-1","seats":1,"status":"CONFIRMED","acceptedConditions":{"seats":1,"conditionsVersion":1,"pickupPoint":{"pickupPointId":"pickup-1"},"pricePerSeat":{"amountMinor":1200,"currency":"MXN"},"total":{"amountMinor":1200,"currency":"MXN"}}}],"page":1,"pageSize":20,"total":1,"totalPages":1}"""

    @Test fun syntheticDriverAndTwoPassengersCompleteCandidateFlowWithoutExternalHost() = MockWebServer().use { server ->
        server.start()
        val base = server.url("/api/v1/").newBuilder().host("127.0.0.1").build()
        val driverToken = "synthetic-driver-bearer"
        val passengerOneToken = "synthetic-passenger-one-bearer"
        val passengerTwoToken = "synthetic-passenger-two-bearer"
        val driver = RecurringDriverLabClient(base, driverToken, clock, mutationsEnabled = true)
        val driverReads = RecurringReadLabClient(base, driverToken)
        // Explicitly enabled only for this synthetic MockWebServer contract fixture.
        val passengerOne = BookingLabClient(base, passengerOneToken, writesEnabled = true)
        val passengerTwo = BookingLabClient(base, passengerTwoToken, writesEnabled = true)

        server.enqueue(issued(publishIntent, "driver-publication-key-" + "a".repeat(32)))
        server.enqueue(saved(201, publication))
        server.enqueue(issued(tripIntent, "driver-trip-key-" + "b".repeat(32)))
        server.enqueue(saved(201, """{"tripInstanceId":"trip-1","publishedRouteId":"pub-1","version":1}"""))
        server.enqueue(issued(passengerOneIntent, "passenger-one-key-" + "c".repeat(32)))
        server.enqueue(saved(201, confirmedBooking("booking-1")))
        server.enqueue(issued(passengerTwoIntent, "passenger-two-key-" + "d".repeat(32)))
        server.enqueue(saved(201, confirmedBooking("booking-2")))
        server.enqueue(MockResponse().setBody(passengerBookings("booking-1")))
        server.enqueue(MockResponse().setBody(passengerBookings("booking-2")))
        server.enqueue(MockResponse().setBody("""{"items":[$trip],"page":1,"pageSize":20,"total":1,"totalPages":1}"""))
        server.enqueue(MockResponse().setBody("""{"items":[{"bookingId":"booking-1","tripInstanceId":"trip-1","seats":1,"status":"CONFIRMED","createdAtUtc":"2026-12-07T07:00:00Z","cancelledAtUtc":null,"passengerId":"passenger-1","passengerDisplayName":"Passenger One Synthetic","pickupPointId":"pickup-1"},{"bookingId":"booking-2","tripInstanceId":"trip-1","seats":1,"status":"CONFIRMED","createdAtUtc":"2026-12-07T07:01:00Z","cancelledAtUtc":null,"passengerId":"passenger-2","passengerDisplayName":"Passenger Two Synthetic","pickupPointId":"pickup-1"}],"page":1,"pageSize":20,"total":2,"totalPages":1}"""))

        val publicationCommand = driver.createPublication(
            DriverPublicationDraft(
                DriverLocation("Origen LAB", 19.5, -99.0), DriverLocation("Destino LAB", 20.0, -99.2),
                recurring = false, days = emptyList(), departureLocalTime = "10:00", capacity = 3,
                priceMinor = 1200, durationMinutes = 60, waitMinutes = 5,
                pickups = listOf(DriverPickup(DriverLocation("Punto LAB", 19.5, -99.0), 0))
            ), publishIntent
        )
        assertEquals("pub-1", (driver.submit(driver.issue(publicationCommand) as DriverIssuance.Ready) as DriverWriteResult.Saved).resourceId)
        val schedule = DriverTripSchedule(LocalDate.parse("2026-12-08"), "10:00", 3, 60, 5, 1200,
            "vehicle-1", listOf("pickup-1"))
        assertEquals("trip-1", (driver.submit(driver.issue(driver.scheduleTrip("pub-1", schedule, tripIntent)) as DriverIssuance.Ready)
            as DriverWriteResult.Saved).resourceId)

        val first = passengerOne.submit(passengerOne.issue(BookingCommand.create(passengerOneIntent, "trip-1", 1, "pickup-1", 1)) as BookingIssuance.Ready)
        val second = passengerTwo.submit(passengerTwo.issue(BookingCommand.create(passengerTwoIntent, "trip-1", 1, "pickup-1", 1)) as BookingIssuance.Ready)
        assertEquals("booking-1", (first as BookingResult.Confirmed).bookingId)
        assertEquals("booking-2", (second as BookingResult.Confirmed).bookingId)

        assertEquals("booking-1", (passengerOne.let { RecurringReadLabClient(base, passengerOneToken).myBookings() } as LabRead.Ok)
            .value.items.single().id)
        assertEquals("booking-2", (RecurringReadLabClient(base, passengerTwoToken).myBookings() as LabRead.Ok)
            .value.items.single().id)
        val tripPage = driverReads.trips("pub-1", LocalDate.parse("2026-12-08"), LocalDate.parse("2026-12-08")) as LabRead.Ok
        assertEquals(1, tripPage.value.items.single().availableSeats)
        val visibleToDriver = driver.driverBookings("trip-1") as LabRead.Ok
        assertEquals(2, visibleToDriver.value.total)
        assertTrue(visibleToDriver.value.items.all { it.seats == 1 && it.status == "CONFIRMED" })
        assertFalse(visibleToDriver.value.items.toString().contains("Passenger One Synthetic"))
        assertFalse(visibleToDriver.value.items.toString().contains("Passenger Two Synthetic"))

        val requests = (1..server.requestCount).map { server.takeRequest() }
        assertEquals(12, requests.size)
        assertEquals("Bearer $driverToken", requests[0].getHeader("Authorization"))
        assertEquals("Bearer $passengerOneToken", requests[4].getHeader("Authorization"))
        assertEquals("Bearer $passengerTwoToken", requests[6].getHeader("Authorization"))
        assertEquals("/api/v1/trips/trip-1/bookings", requests[5].path)
        assertEquals("/api/v1/trips/trip-1/bookings", requests[7].path)
        assertEquals("/api/v1/trips/trip-1/bookings?page=1&pageSize=20", requests[11].path)
    }
}
