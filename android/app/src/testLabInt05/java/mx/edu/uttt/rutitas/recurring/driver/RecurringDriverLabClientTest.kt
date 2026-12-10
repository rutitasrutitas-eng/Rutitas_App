package mx.edu.uttt.rutitas.recurring.driver

import com.google.gson.JsonParser
import mx.edu.uttt.rutitas.recurring.c08.C08Intent
import mx.edu.uttt.rutitas.recurring.read.LabRead
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.Assert.*
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.time.LocalDate
import java.util.UUID

class RecurringDriverLabClientTest {
    private val intent = UUID.fromString("22222222-3333-4444-8555-666666666666")
    private val key = "synthetic-driver-key-" + "x".repeat(32)
    private val clock = Clock.fixed(Instant.parse("2026-12-07T07:00:00Z"), ZoneOffset.UTC)
    private fun client(server: MockWebServer) = RecurringDriverLabClient(
        server.url("/api/v1/").newBuilder().host("127.0.0.1").build(),
        "synthetic-driver-bearer", clock, mutationsEnabled = true)
    private fun issued() = MockResponse().setResponseCode(200).setBody(
        """{"intentId":"$intent","idempotencyKey":"$key","issuedAtUtc":"2026-12-07T07:00:00Z","admissionExpiresAtUtc":"2026-12-08T07:00:00Z"}""")
    private fun draft() = DriverPublicationDraft(
        DriverLocation("Origen LAB", 19.5, -99.0), DriverLocation("Destino LAB", 20.0, -99.2),
        false, emptyList(), "10:00", 3, 1200, 60, 5,
        listOf(DriverPickup(DriverLocation("Punto LAB", 19.5, -99.0), 0)))
    private fun owner(id: String = "pub-1", version: Int = 1) = """{"publishedRouteId":"$id","version":$version,"status":"PUBLISHED","projection":"OWNER","recurring":false,"days":[],"departureLocalTime":"10:00","defaultCapacity":3,"defaultPricePerSeat":{"amountMinor":1200,"currency":"MXN"},"defaultOperationalDurationMinutes":60,"defaultWaitMinutes":5,"pickupPoints":[{"pickupPointId":"pickup-1","location":{"name":"Punto LAB","lat":19.5,"lng":-99.0},"order":0}]}"""
    private fun page(item: String) = """{"items":[$item],"page":1,"pageSize":20,"total":1,"totalPages":1}"""

    @Test fun createPublicationUsesC08AndExactCandidateBody() = MockWebServer().use { server ->
        server.start(); server.enqueue(issued()); server.enqueue(MockResponse().setResponseCode(201)
            .addHeader("Idempotency-Replayed", "false").setBody(owner()))
        val c = client(server); val cmd = c.createPublication(draft(), intent)
        assertEquals("CREATE_PUBLICATION", cmd.intent.operation)
        val ready = c.issue(cmd) as DriverIssuance.Ready
        val saved = c.submit(ready) as DriverWriteResult.Saved
        assertEquals("pub-1", saved.resourceId); assertEquals(listOf("pickup-1"), saved.pickupPointIds)
        val issue = server.takeRequest(); assertEquals("/api/v1/idempotency/keys", issue.path)
        val issuance = JsonParser.parseString(issue.body.readUtf8()).asJsonObject
        assertFalse(issuance.has("resourceId")); assertEquals("CREATE_PUBLICATION", issuance.get("operation").asString)
        val request = server.takeRequest(); assertEquals("POST", request.method)
        assertEquals("/api/v1/published-routes", request.path); assertEquals(key, request.getHeader("Idempotency-Key"))
        val requestBytes = request.body.readByteArray()
        assertEquals(cmd.intent.fingerprint, C08Intent.prepare(intent, "CREATE_PUBLICATION", null, requestBytes).fingerprint)
        assertEquals(cmd.intent.fingerprint, issuance.get("fingerprint").asString)
        val json = JsonParser.parseString(requestBytes.toString(Charsets.UTF_8)).asJsonObject
        assertTrue(json.get("catalogRouteId").isJsonNull); assertEquals("America/Mexico_City", json.get("timeZoneId").asString)
        assertFalse(json.get("recurring").asBoolean); assertEquals(0, json.getAsJsonArray("days").size())
        assertEquals(19.5, json.getAsJsonObject("origin").get("lat").asDouble, 0.0)
    }

