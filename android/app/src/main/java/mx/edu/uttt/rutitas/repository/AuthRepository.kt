package mx.edu.uttt.rutitas.repository

import mx.edu.uttt.rutitas.data.SessionOwner

import android.content.Context
import androidx.room.withTransaction
import mx.edu.uttt.rutitas.database.AppDatabase
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import mx.edu.uttt.rutitas.data.DemoSeeder
import mx.edu.uttt.rutitas.data.DemoData
import mx.edu.uttt.rutitas.data.DriverLocalStore
import mx.edu.uttt.rutitas.data.SessionManager
import mx.edu.uttt.rutitas.database.BookingDao
import mx.edu.uttt.rutitas.data.PrivatePhotoStore
import mx.edu.uttt.rutitas.database.RequestDao
import mx.edu.uttt.rutitas.database.ReviewDao
import mx.edu.uttt.rutitas.database.RouteDao
import mx.edu.uttt.rutitas.database.UserDao
import mx.edu.uttt.rutitas.database.UserEntity
import mx.edu.uttt.rutitas.database.toProfile
import mx.edu.uttt.rutitas.model.*
import mx.edu.uttt.rutitas.utils.AppConfig
import mx.edu.uttt.rutitas.utils.sha256
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AuthRepository @Inject constructor(
    private val userDao: UserDao,
    private val bookingDao: BookingDao,
    private val routeDao: RouteDao,
    private val requestDao: RequestDao,
    private val reviewDao: ReviewDao,
    private val photoStore: PrivatePhotoStore,
    private val driverLocalStore: DriverLocalStore,
    private val driverRepo: DriverRepository,
    private val seeder: DemoSeeder,
    private val session: SessionManager,
    private val db: AppDatabase,
    @ApplicationContext context: Context
) {
    private val prefs = context.getSharedPreferences("rutitas_prefs", Context.MODE_PRIVATE)

    private fun isKnownDemoAccount(id: Long, email: String): Boolean =
        (id == DemoData.demoUser.id && email == DemoData.DEMO_EMAIL) ||
            (id == DemoData.blockedUser.id && email == DemoData.BLOCKED_EMAIL)

    private fun demoProfilePrefix(id: Long) = "demo_profile_${id}_"

    private fun restoredDemoSession(default: Session): Session {
        val base = default.user ?: return default
        val prefix = demoProfilePrefix(base.id)

        val name = prefs.getString("${prefix}name", base.name)
            ?.takeIf { it.isNotBlank() } ?: base.name

        val type = runCatching {
            UserType.valueOf(
                prefs.getString("${prefix}type", base.type.name)
                    ?: base.type.name
            )
        }.getOrDefault(base.type)

        val shift = runCatching {
            Shift.valueOf(
                prefs.getString("${prefix}shift", default.shift.name)
                    ?: default.shift.name
            )
        }.getOrDefault(default.shift)

        return default.copy(
            user = base.copy(name = name, type = type),
            zone = prefs.getString("${prefix}zone", default.zone),
            shift = shift,
            entryTime = prefs.getString("${prefix}entry", default.entryTime)
                ?: default.entryTime,
            exitTime = prefs.getString("${prefix}exit", default.exitTime)
                ?: default.exitTime
        )
    }

    private fun clearDemoProfile(
        editor: android.content.SharedPreferences.Editor,
        id: Long
    ): android.content.SharedPreferences.Editor {
        val prefix = demoProfilePrefix(id)
        return editor
            .remove("${prefix}name")
            .remove("${prefix}type")
            .remove("${prefix}zone")
            .remove("${prefix}shift")
            .remove("${prefix}entry")
            .remove("${prefix}exit")
    }
    private fun photoKey(userId: Long) = "profile_$userId"
    private val photoDeletionEpochs = mutableMapOf<Long, Long>()

    @Synchronized
    private fun photoDeletionEpoch(userId: Long): Long =
        photoDeletionEpochs[userId] ?: 0L

    @Synchronized
    private fun markPhotoAccountDeleted(userId: Long) {
        photoDeletionEpochs[userId] = photoDeletionEpoch(userId) + 1L
    }

    /** Carga la foto de perfil guardada (si existe) para el usuario de la sesión. */
    private fun loadPhoto() {
        val userId = session.current.user?.id ?: return
        val photo = photoStore.fileFor(photoKey(userId))
        session.update { current ->
            if (current.user?.id == userId) current.copy(profilePhoto = photo) else current
        }
    }

    /** Guarda la foto de perfil de la sesión [owner]; si ya no es la vigente, la descarta. */
    suspend fun setProfilePhoto(source: Any, owner: SessionOwner) {
        val ticket = photoStore.newWriteTicket()
        setProfilePhotoWithSaver(source, owner) { key, value, version ->
            withContext(Dispatchers.IO) { photoStore.save(key, value, version, ticket) }
        }
    }

    /** Compatibilidad con las pruebas de DARA-072: usa la sesión vigente al llamar. */
    internal suspend fun setProfilePhotoWithSaver(
        source: Any,
        saver: suspend (String, Any, Long) -> java.io.File?
    ) {
        val owner = session.owner() ?: return
        setProfilePhotoWithSaver(source, owner, saver)
    }

    internal suspend fun setProfilePhotoWithSaver(
        source: Any,
        owner: SessionOwner,
        saver: suspend (String, Any, Long) -> java.io.File?
    ) {
        var photo: java.io.File? = null
        try {
            // Resultado tardío de otra sesión: no se guarda en ninguna cuenta.
            if (!session.isCurrent(owner)) return
            // La cuenta sale del dueño de la operación, no de la sesión al momento de guardar.
            val userId = owner.userId
            val startedEpoch = photoDeletionEpoch(userId)
            val version = photoStore.accountPhotoVersion(userId)
            val saved = saver(photoKey(userId), source, version) ?: return
            photo = saved

            if (photoDeletionEpoch(userId) != startedEpoch) {
                // No borrar una foto que podria pertenecer a un guardado posterior.
                return
            }

            session.updateIfCurrent(owner) { current -> current.copy(profilePhoto = saved) }
        } finally {
            // Descartada, fallida o cancelada: el temporal de cámara no queda huérfano.
            if (photo == null) photoStore.discardTemporary(source)
        }
    }

    fun removeProfilePhoto() {
        val userId = session.current.user?.id ?: return
        photoStore.delete(photoKey(userId))
        session.update { current ->
            if (current.user?.id == userId) current.copy(profilePhoto = null) else current
        }
    }

    /** Edita nombre, correo, tipo de usuario, zona y horario. */
    suspend fun updateProfile(
        name: String, email: String, type: UserType, zone: String?, shift: Shift, entry: String, exit: String
    ): Result<Unit> {
        val original = session.current.user
            ?: return Result.failure(IllegalStateException("Inicia sesion primero."))
        val originalId = original.id
        val originalEmail = original.email
        if (AppConfig.DEMO_MODE && type != original.type) {
            return Result.failure(
                IllegalStateException("El tipo de usuario no se puede modificar en DEMO.")
            )
        }
        val newName = name.trim()
        val mail = email.trim().lowercase()
        if (newName.isBlank()) return Result.failure(IllegalArgumentException("El nombre no puede estar vacio."))
        if (originalId > 0) {
            if (!AppConfig.isInstitutionalEmail(mail))
                return Result.failure(IllegalArgumentException("Usa correo institucional."))
            if (mail != originalEmail &&
                (mail == DemoData.DEMO_EMAIL || mail == DemoData.BLOCKED_EMAIL || userDao.findByEmail(mail) != null))
                return Result.failure(IllegalStateException("Ya existe una cuenta con ese correo."))
        } else if (mail != originalEmail) {
            return Result.failure(IllegalStateException("El correo DEMO no se puede cambiar."))
        }
        if (session.current.user?.id != originalId || session.current.user?.email != originalEmail)
            return Result.failure(IllegalStateException("La sesion cambio."))
        try {
            db.withTransaction {
            if (session.current.user?.id != originalId || session.current.user?.email != originalEmail)
                error("La sesion cambio durante el guardado.")
            if (originalId > 0) {
                userDao.get(originalId)?.let { current ->
                    userDao.update(current.copy(name = newName, email = mail, type = type.name,
                        zone = zone, shift = shift.name, entry = entry, exit = exit))
                } ?: error("La cuenta ya no existe.")
            }
            if (newName != original.name) reviewDao.renameFromForOwner(originalId, original.name, newName)
        }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            return Result.failure(e)
        }
        if (isKnownDemoAccount(originalId, originalEmail)) {
            if (session.current.user?.id != originalId ||
                session.current.user?.email != originalEmail ||
                isDeleted(originalEmail)
            ) {
                return Result.failure(
                    IllegalStateException("La cuenta DEMO ya no esta disponible.")
                )
            }

            val prefix = demoProfilePrefix(originalId)
            val editor = prefs.edit()
                .putString("${prefix}name", newName)
                .putString("${prefix}type", type.name)
                .putString("${prefix}shift", shift.name)
                .putString("${prefix}entry", entry)
                .putString("${prefix}exit", exit)

            if (zone == null) {
                editor.remove("${prefix}zone")
            } else {
                editor.putString("${prefix}zone", zone)
            }

            if (!editor.commit()) {
                return Result.failure(
                    IllegalStateException("No se pudo guardar el perfil DEMO.")
                )
            }
        }

        var applied = false
        session.update { current ->
            if (current.user?.id == originalId && current.user?.email == originalEmail) {
                applied = true
                current.copy(user = original.copy(name = newName, email = mail, type = type,
                    university = AppConfig.institutionFor(mail) ?: original.university),
                    zone = zone, shift = shift, entryTime = entry, exitTime = exit)
            } else current
        }
        return if (applied) Result.success(Unit)
            else Result.failure(IllegalStateException("La sesion cambio durante el guardado."))
    }

    private fun isDeleted(email: String) = prefs.getBoolean("deleted_$email", false)

    /** Devuelve Result<true> si la cuenta inició sesión pero está inhabilitada. */
    suspend fun login(email: String, password: String): Result<Boolean> {
        delay(500)
        val mail = email.trim().lowercase()
        if ((mail == DemoData.DEMO_EMAIL || mail == DemoData.BLOCKED_EMAIL) && isDeleted(mail)) {
            return Result.failure(IllegalStateException("Esta cuenta fue eliminada. Pulsa «Restaurar cuentas demo» para volver a usarla."))
        }
        if (mail == DemoData.DEMO_EMAIL && password == DemoData.DEMO_PASSWORD) {
            session.update {
                restoredDemoSession(
                    Session(
                        user = DemoData.demoUser, zone = "Coyote",
                        shift = Shift.MATUTINO,
                        entryTime = "7:00 AM", exitTime = "2:00 PM",
                        privacyAccepted = true
                    )
                )
            }
            session.update { driverLocalStore.restore(it) }
            driverRepo.restorePhotos()
            loadPhoto()
            return Result.success(false)
        }
        if (mail == DemoData.BLOCKED_EMAIL && password == DemoData.DEMO_PASSWORD) {
            session.update {
                restoredDemoSession(
                    Session(
                        user = DemoData.blockedUser,
                        zone = "Tlahuelilpan",
                        privacyAccepted = true,
                        accountStatus = AccountStatus.DISABLED,
                        disabledReason = "Documento vencido"
                    )
                )
            }
            session.update { driverLocalStore.restore(it) }
            driverRepo.restorePhotos()
            loadPhoto()
            return Result.success(true)
        }
        val u = userDao.findByEmail(mail)
        if (u == null || u.passwordHash != sha256(password)) {
            return Result.failure(IllegalArgumentException("Correo o contraseña incorrectos."))
        }
        session.update {
            Session(
                user = u.toProfile(), zone = u.zone, shift = Shift.valueOf(u.shift),
                entryTime = u.entry, exitTime = u.exit, privacyAccepted = u.privacy
            )
        }
        session.update { driverLocalStore.restore(it) }
        driverRepo.restorePhotos()
        loadPhoto()
            return Result.success(false)
    }

    suspend fun register(name: String, email: String, password: String, type: UserType): Result<Unit> {
        delay(400)
        val mail = email.trim().lowercase()
        if (!AppConfig.isInstitutionalEmail(mail)) {
            return Result.failure(IllegalArgumentException("Usa el correo de tu institución (ej. nombre@uttt.edu.mx)."))
        }
        if (mail == DemoData.DEMO_EMAIL || mail == DemoData.BLOCKED_EMAIL || userDao.findByEmail(mail) != null) {
            return Result.failure(IllegalStateException("Ya existe una cuenta con ese correo."))
        }
        val id = userDao.insert(
            UserEntity(
                name = name.trim(), email = mail, passwordHash = sha256(password), type = UserType.ALUMNO.name,
                zone = null, shift = Shift.MATUTINO.name, entry = Shift.MATUTINO.entry,
                exit = Shift.MATUTINO.exit, privacy = false
            )
        )
        session.update { Session(user = UserProfile(id, name.trim(), mail, UserType.ALUMNO, AppConfig.institutionFor(mail) ?: "Institución participante")) }
        return Result.success(Unit)
    }

    fun logout() = session.update { Session() }

    /**
     * Baja LOCAL de la cuenta actual (DEMO). No afecta registros sin propietario
     * identificado ni archivos privados de otros usuarios; NO elimina datos del servidor.
     */
    suspend fun deleteAccount() {
        val u = session.current.user ?: return
        db.withTransaction {
            // Solo registros con ownerUserId explícito perteneciente al usuario.
            bookingDao.activeForOwner(u.id).forEach { b ->
                routeDao.restoreSeatsForAccountDeletion(b.routeId, b.seats, u.id)
            }
            bookingDao.deleteForOwner(u.id)
            requestDao.cancelOpenForOwner(u.id)
            reviewDao.deleteForOwner(u.id)
            // Conserva reservas de pasajeros y el historial de rutas.
            routeDao.byOwner(u.id).forEach { route ->
                requestDao.cancelOpenForRoute(route.id, u.id)
                bookingDao.cancelActiveForRoute(route.id)
                routeDao.closeOwnedRoute(route.id, u.id)
            }
            if (u.id > 0) userDao.delete(u.id)
        }
        markPhotoAccountDeleted(u.id)
        photoStore.blockAccountPhotos(u.id)
        driverRepo.removeUserPhotos(u.id)
        driverLocalStore.clear(u.id)
        if (u.id <= 0) {
            val editor = prefs.edit()
                .putBoolean("deleted_${u.email}", true)

            if (isKnownDemoAccount(u.id, u.email)) {
                clearDemoProfile(editor, u.id)
            }

            if (!editor.commit()) {
                error("No se pudo registrar la eliminacion DEMO.")
            }
        }
        session.update { Session() }
    }

    /** Recupera las cuentas demo eliminadas y restablece los datos de ejemplo. */
    suspend fun restoreDemoAccounts() {
        if (!AppConfig.DEMO_MODE) throw IllegalStateException("Solo disponible en DEMO.")
        // No anuncia exito antes de terminar de reponer datos faltantes.
        seeder.reset()
        val editor = prefs.edit()
            .remove("deleted_${DemoData.DEMO_EMAIL}")
            .remove("deleted_${DemoData.BLOCKED_EMAIL}")

        clearDemoProfile(editor, DemoData.demoUser.id)
        clearDemoProfile(editor, DemoData.blockedUser.id)

        val saved = editor.commit()
        if (!saved) throw IllegalStateException("No se pudo restaurar la configuracion DEMO.")
        photoStore.unblockAccountPhotos(DemoData.demoUser.id)
        photoStore.unblockAccountPhotos(DemoData.blockedUser.id)
        session.update { current ->
            if (current.user?.email in listOf(DemoData.DEMO_EMAIL, DemoData.BLOCKED_EMAIL))
                Session() else current
        }
    }

    suspend fun savePrefs(
        zone: String? = null, shift: Shift? = null, entry: String? = null, exit: String? = null,
        privacy: Boolean? = null
    ) {
        val before = session.current
        val originalId = before.user?.id
        val originalEmail = before.user?.email
        val next = before.copy(zone = zone ?: before.zone, shift = shift ?: before.shift,
            entryTime = entry ?: before.entryTime, exitTime = exit ?: before.exitTime,
            privacyAccepted = privacy ?: before.privacyAccepted)
        if (session.current.user?.id != originalId || session.current.user?.email != originalEmail)
            throw IllegalStateException("La sesion cambio.")
        if (originalId != null && originalId > 0) {
            userDao.get(originalId)?.let { saved ->
                userDao.update(saved.copy(zone = next.zone, shift = next.shift.name,
                    entry = next.entryTime, exit = next.exitTime, privacy = next.privacyAccepted))
            }
        }
        session.update { current ->
            if (current.user?.id == originalId && current.user?.email == originalEmail)
                current.copy(zone = next.zone, shift = next.shift, entryTime = next.entryTime,
                    exitTime = next.exitTime, privacyAccepted = next.privacyAccepted)
            else current
        }
    }

    suspend fun updateName(name: String) {
        val original = session.current.user ?: return
        val normalized = name.trim()
        if (normalized.isBlank()) return
        if (original.id > 0) userDao.get(original.id)?.let {
            userDao.update(it.copy(name = normalized))
        }
        if (isKnownDemoAccount(original.id, original.email)) {
            if (session.current.user?.id != original.id ||
                session.current.user?.email != original.email ||
                isDeleted(original.email)
            ) return

            val saved = prefs.edit()
                .putString("${demoProfilePrefix(original.id)}name", normalized)
                .commit()

            if (!saved) error("No se pudo guardar el nombre DEMO.")
        }
        session.update { current ->
            if (current.user?.id == original.id && current.user?.email == original.email)
                current.copy(user = original.copy(name = normalized)) else current
        }
    }
}
