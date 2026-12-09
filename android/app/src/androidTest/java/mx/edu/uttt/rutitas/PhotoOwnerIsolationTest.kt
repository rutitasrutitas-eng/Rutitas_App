package mx.edu.uttt.rutitas

import android.content.Context
import android.graphics.Bitmap
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import mx.edu.uttt.rutitas.data.DemoData
import mx.edu.uttt.rutitas.data.DemoSeeder
import mx.edu.uttt.rutitas.data.DriverLocalStore
import mx.edu.uttt.rutitas.data.PrivatePhotoStore
import mx.edu.uttt.rutitas.data.SessionManager
import mx.edu.uttt.rutitas.database.AppDatabase
import mx.edu.uttt.rutitas.model.DocKind
import mx.edu.uttt.rutitas.model.DocStatus
import mx.edu.uttt.rutitas.model.Session
import mx.edu.uttt.rutitas.repository.AuthRepository
import mx.edu.uttt.rutitas.repository.DriverRepository
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileOutputStream

/**
 * ANDROID-071.15: una foto tomada o elegida en una sesión nunca se guarda en otra,
 * ni en A -> B, ni en A -> B -> A, ni tras cerrar e iniciar sesión con la misma cuenta.
 * Una operación vieja nunca sobrescribe una foto más reciente ni toca documentos de otra
 * sesión, y ningún camino deja temporales de cámara huérfanos.
 */
@RunWith(AndroidJUnit4::class)
class PhotoOwnerIsolationTest {

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var session: SessionManager
    private lateinit var photoStore: PrivatePhotoStore
    private lateinit var driverRepo: DriverRepository
    private lateinit var auth: AuthRepository

