package mx.edu.uttt.rutitas.maps

import com.google.gson.JsonParser
import mx.edu.uttt.rutitas.network.MapsCoordinateDto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class MapsGeoJsonTest {

    private fun lines(json: String) =
        MapsGeoJson.lines(JsonParser.parseString(json).asJsonObject)

    private fun assertRejected(json: String) {
        assertThrows(MapsContractException::class.java) { lines(json) }
    }

    @Test
    fun lineStringReadsLongitudeBeforeLatitude() {
        val result = lines(
            """{"type":"LineString","coordinates":[[-99.34,20.05],[-99.33,20.07]]}"""
        )

        assertEquals(
            listOf(listOf(MapsCoordinateDto(20.05, -99.34), MapsCoordinateDto(20.07, -99.33))),
            result
        )
    }

    @Test
    fun multiLineStringKeepsSegmentsSeparated() {
        val result = lines(
            """{"type":"MultiLineString","coordinates":[
               [[-99.34,20.05],[-99.33,20.06]],
               [[-99.31,20.08],[-99.30,20.09],[-99.29,20.10]]]}"""
        )

        assertEquals(listOf(2, 3), result.map { it.size })
        assertEquals(MapsCoordinateDto(20.08, -99.31), result[1].first())
    }

    @Test
    fun swappedCoordinatesAreRejected() {
        assertRejected("""{"type":"LineString","coordinates":[[20.05,-99.34],[20.07,-99.33]]}""")
    }

    @Test
    fun incompleteOrMalformedGeometriesAreRejected() {
        listOf(
            """{"type":"LineString","coordinates":[[-99.34,20.05]]}""",
            """{"type":"MultiLineString","coordinates":[]}""",
            """{"type":"MultiLineString","coordinates":[[[-99.34,20.05]]]}""",
            """{"type":"LineString","coordinates":[[-99.34],[-99.33,20.07]]}""",
            """{"type":"LineString","coordinates":[[-99.34,20.05,1],[-99.33,20.07,1]]}""",
            """{"type":"LineString","coordinates":[["-99.34","20.05"],[-99.33,20.07]]}""",
            """{"type":"LineString","coordinates":[null,[-99.33,20.07]]}""",
            """{"type":"LineString"}""",
            """{"type":null,"coordinates":[[-99.34,20.05],[-99.33,20.07]]}""",
            """{"type":"Point","coordinates":[-99.34,20.05]}"""
        ).forEach(::assertRejected)
    }
}
