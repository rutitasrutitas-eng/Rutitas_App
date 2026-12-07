package mx.edu.uttt.rutitas.recurring.c08

import com.google.gson.JsonParser
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.Assert.*
import org.junit.Test
import java.util.UUID

class C08IssuerClientTest {
    private val id = UUID.fromString("11111111-2222-4333-8444-555555555555")
    private val token = "synthetic-lab-bearer"
    private val key = "synthetic-lab-credential-" + "x".repeat(32)
    private fun intent() = C08Intent.prepare(id, "CREATE_BOOKING", "trip-1",
        "{\"seats\":2,\"pickupPointId\":\"pickup-1\",\"acceptedConditionsVersion\":4}".toByteArray())
    private fun client(server: MockWebServer) = C08IssuerClient(server.url("/api/v1/").newBuilder().host("127.0.0.1").build())
    private fun success(returned: UUID = id) = MockResponse().setResponseCode(200).setBody(
        """{"intentId":"$returned","idempotencyKey":"$key","issuedAtUtc":"2026-12-07T07:00:00Z","admissionExpiresAtUtc":"2026-12-08T07:00:00Z"}""")
    @Test fun issuesExactBinding() { MockWebServer().use { server ->
        server.start(); server.enqueue(success())
        val result = client(server).issue(intent(), token) as C08IssueResult.Issued
        assertEquals(id, result.intentId); assertEquals(key, result.credential)
        assertFalse(result.toString().contains(key))
        val request = server.takeRequest()
        assertEquals("POST", request.method); assertEquals("/api/v1/idempotency/keys", request.path)
        assertEquals("Bearer $token", request.getHeader("Authorization"))
        val json = JsonParser.parseString(request.body.readUtf8()).asJsonObject
        assertEquals(setOf("intentId", "operation", "resourceId", "fingerprint"), json.keySet())
        assertEquals(id.toString(), json.get("intentId").asString)
        assertEquals("CREATE_BOOKING", json.get("operation").asString)
        assertEquals("trip-1", json.get("resourceId").asString)
        assertEquals("e0162256b28b188e7f47b70c7fa4858597b18a9e1722e4ce3ba0231c4b14a951", json.get("fingerprint").asString)
    } }
    @Test fun createPublicationOmitsResource() { MockWebServer().use { server ->
        server.start(); server.enqueue(success())
        val i = C08Intent.prepare(id,"CREATE_PUBLICATION",null,"{}".toByteArray())
        assertTrue(client(server).issue(i,token) is C08IssueResult.Issued)
        assertFalse(JsonParser.parseString(server.takeRequest().body.readUtf8()).asJsonObject.has("resourceId"))
    } }
    @Test fun uncertainResponseDoesNotAutoRetry() { MockWebServer().use { server ->
        server.start(); server.enqueue(MockResponse().setResponseCode(503).addHeader("Retry-After", "0").setBody("""{"code":"RESULT_UNKNOWN"}""")); server.enqueue(success())
        val c = client(server); val i = intent()
        assertSame(C08IssueResult.Unknown,c.issue(i,token)); assertEquals(1,server.requestCount)
        assertTrue(c.issue(i,token) is C08IssueResult.Issued)
        assertEquals(server.takeRequest().body.readUtf8(),server.takeRequest().body.readUtf8())
    } }
    @Test fun rejectsWrongIntentAndOversizedResponse() { MockWebServer().use { server ->
        server.start(); server.enqueue(success(UUID.randomUUID())); server.enqueue(MockResponse().setBody("x".repeat(8193)))
        val c = client(server)
        assertSame(C08IssueResult.Unknown,c.issue(intent(),token)); assertSame(C08IssueResult.Unknown,c.issue(intent(),token))
    } }
    @Test fun rejectsDuplicateResponseFields() { MockWebServer().use { server ->
        server.start(); server.enqueue(MockResponse().setBody("""{"intentId":"$id","intentId":"$id","idempotencyKey":"$key","issuedAtUtc":"2026-12-07T07:00:00Z","admissionExpiresAtUtc":"2026-12-08T07:00:00Z"}"""))
        assertSame(C08IssueResult.Unknown,client(server).issue(intent(),token))
    } }
    @Test fun preservesKnownConflict() { MockWebServer().use { server ->
        server.start(); server.enqueue(MockResponse().setResponseCode(409).setBody("""{"code":"IDEMPOTENCY_KEY_REUSED"}"""))
        val r = client(server).issue(intent(),token) as C08IssueResult.Rejected
        assertEquals(409,r.status); assertEquals("IDEMPOTENCY_KEY_REUSED",r.code); assertEquals(1,server.requestCount)
    } }
    @Test fun noRedirectOrNetworkRetry() { MockWebServer().use { server ->
        server.start(); server.enqueue(MockResponse().setResponseCode(307).addHeader("Location",server.url("/other"))); server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AFTER_REQUEST))
        val c = client(server)
        assertSame(C08IssueResult.Unknown,c.issue(intent(),token)); assertEquals(1,server.requestCount)
        assertSame(C08IssueResult.Unknown,c.issue(intent(),token)); assertEquals(2,server.requestCount)
    } }
    @Test fun blocksExternalHost() {
        try { C08IssuerClient("https://example.invalid/api/v1/".toHttpUrl()); fail("External host accepted") }
        catch (_: IllegalArgumentException) { }
    }
}