    private val userA = DemoData.demoUser.copy(id = 981001L)
    private val userB = DemoData.blockedUser.copy(id = 981002L)
    private val keys = listOf(
        "profile_981001", "profile_981002",
        "user_981001_vehicle", "user_981002_vehicle",
        "user_981001_doc_LICENCIA", "user_981002_doc_LICENCIA",
        "user_981001_doc_SEGURO"
    )

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        session = SessionManager()
        photoStore = PrivatePhotoStore(context)
        val driverStore = DriverLocalStore(context)
        driverRepo = DriverRepository(
            db.routeDao(), db.requestDao(), db.bookingDao(), session, driverStore, photoStore, db
        )
        val seeder = DemoSeeder(
            db.routeDao(), db.bookingDao(), db.requestDao(), db.reviewDao(), driverRepo, session
        )
        auth = AuthRepository(
            db.userDao(), db.bookingDao(), db.routeDao(), db.requestDao(), db.reviewDao(),
            photoStore, driverStore, driverRepo, seeder, session, db, context
        )
        keys.forEach(photoStore::delete)
    }

    @After
    fun tearDown() {
        keys.forEach(photoStore::delete)
        db.close()
    }

    /** Temporal de cámara sintético, en la misma carpeta privada que usa la app. */
    private fun cameraTemp(color: Int = android.graphics.Color.GRAY): File {
        val dir = File(context.cacheDir, "photos").apply { mkdirs() }
        val file = File(dir, "tmp_${System.nanoTime()}.jpg")
        val bitmap = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }
        FileOutputStream(file).use { assertTrue(bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it)) }
        bitmap.recycle()
        return file
    }

    @Test
    fun profilePhotoInTheSameSessionIsSaved() = runBlocking {
        session.update { Session(user = userA) }
        val temp = cameraTemp()
        auth.setProfilePhoto(temp, session.owner()!!)
        assertTrue(photoStore.fileFor("profile_981001")?.exists() == true)
        assertTrue(session.current.profilePhoto != null)
        assertFalse(temp.exists())
    }

    @Test
    fun lateProfilePhotoFromAIsDiscardedAfterSwitchingToB() = runBlocking {
        session.update { Session(user = userA) }
        val ownerA = session.owner()!!
        session.update { Session(user = userB) }
        val temp = cameraTemp()
        auth.setProfilePhoto(temp, ownerA)
        assertNull(photoStore.fileFor("profile_981001"))
        assertNull(photoStore.fileFor("profile_981002"))
        assertNull(session.current.profilePhoto)
        assertFalse(temp.exists())
    }

    @Test
    fun lateProfilePhotoIsDiscardedAfterAToBToA() = runBlocking {
        session.update { Session(user = userA) }
        val ownerA = session.owner()!!
        session.update { Session(user = userB) }
        session.update { Session(user = userA) }
        val temp = cameraTemp()
        auth.setProfilePhoto(temp, ownerA)
        assertNull(photoStore.fileFor("profile_981001"))
        assertNull(session.current.profilePhoto)
        assertFalse(temp.exists())
    }

    @Test
    fun lateProfilePhotoIsDiscardedAfterLogoutAndLoginWithTheSameAccount() = runBlocking {
        session.update { Session(user = userA) }
        val ownerA = session.owner()!!
        session.update { Session() }
        session.update { Session(user = userA) }
        val temp = cameraTemp()
        auth.setProfilePhoto(temp, ownerA)
        assertNull(photoStore.fileFor("profile_981001"))
        assertFalse(temp.exists())
    }

    @Test
    fun sessionChangeDuringSaveKeepsThePhotoOnlyInTheOwnerAccount() = runBlocking {
        session.update { Session(user = userA) }
        val ownerA = session.owner()!!
        val temp = cameraTemp()
        val started = CompletableDeferred<String>()
        val finish = CompletableDeferred<Unit>()
        val job = launch(start = CoroutineStart.UNDISPATCHED) {
            auth.setProfilePhotoWithSaver(temp, ownerA) { key, value, version ->
                started.complete(key)
                finish.await()
                photoStore.save(key, value, version)
            }
        }
        assertEquals("profile_981001", started.await())
        session.update { Session(user = userB) }
        finish.complete(Unit)
        job.join()
        assertNull(photoStore.fileFor("profile_981002"))
        assertNull(session.current.profilePhoto)
        assertEquals(userB.id, session.current.user?.id)
    }

    @Test
    fun driverPhotoAndDocumentInTheSameSessionAreSaved() = runBlocking {
        session.update { Session(user = userA) }
        val owner = session.owner()!!
        assertTrue(driverRepo.setPhoto("vehicle", cameraTemp(), owner))
        driverRepo.setDoc(DocKind.LICENCIA, cameraTemp(), owner)
        assertTrue(photoStore.fileFor("user_981001_vehicle")?.exists() == true)
        assertTrue(photoStore.fileFor("user_981001_doc_LICENCIA")?.exists() == true)
        assertEquals(DocStatus.COMPLETED, session.current.documents[DocKind.LICENCIA])
    }

    @Test
    fun lateDriverPhotoAndDocumentFromAAreDiscardedInB() = runBlocking {
        session.update { Session(user = userA) }
        val ownerA = session.owner()!!
        session.update { Session(user = userB) }
        val vehicleTemp = cameraTemp()
        val docTemp = cameraTemp()
        assertFalse(driverRepo.setPhoto("vehicle", vehicleTemp, ownerA))
        driverRepo.setDoc(DocKind.LICENCIA, docTemp, ownerA)
        keys.forEach { assertNull(it, photoStore.fileFor(it)) }
        assertEquals(DocStatus.PENDING, session.current.documents[DocKind.LICENCIA])
        assertFalse(vehicleTemp.exists())
        assertFalse(docTemp.exists())
    }

    @Test
    fun discardNeverDeletesFilesOutsideTheCameraTempFolder() {
        val outside = File(context.cacheDir, "no_borrar_${System.nanoTime()}.jpg").apply { writeText("x") }
        try {
            photoStore.discardTemporary(outside)
            assertTrue(outside.exists())
        } finally {
            outside.delete()
        }
    }

    private fun sha(file: File?): String? = file?.takeIf { it.isFile }?.let {
        java.security.MessageDigest.getInstance("SHA-256").digest(it.readBytes()).joinToString("") { b -> "%02x".format(b) }
    }

    @Test
    fun staleSaveFromAToBToADoesNotOverwriteANewerPhoto() = runBlocking {
        session.update { Session(user = userA) }
        val ownerA1 = session.owner()!!
        val oldTemp = cameraTemp(android.graphics.Color.RED)
        val oldTicket = photoStore.newWriteTicket()
        val started = CompletableDeferred<Unit>()
        val finish = CompletableDeferred<Unit>()
        val stale = launch(start = CoroutineStart.UNDISPATCHED) {
            auth.setProfilePhotoWithSaver(oldTemp, ownerA1) { key, value, version ->
                started.complete(Unit)
                finish.await()
                photoStore.save(key, value, version, oldTicket)
            }
        }
        started.await()
        session.update { Session(user = userB) }
        session.update { Session(user = userA) }
        // Nueva foto de la nueva sesión de A, guardada mientras la vieja sigue pendiente.
        auth.setProfilePhoto(cameraTemp(android.graphics.Color.BLUE), session.owner()!!)
        val newer = sha(photoStore.fileFor("profile_981001"))
        assertTrue(newer != null)
        finish.complete(Unit)
        stale.join()
        assertEquals(newer, sha(photoStore.fileFor("profile_981001")))
        assertEquals(newer, sha(session.current.profilePhoto))
        assertFalse(oldTemp.exists())
        assertNull(photoStore.fileFor("profile_981002"))
    }

    @Test
    fun logoutDuringPersistenceKeepsThePhotoOnlyForItsOwner() = runBlocking {
        session.update { Session(user = userA) }
        val ownerA = session.owner()!!
        val temp = cameraTemp()
        val started = CompletableDeferred<Unit>()
        val finish = CompletableDeferred<Unit>()
        val job = launch(start = CoroutineStart.UNDISPATCHED) {
            auth.setProfilePhotoWithSaver(temp, ownerA) { key, value, version ->
                started.complete(Unit)
                finish.await()
                photoStore.save(key, value, version)
            }
        }
        started.await()
        session.update { Session() }
        finish.complete(Unit)
        job.join()
        assertNull(session.current.user)
        assertNull(session.current.profilePhoto)
        assertNull(photoStore.fileFor("profile_981002"))
        assertFalse(temp.exists())
    }

    @Test
    fun failedOrCancelledPersistenceDeletesTheTemp() = runBlocking {
        session.update { Session(user = userA) }
        val owner = session.owner()!!
        val broken = File(File(context.cacheDir, "photos"), "tmp_${System.nanoTime()}.jpg").apply { writeText("no es una imagen") }
        auth.setProfilePhoto(broken, owner)
        assertFalse(broken.exists())
        assertNull(photoStore.fileFor("profile_981001"))

        val temp = cameraTemp()
        val started = CompletableDeferred<Unit>()
        val job = launch(start = CoroutineStart.UNDISPATCHED) {
            auth.setProfilePhotoWithSaver(temp, owner) { _, _, _ ->
                started.complete(Unit)
                CompletableDeferred<Unit>().await()
                null
            }
        }
        started.await()
        job.cancel()
        job.join()
        assertFalse(temp.exists())
    }

    @Test
    fun staleDocumentDoesNotChangeTheNewSessionOfTheSameAccount() = runBlocking {
        session.update { Session(user = userA) }
        val ownerA1 = session.owner()!!
        session.update { Session(user = userB) }
        session.update { Session(user = userA) }
        val temp = cameraTemp()
        driverRepo.setDoc(DocKind.SEGURO, temp, ownerA1)
        assertEquals(DocStatus.PENDING, session.current.documents[DocKind.SEGURO])
        assertNull(photoStore.fileFor("user_981001_doc_SEGURO"))
        assertFalse(temp.exists())
    }

    @Test
    fun olderSaveNeverRecreatesADeletedPhoto() = runBlocking {
        session.update { Session(user = userA) }
        val ownerA = session.owner()!!
        val oldTicket = photoStore.newWriteTicket()
        photoStore.delete("profile_981001")
        val temp = cameraTemp()
        auth.setProfilePhotoWithSaver(temp, ownerA) { key, value, version ->
            photoStore.save(key, value, version, oldTicket)
        }
        assertNull(photoStore.fileFor("profile_981001"))
        assertFalse(temp.exists())
    }
}
