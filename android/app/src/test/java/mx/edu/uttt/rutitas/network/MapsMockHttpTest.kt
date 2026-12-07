package mx.edu.uttt.rutitas.network

import kotlinx.coroutines.runBlocking
import mx.edu.uttt.rutitas.data.BackendSessionBinding
import mx.edu.uttt.rutitas.data.BackendSessionState
import mx.edu.uttt.rutitas.data.SecureTokenStore
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit
import org.mockito.Mockito

class MapsMockHttpTest {

    private lateinit var server: MockWebServer
    private lateinit var api: MapsMockApiService
    private lateinit var binding: BackendSessionBinding

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()

        // JWT sintetico solo para verificar transporte HTTP.
        // No sustituye BackendAuthInterceptor ni una sesion real.
        val session = BackendSessionState().apply {
            beginSession(BackendUserDto(
                "maps-test-account", "maps@example.invalid", "Synthetic", null,
                "USER", "2026-01-01T00:00:00Z"
            ))
        }
        val tokenStore = Mockito.mock(SecureTokenStore::class.java)
        Mockito.`when`(tokenStore.read()).thenReturn("test-maps-jwt")
        binding = session.bind("test-maps-jwt")
        val client = OkHttpClient.Builder()
            .addInterceptor(BackendRecurringSessionInterceptor(session, tokenStore))
            .build()

        api = Retrofit.Builder()
            .baseUrl(server.url("/api/v1/"))
            .client(client)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(MapsMockApiService::class.java)
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun enqueueJson(body: String, code: Int = 200) {
        server.enqueue(
            MockResponse()
                .setResponseCode(code)
                .addHeader("Content-Type", "application/json")
                .setBody(body)
        )
    }

    private fun recorded() =
        server.takeRequest(3, TimeUnit.SECONDS)
            ?: error("No se recibio peticion HTTP")

    @Test
    fun searchSendsQueryAndReadsItems() = runBlocking {
        enqueueJson("""
          {
            "provider":"mock",
            "items":[{
              "providerId":"mock-001",
              "label":"MOCK - Punto A",
              "formattedAddress":"Direccion sintetica A",
              "position":{"latitude":20,"longitude":-99},
              "countryCode":"MX",
              "resultType":"mock"
            }]
          }
        """.trimIndent())

        val result = api.search(binding.authorizationHeader(), binding, "MOCK", limit = 1)
        val request = recorded()

        assertEquals("GET", request.method)
        assertEquals("/api/v1/maps/search", request.requestUrl?.encodedPath)
        assertEquals("MOCK", request.requestUrl?.queryParameter("q"))
        assertEquals("1", request.requestUrl?.queryParameter("limit"))
        assertEquals("MX", request.requestUrl?.queryParameter("countryCode"))
        assertEquals("Bearer test-maps-jwt", request.getHeader("Authorization"))
        assertEquals("mock", result.provider)
        assertEquals(1, result.items.size)
    }

    @Test
    fun geocodeSendsAddressAndParsesPlace() = runBlocking {
        enqueueJson("""
          {
            "providerId":"mock-001",
            "label":"MOCK - Punto A",
            "position":{"latitude":20,"longitude":-99},
            "countryCode":"MX",
            "resultType":"mock"
          }
        """.trimIndent())

        val result = api.geocode(binding.authorizationHeader(), binding, "Direccion sintetica A")
        val request = recorded()

        assertEquals("GET", request.method)
        assertEquals("/api/v1/maps/geocode", request.requestUrl?.encodedPath)
        assertEquals(
            "Direccion sintetica A",
            request.requestUrl?.queryParameter("address")
        )
        assertEquals("MX", request.requestUrl?.queryParameter("countryCode"))
        assertEquals("mock-001", result.providerId)
    }

    @Test
    fun reverseGeocodeSendsCoordinates() = runBlocking {
        enqueueJson("""
          {
            "providerId":"mock-002",
            "label":"MOCK - Punto B",
            "position":{"latitude":20.01,"longitude":-99.01},
            "countryCode":"MX",
            "resultType":"mock"
          }
        """.trimIndent())

        val result = api.reverseGeocode(binding.authorizationHeader(), binding, 20.01, -99.01)
        val request = recorded()

        assertEquals("GET", request.method)
        assertEquals(
            "/api/v1/maps/reverse-geocode",
            request.requestUrl?.encodedPath
        )
        assertEquals("20.01", request.requestUrl?.queryParameter("latitude"))
        assertEquals("-99.01", request.requestUrl?.queryParameter("longitude"))
        assertEquals("mock-002", result.providerId)
    }

    @Test
    fun directionsPostsCorrectJson() = runBlocking {
        enqueueJson("""
          {
            "origin":{"latitude":20,"longitude":-99},
            "destination":{"latitude":20.02,"longitude":-99.02},
            "distanceMeters":3662,
            "durationSeconds":330,
            "geometry":{
              "type":"LineString",
              "coordinates":[[-99,20],[-99.02,20.02]]
            },
            "provider":"mock",
            "calculatedAtUtc":"2026-11-27T00:00:00Z"
          }
        """.trimIndent())

        val result = api.directions(
            authorization = binding.authorizationHeader(),
            binding = binding,
            request = MapsDirectionsRequestDto(
                origin = MapsCoordinateDto(20.0, -99.0),
                destination = MapsCoordinateDto(20.02, -99.02),
                travelMode = "driving"
            )
        )

        val request = recorded()
        val body = com.google.gson.JsonParser
            .parseString(request.body.readUtf8())
            .asJsonObject

        assertEquals("POST", request.method)
        assertEquals("/api/v1/maps/directions", request.requestUrl?.encodedPath)
        assertEquals("driving", body.get("travelMode").asString)
        assertEquals(
            20.0,
            body.getAsJsonObject("origin").get("latitude").asDouble,
            0.00001
        )
        assertEquals("mock", result.provider)
        assertEquals(3662L, result.distanceMeters)
    }

    @Test
    fun unauthorizedResponsePreserves401() = runBlocking {
        enqueueJson(
            """{"title":"Unauthorized","status":401}""",
            401
        )

        try {
            api.search(binding.authorizationHeader(), binding, "MOCK")
            fail("Se esperaba HTTP 401")
        } catch (exception: HttpException) {
            assertEquals(401, exception.code())
        }

        assertEquals(
            "/api/v1/maps/search",
            recorded().requestUrl?.encodedPath
        )
    }

    @Test
    fun unavailableResponsePreserves503() = runBlocking {
        enqueueJson(
            """{"title":"Service Unavailable","status":503}""",
            503
        )

        try {
            api.geocode(binding.authorizationHeader(), binding, "Direccion sintetica A")
            fail("Se esperaba HTTP 503")
        } catch (exception: HttpException) {
            assertEquals(503, exception.code())
        }

        assertEquals(
            "/api/v1/maps/geocode",
            recorded().requestUrl?.encodedPath
        )
    }
}
