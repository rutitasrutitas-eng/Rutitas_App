package mx.edu.uttt.rutitas.maps

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import mx.edu.uttt.rutitas.data.BackendSessionBinding
import mx.edu.uttt.rutitas.data.BackendSessionState
import mx.edu.uttt.rutitas.data.SecureTokenStore
import mx.edu.uttt.rutitas.location.DeviceLocationProvider
import mx.edu.uttt.rutitas.location.LocationFix
import mx.edu.uttt.rutitas.location.LocationPermission
import mx.edu.uttt.rutitas.location.LocationSource
import mx.edu.uttt.rutitas.network.BackendUserDto
import mx.edu.uttt.rutitas.network.MapsDirectionsRequestDto
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.mockito.Mockito
import retrofit2.Response

/** Usa respuestas con forma del contrato mock; no consulta Azure Maps. */
@OptIn(ExperimentalCoroutinesApi::class)
class TripPointsViewModelTest {

    private class FakeApi : MapsApiService {
        var searches = 0
        var directionsCalls = 0
        var gate: CompletableDeferred<Unit>? = null
        var items: List<MapsPlaceWire?> = listOf(place(1), place(2))
        var directionsProvider = "mock"

        override suspend fun search(
            authorization: String, binding: BackendSessionBinding, query: String, limit: Int,
            countryCode: String, latitude: Double?, longitude: Double?
        ): Response<MapsSearchWire> {
            searches++
            gate?.await()
            return Response.success(MapsSearchWire("mock", items))
        }

        override suspend fun geocode(
            authorization: String, binding: BackendSessionBinding, address: String,
            countryCode: String
        ): Response<MapsPlaceWire> = error("No se usa")

        override suspend fun reverseGeocode(
            authorization: String, binding: BackendSessionBinding, latitude: Double,
            longitude: Double
        ): Response<MapsPlaceWire> = error("No se usa")

        override suspend fun directions(
            authorization: String, binding: BackendSessionBinding,
            request: MapsDirectionsRequestDto
        ): Response<MapsDirectionsWire> {
            directionsCalls++
            return Response.success(
                MapsDirectionsWire(
                    origin = MapsCoordinateWire(request.origin.latitude, request.origin.longitude),
                    destination = MapsCoordinateWire(
                        request.destination.latitude, request.destination.longitude
                    ),
                    distanceMeters = 3_662L,
                    durationSeconds = 330L,
                    geometry = com.google.gson.JsonParser.parseString(
                        """{"type":"LineString","coordinates":[[-99.0,20.0],[-99.0,20.1]]}"""
                    ).asJsonObject,
                    provider = directionsProvider,
                    calculatedAtUtc = "2026-12-08T12:00:00Z"
                )
            )
        }

        companion object {
            fun place(index: Int) = MapsPlaceWire(
                "mock-$index", "MOCK - Punto $index", null,
                MapsCoordinateWire(20.0 + index / 100.0, -99.0), "MX", "mock"
            )
        }
    }

    private class FakeLocation(
        var permission: LocationPermission = LocationPermission.PRECISE,
        var enabled: Boolean = true,
        var simulated: Boolean = false
    ) : LocationSource {
        override fun permission() = permission
        override fun isEnabled() = enabled
        override fun fixes(permission: LocationPermission): Flow<LocationFix> =
            flowOf(LocationFix(20.5, -99.5, 10f, 0L, simulated))
    }

    private val api = FakeApi()
    private val location = FakeLocation()
    private val session = BackendSessionState()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        session.beginSession(user("maps-a"))
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun user(id: String) = BackendUserDto(
        id, "$id@example.invalid", "Synthetic", null, "USER", "2026-01-01T00:00:00Z"
    )

    private fun viewModel(mode: MapsMode = MapsMode.MOCK): TripPointsViewModel {
        val tokenStore = Mockito.mock(SecureTokenStore::class.java)
        Mockito.`when`(tokenStore.read()).thenReturn("synthetic-token")
        return TripPointsViewModel(
            MapsRepository(
                api, session, tokenStore, mode, dispatcher = UnconfinedTestDispatcher()
            ),
            DeviceLocationProvider(location),
            session
        )
    }

    private fun TripPointsViewModel.pick(index: Int) {
        search("Punto")
        choose(ui.value.results[index])
    }

    @Test
    fun choosingOriginMovesToDestinationAndClearsResults() {
        val vm = viewModel()
        vm.pick(0)

        val state = vm.ui.value
        assertEquals("MOCK - Punto 1", state.selection.start?.label)
        assertEquals(PointTarget.END, state.target)
        assertTrue(state.results.isEmpty())
        assertNull(state.task)
    }

