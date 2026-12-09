package mx.edu.uttt.rutitas.maps

import mx.edu.uttt.rutitas.network.MapsCoordinateDto
import mx.edu.uttt.rutitas.network.MapsDirectionsRequestDto

enum class TravelMode(val wireValue: String) { DRIVING("driving"), WALKING("walking") }

/** De donde salio un punto elegido; permite rotular y separar los simulados. */
enum class PointOrigin { DEVICE, MAP, MAPS_MOCK, AZURE_MAPS }

data class SelectedPoint(
    val position: MapsCoordinateDto,
    val label: String,
    val origin: PointOrigin
)

fun MapsPlace.toSelectedPoint(): SelectedPoint = SelectedPoint(
    position = position,
    label = label,
    origin = when (source) {
        MapsSource.MOCK -> PointOrigin.MAPS_MOCK
        MapsSource.AZURE_MAPS -> PointOrigin.AZURE_MAPS
    }
)

/** Origen, destino y puntos de abordaje en orden. Solo vive en memoria. */
data class TripPointsSelection(
    val start: SelectedPoint? = null,
    val end: SelectedPoint? = null,
    val boardingPoints: List<SelectedPoint> = emptyList()
) {
    val containsSimulatedPoints: Boolean
        get() = (listOfNotNull(start, end) + boardingPoints)
            .any { it.origin == PointOrigin.MAPS_MOCK }

    val canAddBoardingPoint: Boolean
        get() = boardingPoints.size < MAX_BOARDING_POINTS

    /** Conserva la seleccion si el punto ya existe o se alcanzo el maximo. */
    fun addBoardingPoint(point: SelectedPoint): TripPointsSelection =
        if (!canAddBoardingPoint || boardingPoints.any { it.position == point.position }) {
            this
        } else {
            copy(boardingPoints = boardingPoints + point)
        }

    fun removeBoardingPoint(index: Int): TripPointsSelection =
        if (index !in boardingPoints.indices) {
            this
        } else {
            copy(boardingPoints = boardingPoints.filterIndexed { i, _ -> i != index })
        }

    /** Null si faltan puntos, origen y destino coinciden o se mezclarian datos simulados. */
    fun toDirectionsRequest(
        travelMode: TravelMode,
        mode: MapsMode
    ): MapsDirectionsRequestDto? {
        val from = start?.position ?: return null
        val to = end?.position ?: return null
        if (from == to) return null
        if (mode == MapsMode.REAL && containsSimulatedPoints) return null

        return MapsDirectionsRequestDto(
            origin = from,
            destination = to,
            travelMode = travelMode.wireValue,
            waypoints = boardingPoints.map { it.position }
        )
    }

    companion object {
        /** Limite de waypoints de MAPS-001. */
        const val MAX_BOARDING_POINTS = 8
    }
}
