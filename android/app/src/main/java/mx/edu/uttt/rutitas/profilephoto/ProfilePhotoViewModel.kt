package mx.edu.uttt.rutitas.profilephoto

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import mx.edu.uttt.rutitas.data.BackendSessionState
import java.io.IOException
import java.io.InputStream
import javax.inject.Inject

enum class ProfilePhotoTask { LOADING, UPLOADING, REMOVING }

data class ProfilePhotoUiState(
    val enabled: Boolean,
    val task: ProfilePhotoTask? = null,
    /** Copia local en memoria; se descarta al cerrar sesion o cambiar de cuenta. */
    val photo: LocalProfilePhoto? = null,
    val message: String? = null,
    val isError: Boolean = false,
    val rejected: Boolean = false
) {
    val busy: Boolean get() = task != null
}

/**
 * Foto de perfil de la cuenta actual. Al cambiar la sesion se borra la copia
 * local y se vuelve a pedir con GET, para no mostrar la foto de otra cuenta.
 */
@HiltViewModel
class ProfilePhotoViewModel internal constructor(
    private val repository: ProfilePhotoRepository,
    private val session: BackendSessionState,
    private val ioDispatcher: CoroutineDispatcher
) : ViewModel() {

    @Inject
    constructor(
        repository: ProfilePhotoRepository,
        session: BackendSessionState
    ) : this(repository, session, Dispatchers.IO)

    private val _state = MutableStateFlow(ProfilePhotoUiState(enabled = repository.enabled))
    val state: StateFlow<ProfilePhotoUiState> = _state.asStateFlow()

    private var job: Job? = null

    init {
        refresh()
        viewModelScope.launch {
            session.revision.drop(1).collect {
                job?.cancel()
                job = null
                _state.value = ProfilePhotoUiState(enabled = repository.enabled)
                refresh()
            }
        }
    }

    /** GET silencioso: sin sesion o sin foto, simplemente no hay foto que mostrar. */
    fun refresh() = start(ProfilePhotoTask.LOADING) {
        when (val result = repository.download()) {
            is ProfilePhotoResult.Downloaded -> done(photo = result.photo)
            ProfilePhotoResult.NoPhoto -> done(photo = null)
            is ProfilePhotoResult.Failure -> when (result.reason) {
                ProfilePhotoFailure.SessionRequired, ProfilePhotoFailure.SessionChanged ->
                    done(photo = null)
                else -> failed(result.reason)
            }
            else -> failed(ProfilePhotoFailure.InvalidResponse)
        }
    }

    /** [open] abre la imagen elegida; se lee con limite en un hilo de E/S. */
    fun upload(open: () -> InputStream?) = start(ProfilePhotoTask.UPLOADING) {
        val result = when (val read = readImage(open)) {
            null -> ProfilePhotoResult.Failure(ProfilePhotoFailure.UnreadableImage)
            ReadOutcome.TooLarge -> ProfilePhotoResult.Failure(ProfilePhotoFailure.TooLarge)
            is ReadOutcome.Bytes -> repository.upload(read.value)
        }
        when (result) {
            is ProfilePhotoResult.Uploaded ->
                done(photo = result.local, message = "Foto de perfil actualizada.")
            is ProfilePhotoResult.Failure -> failed(result.reason)
            else -> failed(ProfilePhotoFailure.InvalidResponse)
        }
    }

    fun remove() = start(ProfilePhotoTask.REMOVING) {
        when (val result = repository.remove()) {
            ProfilePhotoResult.Removed -> done(photo = null, message = "Foto de perfil eliminada.")
            is ProfilePhotoResult.Failure -> failed(result.reason)
            else -> failed(ProfilePhotoFailure.InvalidResponse)
        }
    }

    fun clearMessage() = _state.update { it.copy(message = null, isError = false, rejected = false) }

    private fun start(task: ProfilePhotoTask, block: suspend () -> Unit) {
        val current = _state.value
        if (!current.enabled || current.busy) return
        _state.update { it.copy(task = task, message = null, isError = false, rejected = false) }
        job = viewModelScope.launch { block() }
    }

    private fun done(photo: LocalProfilePhoto?, message: String? = null) = _state.update {
        it.copy(task = null, photo = photo, message = message, isError = false, rejected = false)
    }

    /** Un error conserva la foto anterior: nada cambio en el servidor. */
    private fun failed(reason: ProfilePhotoFailure) = _state.update {
        it.copy(
            task = null,
            message = reason.userMessage,
            isError = true,
            rejected = reason == ProfilePhotoFailure.Rejected
        )
    }

    private suspend fun readImage(open: () -> InputStream?): ReadOutcome? =
        withContext(ioDispatcher) {
            try {
                open()?.use { input ->
                    ProfilePhotoPreparer.readBounded(input)
                        ?.let { ReadOutcome.Bytes(it) }
                        ?: ReadOutcome.TooLarge
                }
            } catch (_: IOException) {
                null
            } catch (_: SecurityException) {
                null
            }
        }

    private sealed interface ReadOutcome {
        class Bytes(val value: ByteArray) : ReadOutcome
        data object TooLarge : ReadOutcome
    }
}
