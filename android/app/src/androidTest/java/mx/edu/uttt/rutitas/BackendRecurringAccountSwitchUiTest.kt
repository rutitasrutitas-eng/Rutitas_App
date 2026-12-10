package mx.edu.uttt.rutitas

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.ComposeTimeoutException
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import mx.edu.uttt.rutitas.data.BackendSessionState
import mx.edu.uttt.rutitas.data.SecureTokenStore
import mx.edu.uttt.rutitas.network.BackendRecurringApiService
import mx.edu.uttt.rutitas.network.BackendRecurringSessionInterceptor
import mx.edu.uttt.rutitas.network.BackendUnauthorizedInterceptor
import mx.edu.uttt.rutitas.network.BackendUserDto
import mx.edu.uttt.rutitas.repository.BackendRecurringReadRepository
import mx.edu.uttt.rutitas.repository.CandidateRecurringReadAccess
import mx.edu.uttt.rutitas.ui.screens.BackendMyBookingsScreen
import mx.edu.uttt.rutitas.ui.screens.BackendRecurringTripsScreen
import mx.edu.uttt.rutitas.viewmodel.BackendMyBookingsViewModel
import mx.edu.uttt.rutitas.viewmodel.BackendRecurringTripsViewModel
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** SEC-REC-01: actual ViewModels and Compose screens, local MockWebServer only. */
@RunWith(AndroidJUnit4::class)
class BackendRecurringAccountSwitchUiTest {
    @get:Rule val compose = createComposeRule()

    private data class Fixture(
        val server: MockWebServer,
        val session: BackendSessionState,
        val tokenStore: SecureTokenStore,
        val repository: BackendRecurringReadRepository
    )

    private fun user(id: String) = BackendUserDto(
        id = id,
        email = "$id@example.invalid",
        displayName = "Synthetic $id",
        phone = null,
        role = "USER",
        createdAt = "2026-12-08T00:00:00Z"
    )

