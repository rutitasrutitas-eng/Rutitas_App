package mx.edu.uttt.rutitas.maps

import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import mx.edu.uttt.rutitas.data.BackendSessionState
import mx.edu.uttt.rutitas.data.SecureTokenStore
import mx.edu.uttt.rutitas.network.BackendRecurringSessionInterceptor
import mx.edu.uttt.rutitas.network.BackendUserDto
import mx.edu.uttt.rutitas.network.MapsCoordinateDto
import mx.edu.uttt.rutitas.network.MapsDirectionsRequestDto
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.mockito.Mockito
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.time.Instant
import java.util.concurrent.TimeUnit

/**
 * Pruebas locales con MockWebServer. Las respuestas con forma "azure-maps" son
 * ejemplos del contrato; no acreditan el proveedor real ni Azure Testing.
 */
class MapsRepositoryTest {

    private lateinit var server: MockWebServer
    private lateinit var session: BackendSessionState
    private lateinit var tokenStore: SecureTokenStore
    private lateinit var api: MapsApiService
    private var clock = 0L

    private val from = MapsCoordinateDto(20.0, -99.0)
    private val to = MapsCoordinateDto(20.02, -99.02)
    private val request = MapsDirectionsRequestDto(from, to, "driving")

    private val mockPlace = """{"providerId":"mock-001","label":"MOCK - Punto A",
        "position":{"latitude":20.0,"longitude":-99.0},"countryCode":"MX","resultType":"mock"}"""
    private val realPlace = """{"label":"Tula de Allende",
        "position":{"latitude":20.05,"longitude":-99.34}}"""

    private fun route(provider: String) = """{
        "origin":{"latitude":20.0,"longitude":-99.0},
        "destination":{"latitude":20.02,"longitude":-99.02},
        "distanceMeters":3662,"durationSeconds":330,
        "geometry":{"type":"LineString","coordinates":[[-99.0,20.0],[-99.02,20.02]]},
        "provider":"$provider","calculatedAtUtc":"2026-12-08T12:00:00Z"}"""

    @Before
    fun setUp() {
        server = MockWebServer().apply { start() }
        session = BackendSessionState().apply { beginSession(user("maps-a")) }
        tokenStore = Mockito.mock(SecureTokenStore::class.java)
        Mockito.`when`(tokenStore.read()).thenReturn("synthetic-token")
        api = Retrofit.Builder()
            .baseUrl(server.url("/api/v1/"))
            .client(
                OkHttpClient.Builder()
                    .addInterceptor(BackendRecurringSessionInterceptor(session, tokenStore))
                    .followRedirects(false)
                    .retryOnConnectionFailure(false)
                    // Limite total de la llamada para el caso NO_RESPONSE (Timeout).
                    .callTimeout(2, TimeUnit.SECONDS)
                    .build()
            )
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(MapsApiService::class.java)
    }

    @After
    fun tearDown() = server.shutdown()

    private fun user(id: String) = BackendUserDto(
        id, "$id@example.invalid", "Synthetic", null, "USER", "2026-01-01T00:00:00Z"
    )

    private fun repository(mode: MapsMode) = MapsRepository(
        api, session, tokenStore, mode,
        monotonicMillis = { clock },
        now = { Instant.parse("2026-12-08T12:00:00Z") }
    )

    private fun enqueue(body: String, code: Int = 200, retryAfter: String? = null) {
        val response = MockResponse().setResponseCode(code)
            .addHeader("Content-Type", "application/json").setBody(body)
        retryAfter?.let { response.addHeader("Retry-After", it) }
        server.enqueue(response)
    }

    private fun recorded(): RecordedRequest =
        server.takeRequest(3, TimeUnit.SECONDS) ?: error("No se recibio HTTP")

    private fun reason(result: MapsResult<*>): MapsFailure =
        (result as? MapsResult.Failure)?.reason ?: error("Se esperaba un fallo: $result")

    private fun <T> value(result: MapsResult<T>): T =
        (result as? MapsResult.Success<T>)?.value ?: error("Se esperaba exito: $result")

