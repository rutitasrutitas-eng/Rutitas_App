package mx.edu.uttt.rutitas.network

import com.google.gson.JsonParser
import kotlinx.coroutines.runBlocking
import mx.edu.uttt.rutitas.data.BackendSessionState
import mx.edu.uttt.rutitas.data.SecureTokenStore
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.Mockito
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.concurrent.TimeUnit

/** ML04 contrato 0.1.0-lab: servidor simulado con viajes sinteticos. Sin Backend real. */
class RouteRecommendationRepositoryTest {

    private val server = MockWebServer().apply { start() }
    private val session = BackendSessionState().apply {
        beginSession(BackendUserDto("acct-a", "acct-a@example.invalid", "Synthetic", null, "USER", "2026-12-10T00:00:00Z"))
    }
    private val tokenStore = Mockito.mock(SecureTokenStore::class.java).also {
        Mockito.`when`(it.read()).thenReturn("synthetic-token-a")
    }
    private val now = OffsetDateTime.of(2026, 12, 10, 12, 0, 0, 0, ZoneOffset.ofHours(-6))
    private val tula = GeoPointDto(20.0534, -99.3418)
    private val uttt = GeoPointDto(20.0911, -99.3125)

    @After fun tearDown() = server.shutdown()

    private fun repository(enabled: Boolean = true): RouteRecommendationRepository {
        val client = OkHttpClient.Builder()
            .callTimeout(2, TimeUnit.SECONDS)
            .followRedirects(false)
            .retryOnConnectionFailure(false)
            .build()
        val api = Retrofit.Builder().baseUrl(server.url("/api/v1/")).client(client)
            .addConverterFactory(GsonConverterFactory.create()).build()
            .create(RouteRecommendationApiService::class.java)
        return RouteRecommendationRepository(api, session, tokenStore, enabled) { now }
    }

    private fun item(id: String, score: Double = 87.5, seats: Int = 2, version: String = "synthetic-logreg-v1") =
        """{"tripId":"$id","score":$score,"pickupDistanceKm":0.4,"dropoffDistanceKm":0.8,"departureDifferenceMinutes":10,"availableSeats":$seats,"reasons":["route_order_compatible","pickup_within_1_km","synthetic_model_rank","unknown_reason"],"algorithmVersion":"$version"}"""

    private fun ok(body: String) = MockResponse().setResponseCode(200)
        .addHeader("Content-Type", "application/json")
        .addHeader("Cache-Control", "no-store")
        .addHeader("X-Rutitas-Source", "synthetic-public-fixtures")
        .setBody(body)

    private suspend fun search(seats: Int = 1, departure: OffsetDateTime = now.plusHours(2), repo: RouteRecommendationRepository = repository()) =
        repo.recommend(tula, uttt, departure, seats)

    @Test fun disabledNeverReachesBackend() = runBlocking {
        assertEquals(RecommendationOutcome.Disabled, search(repo = repository(enabled = false)))
        assertEquals(0, server.requestCount)
    }

    @Test fun invalidInputIsRejectedLocally() = runBlocking {
        assertTrue(search(seats = 0) is RecommendationOutcome.InvalidInput)
        assertTrue(search(seats = 5) is RecommendationOutcome.InvalidInput)
        assertTrue(search(departure = now.minusMinutes(1)) is RecommendationOutcome.InvalidInput)
        assertTrue(search(departure = now.plusDays(31)) is RecommendationOutcome.InvalidInput)
        assertTrue(repository().recommend(tula, tula, now.plusHours(1), 1) is RecommendationOutcome.InvalidInput)
        assertTrue(repository().recommend(GeoPointDto(95.0, 0.0), uttt, now.plusHours(1), 1) is RecommendationOutcome.InvalidInput)
        assertEquals(0, server.requestCount)
    }

    @Test fun requestMatchesContractExactly() = runBlocking {
        server.enqueue(ok("""{"recommendations":[],"algorithmVersion":"synthetic-logreg-v1"}"""))
        search(seats = 2)
        val request = server.takeRequest(2, TimeUnit.SECONDS)!!
        assertEquals("POST", request.method)
        assertEquals("/api/v1/recommendations/routes", request.requestUrl!!.encodedPath)
        assertEquals(null, request.requestUrl!!.query)
        assertEquals("Bearer synthetic-token-a", request.getHeader("Authorization"))
        val json = JsonParser.parseString(request.body.readUtf8()).asJsonObject
        assertEquals(setOf("origin", "destination", "desiredDeparture", "requiredSeats"), json.keySet())
        assertEquals(setOf("latitude", "longitude"), json["origin"].asJsonObject.keySet())
        assertEquals(2, json["requiredSeats"].asInt)
        assertEquals("2026-12-10T14:00:00-06:00", json["desiredDeparture"].asString)
    }

