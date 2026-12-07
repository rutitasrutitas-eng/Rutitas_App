# QA-001 — Consolidación de evidencia ANDROID-067.23 a 067.34

**Fecha de revisión:** 2026-12-07
**Alcance:** consolidación local experimental de Android; no es aprobación de SDD-1, contrato productivo ni operación conectada.
**Rama:** `codex/android-0631-consolidation`
**Snapshot base:** `eacbd9de5f6c3c89f73a01e87c19a087140812b7`
**Base común:** `4a4134cabfbb71f28d6306acdc0fa1b57a33231c`
**Commit local de integración y código validado:** `117665c4a330e91fc24eae15bc25fb8b9dd0e4a8` (merge local con padres snapshot y C08).
**C08 preservado:** `90474cd06e183fef534cb6c89ea4380dee31b55f` (incluye los commits `f95497b9ce52722c719ded6dbf18c8cdd3790ea6` y `61b46e1036ebe8d2f199d2b80caf894a3fee131b`).

## Procedencia y manejo del paquete

- Archivo `Rutitas_QA001_Evidencias.zip`: SHA-256 `06e4759d03cd665aa1060eef2493bf248cbd65ab9d3c1deb8c5d43fb426e0079`; archivo ZIP leído y comprobado con CRC.
- El checkpoint ANDROID-067.23 indica `100/100` pruebas. Es un resultado del checkpoint, no del código final ni de los registros posteriores.
- Los registros posteriores incluyen un informe de `104/104`; se conserva como evidencia histórica separada. No se atribuye ese recuento al checkpoint.
- Se usaron el checkpoint, el patch rastreado y los registros .23–.34 para contrastar cambios. No se copiaron al repositorio `.git`, archivos `.bak`, logs, respaldos, APKs ni temporales del paquete.
- El trabajo anterior reconstruyó la instantánea de código ANDROID0631 desde el ZIP de revisión; el archivo no aportó objetos de Git originales de Ame. El commit local de reconstrucción no debe interpretarse como autoría/historial original de Ame.

## Compatibilidad y resolución aplicada

| Área | Estado consolidado | Límites / siguiente dependencia |
|---|---|---|
| Canonicalización y clientes C08 | Se conserva el fingerprint C08 y los clientes ya probados de publicación, lectura y booking; el escenario de tres actores los reutiliza. No se creó otra implementación HTTP recurrente. | Pruebas contra MockWebServer; host real no consultado. Mutaciones conectadas del conductor siguen bloqueadas. |
| Modelos, Compose y ViewModels de Ame | Se conservaron las pantallas, navegación, ViewModels y modelos locales. Los DTO recurrentes no se fuerzan a los IDs `Long`/tablas Room del modelo DEMO. | Falta mapping contractual aprobado para IDs remotos y entidades locales; no se modificaron migraciones Room. |
| `BackendBookingIntentStore` | Se conserva el único almacén AES-GCM/Android Keystore de Ame, utilizado por `BackendBookingRepository`; no se añadió otro almacén cifrado. | Su contrato actual valida `CREATE_BOOKING` del flujo Backend regular. El comando C08 recurrente permanece efímero en memoria: extender el formato, estados y reconciliación sin contrato de Ame/Backend sería inseguro. No existe endpoint de reconciliación aprobado; recuperación C08 tras reinicio queda bloqueada. |
| Clientes HTTP | Se mantienen las dependencias OkHttp/Retrofit del proyecto y `MockWebServer` 4.12.0 ya presente en pruebas. C08 conserva retry de conexión y redirects apagados; no se introdujeron nuevas dependencias ni llamadas de red en esta validación. | Compatibilidad comprobada localmente con MockWebServer, no con un host desplegado. |
| Sesión y cambio de cuenta | `BackendSessionState.beginSession` aumenta una generación por nueva sesión; `setUser` solo actualiza el perfil de la misma cuenta. Auth/login/restauración inicia generación. | No demuestra autorización del servidor ni habilita acciones de conductor. |
| Respuestas tardías | GET/PATCH de perfil captura generación y token y descarta la respuesta si cambió la sesión; el interceptor recurrente rechaza requests sin binding o con binding/token obsoleto antes del envío. Pruebas unitarias cubren el cambio de cuenta y la respuesta tardía. | No se simularon sesiones reales ni servidor externo. |
| Reintentos y redirecciones | Clientes C08 usan política sin retry automático y sin seguimiento de redirecciones; pruebas MockWebServer cubren las respuestas del cliente. | No acredita comportamiento de proxy/servidor desplegado. |
| Gradle y suites | Se añadieron aliases `RECURRING_BACKEND_BASE_URL` desde la misma configuración de recurrencia. Las suites exclusivas de `labInt05` viven bajo `src/testLabInt05`, evitando que se compilen en `labMapsQa`. No se añadieron dependencias de prueba innecesarias del diff de Ame. | Dependencias existentes de OkHttp/MockWebServer se conservaron; no se cambió el lockfile/dependencias. |
| Puertos | `labInt05`: Backend `8085`, recurrencia/sesión sintética `8086`. `labMapsQa`: origen `BACKEND_BASE_URL` `8087`, recurrencia permanece `8086`. El registro sintético queda deshabilitado en `labMapsQa`; las escrituras del conductor son `false`. | Son configuraciones por variante, no evidencia de tres servicios desplegados ni de que Maps Mock tenga un contrato separado en `8087`. Mark/Ame deben confirmar destino/arquitectura de Maps. No se envió tráfico a esos hosts. |

## Validaciones locales