    // Solicitudes autenticadas

    @Test
    fun searchSendsSessionTokenAndOptionalPosition() = runBlocking {
        enqueue("""{"provider":"mock","items":[$mockPlace]}""")

        val places = value(repository(MapsMode.MOCK).search("  Punto  ", limit = 3, near = from))

        val sent = recorded()
        assertEquals("/api/v1/maps/search", sent.requestUrl?.encodedPath)
        assertEquals("Bearer synthetic-token", sent.getHeader("Authorization"))
        assertEquals("Punto", sent.requestUrl?.queryParameter("q"))
        assertEquals("3", sent.requestUrl?.queryParameter("limit"))
        assertEquals("MX", sent.requestUrl?.queryParameter("countryCode"))
        assertEquals("20.0", sent.requestUrl?.queryParameter("latitude"))
        assertEquals("-99.0", sent.requestUrl?.queryParameter("longitude"))
        assertEquals(MapsSource.MOCK, places.single().source)
    }

    @Test
    fun geocodeAndReverseGeocodeUseTheirOwnPaths() = runBlocking {
        enqueue(mockPlace)
        enqueue(mockPlace)
        val repository = repository(MapsMode.MOCK)

        value(repository.geocode("Direccion sintetica"))
        value(repository.reverseGeocode(from))

        val geocode = recorded()
        assertEquals("/api/v1/maps/geocode", geocode.requestUrl?.encodedPath)
        assertEquals("Direccion sintetica", geocode.requestUrl?.queryParameter("address"))
        val reverse = recorded()
        assertEquals("/api/v1/maps/reverse-geocode", reverse.requestUrl?.encodedPath)
        assertEquals("20.0", reverse.requestUrl?.queryParameter("latitude"))
        assertEquals("-99.0", reverse.requestUrl?.queryParameter("longitude"))
    }

    @Test
    fun directionsPostsContractBodyAndReadsRoute() = runBlocking {
        enqueue(route("mock"))

        val result = value(
            repository(MapsMode.MOCK).directions(request.copy(waypoints = listOf(from)))
        )

        val sent = recorded()
        val body = JsonParser.parseString(sent.body.readUtf8()).asJsonObject
        assertEquals("POST", sent.method)
        assertEquals("/api/v1/maps/directions", sent.requestUrl?.encodedPath)
        assertTrue(sent.getHeader("Content-Type").orEmpty().startsWith("application/json"))
        assertEquals("driving", body.get("travelMode").asString)
        assertEquals(1, body.getAsJsonArray("waypoints").size())
        assertFalse(body.has("departAt"))
        assertEquals(3662L, result.distanceMeters)
        assertEquals(listOf(listOf(from, to)), result.lines)
        assertEquals(MapsSource.MOCK, result.source)
    }

    // Mock y real no son intercambiables

    @Test
    fun realSearchAcceptsItemsWithoutProviderAndNullableFields() = runBlocking {
        enqueue("""{"items":[$realPlace]}""")

        val place = value(repository(MapsMode.REAL).search("Tula")).single()

        assertEquals(MapsSource.AZURE_MAPS, place.source)
        assertNull(place.providerId)
        assertNull(place.formattedAddress)
        assertNull(place.countryCode)
        assertNull(place.resultType)
    }

    @Test
    fun emptySearchIsSuccessInBothContracts() = runBlocking {
        enqueue("""{"provider":"mock","items":[]}""")
        enqueue("""{"items":[]}""")

        assertTrue(value(repository(MapsMode.MOCK).search("Nada")).isEmpty())
        assertTrue(value(repository(MapsMode.REAL).search("Nada")).isEmpty())
    }

    @Test
    fun realModeRejectsEverySimulatedResponse() = runBlocking {
        val repository = repository(MapsMode.REAL)
        enqueue("""{"provider":"mock","items":[]}""")
        enqueue("""{"items":[$mockPlace]}""")
        enqueue(mockPlace)
        enqueue(route("mock"))

        assertEquals(MapsFailure.InvalidResponse, reason(repository.search("Tula")))
        assertEquals(MapsFailure.InvalidResponse, reason(repository.search("Tula")))
        assertEquals(MapsFailure.InvalidResponse, reason(repository.geocode("Tula")))
        assertEquals(MapsFailure.InvalidResponse, reason(repository.directions(request)))
    }

