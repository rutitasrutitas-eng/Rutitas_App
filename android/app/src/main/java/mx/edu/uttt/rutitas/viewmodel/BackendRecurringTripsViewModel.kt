package mx.edu.uttt.rutitas.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import mx.edu.uttt.rutitas.data.BackendSessionState
import mx.edu.uttt.rutitas.network.BackendPublishedRouteReadDto
import mx.edu.uttt.rutitas.network.BackendTripInstanceReadDto
import mx.edu.uttt.rutitas.repository.BackendRecurringReadRepository
import javax.inject.Inject

data class BackendRecurringTripsUiState(
    val loading: Boolean = false,
    val publications: List<BackendPublishedRouteReadDto> = emptyList(),
    val trips: List<BackendTripInstanceReadDto> = emptyList(),
    val selectedPublicationId: String? = null,
    val selectedTrip: BackendTripInstanceReadDto? = null,
    val errorMessage: String? = null,
    val hasLoadedPublications: Boolean = false
)

@HiltViewModel
class BackendRecurringTripsViewModel @Inject constructor(
    private val repository: BackendRecurringReadRepository,
    private val session: BackendSessionState
) : ViewModel() {

    private val mutableState = MutableStateFlow(BackendRecurringTripsUiState())

    val uiState: StateFlow<BackendRecurringTripsUiState> =
        mutableState.asStateFlow()

    init {
        viewModelScope.launch {
            session.revision.collect { revision ->
                session.ifCurrentRevision(revision) {
                    mutableState.value = BackendRecurringTripsUiState()
                }
                if (session.user.value != null) loadPublications()
            }
        }
    }

    fun loadPublications() {
        if (mutableState.value.loading) return
        val revision = session.currentRevision()
        if (session.user.value == null) return

        viewModelScope.launch {
            if (!session.ifCurrentRevision(revision) {
                    mutableState.update {
                        it.copy(
                            loading = true,
                            errorMessage = null,
                            publications = emptyList(),
                            trips = emptyList(),
                            selectedPublicationId = null,
                            selectedTrip = null,
                            hasLoadedPublications = false
                        )
                    }
                }
            ) return@launch

            try {
                val page = repository.publications(expectedSessionRevision = revision)

                session.ifCurrentRevision(revision) {
                    mutableState.update {
                        it.copy(
                            loading = false,
                            publications = page.items,
                            hasLoadedPublications = true
                        )
                    }
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Exception) {
                session.ifCurrentRevision(revision) {
                    mutableState.update {
                        it.copy(
                            loading = false,
                            errorMessage = error.message
                                ?: "No fue posible consultar las publicaciones."
                        )
                    }
                }
            }
        }
    }

    fun selectPublication(publicationId: String, from: String, to: String) {
        if (mutableState.value.loading) return

        val publication = mutableState.value.publications
            .firstOrNull { it.publishedRouteId == publicationId }
            ?: return

        if (publication.status != "PUBLISHED") return
        val revision = session.currentRevision()

        viewModelScope.launch {
            if (!session.ifCurrentRevision(revision) {
                    mutableState.update {
                        it.copy(
                            loading = true,
                            errorMessage = null,
                            selectedPublicationId = publicationId,
                            selectedTrip = null,
                            trips = emptyList()
                        )
                    }
                }
            ) return@launch

            try {
                val page = repository.trips(
                    publicationId,
                    from = from,
                    to = to,
                    expectedSessionRevision = revision
                )

                session.ifCurrentRevision(revision) {
                    mutableState.update {
                        it.copy(
                            loading = false,
                            trips = page.items
                        )
                    }
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Exception) {
                session.ifCurrentRevision(revision) {
                    mutableState.update {
                        it.copy(
                            loading = false,
                            errorMessage = error.message
                                ?: "No fue posible consultar los viajes."
                        )
                    }
                }
            }
        }
    }

    fun selectTrip(tripId: String) {
        if (mutableState.value.loading) return

        val trip = mutableState.value.trips
            .firstOrNull { it.tripInstanceId == tripId }
            ?: return

        if (
            trip.status != "SCHEDULED" ||
            !trip.bookingEnabled ||
            trip.availableSeats <= 0
        ) {
            mutableState.update {
                it.copy(errorMessage = "Este viaje no admite nuevas reservas.")
            }
            return
        }
        val revision = session.currentRevision()

        viewModelScope.launch {
            if (!session.ifCurrentRevision(revision) {
                    mutableState.update {
                        it.copy(loading = true, errorMessage = null)
                    }
                }
            ) return@launch

            try {
                val detail = repository.tripDetail(
                    tripId,
                    expectedSessionRevision = revision
                )

                check(
                    detail.status == "SCHEDULED" &&
                    detail.bookingEnabled &&
                    detail.availableSeats > 0
                ) {
                    "El viaje ya no admite reservas."
                }

                session.ifCurrentRevision(revision) {
                    mutableState.update {
                        it.copy(
                            loading = false,
                            selectedTrip = detail
                        )
                    }
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Exception) {
                session.ifCurrentRevision(revision) {
                    mutableState.update {
                        it.copy(
                            loading = false,
                            selectedTrip = null,
                            errorMessage = error.message
                                ?: "No fue posible consultar el detalle del viaje."
                        )
                    }
                }
            }
        }
    }

    fun clearSelection() {
        if (mutableState.value.loading) return

        mutableState.update {
            it.copy(
                selectedTrip = null,
                errorMessage = null
            )
        }
    }
}