| Comprobación | Resultado | Alcance |
|---|---|---|
| `:app:testLabInt05UnitTest` | **146/146 PASS**, 0 fallos, 0 errores, 0 omitidas, 25 suites | Incluye C08, conductor/tres actores sintéticos, puertos, generación de sesión y respuesta tardía. |
| `:app:testLabMapsQaUnitTest` | **134/134 PASS**, 0 fallos, 0 errores, 0 omitidas, 23 suites | La configuración `ALLOW_SYNTHETIC_REGISTRATION=false` evita habilitar registro sintético fuera de `labInt05`. |
| `:app:lintLabInt05` | **PASS**, 0 errores, 60 advertencias | Advertencias se conservaron visibles en el reporte Gradle. |
| `:app:assembleLabInt05` | **PASS** | Produce APK experimental debug local. No es APK de distribución. |
| `:app:assembleLabMapsQa` | **PASS** | Build local de variante; sin despliegue o consumo externo. |
| `:app:compileDebugAndroidTestKotlin` | **PASS** | Compilación de pruebas instrumentadas. |
| Pruebas instrumentadas focales | **23/23 finalizadas** | `BackendBookingIntentStoreTest`, sesión/concurrencia/login/logout/restore/401; emulador local. No es validación de API remota. |
| `scripts/verify_project.py` | **PASS** | `Verificación estática OK: estructura, API 36, permisos, HTTPS release y pruebas declaradas.` |
| `git diff --check`, `git diff --cached --check` | **PASS** | Git avisó de la conversión LF→CRLF en worktree; no encontró errores de whitespace. |
| Gitleaks | **NOT_RUN** | La herramienta no está instalada. El escaneo local de patrones de alta confianza sobre 51 archivos cambiados/nuevos no encontró coincidencias; esto no sustituye Gitleaks. No se importaron archivos de respaldo/log/temp ni datos del ZIP al repo. |

Una ejecución inicial de `testLabMapsQaUnitTest` falló en dos pruebas de aislamiento porque `ALLOW_SYNTHETIC_REGISTRATION` heredaba `true`. Se aisló el registro sintético a `labInt05` con `false` en `labMapsQa`; la corrida repetida terminó en **134/134 PASS**. Las expectativas no se debilitaron.

## Artefacto experimental

- APK: `android/app/build/outputs/apk/labInt05/app-labInt05.apk`.
- Firma: `apksigner verify` PASS mediante APK Signature Scheme v2; certificado Android Debug. No es la upload key ni está listo para Google Play.
- Tamaño: `20,553,232` bytes.
- SHA-256: `7CDFC6BE2D84613ACDD11CC210AFA98487A2FFF54DC98655C6B23F48808390E1`.
- `aapt dump badging`: `applicationId=mx.edu.uttt.rutitas.int05`, `versionCode=2`, `versionName=1.0.1-int05`, min SDK 26, target SDK 36.
- El APK y reportes Gradle son artefactos locales ignorados; no se agregan a Git.

## Pendientes y gates

- `BackendBookingIntentStore` no se amplía a C08 hasta que Ame y Seguridad aprueben el esquema/account binding/retención y exista un endpoint contractual de reconciliación. No reemitir automáticamente una intención incierta.
- Confirmación de Mark/Ame sobre si Maps Mock es Backend `8085` o servicio independiente `8087`; la variante `labMapsQa` solo configura el origen `8087`, no prueba el servicio.
- Driver writes: **BLOCKED**, `DRIVER_WRITES_ENABLED=false`; no se hicieron mutaciones conectadas.
- Host recurrente real, reconciliación, despliegue, CI remoto y distribución APK: **NOT_RUN / NO AUTORIZADOS**.
- Gate SDD-1: **NO APROBADO**. No se cambió Backend, `main`, Azure, Maps real, Firebase ni servicios remotos. Costo adicional: **$0 MXN**.
- El bundle Git de entrega previo permanece sin distribuir por el pendiente de autoría de metadatos. Este paquete QA no se incorporó al historial Git.

## Actualización funcional — paquete ANDROID 104 y consolidación local — 2026-12-07

La entrega más reciente se registra en [`ANDROID006_Cierre_Funcional_2026-12-07.md`](ANDROID006_Cierre_Funcional_2026-12-07.md). Los resultados 146/146 y 134/134 de QA-001 son históricos y no se reemplazan retroactivamente.

- ZIP de código: SHA-256 `46a9719f9c972b90d0528eb71248850153234aa34ee4b524aa3a8544468fb0f9`; 194 registros de manifiesto válidos. Se excluyeron 20 respaldos `.bak` y dos archivos de test no manifestados.
- ZIP de QA: SHA-256 `8433d51d12e21fdbfadf1cc912302630f77ed681ba625410fbdc9a263ec27e24`; 18 XML originales corresponden al corte 104/104, separado de la regresión nueva.
- Corte actual: labInt05 153/153, labMapsQa 141/141, Android instrumentado debug 135/135, cero fallos/errores/omitidas. `lintLabMapsQa` pasó tras declarar `includeSubdomains="false"` en la excepción local del emulador.
- Puertos separados 8085/8086/8087; cliente de Maps Mock independiente. Almacén cifrado de Ame ampliado a C08 sin duplicarlo. Las lecturas conectadas permanecen cerradas (`CandidateRecurringReadAccess=false`); no se consultó host ni se enviaron escrituras.
- Gitleaks 8.30.1 encontró cero hallazgos en historial y archivos cambiados. El árbol completo mantiene un falso positivo confirmado: regla `generic-api-key` sobre `CANDIDATE_KEY_SHA`, SHA-256 de fixture en prueba PUSH preexistente y sin cambios; no es credencial y no se ocultó.
- Se conservaron los commits `117665c4a330e91fc24eae15bc25fb8b9dd0e4a8` y `95cf7d9ce54711716a6b87dc036d0e81cde73513`; no hubo commit ni operación remota en este cierre.
