package mx.edu.uttt.rutitas.network

/**
 * Integracion experimental MAPS-001 Mock.
 *
 * Solo consume el contrato candidato autorizado para laboratorio.
 * No sustituye Google Maps ni el modo DEMO.
 * La autenticacion sigue a cargo del cliente Backend existente.
 */
class MapsMockRepository(
    private val api: BackendApiService
) {

    suspend fun search(
        query: String,
        limit: Int = 5,
        countryCode: String = "MX",
        latitude: Double? = null,
        longitude: Double? = null
    ): MapsSearchResponseDto {

        MapsMockValidator.search(
            query = query,
            limit = limit,
            countryCode = countryCode,
            latitude = latitude,
            longitude = longitude
        )

        val response = api.mapsSearch(
            query = query,
            limit = limit,
            countryCode = countryCode,
            latitude = latitude,
            longitude = longitude
        )

        require(response.provider == "mock") {
            "Unexpected Maps provider"
        }

        response.items.forEach(::validatePlace)

        return response
    }

    suspend fun geocode(
        address: String,
        countryCode: String = "MX"
    ): MapsPlaceDto {

        MapsMockValidator.geocode(
            address = address,
            countryCode = countryCode
        )

        val response = api.mapsGeocode(
            address = address,
            countryCode = countryCode
        )

        validatePlace(response)

        return response
    }

    suspend fun reverseGeocode(
        latitude: Double,
        longitude: Double
    ): MapsPlaceDto {

        MapsMockValidator.coordinate(
            MapsCoordinateDto(latitude, longitude)
        )

        val response = api.mapsReverseGeocode(
            latitude = latitude,
            longitude = longitude
        )

        validatePlace(response)

        return response
    }

    suspend fun directions(
        request: MapsDirectionsRequestDto
    ): MapsDirectionsResponseDto {

        MapsMockValidator.directions(request)

        val response = api.mapsDirections(request)

        require(response.provider == "mock") {
            "Unexpected Maps provider"
        }

        MapsMockValidator.coordinate(response.origin)
        MapsMockValidator.coordinate(response.destination)

        require(response.distanceMeters > 0) {
            "Invalid distance"
        }

        require(response.durationSeconds > 0) {
            "Invalid duration"
        }

        require(response.calculatedAtUtc.isNotBlank()) {
            "Missing calculation timestamp"
        }

        require(response.geometry.has("type")) {
            "Missing geometry type"
        }

        val geometryType = response.geometry.get("type").asString

        require(
            geometryType == "LineString" ||
            geometryType == "MultiLineString"
        ) {
            "Unsupported geometry type"
        }

        require(response.geometry.has("coordinates")) {
            "Missing geometry coordinates"
        }

        require(response.geometry.get("coordinates").isJsonArray) {
            "Invalid geometry coordinates"
        }

        return response
    }

    private fun validatePlace(place: MapsPlaceDto) {
        require(place.providerId.startsWith("mock-")) {
            "Invalid mock providerId"
        }

        require(place.label.startsWith("MOCK - ")) {
            "Invalid mock label"
        }

        require(place.countryCode == "MX") {
            "Unexpected country"
        }

        require(place.resultType == "mock") {
            "Unexpected result type"
        }

        MapsMockValidator.coordinate(place.position)
    }
}