    @Test
    fun calculatedRouteKeepsItsSourceAndIsClearedWhenPointsChange() {
        val vm = viewModel()
        vm.pick(0)
        vm.pick(1)
        vm.calculateRoute()
        assertEquals(MapsSource.MOCK, vm.ui.value.route?.source)

        vm.setTarget(PointTarget.BOARDING)
        vm.useMyLocation()
        assertEquals(1, vm.ui.value.selection.boardingPoints.size)
        assertNull(vm.ui.value.route)
    }

    @Test
    fun changingTravelModeDiscardsThePreviousRoute() {
        val vm = viewModel()
        vm.pick(0)
        vm.pick(1)
        vm.calculateRoute()
        vm.setTravelMode(TravelMode.WALKING)

        assertNull(vm.ui.value.route)
    }

    @Test
    fun failedRouteIsNotReplacedByASimulatedOne() {
        val vm = viewModel()
        vm.pick(0)
        vm.pick(1)
        api.directionsProvider = "azure-maps"
        vm.calculateRoute()

        assertNull(vm.ui.value.route)
        assertEquals(MapsFailure.InvalidResponse.userMessage, vm.ui.value.message)
    }

    @Test
    fun routeRequiresBothEndpoints() {
        val vm = viewModel()
        vm.pick(0)
        vm.calculateRoute()

        assertEquals(0, api.directionsCalls)
        assertNotNull(vm.ui.value.message)
    }

    @Test
    fun deviceLocationFillsTheSelectedTarget() {
        val vm = viewModel()
        vm.setTarget(PointTarget.END)
        vm.useMyLocation()

        val end = vm.ui.value.selection.end
        assertEquals("Mi ubicación", end?.label)
        assertEquals(PointOrigin.DEVICE, end?.origin)
        assertEquals(20.5, end!!.position.latitude, 0.0)
    }

    @Test
    fun simulatedAndApproximateLocationsAreDisclosed() {
        location.simulated = true
        location.permission = LocationPermission.APPROXIMATE
        val vm = viewModel()
        vm.useMyLocation()

        assertEquals("Ubicación simulada", vm.ui.value.selection.start?.label)
        assertEquals("Usamos tu ubicación aproximada.", vm.ui.value.message)
    }

    @Test
    fun locationProblemsDoNotSelectAnything() {
        location.permission = LocationPermission.NONE
        val vm = viewModel()
        vm.useMyLocation()
        val denied = vm.ui.value.message

        location.permission = LocationPermission.PRECISE
        location.enabled = false
        vm.useMyLocation()

        assertNull(vm.ui.value.selection.start)
        assertNotNull(denied)
        assertTrue(vm.ui.value.message != denied)
    }

    @Test
    fun repeatedBoardingPointIsReported() {
        val vm = viewModel()
        vm.setTarget(PointTarget.BOARDING)
        vm.useMyLocation()
        vm.useMyLocation()

        assertEquals(1, vm.ui.value.selection.boardingPoints.size)
        assertNotNull(vm.ui.value.message)

        vm.removeBoardingPoint(0)
        assertTrue(vm.ui.value.selection.boardingPoints.isEmpty())
    }

    @Test
    fun onlyOneRequestRunsAtATime() {
        api.gate = CompletableDeferred()
        val vm = viewModel()
        vm.search("Punto")
        vm.search("Otro")
        assertEquals(TripPointsTask.SEARCH, vm.ui.value.task)
        assertEquals(1, api.searches)

        api.gate?.complete(Unit)
        assertEquals(2, vm.ui.value.results.size)
        assertNull(vm.ui.value.task)
    }

    @Test
    fun accountChangeDiscardsPointsAndPendingResults() {
        val vm = viewModel()
        vm.pick(0)
        api.gate = CompletableDeferred()
        vm.search("Punto")

        session.beginSession(user("maps-b"))
        api.gate?.complete(Unit)

        assertEquals(TripPointsUiState(mode = MapsMode.MOCK), vm.ui.value)
    }

    @Test
    fun disabledMapsStillAllowDeviceLocationWithoutRequests() {
        val vm = viewModel(MapsMode.DISABLED)
        vm.search("Punto")
        assertEquals(MapsFailure.Disabled.userMessage, vm.ui.value.message)
        assertEquals(0, api.searches)

        vm.useMyLocation()
        assertEquals("Mi ubicación", vm.ui.value.selection.start?.label)
    }

    @Test
    fun distanceAndDurationAreReadable() {
        assertEquals("850 m", formatDistance(850))
        assertEquals("3.7 km", formatDistance(3_662))
        assertEquals("1 min", formatDuration(1))
        assertEquals("6 min", formatDuration(330))
        assertEquals("1 h", formatDuration(3_600))
        assertEquals("1 h 5 min", formatDuration(3_900))
    }
}
