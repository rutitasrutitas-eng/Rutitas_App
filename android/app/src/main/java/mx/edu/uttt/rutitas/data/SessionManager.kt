package mx.edu.uttt.rutitas.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import mx.edu.uttt.rutitas.model.Session
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Cuenta, generación e instancia de proceso que iniciaron una operación (ANDROID-071.15).
 * La generación cambia cada vez que cambia la cuenta, así que A -> B -> A y
 * cerrar sesión e iniciar con la misma cuenta producen sesiones distintas.
 * [instanceId] es único por proceso: tras reiniciarse la app, la generación vuelve
 * a empezar, pero una operación de un proceso anterior nunca coincide.
 */
data class SessionOwner(val userId: Long, val generation: Long, val instanceId: String)

/** Lo que necesita la UI de fotos para ligar una captura o selección a su sesión. */
interface PhotoSessionGate {
    fun owner(): SessionOwner?
    fun isCurrent(owner: SessionOwner?): Boolean
}

/** Estado de sesión en memoria (usuario, horario, estado de conductor y de la cuenta). */
@Singleton
class SessionManager @Inject constructor() : PhotoSessionGate {
    private val lock = Any()
    private val _state = MutableStateFlow(Session())
    val state: StateFlow<Session> = _state.asStateFlow()
    val current: Session get() = _state.value

    /** Protegido por [lock]; aumenta cuando cambia la cuenta (incluido cerrar sesión). */
    private var generation = 0L

    /** Único por instancia (una por proceso, porque es @Singleton). */
    private val instanceId: String = java.util.UUID.randomUUID().toString()

    fun update(block: (Session) -> Session) {
        synchronized(lock) {
            while (true) {
                val before = _state.value
                val after = block(before)
                if (_state.compareAndSet(before, after)) {
                    if (after.user?.id != before.user?.id) generation++
                    return
                }
            }
        }
    }

    override fun owner(): SessionOwner? = synchronized(lock) {
        _state.value.user?.id?.let { SessionOwner(it, generation, instanceId) }
    }

    override fun isCurrent(owner: SessionOwner?): Boolean = owner != null && synchronized(lock) {
        _state.value.user?.id == owner.userId && generation == owner.generation &&
            instanceId == owner.instanceId
    }

    /** Aplica [block] solo si [owner] sigue siendo la sesión vigente. */
    fun updateIfCurrent(owner: SessionOwner, block: (Session) -> Session): Boolean =
        synchronized(lock) {
            if (!isCurrent(owner)) return@synchronized false
            update(block)
            true
        }
}
