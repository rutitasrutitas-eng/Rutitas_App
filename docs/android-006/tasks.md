# ANDROID-006 — Consolidación labInt05

**Fecha:** 2026-12-07
**Base:** `61b46e1036ebe8d2f199d2b80caf894a3fee131b`
**Gobernanza:** experimento local autorizado por coordinación; Gate SDD-1 sigue `NOT_APPROVED`.

| Tarea | Estado | Evidencia / límite |
|---|---|---|
| T-01 Cotejar modelos, Room, repositorios, ViewModels, pantallas y almacenamiento cifrado de Ame | Completada | `ANDROID006_Consolidacion_Compatibilidad.md`; determina incompatibilidades y reutilización posible. |
| T-02 Reutilizar clientes y canonicalización C08 existentes | Completada | Prueba de flujo de tres actores usa `RecurringDriverLabClient`, `BookingLabClient`, `RecurringReadLabClient` y emisión/fingerprint C08 existentes; sin segunda implementación de API. |
| T-03 Centralizar el host/API recurrente y bloquear mutaciones conectadas del conductor por defecto | Completada | `RECURRING_HOST_BASE_URL`, `RECURRING_BASE_URL`, `DRIVER_WRITES_ENABLED=false`; guardas UI y handlers; regresión `RecurringPortConfigurationTest`. |
| T-04 Prueba sintética conductor + dos pasajeros | Completada localmente | `RecurringThreeActorLabScenarioTest` contra MockWebServer únicamente. No demuestra comportamiento del host real. |
| T-05 Revisar sesión, identidad, respuestas tardías, retry, redirect y recuperación | Completada como análisis; límites pendientes | Tabla en `ANDROID006_Consolidacion_Compatibilidad.md`. No habilita mutaciones ni recuperación persistente. |
| T-06 Verificar configuración 8085/8086/8087 | Parcial | `labInt05`: Backend 8085 y recurrencia 8086. `labMapsQa`: Backend/origen QA 8087 y recurrencia 8086. El servicio Maps independiente y su contrato siguen NOT_VERIFIED. |
| T-07 Preparar CI mínimo labInt05 y comprobar costo | Preparada, no activada | `.github/workflows/labint05-check.yml`, manual, sin APK, artefactos ni caché persistente. No push ni run remoto. |
| T-08 Pruebas JUnit, lint, build, verificación estática y diff | Completada localmente; resultado anterior histórico | El resultado 124/124 está supersedido por QA-001; ver T-09–T-12 y `QA001_Consolidacion_06723_06734.md`. |
| T-09 Integrar checkpoint y registros QA-001 sin importar respaldos/logs/temporales | Completada | Snapshot ANDROID-067.23 y patch/registros posteriores contrastados; ZIP CRC/SHA verificados. No se importaron `.git`, `.bak`, logs ni temporales. 100/100 checkpoint y 104/104 posterior se mantienen como evidencia histórica separada. |
| T-10 Aislar sesión/account y descartar respuestas tardías | Completada localmente | `BackendSessionState` usa generación por login/restore; actualización de perfil conserva identidad. GET/PATCH rechazan resultado tardío ante cambio de token/generación; interceptor recurrente rechaza bindings obsoletos antes del envío. Pruebas unitarias focales PASS. |
| T-11 Conciliar Gradle, puertos y test source sets | Completada parcialmente | Aliases de recurrencia, 8085/8086 en labInt05 y 8087/8086 en labMapsQa; suites exclusivas se mueven a `src/testLabInt05`. El servicio real de Maps en 8087 queda por confirmar. |
| T-12 Regresión posterior al checkpoint | Completada localmente | Código validado y merge local `117665c4a330e91fc24eae15bc25fb8b9dd0e4a8`: LabInt05 146/146; LabMapsQa 134/134; lint, assemble de ambas variantes, compileDebugAndroidTestKotlin y 23 pruebas instrumentadas focales PASS. CI remoto/host NOT_RUN. |
| T-13 Lint de configuración de red LabMapsQa | Completada | Requisito SEC-REC-05: `testing_network_security_config.xml` declara `includeSubdomains="false"`; `:app:lintLabMapsQa` terminó SUCCESS. La excepción de tráfico claro sigue limitada al host local del emulador; no se aplica a Release. |
| T-14 Extender el almacén cifrado existente a intenciones C08 recurrentes | Completada localmente | Reutiliza `BackendBookingIntentStore` AES-GCM/Android Keystore; añade identidad, entorno, intentId, operación, recurso nullable, fingerprint y estados inciertos. No crea un segundo almacén, no emite credenciales, no reemite automáticamente ni simula reconciliación. Prueba instrumentada de persistencia/cuenta/ambiente/estados PASS. |
| T-15 Preparar las seis consultas recurrentes con guardas de sesión y transporte | Completada localmente; host bloqueado | MockWebServer cubre las seis rutas GET, sesión/token, expiración, cambio de cuenta, respuesta tardía, rango de fechas, gate cerrado y no redirección. La DI conserva `CandidateRecurringReadAccess=false`. Listado propio y esquema/minimización de los payloads siguen sin contrato confirmado; no se ejecutó tráfico conectado. |
| T-16 Separar puertos y cliente Maps Mock | Completada en configuración de laboratorio | Backend 8085, recurrencia 8086 y Maps Mock 8087; `MapsMockApiService` usa origen independiente. `labMapsQa` mantiene Backend 8085 y recurrencia 8086. No se acredita que exista un servicio Maps en 8087. Driver writes permanecen `false`. |
| T-17 Regresión de cierre, artefacto y escaneo | Completada localmente | Reportes: labInt05 153/153, labMapsQa 141/141, instrumentadas debug 135/135; lint/build/verificación estática PASS, detalles en `ANDROID006_Cierre_Funcional_2026-12-07.md`. APK local debug verificado. Gitleaks: historial y archivos cambiados limpios; análisis completo conserva un falso positivo confirmado sobre un SHA-256 de fixture. CI remoto/host real NOT_RUN. |
| T-18 Adaptación de lecturas al contrato `0.3.0-candidate.reads.1` | Parcial | Backend `3bd4f1375c7073ab6fc4bb0786e7a4c59d355511`: scope `visible`/`mine` y máximo 30 fechas inclusivas. Test focal 7/7 PASS; gate de red cerrado. Faltan paginación, DTO completos y adaptación de las seis consultas a las pantallas ordinarias. |

## Criterios de salida

- No se realizan mutaciones conectadas del conductor antes de conformidad específica de Backend y Seguridad.
- No se altera la historia ni se reescriben los commits previos.
- No se publica APK, artefactos ni cambio remoto desde esta tarea.
- La prueba sintética no se presenta como prueba de Backend desplegado.
- La integración productiva sigue bloqueada por Gate SDD-1 y la confirmación pendiente del contrato/servicio Maps Mock `8087`.
- La comprobación YAML automática del workflow, GitHub Actions remoto y coste efectivo de una ejecución no se probaron remotamente; el repositorio público y política oficial de runners estándar indican ejecución gratuita, y el workflow no persiste artefactos/cache. La CI preparada permanece sin activar.
