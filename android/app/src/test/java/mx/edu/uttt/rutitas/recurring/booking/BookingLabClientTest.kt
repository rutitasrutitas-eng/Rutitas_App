package mx.edu.uttt.rutitas.recurring.booking

import com.google.gson.JsonParser
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.Assert.*
import org.junit.Test
import java.util.UUID

class BookingLabClientTest {
    private val id = UUID.fromString("11111111-2222-4333-8444-555555555555")
    private val key = "synthetic-credential-" + "x".repeat(32)
    private fun create() = BookingCommand.create(id, "trip-1", 2, "pickup-1", 4)
    private fun client(s: MockWebServer, writesEnabled: Boolean = true) = BookingLabClient(
        s.url("/api/v1/").newBuilder().host("127.0.0.1").build(), "synthetic-bearer", writesEnabled
    )
    private fun issued() = MockResponse().setBody("""{"intentId":"$id","idempotencyKey":"$key","issuedAtUtc":"2026-12-07T07:00:00Z","admissionExpiresAtUtc":"2026-12-08T07:00:00Z"}""")
    private fun confirmed(replayed: Boolean = false, trip: String = "trip-1") = MockResponse().setResponseCode(201)
        .addHeader("Idempotency-Replayed",replayed.toString()).setBody("""{"bookingId":"booking-1","tripInstanceId":"$trip","seats":2,"status":"CONFIRMED","acceptedConditions":{"seats":2,"conditionsVersion":4,"pickupPoint":{"pickupPointId":"pickup-1"}}}""")
    private fun ready(c: BookingLabClient, command: BookingCommand) = c.issue(command) as BookingIssuance.Ready

    @Test fun recurringWritesAreDeniedByDefaultWithoutNetwork() { MockWebServer().use { s ->
        s.start()
        val c = BookingLabClient(
            s.url("/api/v1/").newBuilder().host("127.0.0.1").build(), "synthetic-bearer"
        )
        val rejected = c.issue(create()) as BookingIssuance.Rejected
        assertEquals(0, rejected.status); assertEquals("RECURRING_WRITES_DISABLED", rejected.code)
        assertEquals(0, s.requestCount)
    } }
    @Test fun createsWithExactBinding() { MockWebServer().use { s ->
        s.start(); s.enqueue(issued()); s.enqueue(confirmed()); val c = client(s)
        val r = c.submit(ready(c,create())) as BookingResult.Confirmed
        assertEquals("booking-1",r.bookingId); assertEquals(2,r.seats); assertFalse(r.replayed)
        val issue = s.takeRequest(); val write = s.takeRequest()
        assertEquals("/api/v1/idempotency/keys",issue.path)
        val json = JsonParser.parseString(issue.body.readUtf8()).asJsonObject
        assertEquals("e0162256b28b188e7f47b70c7fa4858597b18a9e1722e4ce3ba0231c4b14a951",json.get("fingerprint").asString)
        assertEquals("POST",write.method); assertEquals("/api/v1/trips/trip-1/bookings",write.path)
        assertEquals(key,write.getHeader("Idempotency-Key")); assertEquals("Bearer synthetic-bearer",write.getHeader("Authorization"))
        assertEquals("""{"seats":2,"pickupPointId":"pickup-1","acceptedConditionsVersion":4}""",write.body.readUtf8())
    } }
    @Test fun cancelsWithoutBody() { MockWebServer().use { s ->
        s.start(); s.enqueue(issued()); s.enqueue(MockResponse().setResponseCode(204).addHeader("Idempotency-Replayed","false"))
        val c = client(s); assertTrue(c.submit(ready(c,BookingCommand.cancel(id,"booking-1"))) is BookingResult.Cancelled)
        val issue = JsonParser.parseString(s.takeRequest().body.readUtf8()).asJsonObject
        assertEquals("5bd96e98a243924092d14fdb04a5141807f04d5e56338c11e7b88147374fcf0c",issue.get("fingerprint").asString)
        val write = s.takeRequest(); assertEquals("/api/v1/bookings/booking-1/cancel",write.path)
        assertEquals(0L,write.bodySize); assertNull(write.getHeader("Content-Type"))
    } }
    @Test fun uncertainWriteExplicitlyReusesKeyAndBody() { MockWebServer().use { s ->
        s.start(); s.enqueue(issued()); s.enqueue(MockResponse().setResponseCode(503).addHeader("Retry-After","0").setBody("""{"code":"RESULT_UNKNOWN"}""")); s.enqueue(confirmed(true))
        val c = client(s); val r = ready(c,create())
        assertSame(BookingResult.Unknown,c.submit(r)); assertEquals(2,s.requestCount)
        assertTrue((c.submit(r) as BookingResult.Confirmed).replayed); assertEquals(3,s.requestCount)
        s.takeRequest(); val a = s.takeRequest(); val b = s.takeRequest()
        assertEquals(a.body.readUtf8(),b.body.readUtf8()); assertEquals(a.getHeader("Idempotency-Key"),b.getHeader("Idempotency-Key"))
    } }
    @Test fun doesNotWriteWhenIssuanceUnknown() { MockWebServer().use { s ->
        s.start(); s.enqueue(MockResponse().setResponseCode(503).setBody("""{"code":"RESULT_UNKNOWN"}"""))
        assertSame(BookingIssuance.Unknown,client(s).issue(create())); assertEquals(1,s.requestCount)
    } }
    @Test fun preservesConditionsConflict() { MockWebServer().use { s ->
        s.start(); s.enqueue(issued()); s.enqueue(MockResponse().setResponseCode(409).setBody("""{"code":"CONDITIONS_CHANGED"}"""))
        val c = client(s); val r = c.submit(ready(c,create())) as BookingResult.HttpFailure
        assertEquals(409,r.status); assertEquals("CONDITIONS_CHANGED",r.code)
    } }
    @Test fun rejectsCrossSessionCredential() { MockWebServer().use { s ->
        s.start(); s.enqueue(issued()); val a = client(s); val r = ready(a,create())
        try { client(s).submit(r); fail("Cross-session submission accepted") } catch (_: IllegalArgumentException) {}
        assertEquals(1,s.requestCount)
    } }
    @Test fun rejectsMismatchedResponseAndNoRedirect() { MockWebServer().use { s ->
        s.start(); s.enqueue(issued()); s.enqueue(confirmed(trip="trip-2")); s.enqueue(MockResponse().setResponseCode(307).addHeader("Location",s.url("/other")))
        val c = client(s); val r = ready(c,create())
        assertSame(BookingResult.Unknown,c.submit(r)); assertSame(BookingResult.Unknown,c.submit(r)); assertEquals(3,s.requestCount)
    } }
    @Test fun disconnectDoesNotRetry() { MockWebServer().use { s ->
        s.start(); s.enqueue(issued()); s.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AFTER_REQUEST))
        val c = client(s); assertSame(BookingResult.Unknown,c.submit(ready(c,create()))); assertEquals(2,s.requestCount)
    } }
    @Test fun validatesInputBeforeNetwork() {
        for (seats in listOf(0,5)) {
            try { BookingCommand.create(id,"trip-1",seats,"pickup-1",4); fail("Invalid seats") } catch (_: IllegalArgumentException) {}
        }
        try { BookingCommand.create(id,"trip/1",1,"pickup-1",4); fail("Invalid path") } catch (_: IllegalArgumentException) {}
        try { BookingCommand.create(id,"trip-1",1,"pickup-1",0); fail("Invalid version") } catch (_: IllegalArgumentException) {}
    }
}
