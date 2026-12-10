package mx.edu.uttt.rutitas

import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import mx.edu.uttt.rutitas.data.BackendSessionState
import mx.edu.uttt.rutitas.data.SecureTokenStore
import mx.edu.uttt.rutitas.network.BackendErrorHandler
import mx.edu.uttt.rutitas.network.BackendRecurringApiService
import mx.edu.uttt.rutitas.network.BackendRecurringSessionInterceptor
import mx.edu.uttt.rutitas.network.BackendUnauthorizedInterceptor
import mx.edu.uttt.rutitas.network.BackendUserDto
import mx.edu.uttt.rutitas.profilephoto.ProfilePhotoApiService
import mx.edu.uttt.rutitas.profilephoto.ProfilePhotoCard
import mx.edu.uttt.rutitas.profilephoto.ProfilePhotoRepository
import mx.edu.uttt.rutitas.profilephoto.ProfilePhotoViewModel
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
import okhttp3.mockwebserver.SocketPolicy
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * ANDROID-071.18: pantallas reales que consumen endpoints, con ViewModels y
 * repositorios reales contra un MockWebServer local. Sin Azure ni credenciales:
 * solo tokens sinteticos. Cubre datos cargados, vacio, errores HTTP (401, 403,
 * 404, 409, 429, 500, 503), respuesta invalida, timeout, sin conexion,
 * reintento, paginacion y variante deshabilitada. ANDROID-071.19: mensajes
 * fijos en espanol, sin texto de OkHttp ni direcciones internas.
 */
@RunWith(AndroidJUnit4::class)
class EndpointScreensUiTest {
    @get:Rule val compose = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val tokenStore = SecureTokenStore(context)
    private val session = BackendSessionState()
    private var server: MockWebServer? = null

    @After fun tearDown() {
        tokenStore.clear()
        runCatching { server?.shutdown() }
    }

    // ---------- Infraestructura ----------

    private fun start(dispatcher: Dispatcher): MockWebServer {
        tokenStore.clear()
        tokenStore.save(TOKEN, 3600)
        session.beginSession(
            BackendUserDto(
                id = "account-ui",
                email = "account-ui@example.invalid",
                displayName = "Synthetic UI",
                phone = null,
                role = "USER",
                createdAt = "2026-12-09T00:00:00Z"
            )
        )
        return MockWebServer().apply {
            this.dispatcher = dispatcher
            useHttps(LocalTestTls.serverSocketFactory(), false)
            start()
            server = this
        }
    }

    private fun client(timeoutSeconds: Long = 15) = OkHttpClient.Builder()
        .callTimeout(timeoutSeconds, TimeUnit.SECONDS)
        .sslSocketFactory(LocalTestTls.clientSocketFactory(), LocalTestTls.trustManager)
        .followRedirects(false)
        .followSslRedirects(false)
        .retryOnConnectionFailure(false)
        .addInterceptor(BackendRecurringSessionInterceptor(session, tokenStore))
        .addInterceptor(BackendUnauthorizedInterceptor(tokenStore, session))
        .build()

    private fun retrofit(server: MockWebServer, timeoutSeconds: Long = 15) = Retrofit.Builder()
        .baseUrl(server.url("/api/v1/"))
        .client(client(timeoutSeconds))
        .addConverterFactory(GsonConverterFactory.create())
        .build()

    private fun readRepository(server: MockWebServer, timeoutSeconds: Long = 15) =
        BackendRecurringReadRepository(
            retrofit(server, timeoutSeconds).create(BackendRecurringApiService::class.java),
            session, tokenStore, CandidateRecurringReadAccess { true }
        )

    private fun bookingsVm(server: MockWebServer, timeoutSeconds: Long = 15) =
        BackendMyBookingsViewModel(readRepository(server, timeoutSeconds), session)

    private fun tripsVm(server: MockWebServer) =
        BackendRecurringTripsViewModel(readRepository(server), session)

    private fun photoVm(server: MockWebServer, enabled: Boolean = true): ProfilePhotoViewModel {
        val api = retrofit(server).create(ProfilePhotoApiService::class.java)
        return ProfilePhotoViewModel(
            ProfilePhotoRepository(api, session, tokenStore, enabled = enabled),
            session
        )
    }

