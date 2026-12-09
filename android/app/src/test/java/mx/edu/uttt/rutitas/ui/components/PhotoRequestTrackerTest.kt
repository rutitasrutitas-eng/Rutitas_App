package mx.edu.uttt.rutitas.ui.components

import mx.edu.uttt.rutitas.data.SessionOwner
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

/**
 * ANDROID-071.15: resultados tardíos de cámara o selector ligados a su sesión.
 * La sesión vigente se simula con [current]; las transiciones reales de
 * SessionManager se prueban en SessionManagerGenerationTest.
 */
class PhotoRequestTrackerTest {

    private lateinit var dir: File
    private val a1 = SessionOwner(userId = 1L, generation = 1L, instanceId = "proceso-1")
    private var current: SessionOwner? = a1
    private val isCurrent: (SessionOwner) -> Boolean = { it == current }
    private val token = Any()

    @Before
    fun setUp() {
        dir = Files.createTempDirectory("photos").toFile()
    }

    @After
    fun tearDown() {
        PhotoLaunchLock.release(token)
        dir.deleteRecursively()
    }

    private fun temp(n: Long = System.nanoTime()) = File(dir, PhotoTempFiles.newName(n)).path

    @Test
    fun cameraInSameSessionIsDelivered() {
        val t = PhotoRequestTracker()
        val path = temp()
        assertTrue(t.begin(PhotoSourceKind.CAMERA, a1, path))
        val d = t.complete(PhotoSourceKind.CAMERA, delivered = true, nonEmpty = true, isCurrent)
        assertEquals(PhotoDecision.Deliver(a1, path), d)
        assertTrue(d.consumedPending)
        assertNull(t.pending)
    }

    @Test
    fun pickerInSameSessionIsDelivered() {
        val t = PhotoRequestTracker()
        assertTrue(t.begin(PhotoSourceKind.PICKER, a1, null))
        assertEquals(
            PhotoDecision.Deliver(a1, null),
            t.complete(PhotoSourceKind.PICKER, delivered = true, nonEmpty = true, isCurrent)
        )
    }

    @Test
    fun switchToAnotherAccountWhileCameraIsOpenDiscards() {
        val t = PhotoRequestTracker()
        val path = temp()
        t.begin(PhotoSourceKind.CAMERA, a1, path)
        current = SessionOwner(2L, 2L, "proceso-1")
        val d = t.complete(PhotoSourceKind.CAMERA, delivered = true, nonEmpty = true, isCurrent)
        assertEquals(PhotoDecision.Discard(path, PhotoDecision.Reason.SESSION_CHANGED), d)
        assertTrue(d.consumedPending)
    }

    @Test
    fun switchToAnotherAccountWhilePickerIsOpenDiscards() {
        val t = PhotoRequestTracker()
        t.begin(PhotoSourceKind.PICKER, a1, null)
        current = SessionOwner(2L, 2L, "proceso-1")
        assertEquals(
            PhotoDecision.Discard(null, PhotoDecision.Reason.SESSION_CHANGED),
            t.complete(PhotoSourceKind.PICKER, delivered = true, nonEmpty = true, isCurrent)
        )
    }

    @Test
    fun returningToTheSameAccountIsStillAnotherSession() {
        val t = PhotoRequestTracker()
        t.begin(PhotoSourceKind.CAMERA, a1, temp())
        current = SessionOwner(1L, 3L, "proceso-1") // A -> B -> A
        val d = t.complete(PhotoSourceKind.CAMERA, delivered = true, nonEmpty = true, isCurrent)
        assertEquals(PhotoDecision.Reason.SESSION_CHANGED, (d as PhotoDecision.Discard).reason)
    }

