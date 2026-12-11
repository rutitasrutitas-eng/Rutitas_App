package mx.edu.uttt.rutitas

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import mx.edu.uttt.rutitas.data.BackendSessionState
import mx.edu.uttt.rutitas.data.SecureTokenStore
import mx.edu.uttt.rutitas.location.DeviceLocationProvider
import mx.edu.uttt.rutitas.location.LocationFix
import mx.edu.uttt.rutitas.location.LocationPermission
import mx.edu.uttt.rutitas.location.LocationSource
import mx.edu.uttt.rutitas.maps.MapsApiService
import mx.edu.uttt.rutitas.maps.MapsMode
import mx.edu.uttt.rutitas.maps.MapsRepository
import mx.edu.uttt.rutitas.maps.TripPointsScreen
import mx.edu.uttt.rutitas.maps.TripPointsViewModel
import mx.edu.uttt.rutitas.network.BackendRecurringSessionInterceptor
import mx.edu.uttt.rutitas.network.BackendUserDto
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit

/**
 * Pantalla «Puntos del viaje» (MAPS-001/002) consumiendo las operaciones de mapas contra un
 * MockWebServer HTTPS local con respuestas en forma de Azure Maps. PASS_LAB_ONLY:
 * no acredita Azure Maps real ni Maps QA. Cuenta sintética, sin credenciales.
 */
@RunWith(AndroidJUnit4::class)
class TripPointsScreenUiTest {

    @get:Rule val compose = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val tokenStore = SecureTokenStore(context)
    private val session = BackendSessionState()
    private var server: MockWebServer? = null
    private val requests = CopyOnWriteArrayList<RecordedRequest>()

    /** Sin permiso de ubicación: la prueba usa solo búsqueda. */
    private val noLocation = object : LocationSource {
        override fun permission() = LocationPermission.NONE
        override fun isEnabled() = false
        override fun fixes(permission: LocationPermission): Flow<LocationFix> = emptyFlow()
    }

    @After fun tearDown() {
        server?.shutdown()
        tokenStore.clear()
        session.clear()
    }

    private fun json(body: String, code: Int = 200) = MockResponse().setResponseCode(code)
        .addHeader("Content-Type", "application/json").addHeader("Cache-Control", "no-store").setBody(body)

    private fun place(label: String, lat: Double, lon: Double) =
        """{"label":"$label","formattedAddress":"$label, Hidalgo","position":{"latitude":$lat,"longitude":$lon},"countryCode":"MX","resultType":"Municipality"}"""

    private val route = """{
        "origin":{"latitude":20.0547,"longitude":-99.3416},
        "destination":{"latitude":20.0911,"longitude":-99.3125},
        "distanceMeters":3662,"durationSeconds":330,
        "geometry":{"type":"LineString","coordinates":[[-99.3416,20.0547],[-99.33,20.07],[-99.3125,20.0911]]},
        "provider":"azure-maps","calculatedAtUtc":"2026-12-10T18:00:00Z"}"""

