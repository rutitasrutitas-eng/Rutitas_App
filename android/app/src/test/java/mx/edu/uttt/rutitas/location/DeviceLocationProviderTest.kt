package mx.edu.uttt.rutitas.location

import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import mx.edu.uttt.rutitas.network.MapsCoordinateDto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceLocationProviderTest {

    private class FakeSource(
        private val permission: LocationPermission = LocationPermission.PRECISE,
        private val enabled: Boolean = true,
        private val flow: Flow<LocationFix> = emptyFlow()
    ) : LocationSource {
        var requested = false
        override fun permission() = permission
        override fun isEnabled() = enabled
        override fun fixes(permission: LocationPermission): Flow<LocationFix> {
            requested = true
            return flow
        }
    }

    private fun fix(latitude: Double = 20.05, age: Long = 0L, simulated: Boolean = false) =
        LocationFix(latitude, -99.34, 12f, age, simulated)

    private fun current(source: LocationSource) = runBlocking {
        DeviceLocationProvider(source, timeoutMillis = 100L).current()
    }

    @Test
    fun returnsMeasuredPositionWithoutReplacingItByAZone() {
        val result = current(FakeSource(flow = flowOf(fix())))

        assertEquals(
            DeviceLocationResult.Available(
                MapsCoordinateDto(20.05, -99.34), 12f, LocationPermission.PRECISE, false
            ),
            result
        )
    }

    @Test
    fun missingPermissionOrDisabledLocationDoNotReadTheSensor() {
        val denied = FakeSource(permission = LocationPermission.NONE, flow = flowOf(fix()))
        val disabled = FakeSource(enabled = false, flow = flowOf(fix()))

        assertEquals(DeviceLocationResult.PermissionRequired, current(denied))
        assertEquals(DeviceLocationResult.LocationDisabled, current(disabled))
        assertFalse(denied.requested)
        assertFalse(disabled.requested)
    }

    @Test
    fun staleAndInvalidFixesAreSkipped() {
        val result = current(
            FakeSource(flow = flowOf(fix(age = 60_001L), fix(latitude = 95.0), fix(latitude = 20.1)))
        ) as DeviceLocationResult.Available

        assertEquals(20.1, result.position.latitude, 0.0)
    }

    @Test
    fun waitingOnlyForStaleFixesEndsInTimeout() {
        val stale = flow {
            emit(fix(age = 120_000L))
            awaitCancellation()
        }

        assertEquals(DeviceLocationResult.TimedOut, current(FakeSource(flow = stale)))
    }

    @Test
    fun noUsableProviderIsReportedAsUnavailable() {
        assertEquals(DeviceLocationResult.Unavailable, current(FakeSource()))
    }

    @Test
    fun permissionRevokedDuringReadIsReported() {
        val revoked = flow<LocationFix> { throw SecurityException("revoked") }

        assertEquals(DeviceLocationResult.PermissionRequired, current(FakeSource(flow = revoked)))
    }

    @Test
    fun approximatePermissionAndSimulatedLocationRemainVisible() {
        val result = current(
            FakeSource(
                permission = LocationPermission.APPROXIMATE,
                flow = flowOf(fix(simulated = true))
            )
        ) as DeviceLocationResult.Available

        assertEquals(LocationPermission.APPROXIMATE, result.permission)
        assertTrue(result.simulated)
    }
}
