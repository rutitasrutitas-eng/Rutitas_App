package mx.edu.uttt.rutitas.maps

import com.google.gson.JsonObject

/*
 * Formato de transporte de MAPS-001.
 *
 * Todo es nullable porque Gson no respeta la nulabilidad de Kotlin: un campo
 * ausente en un Double no nullable se leeria como 0.0 y pareceria valido.
 * MapsResponseMapper exige los campos obligatorios antes de exponerlos.
 */

data class MapsCoordinateWire(
    val latitude: Double? = null,
    val longitude: Double? = null
)

data class MapsPlaceWire(
    val providerId: String? = null,
    val label: String? = null,
    val formattedAddress: String? = null,
    val position: MapsCoordinateWire? = null,
    val countryCode: String? = null,
    val resultType: String? = null
)

/** El contrato real solo define items; provider aparece unicamente en el mock. */
data class MapsSearchWire(
    val provider: String? = null,
    val items: List<MapsPlaceWire?>? = null
)

data class MapsDirectionsWire(
    val origin: MapsCoordinateWire? = null,
    val destination: MapsCoordinateWire? = null,
    val distanceMeters: Long? = null,
    val durationSeconds: Long? = null,
    val geometry: JsonObject? = null,
    val provider: String? = null,
    val calculatedAtUtc: String? = null
)
