package mx.edu.uttt.rutitas

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Pregunta 20 de la auditoria: minimo privilegio en permisos.
 * Revisa el manifiesto y el codigo fuente de main; los manifiestos finales
 * de cada variante se verifican aparte con aapt2 sobre los APK.
 */
class ManifestLeastPrivilegeTest {

    private fun moduleFile(relative: String): File =
        listOf(File(relative), File("app", relative)).firstOrNull { it.exists() }
            ?: error("No se encontro $relative desde ${File(".").absolutePath}")

    private val manifest by lazy { moduleFile("src/main/AndroidManifest.xml").readText() }

    @Test
    fun cameraPermissionIsNotDeclared() {
        assertFalse(manifest.contains("android.permission.CAMERA"))
    }

    @Test
    fun locationAndNetworkPermissionsAreKept() {
        listOf(
            "android.permission.INTERNET",
            "android.permission.ACCESS_NETWORK_STATE",
            "android.permission.ACCESS_COARSE_LOCATION",
            "android.permission.ACCESS_FINE_LOCATION"
        ).forEach { assertTrue("Falta $it", manifest.contains(it)) }
    }

    @Test
    fun photoFileProviderStaysPrivate() {
        val provider = Regex("<provider[\\s\\S]*?</provider>").find(manifest)?.value.orEmpty()
        assertTrue(provider.contains("androidx.core.content.FileProvider"))
        assertTrue(provider.contains("android:exported=\"false\""))
        assertTrue(provider.contains("android:grantUriPermissions=\"true\""))
        val paths = moduleFile("src/main/res/xml/file_paths.xml").readText()
        assertTrue(paths.contains("<cache-path name=\"photos\" path=\"photos/\""))
        assertFalse(paths.contains("<external-path") || paths.contains("<root-path"))
    }

    @Test
    fun mainSourcesNeverRequestCameraPermission() {
        val offenders = moduleFile("src/main/java").walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .filter { it.readText().contains("Manifest.permission.CAMERA") }
            .map { it.name }
            .toList()
        assertTrue("Solicitan CAMERA: $offenders", offenders.isEmpty())
    }

    /** Android 12+ ignora allowBackup para transferencias entre dispositivos. */
    @Test
    fun noBackupNorDeviceTransferOfLocalData() {
        assertTrue(manifest.contains("android:allowBackup=\"false\""))
        assertTrue(manifest.contains("android:dataExtractionRules=\"@xml/data_extraction_rules\""))
        val rules = moduleFile("src/main/res/xml/data_extraction_rules.xml").readText()
        listOf("cloud-backup", "device-transfer").forEach { section ->
            val body = Regex("<$section>([\\s\\S]*?)</$section>").find(rules)?.groupValues?.get(1).orEmpty()
            listOf("root", "file", "database", "sharedpref", "external").forEach { domain ->
                assertTrue("$section sin excluir $domain", body.contains("<exclude domain=\"$domain\" path=\".\" />"))
            }
            assertFalse("$section no debe incluir datos", body.contains("<include"))
        }
    }
}
