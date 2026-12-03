package mx.edu.uttt.rutitas.network

/**
 * Validaciones locales del contrato candidato MAPS-001 Mock.
 *
 * Estas validaciones protegen el cliente Android de solicitudes
 * incorrectas, pero no sustituyen la validacion del Backend.
 */
object MapsMockValidator {

    fun search(
        query: String,
        limit: Int,
        countryCode: String,
        latitude: Double? = null,
        longitude: Double? = null
    ) {
        require(query.length in 2..160 && query.isNotBlank()) {
            "Invalid search query"
        }

        require(limit in 1..10) {
            "Invalid search limit"
        }

        country(countryCode)

        require((latitude == null) == (longitude == null)) {
            "Coordinate pair required"
        }

        if (latitude != null && longitude != null) {
            coordinate(MapsCoordinateDto(latitude, longitude))
        }
    }

    fun geocode(
        address: String,
        countryCode: String
    ) {
        require(address.length in 3..200 && address.isNotBlank()) {
            "Invalid address"
        }

        country(countryCode)
    }

    fun coordinate(value: MapsCoordinateDto) {
        require(
            value.latitude.isFinite() &&
            value.latitude in -90.0..90.0
        ) {
            "Invalid latitude"
        }

        require(
            value.longitude.isFinite() &&
            value.longitude in -180.0..180.0
        ) {
            "Invalid longitude"
        }
    }

    fun directions(value: MapsDirectionsRequestDto) {
        coordinate(value.origin)
        coordinate(value.destination)

        require(
            value.travelMode == "driving" ||
            value.travelMode == "walking"
        ) {
            "Invalid travel mode"
        }

        require(value.waypoints.size <= 8) {
            "Too many waypoints"
        }

        value.waypoints.forEach(::coordinate)
    }

    private fun country(value: String) {
        require(value.matches(Regex("[A-Z]{2}"))) {
            "Invalid country code"
        }
    }
}