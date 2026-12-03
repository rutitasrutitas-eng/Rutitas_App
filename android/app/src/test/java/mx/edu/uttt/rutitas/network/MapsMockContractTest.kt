package mx.edu.uttt.rutitas.network

import com.google.gson.Gson
import org.junit.Assert.*
import org.junit.Test
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Query

class MapsMockContractTest {

    private val gson = Gson()

    @Test
    fun searchResponseParsesMockPlaces() {
        val json = """
            {
              "provider": "mock",
              "items": [{
                "providerId": "mock-001",
                "label": "MOCK - Punto A",
                "formattedAddress": "Direccion sintetica A",
                "position": {"latitude": 20.0, "longitude": -99.0},
                "countryCode": "MX",
                "resultType": "mock"
              }]
            }
        """.trimIndent()

        val result = gson.fromJson(json, MapsSearchResponseDto::class.java)

        assertEquals("mock", result.provider)
        assertEquals(1, result.items.size)
        assertEquals("mock-001", result.items.first().providerId)
        assertEquals(20.0, result.items.first().position.latitude, 0.00001)
        assertEquals(-99.0, result.items.first().position.longitude, 0.00001)
    }

    @Test
    fun geocodeAndReverseUsePlaceShape() {
        val json = """
            {
              "providerId": "mock-002",
              "label": "MOCK - Punto B",
              "formattedAddress": "Direccion sintetica B",
              "position": {"latitude": 20.01, "longitude": -99.01},
              "countryCode": "MX",
              "resultType": "mock"
            }
        """.trimIndent()

        val place = gson.fromJson(json, MapsPlaceDto::class.java)

        assertEquals("MX", place.countryCode)
        assertEquals("mock", place.resultType)
        assertEquals("MOCK - Punto B", place.label)
        assertEquals(-99.01, place.position.longitude, 0.00001)
    }

    @Test
    fun directionsRequestSerializesCoordinatesAndMode() {
        val request = MapsDirectionsRequestDto(
            origin = MapsCoordinateDto(20.0, -99.0),
            destination = MapsCoordinateDto(20.02, -99.02),
            travelMode = "driving",
            waypoints = listOf(MapsCoordinateDto(20.01, -99.01))
        )

        val json = gson.toJsonTree(request).asJsonObject

        assertEquals("driving", json.get("travelMode").asString)
        assertEquals(
            20.0,
            json.getAsJsonObject("origin").get("latitude").asDouble,
            0.00001
        )
        assertEquals(1, json.getAsJsonArray("waypoints").size())
    }

    @Test
    fun directionsResponseParsesLineString() {
        val json = """
            {
              "origin": {"latitude": 20, "longitude": -99},
              "destination": {"latitude": 20.02, "longitude": -99.02},
              "distanceMeters": 3662,
              "durationSeconds": 330,
              "geometry": {
                "type": "LineString",
                "coordinates": [[-99, 20], [-99.02, 20.02]]
              },
              "provider": "mock",
              "calculatedAtUtc": "2026-11-27T00:00:00Z"
            }
        """.trimIndent()

        val result = gson.fromJson(json, MapsDirectionsResponseDto::class.java)

        assertEquals("mock", result.provider)
        assertEquals(3662L, result.distanceMeters)
        assertEquals(330L, result.durationSeconds)
        assertEquals("LineString", result.geometry.get("type").asString)
    }

    @Test
    fun directionsResponseParsesMultiLineString() {
        val geometry = """
            {
              "type": "MultiLineString",
              "coordinates": [
                [[-99, 20], [-99.01, 20.01]],
                [[-99.01, 20.01], [-99.02, 20.02]]
              ]
            }
        """.trimIndent()

        val json = """
            {
              "origin": {"latitude": 20, "longitude": -99},
              "destination": {"latitude": 20.02, "longitude": -99.02},
              "distanceMeters": 3662,
              "durationSeconds": 330,
              "geometry": $geometry,
              "provider": "mock",
              "calculatedAtUtc": "2026-11-27T00:00:00Z"
            }
        """.trimIndent()

        val result = gson.fromJson(json, MapsDirectionsResponseDto::class.java)

        assertEquals("MultiLineString", result.geometry.get("type").asString)
        assertEquals(2, result.geometry.getAsJsonArray("coordinates").size())
    }

    @Test
    fun retrofitDeclaresFourCorrectMethods() {
        val methods = BackendApiService::class.java.declaredMethods

        val expected = mapOf(
            "mapsSearch" to "maps/search",
            "mapsGeocode" to "maps/geocode",
            "mapsReverseGeocode" to "maps/reverse-geocode",
            "mapsDirections" to "maps/directions"
        )

        expected.forEach { (methodName, path) ->
            val method = methods.first { it.name == methodName }
            val actual = method.getAnnotation(GET::class.java)?.value
                ?: method.getAnnotation(POST::class.java)?.value

            assertEquals(path, actual)
        }

        val search = methods.first { it.name == "mapsSearch" }
        val queryNames = search.parameterAnnotations
            .flatMap { annotations ->
                annotations.filterIsInstance<Query>().map { it.value }
            }

        assertTrue(queryNames.containsAll(
            listOf("q", "limit", "countryCode", "latitude", "longitude")
        ))
    }
}