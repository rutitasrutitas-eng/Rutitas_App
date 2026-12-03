package mx.edu.uttt.rutitas.network

import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit

class MapsMockRepositoryTest {

    private lateinit var server: MockWebServer
    private lateinit var repository: MapsMockRepository

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()

        val api = Retrofit.Builder()
            .baseUrl(server.url("/api/v1/"))
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(BackendApiService::class.java)

        repository = MapsMockRepository(api)
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun enqueue(json: String) {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .addHeader("Content-Type", "application/json")
                .setBody(json.trimIndent())
        )
    }

    private fun request() =
        server.takeRequest(3, TimeUnit.SECONDS)
            ?: error("No se recibio HTTP")

    private val placeJson = """
        {
          "providerId":"mock-001",
          "label":"MOCK - Punto A",
          "formattedAddress":"Direccion sintetica",
          "position":{"latitude":20.0,"longitude":-99.0},
          "countryCode":"MX",
          "resultType":"mock"
        }
    """

    @Test
    fun searchCallsBackendAndValidatesResponse() = runBlocking {
        enqueue("""
            {
              "provider":"mock",
              "items":[$placeJson]
            }
        """)

        val result = repository.search("MOCK", limit = 1)
        val received = request()

        assertEquals("/api/v1/maps/search", received.requestUrl?.encodedPath)
        assertEquals("MOCK", received.requestUrl?.queryParameter("q"))
        assertEquals("1", result.items.size.toString())
        assertEquals("mock", result.provider)
    }

    @Test
    fun geocodeCallsBackend() = runBlocking {
        enqueue(placeJson)

        val result = repository.geocode("Direccion sintetica")
        val received = request()

        assertEquals("/api/v1/maps/geocode", received.requestUrl?.encodedPath)
        assertEquals("mock-001", result.providerId)
    }

    @Test
    fun reverseGeocodeCallsBackend() = runBlocking {
        enqueue(placeJson)

        val result = repository.reverseGeocode(20.0, -99.0)
        val received = request()

        assertEquals(
            "/api/v1/maps/reverse-geocode",
            received.requestUrl?.encodedPath
        )
        assertEquals("MOCK - Punto A", result.label)
    }

    @Test
    fun directionsCallsBackend() = runBlocking {
        enqueue("""
            {
              "origin":{"latitude":20.0,"longitude":-99.0},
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
        """)

        val result = repository.directions(
            MapsDirectionsRequestDto(
                origin = MapsCoordinateDto(20.0, -99.0),
                destination = MapsCoordinateDto(20.02, -99.02),
                travelMode = "driving"
            )
        )

        assertEquals(
            "/api/v1/maps/directions",
            request().requestUrl?.encodedPath
        )
        assertEquals(3662L, result.distanceMeters)
        assertEquals("mock", result.provider)
    }

    @Test
    fun invalidSearchNeverReachesBackend() = runBlocking {
        try {
            repository.search("A")
            fail("Expected validation error")
        } catch (_: IllegalArgumentException) {
            assertEquals(0, server.requestCount)
        }
    }

    @Test
    fun invalidDirectionsNeverReachBackend() = runBlocking {
        try {
            repository.directions(
                MapsDirectionsRequestDto(
                    origin = MapsCoordinateDto(91.0, -99.0),
                    destination = MapsCoordinateDto(20.0, -99.0),
                    travelMode = "driving"
                )
            )
            fail("Expected validation error")
        } catch (_: IllegalArgumentException) {
            assertEquals(0, server.requestCount)
        }
    }

    @Test
    fun unexpectedProviderIsRejected() = runBlocking {
        enqueue("""
            {
              "provider":"unexpected",
              "items":[]
            }
        """)

        try {
            repository.search("MOCK")
            fail("Expected provider rejection")
        } catch (_: IllegalArgumentException) {
            assertEquals(1, server.requestCount)
        }
    }
}