    private fun fixture(dispatcher: Dispatcher): Fixture {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val tokenStore = SecureTokenStore(context)
        tokenStore.clear()
        tokenStore.save("synthetic-token-a", 3600)
        val session = BackendSessionState().apply { beginSession(user("account-a")) }
        val server = MockWebServer().apply {
            this.dispatcher = dispatcher
            useHttps(LocalTestTls.serverSocketFactory(), false)
            start()
        }
        val client = OkHttpClient.Builder()
            .callTimeout(15, TimeUnit.SECONDS)
            .sslSocketFactory(LocalTestTls.clientSocketFactory(), LocalTestTls.trustManager)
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
            BackendRecurringReadRepository(api, session, tokenStore, CandidateRecurringReadAccess { true })
        )
    }

    @Test fun lateMyBookingsResponseCannotReplaceNewAccountUi() {
        val firstStarted = CountDownLatch(1)
        val releaseFirst = CountDownLatch(1)
        val f = fixture(object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                return when (request.getHeader("Authorization")) {
                    "Bearer synthetic-token-a" -> {
                        firstStarted.countDown()
                        check(releaseFirst.await(10, TimeUnit.SECONDS))
                        json(myBookings("A_PRIVATE_CANARY"))
                    }
                    "Bearer synthetic-token-b" -> json(myBookings("B_ACCOUNT_RESULT"))
                    else -> MockResponse().setResponseCode(401)
                }
            }
        })
        try {
            val vm = BackendMyBookingsViewModel(f.repository, f.session)
            compose.setContent { MaterialTheme { BackendMyBookingsScreen(onBack = {}, vm = vm) } }
            assertTrue(firstStarted.await(5, TimeUnit.SECONDS))
            switchToB(f)
            releaseFirst.countDown()

            compose.waitUntil(10_000) { runBlocking { vm.uiState.value.page?.items?.firstOrNull()?.createdAtUtc == "B_ACCOUNT_RESULT" } }
            compose.onNodeWithText("Creada: B_ACCOUNT_RESULT").assertExists()
            assertTrue(compose.onAllNodesWithText("Creada: A_PRIVATE_CANARY").fetchSemanticsNodes().isEmpty())
            compose.runOnIdle {
                assertEquals("account-b", f.session.user.value?.id)
                assertEquals("B_ACCOUNT_RESULT", vm.uiState.value.page?.items?.single()?.createdAtUtc)
                assertEquals(2, f.server.requestCount)
            }
        } finally {
            releaseFirst.countDown()
            f.tokenStore.clear()
            f.server.shutdown()
        }
    }

    @Test fun lateDriverBookingResponseCannotRestoreAccountASelectionsOrData() {
        val delayedBookingsStarted = CountDownLatch(1)
        val releaseBookings = CountDownLatch(1)
        val f = fixture(object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when {
                request.getHeader("Authorization") == "Bearer synthetic-token-a" && request.requestUrl?.encodedPath == "/api/v1/published-routes" -> json(routePage("route-a", "A_ROUTE_CANARY"))
                request.getHeader("Authorization") == "Bearer synthetic-token-a" && request.requestUrl?.encodedPath == "/api/v1/published-routes/route-a/trips" -> json(tripPage("trip-a", "A_TRIP_CANARY"))
                request.getHeader("Authorization") == "Bearer synthetic-token-a" && request.requestUrl?.encodedPath == "/api/v1/trips/trip-a/bookings" -> {
                    delayedBookingsStarted.countDown()
                    check(releaseBookings.await(10, TimeUnit.SECONDS))
                    json(driverBookings("A_PRIVATE_CANARY"))
                }
                request.getHeader("Authorization") == "Bearer synthetic-token-b" && request.requestUrl?.encodedPath == "/api/v1/published-routes" -> json(routePage("route-b", "B_ROUTE_RESULT"))
                else -> MockResponse().setResponseCode(401)
            }
        })
        try {
            val vm = BackendRecurringTripsViewModel(f.repository, f.session)
            compose.setContent { MaterialTheme { BackendRecurringTripsScreen(onBack = {}, vm = vm) } }
            compose.waitUntil(10_000) { vm.uiState.value.hasLoadedPublications || vm.uiState.value.errorMessage != null }
            assertTrue("A publications missing; error=${vm.uiState.value.errorMessage}; requests=${f.server.requestCount}", vm.uiState.value.publications.any { it.origin.name == "A_ROUTE_CANARY" })
            compose.onNodeWithText("A_ROUTE_CANARY", substring = true).assertExists()
            // Sincronizacion: el boton solo se habilita cuando la VM no esta cargando.
            // CI #117 (pixel_5, API 35): loading=false, selected=null, requests=1 => el clic no llego al boton,
            // que quedaba fuera del area visible de la LazyColumn. Se desplaza hasta el antes de pulsarlo.
            compose.waitUntil(10_000) { !vm.uiState.value.loading }
            compose.onNodeWithText("Ver proximas salidas").assertIsEnabled().performScrollTo().performClick()
            waitWithDiagnostics("A trips", vm, f) { !vm.uiState.value.loading && (vm.uiState.value.trips.isNotEmpty() || vm.uiState.value.errorMessage != null) }
            assertTrue("A trips missing; error=${vm.uiState.value.errorMessage}; requests=${f.server.requestCount}", vm.uiState.value.trips.any { it.serviceDate == "A_TRIP_CANARY" })
            vm.loadDriverBookings("trip-a")
            assertTrue(delayedBookingsStarted.await(5, TimeUnit.SECONDS))

            switchToB(f)
            releaseBookings.countDown()
            compose.waitUntil(10_000) { vm.uiState.value.publications.any { it.origin.name == "B_ROUTE_RESULT" } }
            compose.onNodeWithText("B_ROUTE_RESULT", substring = true).assertExists()
            assertTrue(compose.onAllNodesWithText("A_ROUTE_CANARY", substring = true).fetchSemanticsNodes().isEmpty())
            assertTrue(compose.onAllNodesWithText("A_TRIP_CANARY", substring = true).fetchSemanticsNodes().isEmpty())
            assertTrue(compose.onAllNodesWithText("A_PRIVATE_CANARY", substring = true).fetchSemanticsNodes().isEmpty())
            compose.runOnIdle {
                val state = vm.uiState.value
                assertEquals("account-b", f.session.user.value?.id)
                assertNull(state.selectedPublicationId)
                assertEquals(emptyList<String>(), state.trips.map { it.tripInstanceId })
                assertNull(state.selectedTrip)
                assertNull(state.driverBookings)
                assertNull(state.driverBookingTripId)
            }
        } finally {
            releaseBookings.countDown()
            f.tokenStore.clear()
            f.server.shutdown()
        }
    }

    private fun waitWithDiagnostics(step: String, vm: BackendRecurringTripsViewModel, f: Fixture, condition: () -> Boolean) {
        try {
            compose.waitUntil(10_000, condition)
        } catch (e: ComposeTimeoutException) {
            val st = vm.uiState.value
            throw AssertionError("$step: timeout; loading=${st.loading}; trips=${st.trips.size}; error=${st.errorMessage}; selected=${st.selectedPublicationId}; requests=${f.server.requestCount}", e)
        }
    }

    private fun switchToB(f: Fixture) {
        f.tokenStore.save("synthetic-token-b", 3600)
        f.session.beginSession(user("account-b"))
    }

    private fun json(body: String) = MockResponse().setResponseCode(200)
        .addHeader("Content-Type", "application/json")
        .setBody(body)

    private fun myBookings(stamp: String) = """{"items":[{"bookingId":"booking-$stamp","tripInstanceId":"trip-synthetic","seats":1,"status":"CONFIRMED","createdAtUtc":"$stamp","cancelledAtUtc":null,"acceptedConditions":{"conditionsVersion":1,"departureAtUtc":"2026-12-09T15:00:00Z","origin":{"name":"Origin","lat":19.0,"lng":-99.0},"destination":{"name":"Destination","lat":19.1,"lng":-99.1},"pickupPoint":{"pickupPointId":"pickup-synthetic","location":{"name":"Origin","lat":19.0,"lng":-99.0},"order":0},"pricePerSeat":{"amountMinor":0,"currency":"MXN"},"total":{"amountMinor":0,"currency":"MXN"},"seats":1,"driver":{"driverPublicId":"driver-synthetic","displayName":"Synthetic Driver"},"vehicle":{"vehiclePublicId":"vehicle-synthetic","make":"Synthetic","model":"Vehicle","color":"Blue","enabledPassengerSeats":1},"acceptedAtUtc":"2026-12-08T00:00:00Z"}}],"page":1,"pageSize":20,"total":1,"totalPages":1}"""

    private fun routePage(id: String, origin: String) = """{"items":[{"publishedRouteId":"$id","catalogRouteId":null,"origin":{"name":"$origin","lat":19.0,"lng":-99.0},"destination":{"name":"Destination","lat":19.1,"lng":-99.1},"recurring":false,"days":[],"departureLocalTime":"08:00","timeZoneId":"America/Mexico_City","defaultCapacity":3,"status":"PUBLISHED","version":1,"pickupPoints":[]}],"page":1,"pageSize":20,"total":1,"totalPages":1}"""

    private fun tripPage(id: String, date: String) = """{"items":[{"tripInstanceId":"$id","publishedRouteId":"route-a","serviceDate":"$date","departureAtUtc":"2026-12-09T15:00:00Z","timeZoneId":"America/Mexico_City","capacity":3,"availableSeats":2,"occupiedSeats":1,"status":"SCHEDULED","bookingEnabled":true,"bookingDisabledReason":null,"version":1,"conditionsVersion":1,"departureLocalTime":"08:00","origin":{"name":"Origin","lat":19.0,"lng":-99.0},"destination":{"name":"Destination","lat":19.1,"lng":-99.1},"pickupPoints":[]}],"page":1,"pageSize":20,"total":1,"totalPages":1}"""

    private fun driverBookings(stamp: String) = """{"items":[{"bookingId":"booking-a","tripInstanceId":"trip-a","seats":1,"status":"CONFIRMED","createdAtUtc":"$stamp","cancelledAtUtc":null,"passengerId":"synthetic-passenger-a","passengerDisplayName":"$stamp","pickupPointId":"pickup-synthetic"}],"page":1,"pageSize":20,"total":1,"totalPages":1}"""
}
