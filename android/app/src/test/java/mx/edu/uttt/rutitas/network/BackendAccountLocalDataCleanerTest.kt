package mx.edu.uttt.rutitas.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** DELETE-ANDROID-OBS-01: la baja limpia solo datos de la cuenta eliminada, nunca todo cacheDir. */
class BackendAccountLocalDataCleanerTest {

    @get:Rule val tmp = TemporaryFolder()

    private class Layout(root: File) {
        val cacheDir = File(root, "cache").apply { mkdirs() }
        val photos = File(cacheDir, "photos").apply { mkdirs() }
        val cameraTemp = File(photos, "tmp_1733800000.jpg").apply { writeText("x") }
        val otherInPhotos = File(photos, "selected_gallery.jpg").apply { writeText("x") }
        val coilCache = File(cacheDir, "image_cache/journal").apply { parentFile!!.mkdirs(); writeText("x") }
        val otherCache = File(cacheDir, "otro_modulo.bin").apply { writeText("x") }
        val privatePhotoOtherAccount = File(root, "files/private_photos/profile_7.jpg")
            .apply { parentFile!!.mkdirs(); writeText("x") }
        val driverPhotoOtherAccount = File(root, "files/private_photos/user_7_licencia.jpg")
            .apply { parentFile!!.mkdirs(); writeText("x") }
    }

    private fun cleaner(layout: Layout, cleared: MutableList<String>, active: Boolean = false) =
        BackendAccountLocalDataCleaner(
            photoTempDir = layout.photos,
            clearBookingIntent = { cleared += it; true },
            anotherSessionActive = { active }
        )

    @Test fun deletesOnlyCameraTempsAndBookingIntentOfThatAccount() {
        val l = Layout(tmp.root)
        val cleared = mutableListOf<String>()

        val report = cleaner(l, cleared).clean("acct-deleted")

        assertEquals(listOf("acct-deleted"), cleared)
        assertTrue(report.bookingIntentCleared)
        assertEquals(1, report.cameraTempsDeleted)
        assertFalse(l.cameraTemp.exists())
        // Nada fuera de los temporales de camara se toca.
        assertTrue(l.otherInPhotos.exists())
        assertTrue(l.coilCache.exists())
        assertTrue(l.otherCache.exists())
        assertTrue(l.privatePhotoOtherAccount.exists())
        assertTrue(l.driverPhotoOtherAccount.exists())
    }

    @Test fun anotherActiveSessionKeepsCameraTemps() {
        val l = Layout(tmp.root)
        val cleared = mutableListOf<String>()

        val report = cleaner(l, cleared, active = true).clean("acct-deleted")

        assertEquals(listOf("acct-deleted"), cleared)
        assertTrue(report.cameraTempsSkippedForActiveSession)
        assertEquals(0, report.cameraTempsDeleted)
        assertTrue(l.cameraTemp.exists())
    }

    @Test fun blankAccountIdTouchesNothing() {
        val l = Layout(tmp.root)
        val cleared = mutableListOf<String>()

        val report = cleaner(l, cleared).clean(" ")

        assertTrue(cleared.isEmpty())
        assertEquals(0, report.cameraTempsDeleted)
        assertTrue(l.cameraTemp.exists())
    }

    @Test fun bookingStoreFailureStillCleansCameraTemps() {
        val l = Layout(tmp.root)
        val c = BackendAccountLocalDataCleaner(
            photoTempDir = l.photos,
            clearBookingIntent = { throw IllegalStateException("almacen no disponible") },
            anotherSessionActive = { false }
        )

        val report = c.clean("acct-deleted")

        assertFalse(report.bookingIntentCleared)
        assertEquals(1, report.cameraTempsDeleted)
        assertFalse(l.cameraTemp.exists())
    }

    @Test fun nestedOrLookalikeFilesAreNotDeleted() {
        val l = Layout(tmp.root)
        val nested = File(l.photos, "sub/tmp_1.jpg").apply { parentFile!!.mkdirs(); writeText("x") }
        val lookalike = File(l.photos, "tmp_1.jpg.bak").apply { writeText("x") }
        val outside = File(l.cacheDir, "tmp_2.jpg").apply { writeText("x") }

        cleaner(l, mutableListOf()).clean("acct-deleted")

        assertTrue(nested.exists())
        assertTrue(lookalike.exists())
        assertTrue(outside.exists())
    }
}