    @Test
    fun mockModeRejectsRealLookingResponses() = runBlocking {
        val repository = repository(MapsMode.MOCK)
        enqueue("""{"items":[$mockPlace]}""")
        enqueue(realPlace)
        enqueue(route("azure-maps"))

        assertEquals(MapsFailure.InvalidResponse, reason(repository.search("Tula")))
        assertEquals(MapsFailure.InvalidResponse, reason(repository.geocode("Tula")))
        assertEquals(MapsFailure.InvalidResponse, reason(repository.directions(request)))
    }

    @Test
    fun realRouteIsLabelledAsAzureMaps() = runBlocking {
        enqueue(route("azure-maps"))

        assertEquals(
            MapsSource.AZURE_MAPS,
            value(repository(MapsMode.REAL).directions(request)).source
        )
    }

    // Respuestas incompletas

    @Test
    fun missingRequiredFieldsNeverBecomeZeroCoordinates() = runBlocking {
        val repository = repository(MapsMode.REAL)
        listOf(
            """{"label":"Tula","position":{"latitude":20.0}}""",
            """{"label":"Tula"}""",
            """{"position":{"latitude":20.0,"longitude":-99.0}}""",
            """{"label":"Tula","position":{"latitude":120.0,"longitude":-99.0}}"""
        ).forEach {
            enqueue(it)
            assertEquals(MapsFailure.InvalidResponse, reason(repository.geocode("Tula")))
        }
    }

    @Test
    fun invalidRoutesAreRejected() = runBlocking {
        val repository = repository(MapsMode.REAL)
        val valid = route("azure-maps")
        listOf(
            valid.replace("\"distanceMeters\":3662", "\"distanceMeters\":0"),
            valid.replace("\"durationSeconds\":330,", ""),
            valid.replace("2026-12-08T12:00:00Z", "ayer"),
            valid.replace("LineString", "Polygon")
        ).forEach {
            enqueue(it)
            assertEquals(MapsFailure.InvalidResponse, reason(repository.directions(request)))
        }
    }

    @Test
    fun malformedJsonIsAnInvalidResponse() = runBlocking {
        val repository = repository(MapsMode.REAL)
        listOf("", "null", "[]", "{\"items\":", "<html></html>").forEach {
            enqueue(it)
            assertEquals(it, MapsFailure.InvalidResponse, reason(repository.search("Tula")))
        }
    }

    // Errores y limites

    @Test
    fun everyContractStatusHasItsOwnReasonAndIsSentOnce() = runBlocking {
        val expected = mapOf(
            400 to MapsFailure.InvalidRequest,
            401 to MapsFailure.SessionRequired,
            403 to MapsFailure.Forbidden,
            404 to MapsFailure.NotFound,
            413 to MapsFailure.PayloadTooLarge,
            502 to MapsFailure.ProviderError,
            503 to MapsFailure.Unavailable(null),
            504 to MapsFailure.Timeout,
            500 to MapsFailure.Unexpected(500)
        )
        val repository = repository(MapsMode.REAL)

        expected.forEach { (code, failure) ->
            enqueue("""{"status":$code}""", code)
            assertEquals(failure, reason(repository.directions(request)))
        }

        assertEquals(expected.size, server.requestCount)
    }

    @Test
    fun retryAfterStopsFurtherRequestsUntilItExpires() = runBlocking {
        val repository = repository(MapsMode.REAL)
        enqueue("{}", 429, retryAfter = "20")

        assertEquals(MapsFailure.RateLimited(20), reason(repository.search("Tula")))
        clock = 5_001L
        assertEquals(MapsFailure.RateLimited(15), reason(repository.directions(request)))
        assertEquals(1, server.requestCount)

        clock = 20_000L
        enqueue("""{"items":[]}""")
        assertTrue(value(repository.search("Tula")).isEmpty())
        assertEquals(2, server.requestCount)
    }

