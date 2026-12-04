package mx.edu.uttt.rutitas.network

import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

class BackendRoutesUnit2ContractTest {

    private lateinit var server: MockWebServer
    private lateinit var api: BackendApiService

    private val routeId = "507f1f77bcf86cd799439011"

    @Before
    fun setup() {
        server = MockWebServer()
        server.start()

        api = Retrofit.Builder()
            .baseUrl(server.url("/api/v1/"))
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(BackendApiService::class.java)
    }

    @After
    fun teardown() {
        server.shutdown()
    }

    @Test
    fun pagedRoutesDeserializeAndUseCorrectQueryParameters() = runBlocking {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody(
                    """
                    {
                      "items": [
                        {
                          "id": "$routeId",
                          "code": "RUT-001",
                          "name": "Ruta UTTT",
                          "origin": {"name": "Tula", "lat": 20.05, "lng": -99.34},
                          "destination": {"name": "UTTT", "lat": 20.01, "lng": -99.31},
                          "distanceKm": 8.5,
                          "estimatedDurationMin": 22
                        }
                      ],
                      "page": 2,
                      "pageSize": 10,
                      "total": 25,
                      "totalPages": 3
                    }
                    """.trimIndent()
                )
        )

        val result = api.getRoutes(page = 2, pageSize = 10, query = "Tula")
        val request = server.takeRequest()

        assertEquals("/api/v1/routes?page=2&pageSize=10&q=Tula", request.path)
        assertEquals(2, result.page)
        assertEquals(10, result.pageSize)
        assertEquals(25L, result.total)
        assertEquals(3L, result.totalPages)
        assertEquals(1, result.items.size)
        assertEquals(routeId, result.items.first().id)
        assertEquals("Ruta UTTT", result.items.first().name)
        assertEquals("Tula", result.items.first().origin.name)
    }

    @Test
    fun routeDetailUsesStringIdAndDeserializesStops() = runBlocking {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody(
                    """
                    {
                      "id": "$routeId",
                      "code": "RUT-001",
                      "name": "Ruta UTTT",
                      "description": "Ruta institucional",
                      "origin": {"name": "Tula", "lat": 20.05, "lng": -99.34},
                      "destination": {"name": "UTTT", "lat": 20.01, "lng": -99.31},
                      "stops": [
                        {"order": 1, "name": "Centro", "lat": 20.04, "lng": -99.33}
                      ],
                      "distanceKm": 8.5,
                      "estimatedDurationMin": 22
                    }
                    """.trimIndent()
                )
        )

        val result = api.getRouteById(routeId)
        val request = server.takeRequest()

        assertEquals("/api/v1/routes/$routeId", request.path)
        assertEquals(routeId, result.id)
        assertEquals("Ruta institucional", result.description)
        assertEquals(1, result.stops.size)
        assertEquals("Centro", result.stops.first().name)
    }

    @Test
    fun emptyPageDeserializesCorrectly() = runBlocking {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody(
                    """
                    {
                      "items": [],
                      "page": 1,
                      "pageSize": 20,
                      "total": 0,
                      "totalPages": 0
                    }
                    """.trimIndent()
                )
        )

        val result = api.getRoutes()

        assertTrue(result.items.isEmpty())
        assertEquals(0L, result.total)
        assertEquals(0L, result.totalPages)
        assertEquals("/api/v1/routes?page=1&pageSize=20", server.takeRequest().path)
    }

    @Test
    fun http404OnDetailIsNotSilentlyConvertedToDemoRoute() {
        server.enqueue(
            MockResponse()
                .setResponseCode(404)
                .setBody("""{"title":"Not Found","status":404}""")
        )

        val failure = assertThrows(HttpException::class.java) {
            runBlocking { api.getRouteById(routeId) }
        }

        assertEquals(404, failure.code())
    }
}
