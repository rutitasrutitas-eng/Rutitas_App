# CI/CD — Rutitas Móvil (preparación)

**Estado**: la rama `main` revisada el 11 de noviembre de 2026 es documental; no contiene una app Android. Esta configuración no ratifica una tecnología ni asegura un build real.

- `.github/workflows/ci.yml`: comprueba documentos SDD y ejecuta Gitleaks. Detecta Gradle Wrapper y solo entonces ejecuta `lintDebug`, `testDebugUnitTest`, `assembleDebug`. El trabajo omitido significa **Android NO verificado**, incluso si los controles documentales son verdes.
- `.github/workflows/package-release.yml`: prepara manualmente un AAB; exige un proyecto real, y **no firma, sube ni publica** en Google Play. Configurar `android-release` con revisores antes de usarlo.

**Para activar CI móvil de verdad**: incorporar `gradlew`, su JAR de wrapper, `settings.gradle(.kts)`, módulos, dependencias y pruebas; ajustar tareas para variantes/flavors reales. Posteriormente agregar pruebas instrumentadas/emulador. La selección tecnológica está pendiente en la Constitución/AGENTS actuales: deben revisarse conforme a la autorización del equipo. No insertar keystores ni credenciales Play en Git.

**Para completar CD**: obtener cuenta Play Console, configuración de firma, versión e identificador de paquete definitivos; acordar environment, revisores y un despliegue primero a pista interna. La subida real a tienda requiere una autorización independiente. `main` no se altera con este paquete; los workflows deben integrarse mediante PR.

## Trazabilidad SDD de CI/CD-001

La correspondencia requisito → control → evidencia y sus límites está en [trazabilidad CI/CD-001](trazabilidad-ci-cd.md). Esta automatización es una propuesta local de Móvil y queda sujeta a revisión humana; no altera ARCH-MOV-01..12 ni sus siete tareas futuras.

El job Android es una ruta condicional para un futuro proyecto Gradle: si no hay wrapper, no compila ni ejecuta pruebas de app. Esto no ratifica Android como plataforma del producto; la plataforma y el stack móvil siguen pendientes. El empaquetado manual no se ejecuta durante esta revisión.

La etapa inicial también parsea los dos archivos YAML con la biblioteca estándar YAML de Ruby; los resultados se registran en la matriz de trazabilidad.

## Resultados remotos verificados — 2026-11-11