    @Test fun updatePublicationBindsExpectedVersionAndDoesNotTouchTrips() = MockWebServer().use { server ->
        server.start(); server.enqueue(issued()); server.enqueue(MockResponse().setResponseCode(200)
            .addHeader("Idempotency-Replayed", "false").setBody(owner(version = 2)))
        val c = client(server); val cmd = c.updatePublication("pub-1", DriverPublicationUpdate(1, capacity = 4), intent)
        assertEquals("UPDATE_PUBLICATION", cmd.intent.operation)
        assertEquals("pub-1", (c.submit((c.issue(cmd) as DriverIssuance.Ready)) as DriverWriteResult.Saved).resourceId)
        server.takeRequest(); val request = server.takeRequest()
        assertEquals("PATCH", request.method); assertEquals("/api/v1/published-routes/pub-1", request.path)
        val body = JsonParser.parseString(request.body.readUtf8()).asJsonObject
        assertEquals(1, body.get("expectedVersion").asInt); assertEquals(4, body.get("defaultCapacity").asInt)
        assertEquals(2, body.size())
    }

    @Test fun schedulesOnlyOneScheduledTrip() = MockWebServer().use { server ->
        server.start(); server.enqueue(issued()); server.enqueue(MockResponse().setResponseCode(201)
            .addHeader("Idempotency-Replayed", "false")
            .setBody("""{"tripInstanceId":"trip-1","publishedRouteId":"pub-1","version":1}"""))
        val c = client(server)
        val cmd = c.scheduleTrip("pub-1", DriverTripSchedule(LocalDate.parse("2026-12-08"), "10:00", 3,
            60, 5, 1200, "vehicle-1", listOf("pickup-1")), intent)
        assertEquals("CREATE_TRIP", cmd.intent.operation); assertEquals("pub-1", cmd.intent.resourceId)
        assertEquals("trip-1", (c.submit((c.issue(cmd) as DriverIssuance.Ready)) as DriverWriteResult.Saved).resourceId)
        server.takeRequest(); val request = server.takeRequest()
        assertEquals("/api/v1/published-routes/pub-1/trips", request.path)
        val body = JsonParser.parseString(request.body.readUtf8()).asJsonObject
        assertEquals("SCHEDULED", body.get("mode").asString); assertFalse(body.has("replacesTripInstanceId"))
        assertEquals(listOf("pickup-1"), body.getAsJsonArray("pickupPointIds").map { it.asString })
    }

    @Test fun unknownC08IssuanceDoesNotSendMutationOrRetry() = MockWebServer().use { server ->
        server.start(); server.enqueue(MockResponse().setResponseCode(503).addHeader("Retry-After", "0")
            .setBody("""{"code":"RESULT_UNKNOWN"}""")); server.enqueue(issued())
        val c = client(server); val command = c.createPublication(draft(), intent)
        assertSame(DriverIssuance.Unknown, c.issue(command)); assertEquals(1, server.requestCount)
        assertTrue(c.issue(command) is DriverIssuance.Ready); assertEquals(2, server.requestCount)
        assertEquals(server.takeRequest().body.readUtf8(), server.takeRequest().body.readUtf8())
    }