    @Test fun validModelResponseIsShownWithKnownReasonsOnly() = runBlocking {
        server.enqueue(ok("""{"recommendations":[${item("SYN-ML04-001")},${item("SYN-ML04-002", score = 60.0)}],"algorithmVersion":"synthetic-logreg-v1"}"""))
        val outcome = search() as RecommendationOutcome.Success
        assertEquals(listOf("SYN-ML04-001", "SYN-ML04-002"), outcome.result.items.map { it.tripId })
        assertTrue(outcome.result.trainedModel)
        assertTrue(outcome.result.syntheticSource)
        assertEquals(3, outcome.result.items.first().reasons.size)
    }

    @Test fun rulesEngineFallbackIsAccepted() = runBlocking {
        server.enqueue(ok("""{"recommendations":[${item("SYN-ML04-003", version = "content-rules-v1")}],"algorithmVersion":"content-rules-v1"}"""))
        val outcome = search() as RecommendationOutcome.Success
        assertEquals(false, outcome.result.trainedModel)
    }

    @Test fun algorithmVersionIsDynamic() = runBlocking {
        server.enqueue(ok("""{"recommendations":[${item("SYN-ML04-004", version = "synthetic-logreg-v2")}],"algorithmVersion":"synthetic-logreg-v2"}"""))
        val outcome = search() as RecommendationOutcome.Success
        assertEquals("synthetic-logreg-v2", outcome.result.algorithmVersion)
        assertEquals(false, outcome.result.trainedModel)
    }

    @Test fun emptyListIsValid() = runBlocking {
        server.enqueue(ok("""{"recommendations":[],"algorithmVersion":"content-rules-v1"}"""))
        assertEquals(emptyList<RouteRecommendation>(), (search() as RecommendationOutcome.Success).result.items)
    }

    @Test fun outOfContractResponsesFailClosed() = runBlocking {
        val bad = listOf(
            """{"recommendations":[${item("A", version = "bad version!")}],"algorithmVersion":"bad version!"}""",
            """{"recommendations":[${item("A", version = "content-rules-v1")}],"algorithmVersion":"synthetic-logreg-v1"}""",
            """{"recommendations":[${item("A")},${item("A")}],"algorithmVersion":"synthetic-logreg-v1"}""",
            """{"recommendations":[${item("A", score = 101.0)}],"algorithmVersion":"synthetic-logreg-v1"}""",
            """{"recommendations":[${item("A", seats = 0)}],"algorithmVersion":"synthetic-logreg-v1"}""",
            """{"recommendations":[{"tripId":"A"}],"algorithmVersion":"synthetic-logreg-v1"}""",
            """{"algorithmVersion":"synthetic-logreg-v1"}""",
            """not json"""
        )
        bad.forEach { body ->
            server.enqueue(ok(body))
            assertEquals(body, RecommendationOutcome.Failed(RouteRecommendationMessages.INVALID_RESPONSE), search())
        }
    }

    @Test fun moreThanFiftyResultsFailClosed() = runBlocking {
        val items = (1..51).joinToString(",") { item("SYN-ML04-%03d".format(it)) }
        server.enqueue(ok("""{"recommendations":[$items],"algorithmVersion":"synthetic-logreg-v1"}"""))
        assertEquals(RecommendationOutcome.Failed(RouteRecommendationMessages.INVALID_RESPONSE), search())
    }

    @Test fun seatsBelowRequestFailClosed() = runBlocking {
        server.enqueue(ok("""{"recommendations":[${item("A", seats = 1)}],"algorithmVersion":"synthetic-logreg-v1"}"""))
        assertEquals(RecommendationOutcome.Failed(RouteRecommendationMessages.INVALID_RESPONSE), search(seats = 2))
    }

    @Test fun httpErrorsMapToSafeMessagesWithoutRetry() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(401))
        assertEquals(RecommendationOutcome.SessionInvalid, search())
        server.enqueue(MockResponse().setResponseCode(400))
        assertEquals(RecommendationOutcome.Failed(BackendErrorHandler.messageFor(400)), search())
        server.enqueue(MockResponse().setResponseCode(429).addHeader("Retry-After", "20"))
        assertEquals(RecommendationOutcome.Failed(BackendErrorHandler.messageFor(429, 20)), search())
        server.enqueue(MockResponse().setResponseCode(503))
        assertEquals(RecommendationOutcome.Failed(BackendErrorHandler.messageFor(503)), search())
        assertEquals(4, server.requestCount)
    }

    @Test fun lostConnectionIsNotRetried() = runBlocking {
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AFTER_REQUEST))
        assertEquals(RecommendationOutcome.Failed(BackendErrorHandler.OFFLINE), search())
        assertEquals(1, server.requestCount)
    }

    @Test fun withoutSessionNothingIsSent() = runBlocking {
        session.clear()
        assertEquals(RecommendationOutcome.SessionInvalid, search())
        assertEquals(0, server.requestCount)
    }
}
