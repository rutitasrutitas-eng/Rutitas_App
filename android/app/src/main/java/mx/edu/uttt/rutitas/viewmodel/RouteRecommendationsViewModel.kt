package mx.edu.uttt.rutitas.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import mx.edu.uttt.rutitas.data.BackendSessionState
import mx.edu.uttt.rutitas.network.GeoPointDto
import mx.edu.uttt.rutitas.network.RecommendationOutcome
import mx.edu.uttt.rutitas.network.RecommendationResult
import mx.edu.uttt.rutitas.network.RouteRecommendationMessages
import mx.edu.uttt.rutitas.network.RouteRecommendationRepository
import java.time.OffsetDateTime

sealed interface RecommendationsUiState {
    data object Idle : RecommendationsUiState
    data object Loading : RecommendationsUiState
    data class Results(val result: RecommendationResult) : RecommendationsUiState
    /** Respuesta valida sin candidatos elegibles. */
    data object Empty : RecommendationsUiState
    data class Error(val message: String) : RecommendationsUiState
    data class SessionEnded(val message: String) : RecommendationsUiState
}

class RouteRecommendationsViewModel(
    private val repository: RouteRecommendationRepository,
    private val session: BackendSessionState
) : ViewModel() {

    private val mutableState = MutableStateFlow<RecommendationsUiState>(RecommendationsUiState.Idle)
    val state: StateFlow<RecommendationsUiState> = mutableState.asStateFlow()

    init {
        // Cambio o cierre de cuenta: se descartan sugerencias de la cuenta anterior.
        viewModelScope.launch {
            var first = true
            session.revision.collect {
                if (!first) mutableState.value = RecommendationsUiState.Idle
                first = false
            }
        }
    }

    fun search(origin: GeoPointDto, destination: GeoPointDto, departure: OffsetDateTime, seats: Int) {
        if (mutableState.value is RecommendationsUiState.Loading) return
        val revision = session.currentRevision()
        mutableState.value = RecommendationsUiState.Loading
        viewModelScope.launch {
            val outcome = repository.recommend(origin, destination, departure, seats)
            // Respuesta atrasada de otra sesion: no se muestra.
            if (!session.isCurrentRevision(revision)) {
                mutableState.value = RecommendationsUiState.Idle
                return@launch
            }
            mutableState.value = when (outcome) {
                is RecommendationOutcome.Success ->
                    if (outcome.result.items.isEmpty()) RecommendationsUiState.Empty
                    else RecommendationsUiState.Results(outcome.result)
                RecommendationOutcome.Disabled -> RecommendationsUiState.Error(RouteRecommendationMessages.DISABLED)
                is RecommendationOutcome.InvalidInput -> RecommendationsUiState.Error(outcome.message)
                RecommendationOutcome.SessionInvalid -> RecommendationsUiState.SessionEnded(RouteRecommendationMessages.SESSION)
                RecommendationOutcome.SessionChanged -> RecommendationsUiState.Idle
                is RecommendationOutcome.Failed -> RecommendationsUiState.Error(outcome.message)
            }
        }
    }
}
