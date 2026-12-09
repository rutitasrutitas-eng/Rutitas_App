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
import mx.edu.uttt.rutitas.network.BackendBookingPageReadDto
import mx.edu.uttt.rutitas.network.BackendDriverBookingPageReadDto
import mx.edu.uttt.rutitas.network.BackendTripInstanceReadDto
import mx.edu.uttt.rutitas.repository.BackendRecurringReadRepository
import javax.inject.Inject

data class BackendRecurringTripsUiState(
    val loading: Boolean = false,
    val publications: List<BackendPublishedRouteReadDto> = emptyList(),
    val trips: List<BackendTripInstanceReadDto> = emptyList(),
    val selectedPublicationId: String? = null,
    val selectedTrip: BackendTripInstanceReadDto? = null,
    val scope: String = "visible",
    val publicationPage: Int = 1,
    val publicationTotalPages: Long = 0L,
    val tripPage: Int = 1,
    val tripTotalPages: Long = 0L,
    val publicationDetail: BackendPublishedRouteReadDto? = null,
    val driverBookings: BackendDriverBookingPageReadDto? = null,
    val driverBookingTripId: String? = null,
    val myBookings: BackendBookingPageReadDto? = null,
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

    fun loadPublications(scope: String = mutableState.value.scope, pageNumber: Int = 1) {
        if (mutableState.value.loading) return
        require(scope == "visible" || scope == "mine")
        if (pageNumber < 1) return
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
                            scope = scope,
                            publicationPage = pageNumber,
                            publicationDetail = null,
                            driverBookings = null,
                            hasLoadedPublications = false
                        )
                    }
                }
            ) return@launch

            try {
                val page = repository.publications(
                    expectedSessionRevision = revision,
                    scope = scope,
                    page = pageNumber
                )

                session.ifCurrentRevision(revision) {
                    mutableState.update {
                        it.copy(
                            loading = false,
                            publications = page.items,
                            publicationPage = page.page,
                            publicationTotalPages = page.totalPages,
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

    fun openPublicationDetail(publicationId: String) {
        if (mutableState.value.loading) return
        val revision = session.currentRevision()
        viewModelScope.launch {
            if (!session.ifCurrentRevision(revision) {
                    mutableState.update { it.copy(loading = true, errorMessage = null, publicationDetail = null) }
                }
            ) return@launch
            try {
                val detail = repository.publicationDetail(publicationId, revision)
                session.ifCurrentRevision(revision) {
                    mutableState.update { it.copy(loading = false, publicationDetail = detail) }
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Exception) {
                session.ifCurrentRevision(revision) {
                    mutableState.update { it.copy(loading = false, errorMessage = error.message ?: "No fue posible consultar la publicación.") }
                }
            }
        }
    }

    fun selectPublication(publicationId: String, from: String, to: String, pageNumber: Int = 1) {
        if (mutableState.value.loading) return
        if (pageNumber < 1) return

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
                            trips = emptyList(),
                            tripPage = pageNumber,
                            driverBookings = null
                        )
                    }
                }
            ) return@launch

            try {
                val page = repository.trips(
                    publicationId,
                    from = from,
                    to = to,
                    expectedSessionRevision = revision,
                    page = pageNumber
                )

                session.ifCurrentRevision(revision) {
                    mutableState.update {
                        it.copy(
                            loading = false,
                            trips = page.items,
                            tripPage = page.page,
                            tripTotalPages = page.totalPages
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

    fun loadDriverBookings(tripId: String, pageNumber: Int = 1) {
        if (mutableState.value.loading || pageNumber < 1) return
        val revision = session.currentRevision()
        viewModelScope.launch {
            if (!session.ifCurrentRevision(revision) {
                    mutableState.update { it.copy(loading = true, errorMessage = null, driverBookings = null, driverBookingTripId = tripId) }
                }
            ) return@launch
            try {
                val page = repository.tripBookings(tripId, revision, page = pageNumber)
                session.ifCurrentRevision(revision) {
                    mutableState.update { it.copy(loading = false, driverBookings = page, driverBookingTripId = tripId) }
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Exception) {
                session.ifCurrentRevision(revision) {
                    mutableState.update { it.copy(loading = false, errorMessage = error.message ?: "No fue posible consultar las reservaciones.") }
                }
            }
        }
    }

    fun selectTrip(tripId: String) {
        if (mutableState.value.loading) return

        val trip = mutableState.value.trips
            .firstOrNull { it.tripInstanceId == tripId }
            ?: return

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

    fun clearPublicationDetail() {
        mutableState.update { it.copy(publicationDetail = null, errorMessage = null) }
    }
}