    private fun showBookings(vm: BackendMyBookingsViewModel) =
        compose.setContent { MaterialTheme { BackendMyBookingsScreen(onBack = {}, vm = vm) } }

    private fun showPhoto(vm: ProfilePhotoViewModel) =
        compose.setContent { MaterialTheme { ProfilePhotoCard(viewModel = vm) } }

    private fun waitBookings(vm: BackendMyBookingsViewModel) = compose.waitUntil(10_000) {
        val s = vm.uiState.value
        !s.loading && (s.page != null || s.error != null)
    }

    private fun waitPhotoIdle(vm: ProfilePhotoViewModel) =
        compose.waitUntil(10_000) { !vm.state.value.busy }

    private fun absent(text: String, substring: Boolean = true) = assertTrue(
        "No debia mostrarse: $text",
        compose.onAllNodesWithText(text, substring = substring).fetchSemanticsNodes().isEmpty()
    )

    private fun dispatcher(handler: (RecordedRequest) -> MockResponse) = object : Dispatcher() {
        override fun dispatch(request: RecordedRequest): MockResponse = handler(request)
    }

    // ---------- Mis reservaciones ----------

    @Test fun myBookings_showsLoadedBookingAndDisablesPagingOnSinglePage() {
        val s = start(dispatcher { json(bookingsPage(listOf(booking("b1", "CONFIRMED", 2, "UI_CREATED_1"))), 1, 1) })
        val vm = bookingsVm(s)
        showBookings(vm)
        waitBookings(vm)

        compose.onNodeWithText("Estado: CONFIRMED").assertExists()
        compose.onNodeWithText("Asientos: 2").assertExists()
        compose.onNodeWithText("Creada: UI_CREATED_1").assertExists()
        compose.onNodeWithText("Página 1 de 1").assertExists()
        compose.onNodeWithText("Anterior").assertIsNotEnabled()
        compose.onNodeWithText("Siguiente").assertIsNotEnabled()
        compose.onNodeWithText("Actualizar").assertIsEnabled()
        absent("No hay reservaciones")
    }

    @Test fun myBookings_emptyPageShowsEmptyState() {
        val s = start(dispatcher { json(bookingsPage(emptyList()), 1, 0) })
        val vm = bookingsVm(s)
        showBookings(vm)
        waitBookings(vm)

        compose.onNodeWithText("No hay reservaciones en esta página.").assertExists()
        absent("Estado:")
        compose.onNodeWithText("Siguiente").assertIsNotEnabled()
    }

    @Test fun myBookings_nextPageRequestsPageTwoAndShowsIt() {
        val s = start(dispatcher { request ->
            when (request.requestUrl?.queryParameter("page")) {
                "2" -> json(bookingsPage(listOf(booking("b2", "CANCELLED", 1, "UI_PAGE_2"))), 2, 2)
                else -> json(bookingsPage(listOf(booking("b1", "CONFIRMED", 1, "UI_PAGE_1"))), 1, 2)
            }
        })
        val vm = bookingsVm(s)
        showBookings(vm)
        waitBookings(vm)
        compose.onNodeWithText("Creada: UI_PAGE_1").assertExists()
        compose.onNodeWithText("Anterior").assertIsNotEnabled()

        compose.onNodeWithText("Siguiente").assertIsEnabled().performClick()
        compose.waitUntil(10_000) { vm.uiState.value.page?.page == 2 }

        compose.onNodeWithText("Creada: UI_PAGE_2").assertExists()
        compose.onNodeWithText("Estado: CANCELLED").assertExists()
        compose.onNodeWithText("Página 2 de 2").assertExists()
        compose.onNodeWithText("Anterior").assertIsEnabled()
        compose.onNodeWithText("Siguiente").assertIsNotEnabled()
        absent("UI_PAGE_1")
        assertEquals(2, s.requestCount)
    }

    @Test fun myBookings_serverErrorShowsMessageWithoutData() {
        val s = start(dispatcher { MockResponse().setResponseCode(500) })
        val vm = bookingsVm(s)
        showBookings(vm)
        waitBookings(vm)

        compose.onNodeWithText(BackendErrorHandler.messageFor(500)).assertExists()
        compose.onNodeWithText("Reintentar").assertIsEnabled()
        absent("Estado:")
        absent("Actualizar")
        absent("HTTP")
    }

