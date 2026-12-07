package mx.edu.uttt.rutitas.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import mx.edu.uttt.rutitas.network.BackendUserDto
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Sesion independiente para usuarios del Backend.
 * No convierte usuarios reales en entidades locales de Room.
 */
@Singleton
class BackendSessionState @Inject constructor() {

    private val _user = MutableStateFlow<BackendUserDto?>(null)
    private val _revision = MutableStateFlow(0L)

    val user: StateFlow<BackendUserDto?> = _user.asStateFlow()
    val revision: StateFlow<Long> = _revision.asStateFlow()

    @Synchronized
    fun beginSession(value: BackendUserDto) {
        require(value.id.isNotBlank())
        _user.value = value
        _revision.value += 1L
    }

    /** Update profile data without changing the authenticated session generation. */
    @Synchronized
    fun setUser(value: BackendUserDto) {
        check(_user.value?.id == value.id) {
            "La sesion cambio durante la actualizacion del perfil."
        }
        _user.value = value
    }

    @Synchronized
    fun clear() {
        _user.value = null
        _revision.value += 1L
    }

    @Synchronized
    fun currentRevision(): Long = _revision.value

    @Synchronized
    fun isCurrentRevision(expected: Long): Boolean =
        _revision.value == expected

    /** Apply a short in-memory update only while the originating session is current. */
    @Synchronized
    fun ifCurrentRevision(expected: Long, update: () -> Unit): Boolean {
        if (_revision.value != expected) return false
        update()
        return true
    }

    @Synchronized
    fun bind(token: String?, expectedRevision: Long? = null): BackendSessionBinding {
        check(expectedRevision == null || _revision.value == expectedRevision) {
            "La sesion cambio antes de iniciar la operacion."
        }
        val accountId = _user.value?.id?.takeIf { it.isNotBlank() }
            ?: error("Se requiere una sesion Backend verificada.")
        val bearer = token?.takeIf { it.isNotBlank() }
            ?: error("Se requiere un token Backend vigente.")
        return BackendSessionBinding(accountId, _revision.value, bearer)
    }

    @Synchronized
    fun isCurrent(binding: BackendSessionBinding): Boolean =
        _revision.value == binding.revision && _user.value?.id == binding.accountId
}

/** Request-local account/token binding. Its string form never reveals the token. */
class BackendSessionBinding internal constructor(
    val accountId: String,
    val revision: Long,
    private val token: String
) {
    fun authorizationHeader(): String = "Bearer $token"

    internal fun matchesToken(candidate: String?): Boolean =
        candidate != null && token == candidate

    override fun toString(): String =
        "BackendSessionBinding(account-bound, revision=$revision, token=[redacted])"
}
