package mx.edu.uttt.rutitas.network

import com.google.gson.JsonObject

// Contrato candidato MAPS-001 Mock. No representa mapas reales.

data class MapsCoordinateDto(
    val latitude: Double,
    val longitude: Double
)

data class MapsPlaceDto(
    val providerId: String,
    val label: String,
    val formattedAddress: String? = null,
    val position: MapsCoordinateDto,
    val countryCode: String,
    val resultType: String
)

data class MapsSearchResponseDto(
    val provider: String,
    val items: List<MapsPlaceDto>
)

data class MapsDirectionsRequestDto(
    val origin: MapsCoordinateDto,
    val destination: MapsCoordinateDto,
    val travelMode: String,
    val waypoints: List<MapsCoordinateDto> = emptyList(),
    val departAt: String? = null
)

data class MapsDirectionsResponseDto(
    val origin: MapsCoordinateDto,
    val destination: MapsCoordinateDto,
    val distanceMeters: Long,
    val durationSeconds: Long,
    val geometry: JsonObject,
    val provider: String,
    val calculatedAtUtc: String
)