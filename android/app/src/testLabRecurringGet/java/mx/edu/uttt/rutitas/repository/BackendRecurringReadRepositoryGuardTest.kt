package mx.edu.uttt.rutitas.repository

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.supervisorScope
import mx.edu.uttt.rutitas.data.BackendSessionState
import mx.edu.uttt.rutitas.data.SecureTokenStore
import mx.edu.uttt.rutitas.network.BackendRecurringApiService
import mx.edu.uttt.rutitas.network.BackendRecurringSessionInterceptor
import mx.edu.uttt.rutitas.network.BackendUnauthorizedInterceptor
import mx.edu.uttt.rutitas.network.BackendUserDto
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.*
import org.junit.Test
import org.mockito.Mockito
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

class BackendRecurringReadRepositoryGuardTest {
    private fun user(id: String) = BackendUserDto(
        id, "$id@example.invalid", "Synthetic", null, "USER", "2026-01-01T00:00:00Z"
    )

    private data class Fixture(
        val server: MockWebServer,
        val session: BackendSessionState,
        val tokenStore: SecureTokenStore,
        val repository: BackendRecurringReadRepository
    )

    private fun fixture(
        access: CandidateRecurringReadAccess = CandidateRecurringReadAccess { true }
    ): Fixture {
        val server = MockWebServer().apply { start() }
        val session = BackendSessionState().apply { beginSession(user("account-a")) }
        val tokenStore = Mockito.mock(SecureTokenStore::class.java)
        Mockito.`when`(tokenStore.read()).thenReturn("synthetic-token-a")
        val client = OkHttpClient.Builder()
            .callTimeout(5, TimeUnit.SECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .retryOnConnectionFailure(false)
            .addInterceptor(BackendRecurringSessionInterceptor(session, tokenStore))
            .addInterceptor(BackendUnauthorizedInterceptor(tokenStore, session))
            .build()
        val api = Retrofit.Builder()
            .baseUrl(server.url("/api/v1/"))
            .client(client)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(BackendRecurringApiService::class.java)
        return Fixture(
            server,
            session,
            tokenStore,
            BackendRecurringReadRepository(api, session, tokenStore, access)
        )
    }

    private fun json(body: String, delayMs: Long = 0) = MockResponse()
        .setResponseCode(200)
        .addHeader("Content-Type", "application/json")
        .setBody(body)
        .apply { if (delayMs > 0) setBodyDelay(delayMs, TimeUnit.MILLISECONDS) }

    @Test
    fun allSixCandidateReadsCarryBoundSessionAndUseOnlyGet() = runBlocking {
        val f = fixture()
        try {
            f.server.enqueue(json("""{"items":[],"page":1,"pageSize":20,"total":0,"totalPages":0}"""))
            f.server.enqueue(json("""{"publishedRouteId":"pub-1","catalogRouteId":null,"origin":{"name":"Origin","lat":19.5,"lng":-99.1},"destination":{"name":"Destination","lat":19.6,"lng":-99.2},"recurring":false,"days":[],"departureLocalTime":"08:00","timeZoneId":"America/Mexico_City","defaultCapacity":3,"status":"PUBLISHED","version":1,"defaultPricePerSeat":{"amountMinor":0,"currency":"MXN"},"defaultOperationalDurationMinutes":60,"defaultWaitMinutes":0,"pickupPoints":[{"pickupPointId":"pickup-1","location":{"name":"Origin","lat":19.5,"lng":-99.1},"order":0}],"projection":"VISIBLE"}"""))
            f.server.enqueue(json("""{"items":[],"page":1,"pageSize":20,"total":0,"totalPages":0}"""))
            f.server.enqueue(json("""{"tripInstanceId":"trip-1","publishedRouteId":"pub-1","serviceDate":"2026-12-08","departureAtUtc":"2026-12-08T15:00:00Z","timeZoneId":"America/Mexico_City","capacity":3,"availableSeats":2,"occupiedSeats":1,"status":"SCHEDULED","bookingEnabled":true,"bookingDisabledReason":null,"version":1,"conditionsVersion":1,"departureLocalTime":"09:00","origin":{"name":"Origin","lat":19.5,"lng":-99.1},"destination":{"name":"Destination","lat":19.6,"lng":-99.2},"pickupPoints":[]}"""))
            f.server.enqueue(json("""{"items":[],"page":1,"pageSize":20,"total":0,"totalPages":0}"""))
            f.server.enqueue(json("""{"items":[],"page":1,"pageSize":20,"total":0,"totalPages":0}"""))

            f.repository.publications()
            val publicationDetail = f.repository.publicationDetail("pub-1")
            assertEquals("pub-1", publicationDetail.publishedRouteId)
            f.repository.trips("pub-1", "2026-12-07", "2026-12-30")
            val tripDetail = f.repository.tripDetail("trip-1")
            assertEquals("trip-1", tripDetail.tripInstanceId)
            assertEquals("SCHEDULED", tripDetail.status)
            f.repository.myBookings()
            f.repository.tripBookings("trip-1")

            val expectedPaths = listOf(
                "/api/v1/published-routes",
                "/api/v1/published-routes/pub-1",
                "/api/v1/published-routes/pub-1/trips",
                "/api/v1/trips/trip-1",
                "/api/v1/bookings/me",
                "/api/v1/trips/trip-1/bookings"
            )
            val requests = expectedPaths.map { path ->
                val request = f.server.takeRequest(3, TimeUnit.SECONDS)
                    ?: error("Missing synthetic request for $path")
                assertEquals("GET", request.method)
                assertEquals(path, request.requestUrl?.encodedPath)
                assertEquals("Bearer synthetic-token-a", request.getHeader("Authorization"))
                request
            }
            assertEquals("2026-12-07", requests[2].requestUrl?.queryParameter("from"))
            assertEquals("2026-12-30", requests[2].requestUrl?.queryParameter("to"))
            assertEquals("1", requests[0].requestUrl?.queryParameter("page"))
            assertEquals("20", requests[0].requestUrl?.queryParameter("pageSize"))
            assertEquals("1", requests[2].requestUrl?.queryParameter("page"))
            assertEquals("20", requests[2].requestUrl?.queryParameter("pageSize"))
            assertEquals("1", requests[4].requestUrl?.queryParameter("page"))
            assertEquals("20", requests[4].requestUrl?.queryParameter("pageSize"))
            assertEquals(6, f.server.requestCount)
        } finally {
            f.server.shutdown()
        }
    }

    @Test
    fun accountChangeAfterRequestDiscardsLateResponse() = runBlocking {
        val f = fixture()
        try {
            f.server.enqueue(json(
                """{"items":[],"page":1,"pageSize":20,"total":0,"totalPages":0}""",
                delayMs = 350
            ))
            supervisorScope {
                val result = async(Dispatchers.IO) { f.repository.publications() }
                val request = f.server.takeRequest(3, TimeUnit.SECONDS)
                assertEquals("/api/v1/published-routes", request?.requestUrl?.encodedPath)
                f.session.beginSession(user("account-b"))

                try {
                    result.await()
                    fail("A late response must be discarded after an account change")
                } catch (_: IllegalStateException) {
                    assertEquals("account-b", f.session.user.value?.id)
                    assertEquals(1, f.server.requestCount)
                }
            }
        } finally {
            f.server.shutdown()
        }
    }

    @Test
    fun policyClosingAfterBindingStopsBeforeTransport() = runBlocking {
        lateinit var targetSession: BackendSessionState
        val f = fixture(CandidateRecurringReadAccess {
            targetSession.beginSession(user("account-b"))
            true
        })
        targetSession = f.session
        try {
            try {
                f.repository.publications()
                fail("A changed account binding must fail closed")
            } catch (_: IllegalStateException) {
                assertEquals(0, f.server.requestCount)
            }
        } finally {
            f.server.shutdown()
        }
    }

    @Test
    fun expiredTokenAndClosedReadGateNeverReachHost() = runBlocking {
        val expired = fixture()
        try {
            Mockito.`when`(expired.tokenStore.read()).thenReturn(null)
            assertThrows(IllegalStateException::class.java) {
                runBlocking { expired.repository.publications() }
            }
            assertEquals(0, expired.server.requestCount)
        } finally {
            expired.server.shutdown()
        }

        val disabled = fixture(CandidateRecurringReadAccess { false })
        try {
            assertThrows(IllegalStateException::class.java) {
                runBlocking { disabled.repository.publications() }
            }
            assertEquals(0, disabled.server.requestCount)
        } finally {
            disabled.server.shutdown()
        }
    }

    @Test
    fun tripDateRangeIsValidatedBeforeTransport() = runBlocking {
        val f = fixture()
        try {
            assertThrows(IllegalArgumentException::class.java) {
                runBlocking { f.repository.trips("pub-1", "2026-12-01", "2026-12-31") }
            }
            assertEquals(0, f.server.requestCount)
        } finally {
            f.server.shutdown()
        }
    }

    @Test
    fun ownPublicationsUseContractScope() = runBlocking {
        val f = fixture()
        try {
            f.server.enqueue(json("""{"items":[],"page":1,"pageSize":20,"total":0,"totalPages":0}"""))
            f.repository.publications(scope = "mine")
            val request = f.server.takeRequest(3, TimeUnit.SECONDS) ?: error("Missing request")
            assertEquals("mine", request.requestUrl?.queryParameter("scope"))
        } finally {
            f.server.shutdown()
        }
    }

    @Test
    fun paginationIsForwardedAndInvalidPageIsRejectedBeforeTransport() = runBlocking {
        val f = fixture()
        try {
            assertThrows(IllegalArgumentException::class.java) {
                runBlocking { f.repository.publications(page = 0) }
            }
            assertThrows(IllegalArgumentException::class.java) {
                runBlocking { f.repository.publications(page = 1, pageSize = 101) }
            }
            assertEquals(0, f.server.requestCount)

            f.server.enqueue(json("""{"items":[],"page":2,"pageSize":50,"total":51,"totalPages":2}"""))
            val result = f.repository.publications(scope = "mine", page = 2, pageSize = 50)
            assertEquals(2, result.page)
            val request = f.server.takeRequest(3, TimeUnit.SECONDS) ?: error("Missing request")
            assertEquals("mine", request.requestUrl?.queryParameter("scope"))
            assertEquals("2", request.requestUrl?.queryParameter("page"))
            assertEquals("50", request.requestUrl?.queryParameter("pageSize"))
        } finally {
            f.server.shutdown()
        }
    }

    @Test
    fun driverBookingProjectionIsTypedAndRedactsPassengerDataFromString() = runBlocking {
        val f = fixture()
        try {
            f.server.enqueue(json("""{"items":[{"bookingId":"booking-1","tripInstanceId":"trip-1","seats":1,"status":"CONFIRMED","createdAtUtc":"2026-12-08T12:00:00Z","cancelledAtUtc":null,"passengerId":"passenger-synthetic","passengerDisplayName":"Synthetic Passenger Canary","pickupPointId":"pickup-1"}],"page":1,"pageSize":20,"total":1,"totalPages":1}"""))
            val page = f.repository.tripBookings("trip-1")
            assertEquals(1, page.items.size)
            assertEquals("CONFIRMED", page.items.single().status)
            assertFalse(page.items.single().toString().contains("Synthetic Passenger Canary"))
            val request = f.server.takeRequest(3, TimeUnit.SECONDS) ?: error("Missing request")
            assertEquals("1", request.requestUrl?.queryParameter("page"))
            assertEquals("20", request.requestUrl?.queryParameter("pageSize"))
        } finally {
            f.server.shutdown()
        }
    }

    @Test
    fun oversizedReadResponseIsRejectedBeforeJsonParsing() = runBlocking {
        val f = fixture()
        try {
            f.server.enqueue(
                MockResponse().setResponseCode(200)
                    .addHeader("Content-Type", "application/json")
                    .setBody("{" + " ".repeat(1_048_577) + "}")
            )
            assertThrows(IllegalStateException::class.java) {
                runBlocking { f.repository.myBookings() }
            }
            assertEquals(1, f.server.requestCount)
        } finally {
            f.server.shutdown()
        }
    }

    @Test
    fun inclusiveThirtyDateWindowIsAccepted() = runBlocking {
        val f = fixture()
        try {
            f.server.enqueue(json("""{"items":[],"page":1,"pageSize":20,"total":0,"totalPages":0}"""))
            f.repository.trips("pub-1", "2026-12-01", "2026-12-30")
            assertEquals(1, f.server.requestCount)
        } finally {
            f.server.shutdown()
        }
    }
}