    private fun start(
        onSearch: (RecordedRequest) -> MockResponse = { r ->
            val q = r.requestUrl!!.queryParameter("q").orEmpty()
            if (q.contains("UTTT")) json("""{"items":[${place("UTTT", 20.0911, -99.3125)}]}""")
            else json("""{"items":[${place("Tula de Allende", 20.0547, -99.3416)}]}""")
        },
        onDirections: (RecordedRequest) -> MockResponse = { json(route) }
    ): TripPointsViewModel {
        tokenStore.clear()
        tokenStore.save("synthetic-maps-token", 3600)
        session.beginSession(BackendUserDto("acct-maps", "maps@example.invalid", "Synthetic Maps", null, "USER", "2026-12-10T00:00:00Z"))
        val mock = MockWebServer().apply {
            useHttps(LocalTestTls.serverSocketFactory(), false)
            dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    requests += request
                    val path = request.requestUrl!!.encodedPath
                    return when {
                        request.method == "GET" && path.endsWith("/maps/search") -> onSearch(request)
                        request.method == "POST" && path.endsWith("/maps/directions") -> onDirections(request)
                        else -> MockResponse().setResponseCode(404)
                    }
                }
            }
            start()
        }
        server = mock
        val client = OkHttpClient.Builder()
            .callTimeout(15, TimeUnit.SECONDS)
            .sslSocketFactory(LocalTestTls.clientSocketFactory(), LocalTestTls.trustManager)
            .followRedirects(false)
            .followSslRedirects(false)
            .retryOnConnectionFailure(false)
            .addInterceptor(BackendRecurringSessionInterceptor(session, tokenStore))
            .build()
        val api = Retrofit.Builder().baseUrl(mock.url("/api/v1/")).client(client)
            .addConverterFactory(GsonConverterFactory.create()).build()
            .create(MapsApiService::class.java)
        val repository = MapsRepository(api, session, tokenStore, MapsMode.REAL)
        return TripPointsViewModel(repository, DeviceLocationProvider(noLocation), session)
    }

    private fun show(vm: TripPointsViewModel) {
        compose.setContent { MaterialTheme { TripPointsScreen(onBack = {}, vm = vm) } }
        compose.waitForIdle()
    }

    private fun search(vm: TripPointsViewModel, text: String) {
        compose.onNodeWithText("Buscar un lugar").performScrollTo().performTextReplacement(text)
        compose.onNodeWithText("Buscar").performScrollTo().performClick()
        compose.waitUntil(10_000) { vm.ui.value.task == null && (vm.ui.value.results.isNotEmpty() || vm.ui.value.message != null) }
    }

    private fun chooseFirst(vm: TripPointsViewModel) {
        compose.onNodeWithText("Elegir").performScrollTo().performClick()
        compose.waitUntil(5_000) { vm.ui.value.results.isEmpty() }
    }

    @Test fun searchSendsBearerAndShowsRealResult() {
        val vm = start()
        show(vm)

        search(vm, "Tula")

        compose.onNodeWithText("Tula de Allende").assertExists()
        val r = requests.single()
        assertEquals("/api/v1/maps/search", r.requestUrl!!.encodedPath)
        assertEquals("Tula", r.requestUrl!!.queryParameter("q"))
        assertEquals("Bearer synthetic-maps-token", r.getHeader("Authorization"))
    }

    @Test fun originAndDestinationThenRouteIsCalculatedAndDrawn() {
        val vm = start()
        show(vm)

        search(vm, "Tula"); chooseFirst(vm)
        // Al elegir el origen, la pantalla pasa sola a «Destino».
        search(vm, "UTTT"); chooseFirst(vm)
        compose.onNodeWithText("Origen: Tula de Allende").assertExists()
        compose.onNodeWithText("Destino: UTTT").assertExists()
        compose.onNode(hasContentDescription("sin recorrido calculado", substring = true)).assertExists()

        compose.onNodeWithText("Calcular recorrido").performScrollTo().performClick()
        compose.waitUntil(10_000) { vm.ui.value.route != null || vm.ui.value.message != null }

        val directions = requests.single { it.method == "POST" }
        assertEquals("/api/v1/maps/directions", directions.requestUrl!!.encodedPath)
        assertEquals("Bearer synthetic-maps-token", directions.getHeader("Authorization"))
        val body = directions.body.readUtf8()
        assertTrue(body.contains("\"latitude\":20.0547") && body.contains("\"latitude\":20.0911"))
        compose.onNodeWithText("Distancia: 3.7 km").performScrollTo().assertExists()
        compose.onNodeWithText("Tiempo estimado: 6 min").assertExists()
        compose.onNode(hasContentDescription("y recorrido calculado", substring = true)).assertExists()
    }

    @Test fun rateLimitShowsWaitAndBlocksFurtherRequests() {
        val vm = start(onSearch = { json("""{"code":"RATE_LIMITED"}""", 429).addHeader("Retry-After", "30") })
        show(vm)

        search(vm, "Tula")
        compose.onNodeWithText("Demasiadas consultas. Espera 30 segundos.").assertExists()

        // Mientras dura Retry-After, un segundo intento no llega al servidor.
        search(vm, "Tula centro")
        assertEquals(1, requests.size)
    }

    @Test fun providerErrorShowsSafeMessageAndDrawsNoRoute() {
        val vm = start(onDirections = { json("""{"detail":"azure internal stack"}""", 502) })
        show(vm)

        search(vm, "Tula"); chooseFirst(vm)
        search(vm, "UTTT"); chooseFirst(vm)
        compose.onNodeWithText("Calcular recorrido").performScrollTo().performClick()
        compose.waitUntil(10_000) { vm.ui.value.task == null && vm.ui.value.message != null }

        compose.onNodeWithText("El servicio de mapas respondió con un error.").assertExists()
        assertTrue(vm.ui.value.route == null)
        compose.onNode(hasContentDescription("sin recorrido calculado", substring = true)).assertExists()
    }
}
