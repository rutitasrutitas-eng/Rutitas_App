package mx.edu.uttt.rutitas

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * ANDROID-071.24: PUSH-001 sigue separado como experimento. Ningun flujo de la app
 * (pantallas, ViewModels, red, DI, navegacion) lo referencia, no hay Firebase ni
 * componentes push en los manifiestos, y por lo tanto R8 lo descarta en Release.
 */
class Push001IsolationTest {

    private fun moduleFile(relative: String): File =
        listOf(File(relative), File("app", relative)).firstOrNull { it.exists() }
            ?: error("No se encontro $relative desde ${File(".").absolutePath}")

    @Test fun noAppCodeOutsidePush001ReferencesIt() {
        val root = moduleFile("src/main/java")
        val offenders = root.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .filterNot { it.invariantSeparatorsPath.contains("/rutitas/push001/") }
            .filter { it.readText().contains("rutitas.push001") }
            .map { it.name }
            .toList()
        assertTrue("Referencian PUSH-001: $offenders", offenders.isEmpty())
    }

    @Test fun push001HasNoDependencyInjectionOrEntryPoints() {
        val push = File(moduleFile("src/main/java"), "mx/edu/uttt/rutitas/push001")
        val text = push.walkTopDown().filter { it.isFile }.joinToString("\n") { it.readText() }
        listOf("@Module", "@Provides", "@HiltViewModel", "@AndroidEntryPoint", "@Inject")
            .forEach { assertFalse("PUSH-001 no debe exponerse con $it", text.contains(it)) }
    }

    @Test fun noFirebaseNorPushComponentsInBuildOrManifests() {
        val gradle = moduleFile("build.gradle.kts").readText()
        listOf("firebase", "google-services", "com.google.gms").forEach {
            assertFalse("build.gradle.kts contiene $it", gradle.contains(it, ignoreCase = true))
        }
        moduleFile("src").listFiles().orEmpty()
            .map { File(it, "AndroidManifest.xml") }
            .filter { it.exists() }
            .forEach { manifest ->
                val text = manifest.readText()
                listOf("push001", "MESSAGING_EVENT", "FirebaseMessagingService", "POST_NOTIFICATIONS").forEach {
                    assertFalse("${manifest.parentFile.name}/AndroidManifest.xml contiene $it", text.contains(it))
                }
            }
    }
}
