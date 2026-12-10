import java.net.URI
import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
    id("com.google.dagger.hilt.android")
    id("org.cyclonedx.bom")
}

val localProps = Properties().apply {
    val f = rootProject.file("local.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
val mapsKey: String = System.getenv("MAPS_API_KEY")?.takeIf { it.isNotBlank() }
    ?: localProps.getProperty("MAPS_API_KEY", "")
val backendBaseUrl = System.getenv("RUTITAS_BACKEND_URL")
    ?.takeIf { it.isNotBlank() }
    ?: localProps.getProperty(
        "RUTITAS_BACKEND_URL",
        "https://example.invalid/api/v1/"
    )
// URL HTTPS de Azure Testing para labAzureReads. Se define fuera de Git.
val azureTestingBaseUrl = System.getenv("RUTITAS_TESTING_URL")
    ?.takeIf { it.isNotBlank() }
    ?: localProps.getProperty(
        "RUTITAS_TESTING_URL",
        "https://example.invalid/api/v1/"
    )
// URL HTTPS de la revision Maps QA de Azure Testing (MAPS-001). Se define fuera de Git.
val mapsQaBaseUrl = System.getenv("RUTITAS_MAPSQA_URL")
    ?.takeIf { it.isNotBlank() }
    ?: localProps.getProperty(
        "RUTITAS_MAPSQA_URL",
        "https://example.invalid/api/v1/"
    )
require(mapsQaBaseUrl.startsWith("https://") && mapsQaBaseUrl.endsWith("/api/v1/")) {
    "RUTITAS_MAPSQA_URL debe usar HTTPS y terminar en /api/v1/"
}
val labInt05RecurringHostBaseUrl = "http://10.0.2.2:8086/"
val labInt05MapsHostBaseUrl = "http://10.0.2.2:8087/"

require(
    azureTestingBaseUrl.startsWith("https://") &&
    azureTestingBaseUrl.endsWith("/api/v1/")
) {
    "RUTITAS_TESTING_URL debe usar HTTPS y terminar en /api/v1/"
}

require(
    backendBaseUrl.startsWith("https://") &&
    backendBaseUrl.endsWith("/api/v1/")
) {
    "La URL del Backend debe usar HTTPS y terminar en /api/v1/"
}

val uploadStore = System.getenv("ANDROID_KEYSTORE_FILE")?.takeIf { it.isNotBlank() }
val uploadPassword = System.getenv("ANDROID_KEYSTORE_PASSWORD")?.takeIf { it.isNotBlank() }
val uploadAlias = System.getenv("ANDROID_KEY_ALIAS")?.takeIf { it.isNotBlank() }
val uploadKeyPassword = System.getenv("ANDROID_KEY_PASSWORD")?.takeIf { it.isNotBlank() }
val canSignRelease = listOf(uploadStore, uploadPassword, uploadAlias, uploadKeyPassword).all { it != null }


android {
    namespace = "mx.edu.uttt.rutitas"
    compileSdk = 36

    defaultConfig {
        applicationId = "mx.edu.uttt.rutitas"
        minSdk = 26
        targetSdk = 36
        versionCode = 2
        versionName = "1.0.1"
        buildConfigField("boolean", "ENABLE_MAPS_MOCK", "false")
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // Modo DEMO: todo funciona con datos locales (Room). Cambiar a false al tener backend.
        buildConfigField("boolean", "DEMO_MODE", "true")
        buildConfigField("boolean", "RECURRING_READS_ENABLED", "false")
        // ANDROID-071.21: pinning solo en laboratorio y solo con los dos pines de Seguridad.
        buildConfigField("boolean", "CERT_PINNING_ENABLED", "false")
        // Contratos preparados con acciones apagadas (Mark): borrar cuenta v0.4 y vehiculos 018.
        buildConfigField("boolean", "ACCOUNT_DELETION_ENABLED", "false")
        // Candado de solo lectura de red y de interfaz; solo se activa en labAzureReads.
        buildConfigField("boolean", "LAB_READ_ONLY_GUARD", "false")
        // Perfil del candado: SEVEN_READS (corrida de lecturas) o MAPS_QA (ventana de mapas).
        buildConfigField("String", "LAB_GUARD_PROFILE", "\"SEVEN_READS\"")
        // Proveedor real de mapas a traves del Backend: solo labAzureMapsQa.
        buildConfigField("boolean", "MAPS_REAL_ENABLED", "false")
        buildConfigField("boolean", "VEHICLE_READS_ENABLED", "false")
        // ANDROID-071.22: registro de evidencia sin secretos para ventanas conectadas autorizadas.
        buildConfigField("boolean", "CONNECTED_EVIDENCE_LOG", "false")
        buildConfigField("boolean", "RECURRING_WRITES_ENABLED", "false")
        buildConfigField("boolean", "ALLOW_SYNTHETIC_REGISTRATION", "false")
        buildConfigField("String", "BACKEND_BASE_URL", "\"$backendBaseUrl\"")
        buildConfigField("String", "RECURRING_BASE_URL", "\"$backendBaseUrl\"")
        buildConfigField("String", "RECURRING_BACKEND_BASE_URL", "\"$backendBaseUrl\"")
        buildConfigField("String", "MAPS_MOCK_BASE_URL", "\"$backendBaseUrl\"")
        buildConfigField("String", "BASE_URL", "\"https://example.invalid/api/\"")
        buildConfigField("String", "MAPS_API_KEY", "\"$mapsKey\"")
        manifestPlaceholders["MAPS_API_KEY"] = mapsKey.ifBlank { "NO_KEY_CONFIGURED" }
    }

    signingConfigs {
        if (canSignRelease) {
            create("releaseUpload") {
                storeFile = file(requireNotNull(uploadStore))
                storePassword = requireNotNull(uploadPassword)
                keyAlias = requireNotNull(uploadAlias)
                keyPassword = requireNotNull(uploadKeyPassword)
            }
        }
    }
    buildTypes {
        debug {
            // Ãšnicamente para la API local del emulador; nunca para el paquete Play.
            buildConfigField("String", "BASE_URL", "\"http://10.0.2.2:8080/api/\"")
            // Cobertura JaCoCo de pruebas unitarias (solo debug; no afecta release).
            enableUnitTestCoverage = true
        }
        create("labInt04") {
            initWith(getByName("debug"))
            applicationIdSuffix = ".testing"
            versionNameSuffix = "-testing"
            isDebuggable = true

            buildConfigField("boolean", "DEMO_MODE", "false")
            buildConfigField(
                "String",
                "BACKEND_BASE_URL",
                "\"http://10.0.2.2:8082/api/v1/\""
            )
            buildConfigField(
                "String",
                "RECURRING_BASE_URL",
                "\"http://10.0.2.2:8082/api/v1/\""
            )
            buildConfigField(
                "String",
                "RECURRING_BACKEND_BASE_URL",
                "\"http://10.0.2.2:8082/api/v1/\""
            )
        }
        create("labInt05") {
            initWith(getByName("labInt04"))
            applicationIdSuffix = ".int05"
            versionNameSuffix = "-int05"
            buildConfigField("boolean", "ENABLE_MAPS_MOCK", "true")
            buildConfigField("boolean", "ALLOW_SYNTHETIC_REGISTRATION", "true")
            buildConfigField("boolean", "DRIVER_WRITES_ENABLED", "false")
            buildConfigField("boolean", "RECURRING_WRITES_ENABLED", "false")
            isDebuggable = true
            buildConfigField("boolean", "DEMO_MODE", "false")
            buildConfigField(
                "String",
                "MAPS_MOCK_BASE_URL",
                "\"${labInt05MapsHostBaseUrl}api/v1/\""
            )
            buildConfigField(
                "String",
                "BACKEND_BASE_URL",
                "\"http://10.0.2.2:8085/api/v1/\""
            )
            buildConfigField(
                "String",
                "RECURRING_BASE_URL",
                "\"${labInt05RecurringHostBaseUrl}api/v1/\""
            )
            buildConfigField(
                "String",
                "RECURRING_BACKEND_BASE_URL",
                "\"${labInt05RecurringHostBaseUrl}api/v1/\""
            )
            buildConfigField(
                "String",
                "RECURRING_HOST_BASE_URL",
                "\"$labInt05RecurringHostBaseUrl\""
            )
        }
        create("labRecurringGet") {
            initWith(getByName("labInt05"))
            applicationIdSuffix = ".recget"
            versionNameSuffix = "-recget"
            isDebuggable = true

            buildConfigField("boolean", "DEMO_MODE", "false")
            buildConfigField("boolean", "RECURRING_READS_ENABLED", "true")
            buildConfigField("String", "BACKEND_BASE_URL", "\"http://10.0.2.2:8086/api/v1/\"")
            buildConfigField("boolean", "DRIVER_WRITES_ENABLED", "false")
            buildConfigField("boolean", "RECURRING_WRITES_ENABLED", "false")
            buildConfigField("boolean", "ENABLE_MAPS_MOCK", "false")
            buildConfigField("boolean", "ALLOW_SYNTHETIC_REGISTRATION", "false")
        }
        // Solo lecturas autenticadas contra Azure Testing. Sin escrituras, Maps Mock ni DEMO.
        create("labAzureReads") {
            initWith(getByName("debug"))
            applicationIdSuffix = ".azreads"
            versionNameSuffix = "-azreads"
            isDebuggable = true
            buildConfigField("boolean", "DEMO_MODE", "false")
            buildConfigField("boolean", "RECURRING_READS_ENABLED", "true")
            buildConfigField("boolean", "DRIVER_WRITES_ENABLED", "false")
            buildConfigField("boolean", "RECURRING_WRITES_ENABLED", "false")
            buildConfigField("boolean", "ENABLE_MAPS_MOCK", "false")
            buildConfigField("boolean", "ALLOW_SYNTHETIC_REGISTRATION", "false")
            buildConfigField("String", "BACKEND_BASE_URL", "\"$azureTestingBaseUrl\"")
            buildConfigField("String", "RECURRING_BASE_URL", "\"$azureTestingBaseUrl\"")
            buildConfigField("String", "RECURRING_BACKEND_BASE_URL", "\"$azureTestingBaseUrl\"")
            buildConfigField("String", "MAPS_MOCK_BASE_URL", "\"$azureTestingBaseUrl\"")
            buildConfigField("boolean", "CONNECTED_EVIDENCE_LOG", "true")
            buildConfigField("boolean", "LAB_READ_ONLY_GUARD", "true")
        }
        // MAPS-001: validacion de Azure Maps real en la revision Maps QA. Solo las 4 operaciones
        // de mapas, login, logout y users/me; todo lo demas lo bloquea el candado antes de la red.
        create("labAzureMapsQa") {
            initWith(getByName("labAzureReads"))
            applicationIdSuffix = ".mapsreal"
            versionNameSuffix = "-mapsreal"
            buildConfigField("boolean", "RECURRING_READS_ENABLED", "false")
            buildConfigField("boolean", "ENABLE_MAPS_MOCK", "false")
            buildConfigField("boolean", "MAPS_REAL_ENABLED", "true")
            buildConfigField("String", "LAB_GUARD_PROFILE", "\"MAPS_QA\"")
            buildConfigField("boolean", "LAB_READ_ONLY_GUARD", "true")
            buildConfigField("boolean", "CONNECTED_EVIDENCE_LOG", "true")
            buildConfigField("String", "BACKEND_BASE_URL", "\"$mapsQaBaseUrl\"")
            buildConfigField("String", "RECURRING_BASE_URL", "\"$mapsQaBaseUrl\"")
            buildConfigField("String", "RECURRING_BACKEND_BASE_URL", "\"$mapsQaBaseUrl\"")
            buildConfigField("String", "MAPS_MOCK_BASE_URL", "\"$mapsQaBaseUrl\"")
        }
        create("labMapsQa") {
            initWith(getByName("labInt05"))
            applicationIdSuffix = ".mapsqa"
            versionNameSuffix = "-mapsqa"
            isDebuggable = true
            buildConfigField("boolean", "DEMO_MODE", "false")
            buildConfigField("boolean", "ENABLE_MAPS_MOCK", "true")
            buildConfigField("boolean", "ALLOW_SYNTHETIC_REGISTRATION", "false")
            buildConfigField(
                "String",
                "BACKEND_BASE_URL",
                "\"http://10.0.2.2:8085/api/v1/\""
            )
        }
        release {
            // R8 reduce y ofusca el codigo; las reglas protegen los modelos que lee Gson.
            isMinifyEnabled = true
            isDebuggable = false
            buildConfigField("boolean", "DEMO_MODE", "false")
            buildConfigField("boolean", "ENABLE_MAPS_MOCK", "false")
            buildConfigField("boolean", "ALLOW_SYNTHETIC_REGISTRATION", "false")
            // Un AAB firmado NO acredita funcionalidad multiusuario real.
            buildConfigField("String", "BASE_URL", "\"$backendBaseUrl\"")
            if (canSignRelease) signingConfig = signingConfigs.getByName("releaseUpload")
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    packaging { resources { excludes += "/META-INF/{AL2.0,LGPL2.1}" } }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.09.03")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    debugImplementation("androidx.compose.ui:ui-tooling")
    debugImplementation("androidx.compose.ui:ui-test-manifest")

    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.core:core-splashscreen:1.0.1")
    implementation("androidx.exifinterface:exifinterface:1.3.7")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.6")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.6")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.6")
    implementation("androidx.navigation:navigation-compose:2.8.2")

    // Hilt
    implementation("com.google.dagger:hilt-android:2.52")
    ksp("com.google.dagger:hilt-android-compiler:2.52")
    implementation("androidx.hilt:hilt-navigation-compose:1.2.0")

    // Room
    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")

    // Retrofit (backend futuro)
    implementation("com.squareup.retrofit2:retrofit:2.11.0")
    implementation("com.squareup.retrofit2:converter-gson:2.11.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.squareup.okhttp3:logging-interceptor:4.12.0")

    // ImÃ¡genes
    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("io.coil-kt:coil-gif:2.7.0")

    // Google Maps (opcional: solo se usa si hay MAPS_API_KEY)
    implementation("com.google.maps.android:maps-compose:6.1.0")
    implementation("com.google.android.gms:play-services-maps:18.2.0")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.mockito:mockito-core:5.14.2")
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
    testImplementation("com.squareup.okhttp3:okhttp-tls:4.12.0")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.9.0")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:core:1.6.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation(platform(composeBom))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.7.0")
    androidTestImplementation("androidx.room:room-testing:2.6.1")
    androidTestImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
    // TLS local solo para pruebas: el MockWebServer habla HTTPS como produccion, sin depender de cleartext.
    androidTestImplementation("com.squareup.okhttp3:okhttp-tls:4.12.0")
}

// ANDROID-RELEASE-V2-CONNECTED-001
// La validacion aplica al empaquetado de distribucion.
// No impide compilar ni probar las variantes locales.
val verifyConnectedRelease by tasks.registering {
    group = "verification"
    description = "Bloquea paquetes Release sin Backend HTTPS autorizado."

    doLast {
        val configuredUrl = System.getenv("RUTITAS_BACKEND_URL")
            ?.trim()
            .orEmpty()

        if (configuredUrl.isBlank()) {
            throw org.gradle.api.GradleException(
                "Release bloqueado: falta RUTITAS_BACKEND_URL en el entorno."
            )
        }

        val uri = try {
            URI(configuredUrl)
        } catch (error: Exception) {
            throw org.gradle.api.GradleException(
                "Release bloqueado: URL del Backend invalida."
            )
        }

        val host = uri.host?.lowercase().orEmpty()

        val invalidHost =
            host.isBlank() ||
            host == "localhost" ||
            host == "10.0.2.2" ||
            host == "127.0.0.1" ||
            host == "::1" ||
            host.startsWith("[") ||
            host.endsWith(".invalid") ||
            host.endsWith(".test") ||
            host.endsWith(".localhost") ||
            host.matches(Regex("""\d+\.\d+\.\d+\.\d+"""))

        val invalidUrl =
            !uri.scheme.equals("https", ignoreCase = false) ||
            uri.rawUserInfo != null ||
            uri.rawQuery != null ||
            uri.rawFragment != null ||
            uri.path != "/api/v1/" ||
            invalidHost ||
            configuredUrl != backendBaseUrl

        if (invalidUrl) {
            throw org.gradle.api.GradleException(
                "Release bloqueado: se requiere Backend HTTPS valido en /api/v1/."
            )
        }

        logger.lifecycle("Release HTTPS configuration: PASS")
    }
}

// Impide generar un AAB Release sin la firma de subida.
// No aplica a Debug, laboratorios, pruebas ni Lint.
val uploadStoreFile = uploadStore?.let { file(it) }
val verifyReleaseSigning by tasks.registering {
    group = "verification"
    description = "Bloquea el AAB Release sin clave de subida configurada."

    doLast {
        if (!canSignRelease) {
            throw org.gradle.api.GradleException(
                "Release bloqueado: faltan variables de firma ANDROID_KEYSTORE_FILE, " +
                    "ANDROID_KEYSTORE_PASSWORD, ANDROID_KEY_ALIAS o ANDROID_KEY_PASSWORD."
            )
        }
        if (uploadStoreFile?.isFile != true) {
            throw org.gradle.api.GradleException(
                "Release bloqueado: ANDROID_KEYSTORE_FILE no apunta a un archivo existente."
            )
        }
        if (
            uploadStoreFile.name.equals("debug.keystore", ignoreCase = true) ||
            uploadAlias.equals("androiddebugkey", ignoreCase = true)
        ) {
            throw org.gradle.api.GradleException(
                "Release bloqueado: no se admite la firma de desarrollo."
            )
        }

        logger.lifecycle("Release signing configuration: PASS")
    }
}

tasks.matching {
    it.name == "bundleRelease" ||
        it.name == "packageReleaseBundle" ||
        it.name == "signReleaseBundle"
}.configureEach {
    dependsOn(verifyReleaseSigning)
}

tasks.matching {
    it.name == "bundleRelease" ||
        it.name == "assembleRelease" ||
        it.name == "packageReleaseBundle" ||
        it.name == "signReleaseBundle"
}.configureEach {
    dependsOn(verifyConnectedRelease)
}

// SBOM CycloneDX del AAB de Release (ANDROID-071.17): solo las dependencias que viajan
// dentro de la app de Release; las de pruebas quedan fuera.
tasks.named<org.cyclonedx.gradle.CyclonedxDirectTask>("cyclonedxDirectBom") {
    includeConfigs = listOf("releaseRuntimeClasspath")
    skipConfigs = listOf("(?i).*test.*")
    projectType = org.cyclonedx.model.Component.Type.APPLICATION
    jsonOutput = layout.buildDirectory.file("reports/sbom/rutitas-release-bom.json")
    xmlOutput.convention(null as org.gradle.api.file.RegularFile?)
}
