package mx.edu.uttt.rutitas.network

import org.junit.Assert.*
import org.junit.Test

class MapsMockValidatorTest {

    private fun invalid(block: () -> Unit) {
        try {
            block()
            fail("Expected IllegalArgumentException")
        } catch (_: IllegalArgumentException) {
            // Rechazo esperado.
        }
    }

    @Test
    fun validSearch() {
        MapsMockValidator.search(
            query = "MOCK",
            limit = 5,
            countryCode = "MX"
        )
    }

    @Test
    fun rejectsShortSearch() {
        invalid {
            MapsMockValidator.search(
                query = "A",
                limit = 5,
                countryCode = "MX"
            )
        }
    }

    @Test
    fun rejectsExcessLimit() {
        invalid {
            MapsMockValidator.search(
                query = "MOCK",
                limit = 11,
                countryCode = "MX"
            )
        }
    }

    @Test
    fun rejectsIncompleteCoordinates() {
        invalid {
            MapsMockValidator.search(
                query = "MOCK",
                limit = 5,
                countryCode = "MX",
                latitude = 20.0
            )
        }
    }

    @Test
    fun rejectsInvalidLatitudeAndLongitude() {
        invalid {
            MapsMockValidator.coordinate(
                MapsCoordinateDto(91.0, -99.0)
            )
        }

        invalid {
            MapsMockValidator.coordinate(
                MapsCoordinateDto(20.0, -181.0)
            )
        }

        invalid {
            MapsMockValidator.coordinate(
                MapsCoordinateDto(Double.NaN, -99.0)
            )
        }
    }

    @Test
    fun rejectsInvalidCountryAndAddress() {
        invalid {
            MapsMockValidator.geocode(
                address = "AB",
                countryCode = "MX"
            )
        }

        invalid {
            MapsMockValidator.geocode(
                address = "Direccion sintetica",
                countryCode = "mx"
            )
        }
    }

    @Test
    fun acceptsValidDirections() {
        MapsMockValidator.directions(
            MapsDirectionsRequestDto(
                origin = MapsCoordinateDto(20.0, -99.0),
                destination = MapsCoordinateDto(20.02, -99.02),
                travelMode = "walking"
            )
        )
    }

    @Test
    fun rejectsInvalidDirections() {
        val origin = MapsCoordinateDto(20.0, -99.0)
        val destination = MapsCoordinateDto(20.02, -99.02)

        invalid {
            MapsMockValidator.directions(
                MapsDirectionsRequestDto(
                    origin = origin,
                    destination = destination,
                    travelMode = "flying"
                )
            )
        }

        invalid {
            MapsMockValidator.directions(
                MapsDirectionsRequestDto(
                    origin = origin,
                    destination = destination,
                    travelMode = "driving",
                    waypoints = List(9) { origin }
                )
            )
        }
    }
}