    @Test fun myBookings_notFoundShowsMessageWithoutData() {
        val s = start(dispatcher { MockResponse().setResponseCode(404) })
        val vm = bookingsVm(s)
        showBookings(vm)
        waitBookings(vm)

        compose.onNodeWithText(BackendErrorHandler.messageFor(404)).assertExists()
        absent("Estado:")
        absent("HTTP")
    }

    @Test fun myBookings_unauthorizedEndsSessionAndShowsNoData() {
        val s = start(dispatcher { MockResponse().setResponseCode(401) })
        val vm = bookingsVm(s)
        showBookings(vm)
        compose.waitUntil(10_000) { session.user.value == null }
        compose.waitForIdle()

        assertNull(tokenStore.read())
        absent("Estado:")
        absent("HTTP 401")
        absent(TOKEN)
        compose.runOnIdle { assertNull(vm.uiState.value.page) }
        assertEquals(1, s.requestCount)
    }

    @Test fun myBookings_offlineShowsErrorWithoutDataOrToken() {
        val s = start(dispatcher { json(bookingsPage(emptyList()), 1, 0) })
        s.shutdown() // puerto cerrado: falla de conexion
        val vm = bookingsVm(s)
        showBookings(vm)
        waitBookings(vm)

        compose.onNodeWithText(BackendErrorHandler.OFFLINE).assertExists()
        compose.onNodeWithText("Reintentar").assertIsEnabled()
        absent("Estado:")
        absent(TOKEN)
        absent("127.0.0.1")
        absent("localhost")
        absent("Failed")
    }

    @Test fun myBookings_statusCodesShowDistinctSafeMessages() {
        val cases = listOf(
            MockResponse().setResponseCode(403) to BackendErrorHandler.messageFor(403),
            MockResponse().setResponseCode(409) to BackendErrorHandler.messageFor(409),
            MockResponse().setResponseCode(429).addHeader("Retry-After", "20") to BackendErrorHandler.messageFor(429, 20),
            MockResponse().setResponseCode(503).setBody("internal detail http://10.0.0.5:8080") to BackendErrorHandler.messageFor(503)
        )
        val index = AtomicInteger(0)
        val s = start(dispatcher { cases[index.get()].first })
        val vm = bookingsVm(s)
        showBookings(vm)
        cases.forEachIndexed { i, (_, expected) ->
            if (i > 0) {
                index.set(i)
                compose.onNodeWithText("Reintentar").performClick()
            }
            compose.waitUntil(10_000) { !vm.uiState.value.loading && vm.uiState.value.error == expected }
            compose.onNodeWithText(expected).assertExists()
            absent("10.0.0.5")
            absent("internal detail")
        }
        assertEquals(cases.size, s.requestCount)
    }

    @Test fun myBookings_invalidJsonShowsInvalidResponseMessage() {
        val s = start(dispatcher { json("{not json") })
        val vm = bookingsVm(s)
        showBookings(vm)
        waitBookings(vm)

        compose.onNodeWithText(BackendErrorHandler.INVALID_RESPONSE).assertExists()
        absent("Estado:")
        absent("MalformedJson")
    }

    @Test fun myBookings_timeoutShowsTimeoutMessage() {
        val s = start(dispatcher { MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE) })
        val vm = bookingsVm(s, timeoutSeconds = 2)
        showBookings(vm)
        waitBookings(vm)