    @Test
    fun rateLimitWithoutHeaderUsesSafeDefault() = runBlocking {
        val repository = repository(MapsMode.REAL)
        enqueue("{}", 429)

        assertEquals(MapsFailure.RateLimited(30), reason(repository.search("Tula")))
        assertEquals(MapsFailure.RateLimited(30), reason(repository.search("Tula")))
        assertEquals(1, server.requestCount)
    }

    @Test
    fun unavailableHonorsRetryAfterWhenPresent() = runBlocking {
        val repository = repository(MapsMode.REAL)
        enqueue("{}", 503, retryAfter = "10")

        assertEquals(MapsFailure.Unavailable(10), reason(repository.search("Tula")))
        assertEquals(MapsFailure.RateLimited(10), reason(repository.search("Tula")))
        assertEquals(1, server.requestCount)
    }

    // Timeout y desconexion se prueban por separado: en CI Linux, al compartir el servidor,
    // el segundo request no se registro (CI #111/#112, expected 2 but was 1); hipotesis: interferencia con la conexion colgada.
    // Cada caso conserva su asercion exacta: clasificacion correcta y un solo request (sin reintento).
    @Test
    fun timeoutIsClassifiedAndNotRetried() = runBlocking {
        val repository = repository(MapsMode.REAL)
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
        assertEquals(MapsFailure.Timeout, reason(repository.search("Tula")))
        assertEquals(1, server.requestCount)
    }

    @Test
    fun disconnectionIsClassifiedAsNetworkAndNotRetried() = runBlocking {
        val repository = repository(MapsMode.REAL)
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AFTER_REQUEST))
        assertEquals(MapsFailure.Network, reason(repository.search("Tula")))
        assertEquals(1, server.requestCount)
    }

    // Compuertas y sesion

    @Test
    fun disabledModeNeverSendsRequests() = runBlocking {
        assertEquals(MapsFailure.Disabled, reason(repository(MapsMode.DISABLED).search("Tula")))
        assertEquals(0, server.requestCount)
    }

    @Test
    fun invalidInputNeverReachesTheBackend() = runBlocking {
        val repository = repository(MapsMode.REAL)
        val results = listOf(
            repository.search(" a "),
            repository.search("Tula", limit = 11),
            repository.geocode("ab"),
            repository.reverseGeocode(MapsCoordinateDto(91.0, 0.0)),
            repository.directions(request.copy(travelMode = "flying")),
            repository.directions(request.copy(waypoints = List(9) { from })),
            repository.directions(request.copy(departAt = "manana"))
        )

        results.forEach { assertEquals(MapsFailure.InvalidRequest, reason(it)) }
        assertEquals(0, server.requestCount)
    }

    @Test
    fun missingSessionNeverReachesTheBackend() = runBlocking {
        session.clear()

        assertEquals(MapsFailure.SessionRequired, reason(repository(MapsMode.REAL).search("Tula")))
        assertEquals(0, server.requestCount)
    }

    @Test
    fun responseIsDiscardedWhenTheAccountChanges() = runBlocking {
        server.enqueue(
            MockResponse().setBody("""{"items":[$realPlace]}""")
                .setBodyDelay(200, TimeUnit.MILLISECONDS)
        )
        val pending = async(Dispatchers.IO) { repository(MapsMode.REAL).search("Tula") }
        recorded()
        session.beginSession(user("maps-b"))

        assertEquals(MapsFailure.SessionChanged, reason(pending.await()))
    }

    @Test
    fun onlyLaboratoryMockCanBeEnabledByConfiguration() {
        assertEquals(MapsMode.MOCK, mapsModeFor(true, false, true))
        assertEquals(MapsMode.DISABLED, mapsModeFor(true, false, false))
        assertEquals(MapsMode.DISABLED, mapsModeFor(true, true, true))
        assertEquals(MapsMode.DISABLED, mapsModeFor(false, false, false))
        assertEquals(MapsMode.DISABLED, mapsModeFor(false, false, true))
    }
}
