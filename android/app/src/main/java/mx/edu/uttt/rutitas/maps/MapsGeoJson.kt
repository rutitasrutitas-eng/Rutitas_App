package mx.edu.uttt.rutitas.maps

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import mx.edu.uttt.rutitas.network.MapsCoordinateDto

/** La respuesta no cumple MAPS-001 o no corresponde al proveedor esperado. */
class MapsContractException(message: String) : Exception(message)

/** Lee LineString y MultiLineString. GeoJSON ordena [longitude, latitude]. */
object MapsGeoJson {

    fun lines(geometry: JsonObject): List<List<MapsCoordinateDto>> {
        val type = geometry.get("type")
            ?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isString }
            ?.asString
        val coordinates = array(geometry.get("coordinates"))

        return when (type) {
            "LineString" -> listOf(line(coordinates))
            "MultiLineString" -> {
                contract(coordinates.size() > 0) { "Recorrido sin tramos" }
                coordinates.map { line(array(it)) }
            }
            else -> throw MapsContractException("Tipo de geometria no admitido")
        }
    }

    private fun line(points: JsonArray): List<MapsCoordinateDto> {
        contract(points.size() >= 2) { "Un tramo requiere al menos dos puntos" }
        return points.map { point ->
            val pair = array(point)
            contract(pair.size() == 2) { "Cada punto requiere longitud y latitud" }
            coordinate(latitude = number(pair[1]), longitude = number(pair[0]))
        }
    }

    internal fun coordinate(latitude: Double?, longitude: Double?): MapsCoordinateDto {
        contract(latitude != null && latitude.isFinite() && latitude in -90.0..90.0) {
            "Latitud ausente o fuera de rango"
        }
        contract(longitude != null && longitude.isFinite() && longitude in -180.0..180.0) {
            "Longitud ausente o fuera de rango"
        }
        return MapsCoordinateDto(latitude = latitude!!, longitude = longitude!!)
    }

    private fun array(element: JsonElement?): JsonArray =
        element?.takeIf { it.isJsonArray }?.asJsonArray
            ?: throw MapsContractException("Coordenadas con formato no valido")

    private fun number(element: JsonElement): Double =
        element.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isNumber }?.asDouble
            ?: throw MapsContractException("Coordenada no numerica")
}

internal inline fun contract(condition: Boolean, message: () -> String) {
    if (!condition) throw MapsContractException(message())
}