    @Test fun uncertainMutationCanOnlyRecoverWithSameReadyHandleAndBody() = MockWebServer().use { server ->
        server.start(); server.enqueue(issued()); server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AFTER_REQUEST))
        server.enqueue(MockResponse().setResponseCode(201).addHeader("Idempotency-Replayed", "true").setBody(owner()))
        val c = client(server); val ready = c.issue(c.createPublication(draft(), intent)) as DriverIssuance.Ready
        assertSame(DriverWriteResult.Unknown, c.submit(ready)); assertEquals(2, server.requestCount)
        val replay = c.submit(ready) as DriverWriteResult.Saved; assertTrue(replay.replayed); assertEquals(3, server.requestCount)
        server.takeRequest(); val first = server.takeRequest(); val second = server.takeRequest()
        assertEquals(first.body.readUtf8(), second.body.readUtf8())
        assertEquals(first.getHeader("Idempotency-Key"), second.getHeader("Idempotency-Key"))
    }

    @Test fun noAutomaticRedirectOrTransportRetry() = MockWebServer().use { server ->
        server.start(); server.enqueue(issued()); server.enqueue(MockResponse().setResponseCode(307).addHeader("Location", server.url("/other")))
        val c = client(server); val ready = c.issue(c.createPublication(draft(), intent)) as DriverIssuance.Ready
        assertSame(DriverWriteResult.Unknown, c.submit(ready)); assertEquals(2, server.requestCount)
    }

    @Test fun readsOwnerDetailAndOnlyMinimalDriverBookingProjection() = MockWebServer().use { server ->
        server.start()
        server.enqueue(MockResponse().setBody(owner()))
        server.enqueue(MockResponse().setBody(page("""{"bookingId":"booking-1","tripInstanceId":"trip-1","passengerId":"synthetic-passenger","passengerDisplayName":"Synthetic Person","pickupPointId":"pickup-1","seats":2,"status":"CONFIRMED","createdAtUtc":"2026-12-07T07:00:00Z","cancelledAtUtc":null}""")))
        val c = client(server)
        val detail = c.ownPublication("pub-1") as LabRead.Ok
        assertEquals(1, detail.value.version); assertEquals(listOf("pickup-1"), detail.value.pickupPointIds)
        val bookings = c.driverBookings("trip-1") as LabRead.Ok
        val item = bookings.value.items.single()
        assertEquals("CONFIRMED", item.status); assertEquals(2, item.seats)
        assertFalse(item.toString().contains("Synthetic Person")); assertFalse(item.toString().contains("synthetic-passenger"))
        assertEquals("/api/v1/published-routes/pub-1", server.takeRequest().path)
        assertEquals("/api/v1/trips/trip-1/bookings?page=1&pageSize=20", server.takeRequest().path)
    }

    @Test fun cancelledDriverBookingMustOmitPassengerData() = MockWebServer().use { server ->
        server.start(); server.enqueue(MockResponse().setBody(page("""{"bookingId":"booking-1","tripInstanceId":"trip-1","seats":1,"status":"CANCELLED","createdAtUtc":"2026-12-07T07:00:00Z","cancelledAtUtc":"2026-12-07T08:00:00Z","passengerId":"must-not-appear"}""")))
        assertSame(LabRead.Unavailable, client(server).driverBookings("trip-1"))
        assertEquals(1, server.requestCount)
    }

    @Test fun rejectsInvalidInputsBeforeNetwork() = MockWebServer().use { server ->
        server.start(); val c = client(server)
        assertThrows(IllegalArgumentException::class.java) { c.createPublication(draft().copy(recurring = true, days = emptyList())) }
        assertThrows(IllegalArgumentException::class.java) { c.updatePublication("../other", DriverPublicationUpdate(1, capacity = 2)) }
        assertThrows(IllegalArgumentException::class.java) { c.scheduleTrip("pub-1", DriverTripSchedule(
            LocalDate.parse("2027-01-10"), "10:00", 3, 60, 5, 1200, "vehicle-1", listOf("pickup-1"))) }
        assertThrows(IllegalArgumentException::class.java) { RecurringDriverLabClient("https://example.invalid/api/v1/".toHttpUrl(), "synthetic", clock) }
        assertEquals(0, server.requestCount)
    }

    @Test fun buildDefaultKeepsDriverWritesDisabled() = MockWebServer().use { server ->
        server.start()
        val candidate = RecurringDriverLabClient(
            server.url("/api/v1/").newBuilder().host("127.0.0.1").build(),
            "synthetic-driver-bearer", clock
        )
        val command = candidate.createPublication(draft(), intent)
        val result = candidate.issue(command)
        assertTrue(result is DriverIssuance.Rejected)
        assertEquals("DRIVER_WRITES_DISABLED", (result as DriverIssuance.Rejected).code)
        assertEquals(0, server.requestCount)
    }

    @Test fun disabledClientCannotSubmitEvenAnIssuedCommand() = MockWebServer().use { server ->
        server.start()
        server.enqueue(issued())
        val url = server.url("/api/v1/").newBuilder().host("127.0.0.1").build()
        val testIssuer = RecurringDriverLabClient(
            url, "synthetic-driver-bearer", clock, mutationsEnabled = true
        )
        val ready = testIssuer.issue(testIssuer.createPublication(draft(), intent))
            as DriverIssuance.Ready
        val applicationClient = RecurringDriverLabClient(
            url, "synthetic-driver-bearer", clock
        )

        val result = applicationClient.submit(ready)

        assertTrue(result is DriverWriteResult.Rejected)
        assertEquals("DRIVER_WRITES_DISABLED", (result as DriverWriteResult.Rejected).code)
        assertEquals(1, server.requestCount)
        assertEquals("/api/v1/idempotency/keys", server.takeRequest().path)
    }
}
