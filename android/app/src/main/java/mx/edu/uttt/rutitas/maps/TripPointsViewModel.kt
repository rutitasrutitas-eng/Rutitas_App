package mx.edu.uttt.rutitas.maps

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import mx.edu.uttt.rutitas.data.BackendSessionState
import mx.edu.uttt.rutitas.location.DeviceLocationProvider
import mx.edu.uttt.rutitas.location.DeviceLocationResult
import mx.edu.uttt.rutitas.location.LocationPermission
import javax.inject.Inject

enum class PointTarget { START, END, BOARDING }

enum class TripPointsTask { SEARCH, LOCATION, ROUTE }

data class TripPointsUiState(
    val mode: MapsMode,
    val target: PointTarget = PointTarget.START,
    val selection: TripPointsSelection = TripPointsSelection(),
    val travelMode: TravelMode = TravelMode.DRIVING,
    val results: List<MapsPlace> = emptyList(),
    val route: MapsRoute? = null,
    val task: TripPointsTask? = null,
    val message: String? = null
)

/**
 * Selección de origen, destino y puntos de abordaje.
 * Los puntos solo viven en memoria y se descartan si cambia la sesión.
 */
@HiltViewModel
class TripPointsViewModel @Inject constructor(
    private val maps: MapsRepository,
    private val location: DeviceLocationProvider,
    session: BackendSessionState
) : ViewModel() {

    private val _ui = MutableStateFlow(TripPointsUiState(mode = maps.mode))
    val ui: StateFlow<TripPointsUiState> = _ui.asStateFlow()

    private var job: Job? = null

    init {
        viewModelScope.launch {
            session.revision.drop(1).collect {
                job?.cancel()
                _ui.value = TripPointsUiState(mode = maps.mode)
            }
        }
    }

    fun setTarget(target: PointTarget) = _ui.update {
        it.copy(target = target, results = emptyList(), message = null)
    }

    fun setTravelMode(travelMode: TravelMode) = editWhenIdle {
        it.copy(travelMode = travelMode, route = null)
    }

    fun search(query: String) = run(TripPointsTask.SEARCH) {
        when (val result = maps.search(query)) {
            is MapsResult.Success -> _ui.update {
                it.copy(
                    results = result.value,
                    message = if (result.value.isEmpty()) "No encontramos lugares." else null
                )
            }
            is MapsResult.Failure -> _ui.update {
                it.copy(results = emptyList(), message = result.reason.userMessage)
            }
        }
    }

    fun choose(place: MapsPlace) = editWhenIdle {
        it.assign(it.target, place.toSelectedPoint())
    }

    fun useMyLocation() {
        val target = _ui.value.target
        run(TripPointsTask.LOCATION) {
            when (val result = location.current()) {
                is DeviceLocationResult.Available -> _ui.update {
                    val label = if (result.simulated) "Ubicación simulada" else "Mi ubicación"
                    val updated = it.assign(
                        target, SelectedPoint(result.position, label, PointOrigin.DEVICE)
                    )
                    if (updated.message == null &&
                        result.permission == LocationPermission.APPROXIMATE
                    ) {
                        updated.copy(message = "Usamos tu ubicación aproximada.")
                    } else {
                        updated
                    }
                }
                DeviceLocationResult.PermissionRequired -> locationPermissionDenied()
                DeviceLocationResult.LocationDisabled ->
                    show("Activa la ubicación del teléfono e intenta de nuevo.")
                DeviceLocationResult.TimedOut ->
                    show("No pudimos obtener tu ubicación a tiempo. Intenta en un lugar abierto.")
                DeviceLocationResult.Unavailable ->
                    show("Tu teléfono no ofrece una ubicación en este momento.")
            }
        }
    }

    fun locationPermissionDenied() =
        show("Sin permiso de ubicación. Puedes buscar el lugar por su nombre.")

    fun removeBoardingPoint(index: Int) = editWhenIdle {
        it.copy(selection = it.selection.removeBoardingPoint(index), route = null, message = null)
    }

    fun calculateRoute() {
        val state = _ui.value
        val request = state.selection.toDirectionsRequest(state.travelMode, state.mode)
        if (request == null) {
            show("Elige un origen y un destino diferentes y válidos.")
            return
        }
        run(TripPointsTask.ROUTE) {
            when (val result = maps.directions(request)) {
                is MapsResult.Success -> _ui.update { it.copy(route = result.value) }
                // Nunca se dibuja una ruta estimada si el servicio falla.
                is MapsResult.Failure -> _ui.update {
                    it.copy(route = null, message = result.reason.userMessage)
                }
            }
        }
    }

    private fun TripPointsUiState.assign(
        target: PointTarget,
        point: SelectedPoint
    ): TripPointsUiState {
        val updated = when (target) {
            PointTarget.START -> selection.copy(start = point)
            PointTarget.END -> selection.copy(end = point)
            PointTarget.BOARDING -> selection.addBoardingPoint(point)
        }
        if (target == PointTarget.BOARDING && updated === selection) {
            return copy(
                message = "Ese punto ya está en la lista o llegaste al máximo de " +
                    "${TripPointsSelection.MAX_BOARDING_POINTS}."
            )
        }
        return copy(
            selection = updated,
            target = if (target == PointTarget.START && updated.end == null) {
                PointTarget.END
            } else {
                target
            },
            results = emptyList(),
            route = null,
            message = null
        )
    }

    private fun show(message: String) = _ui.update { it.copy(message = message) }

    /** Evita cambiar puntos mientras una consulta usa los anteriores. */
    private fun editWhenIdle(change: (TripPointsUiState) -> TripPointsUiState) =
        _ui.update { if (it.task == null) change(it) else it }

    private fun run(task: TripPointsTask, action: suspend () -> Unit) {
        if (_ui.value.task != null) return
        _ui.update { it.copy(task = task, message = null) }
        job = viewModelScope.launch {
            action()
            _ui.update { it.copy(task = null) }
        }
    }
}
