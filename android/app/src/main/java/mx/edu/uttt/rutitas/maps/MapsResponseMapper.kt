package mx.edu.uttt.rutitas.maps

import java.time.OffsetDateTime
import java.time.format.DateTimeParseException

/**
 * Valida las respuestas contra el contrato del proveedor esperado.
 * Una respuesta mock nunca se acepta como real, ni al reves.
 */
internal object MapsResponseMapper {

    private const val MOCK_PROVIDER = "mock"
    private const val AZURE_PROVIDER = "azure-maps"
    private const val MOCK_ID_PREFIX = "mock-"
    private const val MOCK_LABEL_PREFIX = "MOCK - "
    private val countryPattern = Regex("[A-Z]{2}")

    fun search(wire: MapsSearchWire, expected: MapsSource): List<MapsPlace> {
        when (expected) {
            MapsSource.MOCK -> contract(wire.provider == MOCK_PROVIDER) {
                "Se esperaba el proveedor mock"
            }
            // El contrato real no incluye provider en la busqueda.
            MapsSource.AZURE_MAPS -> contract(
                wire.provider == null || wire.provider == AZURE_PROVIDER
            ) { "Proveedor de busqueda inesperado" }
        }
        val items = wire.items ?: throw MapsContractException("Falta items")
        return items.map { item ->
            place(item ?: throw MapsContractException("Lugar nulo"), expected)
        }
    }

    fun place(wire: MapsPlaceWire, expected: MapsSource): MapsPlace {
        val label = wire.label
        contract(!label.isNullOrBlank()) { "Falta el nombre del lugar" }
        contract(wire.countryCode == null || wire.countryCode.matches(countryPattern)) {
            "Codigo de pais no valido"
        }

        when (expected) {
            MapsSource.MOCK -> contract(
                wire.providerId?.startsWith(MOCK_ID_PREFIX) == true &&
                    label!!.startsWith(MOCK_LABEL_PREFIX) &&
                    wire.resultType == MOCK_PROVIDER &&
                    wire.countryCode == "MX"
            ) { "El lugar no cumple el contrato mock" }
            MapsSource.AZURE_MAPS -> contract(
                wire.providerId?.startsWith(MOCK_ID_PREFIX) != true &&
                    !label!!.startsWith(MOCK_LABEL_PREFIX) &&
                    wire.resultType != MOCK_PROVIDER
            ) { "Se recibio un lugar simulado en modo real" }
        }

        return MapsPlace(
            label = label!!,
            position = MapsGeoJson.coordinate(
                wire.position?.latitude,
                wire.position?.longitude
            ),
            formattedAddress = wire.formattedAddress?.takeIf { it.isNotBlank() },
            providerId = wire.providerId,
            countryCode = wire.countryCode,
            resultType = wire.resultType,
            source = expected
        )
    }

    fun route(wire: MapsDirectionsWire, expected: MapsSource): MapsRoute {
        val provider = when (expected) {
            MapsSource.MOCK -> MOCK_PROVIDER
            MapsSource.AZURE_MAPS -> AZURE_PROVIDER
        }
        contract(wire.provider == provider) { "Proveedor de recorrido inesperado" }

        val distance = wire.distanceMeters ?: 0L
        val duration = wire.durationSeconds ?: 0L
        contract(distance >= 1L) { "Distancia no valida" }
        contract(duration >= 1L) { "Duracion no valida" }

        val calculatedAt = try {
            OffsetDateTime.parse(wire.calculatedAtUtc.orEmpty()).toInstant()
        } catch (_: DateTimeParseException) {
            throw MapsContractException("Fecha de calculo no valida")
        }

        return MapsRoute(
            origin = MapsGeoJson.coordinate(wire.origin?.latitude, wire.origin?.longitude),
            destination = MapsGeoJson.coordinate(
                wire.destination?.latitude,
                wire.destination?.longitude
            ),
            distanceMeters = distance,
            durationSeconds = duration,
            lines = MapsGeoJson.lines(
                wire.geometry ?: throw MapsContractException("Falta la geometria")
            ),
            calculatedAt = calculatedAt,
            source = expected
        )
    }
}
