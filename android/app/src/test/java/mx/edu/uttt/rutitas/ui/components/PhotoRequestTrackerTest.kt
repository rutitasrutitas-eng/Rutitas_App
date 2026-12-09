package mx.edu.uttt.rutitas.ui.components

import mx.edu.uttt.rutitas.data.SessionOwner
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/**
 * ANDROID-071.15: resultados tardíos de cámara o selector ligados a su sesión.
 * La sesión "vigente" se simula con [current]; las transiciones reales de
 * SessionManager se prueban en SessionManagerGenerationTest.
 */
class PhotoRequestTrackerTest {

    private val a1 = SessionOwner(userId = 1L, generation = 1L)
    private var current: SessionOwner? = a1
    private val isCurrent: (SessionOwner) -> Boolean = { it == current }

    private val token = Any()

    @After
    fun tearDown() = PhotoLaunchLock.release(token)

    @Test
    fun cameraInSameSessionIsDelivered() {
        val t = PhotoRequestTracker()
        assertTrue(t.begin(PhotoSourceKind.CAMERA, a1, "/cache/photos/tmp_1.jpg"))
        assertEquals(
            PhotoDecision.Deliver(a1, "/cache/photos/tmp_1.jpg"),
            t.complete(PhotoSourceKind.CAMERA, delivered = true, nonEmpty = true, isCurrent)
        )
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
    fun switchToAnotherAccountWhileCameraIsOpenDiscardsAndDeletesTemp() {
        val t = PhotoRequestTracker()
        t.begin(PhotoSourceKind.CAMERA, a1, "/cache/photos/tmp_2.jpg")
        current = SessionOwner(userId = 2L, generation = 2L)
        assertEquals(
            PhotoDecision.Discard("/cache/photos/tmp_2.jpg", PhotoDecision.Reason.SESSION_CHANGED),
            t.complete(PhotoSourceKind.CAMERA, delivered = true, nonEmpty = true, isCurrent)
        )
    }

    @Test
    fun switchToAnotherAccountWhilePickerIsOpenDiscards() {
        val t = PhotoRequestTracker()
        t.begin(PhotoSourceKind.PICKER, a1, null)
        current = SessionOwner(userId = 2L, generation = 2L)
        assertEquals(
            PhotoDecision.Discard(null, PhotoDecision.Reason.SESSION_CHANGED),
            t.complete(PhotoSourceKind.PICKER, delivered = true, nonEmpty = true, isCurrent)
        )
    }

    @Test
    fun returningToTheSameAccountIsStillAnotherSession() {
        val t = PhotoRequestTracker()
        t.begin(PhotoSourceKind.CAMERA, a1, "/t.jpg")
        current = SessionOwner(userId = 1L, generation = 3L) // A -> B -> A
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
    fun cancelAndEmptyCaptureDeleteTheTemp() {
        val t = PhotoRequestTracker()
        t.begin(PhotoSourceKind.CAMERA, a1, "/c.jpg")
        assertEquals(
            PhotoDecision.Discard("/c.jpg", PhotoDecision.Reason.CANCELLED),
            t.complete(PhotoSourceKind.CAMERA, delivered = false, nonEmpty = false, isCurrent)
        )
        t.begin(PhotoSourceKind.CAMERA, a1, "/e.jpg")
        assertEquals(
            PhotoDecision.Discard("/e.jpg", PhotoDecision.Reason.EMPTY),
            t.complete(PhotoSourceKind.CAMERA, delivered = true, nonEmpty = false, isCurrent)
        )
    }

    @Test
    fun secondLaunchWhilePendingIsRejected() {
        val t = PhotoRequestTracker()
        assertTrue(t.begin(PhotoSourceKind.CAMERA, a1, "/1.jpg"))
        assertFalse(t.begin(PhotoSourceKind.CAMERA, a1, "/2.jpg"))
        assertFalse(t.begin(PhotoSourceKind.PICKER, a1, null))
        assertEquals("/1.jpg", t.pending?.tempPath)
    }

    @Test
    fun withoutSessionNothingStarts() {
        assertFalse(PhotoRequestTracker().begin(PhotoSourceKind.PICKER, null, null))
    }

    @Test
    fun recreatedActivityKeepsTheOriginalOwner() {
        val t = PhotoRequestTracker()
        t.begin(PhotoSourceKind.CAMERA, a1, "/r.jpg")
        val restored = PhotoRequestTracker.restore(t.snapshot())
        assertEquals(t.pending, restored.pending)
        assertEquals(
            PhotoDecision.Deliver(a1, "/r.jpg"),
            restored.complete(PhotoSourceKind.CAMERA, delivered = true, nonEmpty = true, isCurrent)
        )
    }

    @Test
    fun recreatedActivityWithSessionChangeIsDiscarded() {
        val t = PhotoRequestTracker()
        t.begin(PhotoSourceKind.CAMERA, a1, "/r.jpg")
        val restored = PhotoRequestTracker.restore(t.snapshot())
        current = SessionOwner(2L, 2L)
        val d = restored.complete(PhotoSourceKind.CAMERA, delivered = true, nonEmpty = true, isCurrent)
        assertEquals(PhotoDecision.Discard("/r.jpg", PhotoDecision.Reason.SESSION_CHANGED), d)
    }

    @Test
    fun lostOrAlteredStateIsDiscarded() {
        val lost = PhotoRequestTracker.restore(emptyList())
        assertEquals(
            PhotoDecision.Discard(null, PhotoDecision.Reason.NO_PENDING),
            lost.complete(PhotoSourceKind.CAMERA, delivered = true, nonEmpty = true, isCurrent)
        )
        listOf(
            listOf("OTRO", 1L, 1L, "/x.jpg"),
            listOf("CAMERA", "1", 1L, "/x.jpg"),
            listOf("CAMERA", 1L, 1L, ""),
            listOf("CAMERA", 1L, 1L)
        ).forEach { assertNull(PhotoRequestTracker.restore(it).pending) }
    }

    @Test
    fun resultOfAnotherKindDoesNotConsumeThePendingOperation() {
        val t = PhotoRequestTracker()
        t.begin(PhotoSourceKind.CAMERA, a1, "/k.jpg")
        val d = t.complete(PhotoSourceKind.PICKER, delivered = true, nonEmpty = true, isCurrent)
        assertEquals(PhotoDecision.Discard(null, PhotoDecision.Reason.KIND_MISMATCH), d)
        assertEquals("/k.jpg", t.pending?.tempPath)
    }

    @Test
    fun abortReleasesAndReturnsTheTemp() {
        val t = PhotoRequestTracker()
        t.begin(PhotoSourceKind.CAMERA, a1, "/a.jpg")
        assertEquals("/a.jpg", t.abort())
        assertNull(t.pending)
    }

    @Test
    fun onlyOneLaunchAtATimeAcrossScreens() {
        val other = Any()
        assertTrue(PhotoLaunchLock.tryAcquire(token))
        assertTrue(PhotoLaunchLock.tryAcquire(token))
        assertFalse(PhotoLaunchLock.tryAcquire(other))
        PhotoLaunchLock.release(other)
        assertFalse(PhotoLaunchLock.isFree())
        PhotoLaunchLock.release(token)
        assertTrue(PhotoLaunchLock.isFree())
        assertTrue(PhotoLaunchLock.tryAcquire(other))
        PhotoLaunchLock.release(other)
    }

    @Test
    fun staleTempCleanupOnlyTouchesOldCameraTemps() {
        val dir = Files.createTempDirectory("photos").toFile()
        try {
            val now = 10_000_000L
            val old = File(dir, "tmp_old.jpg").apply { writeText("x"); setLastModified(now - PhotoTempCleanup.STALE_MILLIS - 1) }
            val fresh = File(dir, "tmp_new.jpg").apply { writeText("x"); setLastModified(now - 1_000) }
            val other = File(dir, "perfil.jpg").apply { writeText("x"); setLastModified(now - PhotoTempCleanup.STALE_MILLIS - 1) }
            assertEquals(1, PhotoTempCleanup.deleteStale(dir, now, PhotoTempCleanup.STALE_MILLIS))
            assertFalse(old.exists()); assertTrue(fresh.exists()); assertTrue(other.exists())
        } finally { dir.deleteRecursively() }
    }
}
