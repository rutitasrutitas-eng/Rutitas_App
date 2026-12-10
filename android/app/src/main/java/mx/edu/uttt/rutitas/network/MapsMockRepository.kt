package mx.edu.uttt.rutitas.network

import mx.edu.uttt.rutitas.BuildConfig
import mx.edu.uttt.rutitas.data.BackendSessionBinding
import mx.edu.uttt.rutitas.data.BackendSessionState
import mx.edu.uttt.rutitas.data.SecureTokenStore

/**
 * Integracion experimental MAPS-001 Mock.
 *
 * Solo consume el contrato candidato autorizado para laboratorio.
 * No sustituye Google Maps ni el modo DEMO.
 * La autenticacion sigue a cargo del cliente Backend existente.
 */
class MapsMockRepository(
    private val api: MapsMockApiService,
    private val session: BackendSessionState,
    private val tokenStore: SecureTokenStore,
    private val enabled: Boolean = BuildConfig.DEBUG && BuildConfig.ENABLE_MAPS_MOCK
) {

    private fun binding(): BackendSessionBinding {
        check(enabled && BuildConfig.DEBUG && !BuildConfig.DEMO_MODE) {
            "Maps Mock solo esta disponible en variantes de laboratorio."
        }
        val binding = session.bind(tokenStore.read())
        check(session.isCurrent(binding) && binding.matchesToken(tokenStore.read())) {
            "Se requiere una sesion Backend vigente."
        }
        return binding
    }

    private fun requireCurrent(binding: BackendSessionBinding) {
        check(session.isCurrent(binding) && binding.matchesToken(tokenStore.read())) {
            "La sesion cambio durante la consulta Maps."
        }
    }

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

        val binding = binding()
        val response = api.search(
            authorization = binding.authorizationHeader(),
            binding = binding,
            query = query,
            limit = limit,
            countryCode = countryCode,
            latitude = latitude,
            longitude = longitude
        )
        requireCurrent(binding)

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

        val binding = binding()
        val response = api.geocode(
            authorization = binding.authorizationHeader(),
            binding = binding,
            address = address,
            countryCode = countryCode
        )
        requireCurrent(binding)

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

        val binding = binding()
        val response = api.reverseGeocode(
            authorization = binding.authorizationHeader(),
            binding = binding,
            latitude = latitude,
            longitude = longitude
        )
        requireCurrent(binding)

        validatePlace(response)

        return response
    }

    suspend fun directions(
        request: MapsDirectionsRequestDto
    ): MapsDirectionsResponseDto {

        MapsMockValidator.directions(request)

        val binding = binding()
        val response = api.directions(
            authorization = binding.authorizationHeader(),
            binding = binding,
            request = request
        )
        requireCurrent(binding)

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
