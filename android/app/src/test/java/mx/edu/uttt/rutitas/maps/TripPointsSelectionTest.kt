package mx.edu.uttt.rutitas.maps

import mx.edu.uttt.rutitas.network.MapsCoordinateDto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class TripPointsSelectionTest {

    private fun point(offset: Int, origin: PointOrigin = PointOrigin.MAP) =
        SelectedPoint(MapsCoordinateDto(20.0 + offset / 100.0, -99.0), "Punto $offset", origin)

    @Test
    fun buildsRequestWithBoardingPointsInOrder() {
        val selection = TripPointsSelection(start = point(0), end = point(9))
            .addBoardingPoint(point(3))
            .addBoardingPoint(point(1))

        val request = selection.toDirectionsRequest(TravelMode.WALKING, MapsMode.REAL)!!

        assertEquals(point(0).position, request.origin)
        assertEquals(point(9).position, request.destination)
        assertEquals(listOf(point(3).position, point(1).position), request.waypoints)
        assertEquals("walking", request.travelMode)
        assertNull(request.departAt)
    }

    @Test
    fun incompleteOrIdenticalEndpointsProduceNoRequest() {
        assertNull(TripPointsSelection().toDirectionsRequest(TravelMode.DRIVING, MapsMode.REAL))
        assertNull(
            TripPointsSelection(start = point(0), end = point(0))
                .toDirectionsRequest(TravelMode.DRIVING, MapsMode.REAL)
        )
    }

    @Test
    fun boardingPointsAreUniqueLimitedAndRemovable() {
        val full = (1..8).fold(TripPointsSelection()) { acc, i -> acc.addBoardingPoint(point(i)) }

        assertFalse(full.canAddBoardingPoint)
        assertSame(full, full.addBoardingPoint(point(20)))
        assertSame(full, full.removeBoardingPoint(8))

        val seven = full.removeBoardingPoint(0)
        assertEquals(7, seven.boardingPoints.size)
        assertSame(seven, seven.addBoardingPoint(point(2)))
    }

    @Test
    fun simulatedPointsCannotFeedARealRoute() {
        val selection = TripPointsSelection(
            start = point(0, PointOrigin.DEVICE),
            end = point(1, PointOrigin.MAPS_MOCK)
        )

        assertTrue(selection.containsSimulatedPoints)
        assertNull(selection.toDirectionsRequest(TravelMode.DRIVING, MapsMode.REAL))
        assertNotNull(selection.toDirectionsRequest(TravelMode.DRIVING, MapsMode.MOCK))
    }
}
