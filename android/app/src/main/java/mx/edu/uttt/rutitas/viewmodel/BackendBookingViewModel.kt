package mx.edu.uttt.rutitas.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import mx.edu.uttt.rutitas.data.BackendSessionState
import mx.edu.uttt.rutitas.network.CreateBackendBookingRequestDto
import mx.edu.uttt.rutitas.repository.BackendBookingRepository
import javax.inject.Inject

data class BackendBookingUiState(
    val loading: Boolean = false,
    val hasPending: Boolean = false,
    val pendingState: String? = null,
    val pendingTripId: String? = null,
    val message: String? = null
)

@HiltViewModel
class BackendBookingViewModel @Inject constructor(
    private val repository: BackendBookingRepository,
    private val session: BackendSessionState
) : ViewModel() {

    private val _ui = MutableStateFlow(BackendBookingUiState())
    val ui: StateFlow<BackendBookingUiState> = _ui.asStateFlow()

    init {
        viewModelScope.launch {
            session.revision.collect { revision ->
                session.ifCurrentRevision(revision) {
                    _ui.value = BackendBookingUiState()
                }
                if (session.user.value != null) refreshPending()
            }
        }
    }

    fun refreshPending() {
        if (_ui.value.loading) return
        val revision = session.currentRevision()
        if (session.user.value == null) return

        viewModelScope.launch {
            if (!session.ifCurrentRevision(revision) {
                    _ui.value = _ui.value.copy(loading = true, message = null)
                }
            ) return@launch

            try {
                val pending = repository.pendingBooking(expectedSessionRevision = revision)

                session.ifCurrentRevision(revision) {
                    _ui.value = BackendBookingUiState(
                        hasPending = pending != null,
                        pendingState = pending?.state,
                        pendingTripId = pending?.resourceId,
                        message = if (pending == null) {
                            "No existe una reserva pendiente."
                        } else {
                            "Existe una intencion pendiente. No se enviara automaticamente."
                        }
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                session.ifCurrentRevision(revision) {
                    _ui.value = BackendBookingUiState(
                        message = "No se pudo consultar la intencion. Verifica tu sesion Backend y el almacenamiento."
                    )
                }
            }
        }
    }

    fun prepareBooking(
        tripId: String,
        pickupPointId: String,
        seats: Int,
        conditionsVersion: Long
    ) {
        if (_ui.value.loading) return
        val revision = session.currentRevision()
        if (session.user.value == null) return

        viewModelScope.launch {
            if (!session.ifCurrentRevision(revision) {
                    _ui.value = _ui.value.copy(loading = true, message = null)
                }
            ) return@launch

            try {
                val request = CreateBackendBookingRequestDto(
                    seats = seats,
                    pickupPointId = pickupPointId.trim(),
                    acceptedConditionsVersion = conditionsVersion
                )

                val pending = repository.prepareBooking(
                    tripId = tripId.trim(),
                    request = request,
                    expectedSessionRevision = revision
                )

                session.ifCurrentRevision(revision) {
                    _ui.value = BackendBookingUiState(
                        hasPending = true,
                        pendingState = pending.state,
                        pendingTripId = pending.resourceId,
                        message = "Intencion cifrada correctamente. Reserva NO enviada al servidor."
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                session.ifCurrentRevision(revision) {
                    _ui.value = _ui.value.copy(
                        loading = false,
                        message = "No se pudo preparar la reserva. Comprueba la sesion, los datos y si existe una intencion pendiente."
                    )
                }
            }
        }
    }
}
