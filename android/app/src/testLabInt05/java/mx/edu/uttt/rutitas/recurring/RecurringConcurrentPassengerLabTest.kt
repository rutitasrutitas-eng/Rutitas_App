package mx.edu.uttt.rutitas.recurring

import com.google.gson.JsonParser
import mx.edu.uttt.rutitas.recurring.booking.BookingCommand
import mx.edu.uttt.rutitas.recurring.booking.BookingIssuance
import mx.edu.uttt.rutitas.recurring.booking.BookingLabClient
import mx.edu.uttt.rutitas.recurring.booking.BookingResult
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Collections
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/** SEC-REC-07 lab contract only: no connection to Azure or the recurring host. */
class RecurringConcurrentPassengerLabTest {
    private data class ObservedRequest(
        val path: String?,
        val authorization: String?,
        val idempotencyKey: String?,
        val issuedIntentId: String?
    )

    private data class Actor(
        val bearer: String,
        val intent: UUID,
        val key: String,
        val bookingId: String
    )

    @Test fun concurrentPassengersKeepIntentCredentialAndDoubleReplayIsolated() = MockWebServer().use { server ->
        server.start()
        val actors = listOf(
            Actor("synthetic-passenger-a", UUID.fromString("41000000-0000-4000-8000-000000000001"),
                "synthetic-key-a-" + "a".repeat(28), "booking-a"),
            Actor("synthetic-passenger-b", UUID.fromString("42000000-0000-4000-8000-000000000001"),
                "synthetic-key-b-" + "b".repeat(28), "booking-b")
        )
        val replayCounts = actors.associate { it.bearer to AtomicInteger() }
        val observed = Collections.synchronizedList(mutableListOf<ObservedRequest>())
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val issueBody = if (request.path == "/api/v1/idempotency/keys")
                    JsonParser.parseString(request.body.readUtf8()).asJsonObject else null
                observed += ObservedRequest(
                    request.path,
                    request.getHeader("Authorization"),
                    request.getHeader("Idempotency-Key"),
                    issueBody?.get("intentId")?.asString
                )
                val actor = actors.singleOrNull {
                    request.getHeader("Authorization") == "Bearer ${it.bearer}"
                } ?: return MockResponse().setResponseCode(401)
                return when (request.path) {
                    "/api/v1/idempotency/keys" -> {
                        if (issueBody?.get("intentId")?.asString != actor.intent.toString()) {
                            return MockResponse().setResponseCode(400)
                        }
                        MockResponse().setResponseCode(200).setBody(
                            """{"intentId":"${actor.intent}","idempotencyKey":"${actor.key}","issuedAtUtc":"2026-12-08T00:00:00Z","admissionExpiresAtUtc":"2026-12-09T00:00:00Z"}"""
                        )
                    }
                    "/api/v1/trips/trip-shared/bookings" -> {
                        val replayed = replayCounts.getValue(actor.bearer).incrementAndGet() > 1
                        MockResponse().setResponseCode(201)
                            .addHeader("Idempotency-Replayed", replayed.toString())
                            .setBody(
                                """{"bookingId":"${actor.bookingId}","tripInstanceId":"trip-shared","seats":1,"status":"CONFIRMED","acceptedConditions":{"seats":1,"conditionsVersion":1,"pickupPoint":{"pickupPointId":"pickup-shared"}}}"""
                            )
                    }
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val base = server.url("/api/v1/").newBuilder().host("127.0.0.1").build()
        val clients = actors.map { BookingLabClient(base, it.bearer, writesEnabled = true) }
        val bothIssued = CountDownLatch(2)
        val executor = Executors.newFixedThreadPool(2)
        try {
            val futures = actors.indices.map { index -> executor.submit<Triple<BookingResult.Confirmed, BookingResult.Confirmed, BookingResult.Confirmed>> {
                val actor = actors[index]
                val command = BookingCommand.create(actor.intent, "trip-shared", 1, "pickup-shared", 1)
                val ready = clients[index].issue(command) as BookingIssuance.Ready
                bothIssued.countDown()
                check(bothIssued.await(3, TimeUnit.SECONDS))
                val first = clients[index].submit(ready) as BookingResult.Confirmed
                val replayOne = clients[index].submit(ready) as BookingResult.Confirmed
                val replayTwo = clients[index].submit(ready) as BookingResult.Confirmed
                Triple(first, replayOne, replayTwo)
            } }
            val results = futures.map { it.get(10, TimeUnit.SECONDS) }

            actors.indices.forEach { i ->
                assertEquals(actors[i].bookingId, results[i].first.bookingId)
                assertFalse(results[i].first.replayed)
                assertEquals(actors[i].bookingId, results[i].second.bookingId)
                assertTrue(results[i].second.replayed)
                assertEquals(actors[i].bookingId, results[i].third.bookingId)
                assertTrue(results[i].third.replayed)
            }
            assertEquals(8, server.requestCount)
            assertEquals(8, observed.size)
            for (request in observed) {
                val actor = actors.single {
                    request.authorization == "Bearer ${it.bearer}"
                }
                if (request.path == "/api/v1/idempotency/keys") {
                    assertEquals(actor.intent.toString(), request.issuedIntentId)
                } else {
                    assertEquals(actor.key, request.idempotencyKey)
                    assertEquals("/api/v1/trips/trip-shared/bookings", request.path)
                }
            }
        } finally {
            executor.shutdownNow()
        }
    }
}