- Rama: `feature/ci-cd-001-bootstrap`; HEAD al validar: `70cdf35add430b2b5c2dcb08791fceb930047d06`.
- [PR #1 hacia main](https://github.com/rutitasrutitas-eng/Rutitas_App/pull/1), abierto y sin fusionar.
- [GitHub Actions, run PR 43058284454](https://github.com/rutitasrutitas-eng/Rutitas_App/actions/runs/43058284454): job SDD/YAML/Gitleaks **success**; detección Gradle **success**; build/lint/tests Android **skipped** porque no hay `gradlew`/proyecto.
- Gitleaks: **success**, sin hallazgos reportados. La validación CI-05 parseó ambos workflows YAML sin error.
- App y AAB no verificados; no se ejecutó el workflow manual ni se publicó en Google Play.

## Adenda 2026-11-12 — Correcciones PR #4

La fase documental descrita arriba es histórica. En `feature/integracion-android-ci-cd` ya existe proyecto Android y la CI original aprobó en SHA `264d4f3` (run 43287112859); **ningún check del run antiguo valida esta revisión posterior**. La ejecución del nuevo HEAD, Gitleaks, lint, pruebas instrumentadas y APK aún están pendientes. Las nuevas pruebas instrumentadas abarcan concurrencia local de reservas, doble cancelación y aislamiento por cuenta; no sustituyen aceptación ni operaciones remotas. Distribución Play y credenciales siguen bloqueadas por autorización manual. Consultar [revisión Android](ANDROID_INTEGRATION_AND_PLAY.md).


## Auditoría del entorno de Play interno — 2026-11-12

Configuración visualmente verificada después de recargar GitHub: android-play-internal conserva revisores requeridos (DxRxXgSo, identidad confirmada por el usuario), Prevent self-review activado, bypass administrativo desactivado y única rama permitida main. No se detectaron secretos de repositorio ni para el entorno en la vista de GitHub Settings; no se consultaron valores.

Distinguir el estado por ref: play-internal.yml no existe en main; el PR #4 propone un workflow manual, limitado a main y con confirmación explícita, que carga a internal con status draft. El PR #4 sigue abierto, sin fusionar, y este workflow no se ejecutó. package-release.yml en main no firma ni publica; sí referencia android-release, que no aparece en la lista de entornos. Configurarlo y protegerlo es pendiente.

En las acciones externas aún fijadas a etiquetas mutables (setup-java@v6, setup-android@v4, setup-gradle@v6, emulator-runner@v2, upload-google-play@v1), se recomienda fijar SHAs completos revisados antes de operaciones sensibles. checkout, upload-artifact y Gitleaks se observan fijados en los archivos revisados. GitHub muestra main sin protección de rama; no se cambió.

Detalle y límites en [Auditoría Android Play](AUDITORIA_ANDROID_PLAY_INTERNAL.md). Esta verificación no ejecutó Actions ni distribución y no modifica la Constitución, que sigue pendiente de ratificación.


### CI automático del PR documental #5 — estado observado
La apertura del PR #5 activó automáticamente [run 43332604438](https://github.com/rutitasrutitas-eng/Rutitas_App/actions/runs/43332604438) para SHA 7ff6c63125a59c904f1c6fc88fde6ea0dc9ed6e5: SDD/YAML/Gitleaks y detección de Gradle **success**; build Android **skipped** por ausencia de wrapper en main. El run no ejecutó distribución. Este run corresponde al SHA indicado, no se presenta como evidencia de ejecución de un workflow de Play.


### Protecciones administrativas verificadas — 2026-11-12

- `main` está bajo el ruleset activo `Rutitas main: PR review y protección`: PR obligatorio, 1 aprobación, invalidación de revisiones obsoletas, aprobación de alguien distinto del último push, conversaciones resueltas, force-push y eliminación bloqueados, sin bypass.
- Status checks aún no obligatorios: `main` presenta `sdd-and-security`, `detect-project`, `android-build` (condicional), mientras el PR #4 reporta jobs con otros nombres. Unificar y probar antes de requerirlos.
- `android-release`: reviewer `DxRxXgSo`, no self-review, no bypass administrativo, solo `main` y cero tags; sin secretos ni variables. `android-play-internal` permanece intacto.
- PR #4 y #5 siguen abiertos y sin fusionar. No se ejecutaron flujos de publicación ni se consultaron secretos.
- Actualización y evidencia: [reporte de seguridad](AUDITORIA_ANDROID_PLAY_INTERNAL.md); run documental #5 [43333140707](https://github.com/rutitasrutitas-eng/Rutitas_App/actions/runs/43333140707): SDD/YAML/Gitleaks y detección Gradle success; build Android skipped.

### Vigencia de la auditoría del PR #5 — 2026-12-09

Las secciones del 2026-11-12 se conservan como registro histórico. Desde entonces el PR #4 se fusionó en `main` (`bcedcd2`), y la rama `feature/android-071-integracion-dara` fija por SHA las acciones de CI y CD (`73f7d90`, `a27c7fe`) y adjunta un SBOM CycloneDX al artefacto Release. Las protecciones de entornos y ramas en GitHub no se volvieron a verificar (NOT_RUN). Estado vigente: [vigencia del informe](AUDITORIA_ANDROID_PLAY_INTERNAL.md#vigencia-de-este-informe--2026-12-09) y [seguridad DevSecOps](SEGURIDAD_DEVSECOPS.md).