        compose.onNodeWithText(BackendErrorHandler.TIMEOUT).assertExists()
        absent("Estado:")
    }

    @Test fun myBookings_retryAfterErrorLoadsData() {
        val fail = AtomicInteger(1)
        val s = start(dispatcher {
            if (fail.getAndDecrement() > 0) MockResponse().setResponseCode(500)
            else json(bookingsPage(listOf(booking("b9", "CONFIRMED", 1, "UI_RETRY_OK"))), 1, 1)
        })
        val vm = bookingsVm(s)
        showBookings(vm)
        waitBookings(vm)
        compose.onNodeWithText(BackendErrorHandler.messageFor(500)).assertExists()

        compose.onNodeWithText("Reintentar").performClick()
        compose.waitUntil(10_000) { vm.uiState.value.page != null }

        compose.onNodeWithText("Creada: UI_RETRY_OK").assertExists()
        absent(BackendErrorHandler.messageFor(500))
        absent("Reintentar")
        assertEquals(2, s.requestCount)
    }

    // ---------- Viajes recurrentes ----------

    @Test fun recurringTrips_serverErrorShowsSafeMessage() {
        val s = start(dispatcher { MockResponse().setResponseCode(500).setBody("stack trace at 10.0.0.5") })
        val vm = tripsVm(s)
        compose.setContent { MaterialTheme { BackendRecurringTripsScreen(onBack = {}, vm = vm) } }
        compose.waitUntil(10_000) { vm.uiState.value.errorMessage != null }

        compose.onNodeWithText(BackendErrorHandler.messageFor(500)).assertExists()
        absent("HTTP")
        absent("10.0.0.5")
    }

    @Test fun recurringTrips_offlineShowsAuthorizedMessage() {
        val s = start(dispatcher { MockResponse().setResponseCode(500) })
        s.shutdown()
        val vm = tripsVm(s)
        compose.setContent { MaterialTheme { BackendRecurringTripsScreen(onBack = {}, vm = vm) } }
        compose.waitUntil(10_000) { vm.uiState.value.errorMessage != null }

        compose.onNodeWithText(BackendErrorHandler.OFFLINE).assertExists()
        absent("127.0.0.1")
        absent("localhost")
        absent(TOKEN)
    }

    // ---------- Foto de perfil ----------

    @Test fun photo_withoutPhotoOffersChooseButNotRemove() {
        val s = start(dispatcher { MockResponse().setResponseCode(404) })
        val vm = photoVm(s)
        showPhoto(vm)
        waitPhotoIdle(vm)

        compose.onNodeWithText("Foto de perfil").assertExists()
        compose.onNodeWithText("Elegir foto").assertIsEnabled()
        absent("Quitar foto")
        assertTrue(compose.onAllNodesWithContentDescription("Tu foto de perfil").fetchSemanticsNodes().isEmpty())
        absent("No se pudo")
    }

    @Test fun photo_existingPhotoIsShownWithChangeAndRemove() {
        val s = start(dispatcher { request ->
            if (request.method == "GET") pngResponse() else MockResponse().setResponseCode(500)
        })
        val vm = photoVm(s)
        showPhoto(vm)
        compose.waitUntil(10_000) { vm.state.value.photo != null }

        compose.onNodeWithContentDescription("Tu foto de perfil").assertExists()
        compose.onNodeWithText("Cambiar foto").assertIsEnabled()
        compose.onNodeWithText("Quitar foto").assertIsEnabled()
    }

    @Test fun photo_removeSuccessClearsPhoto() {
        val s = start(dispatcher { request ->
            when (request.method) {
                "GET" -> pngResponse()
                "DELETE" -> MockResponse().setResponseCode(204)
                else -> MockResponse().setResponseCode(500)
            }
        })
        val vm = photoVm(s)
        showPhoto(vm)
        compose.waitUntil(10_000) { vm.state.value.photo != null }

        compose.onNodeWithText("Quitar foto").performClick()
        compose.waitUntil(10_000) { vm.state.value.photo == null && !vm.state.value.busy }

        compose.onNodeWithText("Foto de perfil eliminada.").assertExists()
        compose.onNodeWithText("Elegir foto").assertExists()
        absent("Quitar foto")
        assertTrue(compose.onAllNodesWithContentDescription("Tu foto de perfil").fetchSemanticsNodes().isEmpty())
    }

    @Test fun photo_removeRateLimitedKeepsPhotoAndShowsWait() {
        val s = start(dispatcher { request ->
            when (request.method) {
                "GET" -> pngResponse()
                else -> MockResponse().setResponseCode(429).addHeader("Retry-After", "30")
            }
        })
        val vm = photoVm(s)
        showPhoto(vm)
        compose.waitUntil(10_000) { vm.state.value.photo != null }

        compose.onNodeWithText("Quitar foto").performClick()
        compose.waitUntil(10_000) { vm.state.value.isError }

        compose.onNodeWithText("Demasiados intentos", substring = true).assertExists()
        compose.onNodeWithContentDescription("Tu foto de perfil").assertExists()
        compose.onNodeWithText("Quitar foto").assertExists()
    }

    @Test fun photo_removeUnavailableKeepsPhoto() {
        val s = start(dispatcher { request ->
            if (request.method == "GET") pngResponse() else MockResponse().setResponseCode(503)
        })
        val vm = photoVm(s)
        showPhoto(vm)
        compose.waitUntil(10_000) { vm.state.value.photo != null }

        compose.onNodeWithText("Quitar foto").performClick()
        compose.waitUntil(10_000) { vm.state.value.isError }

        compose.onNodeWithText("La revision de fotos no esta disponible. Intenta mas tarde.").assertExists()
        compose.onNodeWithContentDescription("Tu foto de perfil").assertExists()
    }

    @Test fun photo_unauthorizedEndsSessionWithoutErrorOrPhoto() {
        val s = start(dispatcher { MockResponse().setResponseCode(401) })
        val vm = photoVm(s)
        showPhoto(vm)
        compose.waitUntil(10_000) { session.user.value == null }
        waitPhotoIdle(vm)

        assertNull(tokenStore.read())
        assertNull(vm.state.value.photo)
        absent("Quitar foto")
        absent(TOKEN)
    }

    @Test fun photo_offlineShowsFixedNetworkMessage() {
        val s = start(dispatcher { MockResponse().setResponseCode(404) })
        s.shutdown()
        val vm = photoVm(s)
        showPhoto(vm)
        waitPhotoIdle(vm)

        compose.onNodeWithText("Sin conexion con el servidor.").assertExists()
        compose.onNodeWithText("Elegir foto").assertIsEnabled()
        absent("127.0.0.1")
        absent("localhost")
    }

    @Test fun photo_disabledVariantRendersNothingAndCallsNothing() {
        val s = start(dispatcher { MockResponse().setResponseCode(404) })
        val vm = photoVm(s, enabled = false)
        showPhoto(vm)
        compose.waitForIdle()

        absent("Foto de perfil")
        absent("Elegir foto")
        assertFalse(vm.state.value.enabled)
        assertEquals(0, s.requestCount)
    }

    // ---------- Datos sinteticos ----------

    private fun json(body: String) = MockResponse().setResponseCode(200)
        .addHeader("Content-Type", "application/json")
        .setBody(body)

    private fun json(items: String, page: Int, totalPages: Int) =
        json("""{"items":$items,"page":$page,"pageSize":20,"total":${totalPages},"totalPages":$totalPages}""")

    private fun bookingsPage(items: List<String>) = items.joinToString(",", "[", "]")

    private fun booking(id: String, status: String, seats: Int, createdAt: String) =
        """{"bookingId":"$id","tripInstanceId":"trip-synthetic","seats":$seats,"status":"$status","createdAtUtc":"$createdAt","cancelledAtUtc":null,"acceptedConditions":{"conditionsVersion":1,"departureAtUtc":"2026-12-10T15:00:00Z","origin":{"name":"Origin","lat":19.0,"lng":-99.0},"destination":{"name":"Destination","lat":19.1,"lng":-99.1},"pickupPoint":{"pickupPointId":"pickup-synthetic","location":{"name":"Origin","lat":19.0,"lng":-99.0},"order":0},"pricePerSeat":{"amountMinor":0,"currency":"MXN"},"total":{"amountMinor":0,"currency":"MXN"},"seats":$seats,"driver":{"driverPublicId":"driver-synthetic","displayName":"Synthetic Driver"},"vehicle":{"vehiclePublicId":"vehicle-synthetic","make":"Synthetic","model":"Vehicle","color":"Blue","enabledPassengerSeats":3},"acceptedAtUtc":"2026-12-09T00:00:00Z"}}"""

    private fun pngResponse(): MockResponse {
        val bitmap = Bitmap.createBitmap(48, 48, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLUE) }
        val bytes = ByteArrayOutputStream().use {
            check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
            it.toByteArray()
        }
        bitmap.recycle()
        return MockResponse().setResponseCode(200)
            .addHeader("Content-Type", "image/png")
            .setBody(Buffer().write(bytes))
    }

    private companion object {
        const val TOKEN = "synthetic-ui-token"
    }
}
