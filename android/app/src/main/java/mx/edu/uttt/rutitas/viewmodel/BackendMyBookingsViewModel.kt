package mx.edu.uttt.rutitas.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import mx.edu.uttt.rutitas.data.BackendSessionState
import mx.edu.uttt.rutitas.network.BackendBookingPageReadDto
import mx.edu.uttt.rutitas.network.BackendErrorHandler
import mx.edu.uttt.rutitas.repository.BackendRecurringReadRepository
import javax.inject.Inject

data class BackendMyBookingsUiState(
    val loading: Boolean = false,
    val page: BackendBookingPageReadDto? = null,
    val error: String? = null
)

@HiltViewModel
class BackendMyBookingsViewModel @Inject constructor(
    private val repository: BackendRecurringReadRepository,
    private val session: BackendSessionState
) : ViewModel() {
    private val mutableState = MutableStateFlow(BackendMyBookingsUiState())
    val uiState = mutableState.asStateFlow()

    init {
        viewModelScope.launch {
            session.revision.collect { revision ->
                session.ifCurrentRevision(revision) { mutableState.value = BackendMyBookingsUiState() }
                if (session.user.value != null) load()
            }
        }
    }

    fun load(pageNumber: Int = 1) {
        if (mutableState.value.loading || pageNumber < 1 || session.user.value == null) return
        val revision = session.currentRevision()
        viewModelScope.launch {
            if (!session.ifCurrentRevision(revision) { mutableState.update { it.copy(loading = true, error = null) } }) return@launch
            try {
                val result = repository.myBookings(expectedSessionRevision = revision, page = pageNumber)
                session.ifCurrentRevision(revision) { mutableState.value = BackendMyBookingsUiState(page = result) }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Exception) {
                session.ifCurrentRevision(revision) {
                    mutableState.value = BackendMyBookingsUiState(error = BackendErrorHandler.from(error).message)
                }
            }
        }
    }
}
