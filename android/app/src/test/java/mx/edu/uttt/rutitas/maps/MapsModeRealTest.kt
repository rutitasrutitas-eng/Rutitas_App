package mx.edu.uttt.rutitas.maps

import org.junit.Assert.assertEquals
import org.junit.Test

/** MAPS-001: el modo REAL solo existe en debug, sin DEMO y con MAPS_REAL_ENABLED (labAzureMapsQa). */
class MapsModeRealTest {

    @Test fun realOnlyInDebugLabWithFlag() {
        assertEquals(MapsMode.REAL, mapsModeFor(debug = true, demoMode = false, mapsMockEnabled = false, mapsRealEnabled = true))
        assertEquals(MapsMode.REAL, mapsModeFor(debug = true, demoMode = false, mapsMockEnabled = true, mapsRealEnabled = true))
    }

    @Test fun releaseOrDemoNeverUsesRealMaps() {
        assertEquals(MapsMode.DISABLED, mapsModeFor(debug = false, demoMode = false, mapsMockEnabled = false, mapsRealEnabled = true))
        assertEquals(MapsMode.DISABLED, mapsModeFor(debug = true, demoMode = true, mapsMockEnabled = false, mapsRealEnabled = true))
    }

    @Test fun previousBehaviorIsKept() {
        assertEquals(MapsMode.MOCK, mapsModeFor(true, false, true))
        assertEquals(MapsMode.DISABLED, mapsModeFor(true, false, false))
        assertEquals(MapsMode.DISABLED, mapsModeFor(true, true, true))
    }
}