    @Test
    fun sameAccountAndGenerationInANewProcessIsAnotherSession() {
        val t = PhotoRequestTracker()
        t.begin(PhotoSourceKind.CAMERA, a1, temp())
        current = SessionOwner(1L, 1L, "proceso-2") // la app murió y reinició
        val d = t.complete(PhotoSourceKind.CAMERA, delivered = true, nonEmpty = true, isCurrent)
        assertEquals(PhotoDecision.Reason.SESSION_CHANGED, (d as PhotoDecision.Discard).reason)
    }

    @Test
    fun logoutWhileOpenDiscards() {
        val t = PhotoRequestTracker()
        t.begin(PhotoSourceKind.PICKER, a1, null)
        current = null
        val d = t.complete(PhotoSourceKind.PICKER, delivered = true, nonEmpty = true, isCurrent)
        assertEquals(PhotoDecision.Reason.SESSION_CHANGED, (d as PhotoDecision.Discard).reason)
    }

    @Test
    fun cancelAndEmptyCaptureReturnTheTempToDelete() {
        val t = PhotoRequestTracker()
        val c = temp(1)
        t.begin(PhotoSourceKind.CAMERA, a1, c)
        assertEquals(
            PhotoDecision.Discard(c, PhotoDecision.Reason.CANCELLED),
            t.complete(PhotoSourceKind.CAMERA, delivered = false, nonEmpty = false, isCurrent)
        )
        val e = temp(2)
        t.begin(PhotoSourceKind.CAMERA, a1, e)
        assertEquals(
            PhotoDecision.Discard(e, PhotoDecision.Reason.EMPTY),
            t.complete(PhotoSourceKind.CAMERA, delivered = true, nonEmpty = false, isCurrent)
        )
    }

    @Test
    fun secondLaunchWhilePendingIsRejected() {
        val t = PhotoRequestTracker()
        val first = temp(1)
        assertTrue(t.begin(PhotoSourceKind.CAMERA, a1, first))
        assertFalse(t.begin(PhotoSourceKind.CAMERA, a1, temp(2)))
        assertFalse(t.begin(PhotoSourceKind.PICKER, a1, null))
        assertEquals(first, t.pending?.tempPath)
    }

    @Test
    fun withoutSessionNothingStarts() {
        assertFalse(PhotoRequestTracker().begin(PhotoSourceKind.PICKER, null, null))
    }

    @Test
    fun recreatedActivityInTheSameProcessKeepsTheOriginalOwner() {
        val t = PhotoRequestTracker()
        val path = temp()
        t.begin(PhotoSourceKind.CAMERA, a1, path)
        val restored = PhotoRequestTracker.restore(t.snapshot(), dir)
        assertEquals(t.pending, restored.pending)
        assertEquals(
            PhotoDecision.Deliver(a1, path),
            restored.complete(PhotoSourceKind.CAMERA, delivered = true, nonEmpty = true, isCurrent)
        )
    }

    @Test
    fun operationRestoredFromAPreviousProcessIsDiscarded() {
        val t = PhotoRequestTracker()
        val path = temp()
        t.begin(PhotoSourceKind.CAMERA, a1, path)
        val restored = PhotoRequestTracker.restore(t.snapshot(), dir)
        current = SessionOwner(1L, 1L, "proceso-nuevo") // misma cuenta y generación numérica
        val d = restored.complete(PhotoSourceKind.CAMERA, delivered = true, nonEmpty = true, isCurrent)
        assertEquals(PhotoDecision.Discard(path, PhotoDecision.Reason.SESSION_CHANGED), d)
    }

