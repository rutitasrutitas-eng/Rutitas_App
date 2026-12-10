package mx.edu.uttt.rutitas.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import mx.edu.uttt.rutitas.network.AccountDeletionMessages
import mx.edu.uttt.rutitas.network.AccountDeletionRepository
import mx.edu.uttt.rutitas.network.BackendErrorHandler
import mx.edu.uttt.rutitas.network.DeletionOutcome
import javax.inject.Inject

/** Estados de la pantalla de eliminacion inmediata de cuenta (DELETE-001 V2). */
sealed interface AccountDeletionUiState {
    data object Idle : AccountDeletionUiState
    data object Confirming : AccountDeletionUiState
    data object Processing : AccountDeletionUiState
    /** Solo con HTTP 204. Al aceptar, la app regresa al login. */
    data object Deleted : AccountDeletionUiState
    /** La sesion se cerro sin acreditar borrado (401, 503, sin conexion). Al aceptar, regresa al login. */
    data class SessionEnded(val message: String) : AccountDeletionUiState
    /** La cuenta no cambio; el usuario sigue dentro. */
    data class Error(val message: String) : AccountDeletionUiState
}

@HiltViewModel
class AccountDeletionViewModel @Inject constructor(
    private val repository: AccountDeletionRepository
) : ViewModel() {

    private val mutableState = MutableStateFlow<AccountDeletionUiState>(AccountDeletionUiState.Idle)
    val state: StateFlow<AccountDeletionUiState> = mutableState.asStateFlow()

    val available: Boolean get() = repository.enabled

    /** Boton "Eliminar cuenta": solo abre la advertencia, no envia nada. */
    fun requestDeletion() {
        val current = mutableState.value
        if (current is AccountDeletionUiState.Idle || current is AccountDeletionUiState.Error) {
            mutableState.value = AccountDeletionUiState.Confirming
        }
    }

    /** Boton "Cancelar" de la advertencia. */
    fun cancel() {
        if (mutableState.value is AccountDeletionUiState.Confirming) {
            mutableState.value = AccountDeletionUiState.Idle
        }
    }

    /** Boton "Eliminar definitivamente". Ignora pulsaciones repetidas mientras procesa. */
    fun confirm() {
        if (mutableState.value !is AccountDeletionUiState.Confirming) return
        mutableState.value = AccountDeletionUiState.Processing
        viewModelScope.launch {
            mutableState.value = map(repository.deleteImmediately(userConfirmed = true))
        }
    }

    /** Cierra un mensaje de error y vuelve al estado inicial. */
    fun dismissError() {
        if (mutableState.value is AccountDeletionUiState.Error) {
            mutableState.value = AccountDeletionUiState.Idle
        }
    }

    private fun map(outcome: DeletionOutcome): AccountDeletionUiState = when (outcome) {
        DeletionOutcome.Deleted -> AccountDeletionUiState.Deleted
        DeletionOutcome.Uncertain -> AccountDeletionUiState.SessionEnded(AccountDeletionMessages.UNCERTAIN)
        DeletionOutcome.SessionInvalid -> AccountDeletionUiState.SessionEnded(AccountDeletionMessages.SESSION)
        DeletionOutcome.Conflict -> AccountDeletionUiState.Error(AccountDeletionMessages.CONFLICT)
        DeletionOutcome.InvalidConfirmation -> AccountDeletionUiState.Error(AccountDeletionMessages.INVALID_CONFIRMATION)
        DeletionOutcome.Disabled -> AccountDeletionUiState.Error(AccountDeletionMessages.DISABLED)
        DeletionOutcome.NotConfirmed -> AccountDeletionUiState.Idle
        DeletionOutcome.InProgress -> AccountDeletionUiState.Error(AccountDeletionMessages.IN_PROGRESS)
        is DeletionOutcome.RateLimited ->
            AccountDeletionUiState.Error(BackendErrorHandler.messageFor(429, outcome.retryAfterSeconds))
        is DeletionOutcome.Failed -> AccountDeletionUiState.Error(outcome.message)
    }
}
