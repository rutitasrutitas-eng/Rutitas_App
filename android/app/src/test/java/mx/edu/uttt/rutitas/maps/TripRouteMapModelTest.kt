package mx.edu.uttt.rutitas.maps

import com.google.gson.JsonParser
import mx.edu.uttt.rutitas.network.MapsCoordinateDto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class TripRouteMapModelTest {

    private val uttt = MapsCoordinateDto(20.0911, -99.3125)
    private val tula = MapsCoordinateDto(20.0547, -99.3416)
    private val parada = MapsCoordinateDto(20.0700, -99.3300)

    private fun point(c: MapsCoordinateDto, label: String, origin: PointOrigin = PointOrigin.AZURE_MAPS) =
        SelectedPoint(c, label, origin)

    private fun route(lines: List<List<MapsCoordinateDto>>, source: MapsSource = MapsSource.AZURE_MAPS) =
        MapsRoute(lines.first().first(), lines.last().last(), 5200, 780, lines, Instant.parse("2026-12-10T18:00:00Z"), source)

    @Test fun markersFollowOriginBoardingDestinationOrder() {
        val selection = TripPointsSelection(start = point(tula, "Tula centro"), end = point(uttt, "UTTT"))
            .addBoardingPoint(point(parada, "Parada"))

        val model = tripMapModel(selection, null)

        assertEquals(listOf(TripMarkerKind.START, TripMarkerKind.BOARDING, TripMarkerKind.END), model.markers.map { it.kind })
        assertEquals("Origen: Tula centro", model.markers[0].title)
        assertEquals("Abordaje 1: Parada", model.markers[1].title)
        assertEquals("Destino: UTTT", model.markers[2].title)
    }

    @Test fun withoutRouteNoLineIsDrawnBetweenPoints() {
        val selection = TripPointsSelection(start = point(tula, "Tula centro"), end = point(uttt, "UTTT"))

        val model = tripMapModel(selection, null)

        assertTrue("Sin recorrido del Backend no se inventa una línea", model.legs.isEmpty())
    }

    @Test fun legsComeOnlyFromRouteAndAreNotJoined() {
        val legA = listOf(tula, parada)
        val legB = listOf(parada, uttt)
        val selection = TripPointsSelection(start = point(tula, "Tula centro"), end = point(uttt, "UTTT"))

        val model = tripMapModel(selection, route(listOf(legA, legB)))

        assertEquals(listOf(legA, legB), model.legs)
    }

    @Test fun boundsContainEveryPointAndLeg() {
        val far = MapsCoordinateDto(20.2000, -99.1000)
        val selection = TripPointsSelection(start = point(tula, "Tula centro"), end = point(uttt, "UTTT"))

        val bounds = tripMapModel(selection, route(listOf(listOf(tula, far, uttt)))).bounds()!!

        assertEquals(20.0547, bounds.south, 1e-9)
        assertEquals(20.2000, bounds.north, 1e-9)
        assertEquals(-99.3416, bounds.west, 1e-9)
        assertEquals(-99.1000, bounds.east, 1e-9)
        assertFalse(bounds.isSinglePoint)
    }

    @Test fun singlePointAndEmptySelection() {
        assertNull(tripMapModel(TripPointsSelection(), null).bounds())
        assertTrue(tripMapModel(TripPointsSelection(), null).isEmpty)
        val one = tripMapModel(TripPointsSelection(start = point(uttt, "UTTT")), null).bounds()!!
        assertTrue(one.isSinglePoint)
    }

    @Test fun geoJsonLongitudeLatitudeOrderReachesTheMapUnchanged() {
        val geometry = JsonParser.parseString(
            """{"type":"LineString","coordinates":[[-99.3416,20.0547],[-99.3125,20.0911]]}"""
        ).asJsonObject
        val legs = MapsGeoJson.lines(geometry)
        val model = tripMapModel(TripPointsSelection(), route(legs))

        assertEquals(20.0547, model.legs[0][0].latitude, 1e-9)
        assertEquals(-99.3416, model.legs[0][0].longitude, 1e-9)
        assertEquals(20.0911, model.legs[0][1].latitude, 1e-9)
    }

    @Test fun simulatedDataIsFlagged() {
        val real = TripPointsSelection(start = point(tula, "Tula centro"), end = point(uttt, "UTTT"))
        assertFalse(tripMapModel(real, route(listOf(listOf(tula, uttt)))).simulated)
        assertTrue(tripMapModel(real, route(listOf(listOf(tula, uttt)), MapsSource.MOCK)).simulated)
        val mockPoint = TripPointsSelection(start = point(tula, "Simulado", PointOrigin.MAPS_MOCK))
        assertTrue(tripMapModel(mockPoint, null).simulated)
    }
}