    @Test
    fun lostOrAlteredStateIsDiscarded() {
        val lost = PhotoRequestTracker.restore(emptyList(), dir)
        val d = lost.complete(PhotoSourceKind.CAMERA, delivered = true, nonEmpty = true, isCurrent)
        assertEquals(PhotoDecision.Discard(null, PhotoDecision.Reason.NO_PENDING), d)
        assertFalse(d.consumedPending)
        val ok = temp()
        listOf(
            listOf("OTRO", 1L, 1L, "p", ok),
            listOf("CAMERA", "1", 1L, "p", ok),
            listOf("CAMERA", 1L, 1L, "", ok),
            listOf("CAMERA", 1L, 1L, "p", ""),
            listOf("CAMERA", 1L, 1L, "p", "/data/otra/carpeta/tmp_1.jpg"),
            listOf("CAMERA", 1L, 1L, "p", File(dir, "perfil.jpg").path),
            listOf("CAMERA", 1L, 1L, "p", File(dir, "../tmp_1.jpg").path),
            listOf("PICKER", 1L, 1L, "p", ok),
            listOf("CAMERA", 1L, 1L, ok)
        ).forEach { assertNull(it.toString(), PhotoRequestTracker.restore(it, dir).pending) }
    }

    @Test
    fun resultOfAnotherKindDoesNotConsumeThePendingOperation() {
        val t = PhotoRequestTracker()
        val path = temp()
        t.begin(PhotoSourceKind.CAMERA, a1, path)
        val d = t.complete(PhotoSourceKind.PICKER, delivered = true, nonEmpty = true, isCurrent)
        assertEquals(PhotoDecision.Discard(null, PhotoDecision.Reason.KIND_MISMATCH), d)
        assertFalse(d.consumedPending)
        assertEquals(path, t.pending?.tempPath)
    }

    @Test
    fun abortReleasesAndReturnsTheTemp() {
        val t = PhotoRequestTracker()
        val path = temp()
        t.begin(PhotoSourceKind.CAMERA, a1, path)
        assertEquals(path, t.abort())
        assertNull(t.pending)
    }

    @Test
    fun onlyOneLaunchAtATimeAcrossScreens() {
        val other = Any()
        assertTrue(PhotoLaunchLock.tryAcquire(token))
        assertTrue(PhotoLaunchLock.tryAcquire(token))
        assertFalse(PhotoLaunchLock.tryAcquire(other))
        PhotoLaunchLock.release(other) // un resultado ajeno no libera la operación vigente
        assertTrue(PhotoLaunchLock.isHeldBy(token))
        PhotoLaunchLock.release(token)
        assertTrue(PhotoLaunchLock.tryAcquire(other))
        PhotoLaunchLock.release(other)
    }

    @Test
    fun deletionOnlyTouchesOwnCameraTemps() {
        val own = File(temp()).apply { writeText("x") }
        val other = File(dir, "perfil.jpg").apply { writeText("x") }
        val outside = File.createTempFile("tmp_", ".jpg").apply { writeText("x") }
        try {
            assertFalse(PhotoTempFiles.deleteIfCameraTemp(other.path, dir))
            assertFalse(PhotoTempFiles.deleteIfCameraTemp(outside.path, dir))
            assertFalse(PhotoTempFiles.deleteIfCameraTemp(null, dir))
            assertTrue(PhotoTempFiles.deleteIfCameraTemp(own.path, dir))
            assertFalse(own.exists()); assertTrue(other.exists()); assertTrue(outside.exists())
        } finally {
            outside.delete()
        }
    }

    @Test
    fun staleCleanupNeverTouchesRecentTemps() {
        val now = 10_000_000_000L
        val old = File(dir, PhotoTempFiles.newName(1)).apply { writeText("x"); setLastModified(now - PhotoTempFiles.STALE_MILLIS - 1) }
        val inProgress = File(dir, PhotoTempFiles.newName(2)).apply { writeText("x"); setLastModified(now - 1_000) }
        val other = File(dir, "perfil.jpg").apply { writeText("x"); setLastModified(now - PhotoTempFiles.STALE_MILLIS - 1) }
        assertEquals(1, PhotoTempFiles.deleteStale(dir, now))
        assertFalse(old.exists()); assertTrue(inProgress.exists()); assertTrue(other.exists())
        assertThrows(IllegalArgumentException::class.java) { PhotoTempFiles.deleteStale(dir, now, 0L) }
    }
}
