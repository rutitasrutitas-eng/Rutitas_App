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

data class ProfilePhotoUiState(
    val enabled: Boolean,
    val uploading: Boolean = false,
    val photoId: String? = null,
    val message: String? = null,
    val isError: Boolean = false,
    val rejected: Boolean = false
)

/**
 * Estado de la subida de foto. El resultado se descarta si cambia la sesion,
 * para no mostrar la foto de una cuenta en otra.
 */
@HiltViewModel
class ProfilePhotoViewModel internal constructor(
    private val repository: ProfilePhotoRepository,
    session: BackendSessionState,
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
        viewModelScope.launch {
            session.revision.drop(1).collect {
                job?.cancel()
                job = null
                _state.value = ProfilePhotoUiState(enabled = repository.enabled)
            }
        }
    }

    /** [open] abre la imagen elegida; se lee con limite en un hilo de E/S. */
    fun upload(open: () -> InputStream?) {
        if (!_state.value.enabled || _state.value.uploading) return
        _state.update { it.copy(uploading = true, message = null, isError = false, rejected = false) }
        job = viewModelScope.launch {
            val result = when (val read = readImage(open)) {
                null -> ProfilePhotoResult.Failure(ProfilePhotoFailure.UnreadableImage)
                ReadOutcome.TooLarge -> ProfilePhotoResult.Failure(ProfilePhotoFailure.TooLarge)
                is ReadOutcome.Bytes -> repository.upload(read.value)
            }
            _state.update {
                when (result) {
                    is ProfilePhotoResult.Uploaded -> it.copy(
                        uploading = false,
                        photoId = result.photoId,
                        message = "Foto de perfil actualizada.",
                        isError = false,
                        rejected = false
                    )
                    is ProfilePhotoResult.Failure -> it.copy(
                        uploading = false,
                        message = result.reason.userMessage,
                        isError = true,
                        rejected = result.reason is ProfilePhotoFailure.Rejected
                    )
                }
            }
        }
    }

    fun clearMessage() = _state.update { it.copy(message = null, isError = false, rejected = false) }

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
