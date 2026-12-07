# ANDROID-006 — Consolidación experimental de recurrencia

**Fecha:** 2026-12-07
**Base:** `61b46e1036ebe8d2f199d2b80caf894a3fee131b`
**Alcance autorizado:** análisis de compatibilidad, correcciones aisladas en `labInt05`, prueba sintética local de tres actores y preparación de CI de prueba.
**Gobernanza:** Gate SDD-1 sigue `NOT_APPROVED`; este documento no ratifica contratos, no habilita uso productivo ni autoriza operaciones conectadas nuevas del conductor.

## Matriz de compatibilidad con componentes de Ame

| Componente recurrente | Componente de Ame observado | Compatibilidad | Resolución segura / pendiente |
|---|---|---|---|
| `LabPublication`, `LabTrip`, `LabBooking`; `LabOwnedPublication`, `LabDriverBooking` | `model.Route`, `model.Booking`, `model.RideRequest` | **No hay mapeo directo.** El cliente recurrente usa IDs `String`, versiones explícitas, `TripInstance`, precios en unidad menor y timestamps UTC. Los modelos de pantalla DEMO usan IDs `Long`, estados locales y campos combinados de ruta/reserva. | Mantener DTO de red tipados en la capa experimental. No convertir a `Long` ni reutilizar entidades locales como fuente autoritativa. Requiere decisión de mapping e identificadores antes de integración productiva. |
| Publicación/edición/salida C08 | `DriverRepository`, `BookingRepository` y Room `RouteEntity`/`BookingEntity` | **Incompatibilidad semántica.** Repositorios locales usan Room y `SessionManager`; las tablas no expresan una salida recurrente remota independiente de la publicación. `RouteEntity.days` es texto y `BookingEntity.routeId` es `Long`. | No escribir en Room ni llamar métodos DEMO desde `labInt05`. La disponibilidad y persistencia conectada siguen siendo del Backend. Migraciones y reconciliación permanecen pendientes. |
| Lecturas de publicaciones/viajes | `BackendRoutesRepository`, `BackendApiService`, `BackendRoutesViewModel` | **Parcial.** El ViewModel/repositorio existentes consumen rutas generales del Backend; no modelan programación recurrente, consultas owner, detalle de publicación ni reservas por trip. | Reutilizar `RecurringReadLabClient` para las rutas candidatas ya probadas. No duplicar `BackendRoutesViewModel` ni presentar `RouteDto` como `TripInstance`. |
| Panel y reservaciones del conductor | `DriverViewModel`, `DriverPanelScreens.kt`, `AppNavHost` | **No intercambiables.** Las pantallas existentes reflejan estado local DEMO y operaciones de `DriverRepository`; no son una UI recurrente remota. | Conservar `RecurringDriverLabActivity` como pantalla experimental aislada en manifest/source set `labInt05`. No insertar en navegación principal ni rehacer las pantallas de Ame. |
| Sesión y C08 | `BackendAuthRepository`, `BackendSessionState`, `BackendAuthInterceptor`, `BackendUnauthorizedInterceptor` | El flujo principal conserva token cifrado y estado de usuario en memoria; el lab usa actores sintéticos y no es sesión real. La actualización QA-001 incorpora generación de sesión y binding token/cuenta para las solicitudes recurrentes autenticadas. | La sesión sintética permanece separada. No copiar token real ni convertirla en autenticación productiva. La UI y el cliente bloquean mutaciones conectadas del conductor (`DRIVER_WRITES_ENABLED=false`). |
| Token y recuperación | `SecureTokenStore` | **Compatible solo con token de Backend.** Usa Android Keystore AES-GCM, vencimiento y `clearIfMatches`; no almacena la intención/clave C08 ni permite recuperar un resultado incierto tras reiniciar. | No duplicar almacenes cifrados. Recuperación persistente de comandos C08 queda pendiente de especificación aprobada: ciclo de vida, cifrado, retención, account binding y reconciliación server-side. |
| Canonicalización y emisión | `C08Fingerprint`, `C08IssuerClient`; `BookingLabClient` | **Compatible y reutilizado.** Publicación, edición, programación y booking usan la misma canonicalización/emisión C08; la lectura no inventa una segunda capa de idempotencia. | Se conserva el cuerpo inmutable y el mismo `Ready` para recuperación explícita en memoria; sin retry automático ni redirect. |

### Seguridad de sesión y transporte

| Control | Evidencia disponible | Estado y límite |
|---|---|---|
| Cambio de cuenta / 401 tardío en Backend | `BackendAuthRepository.loginAttemptId`, `SecureTokenStore.clearIfMatches`, `BackendUnauthorizedInterceptor`, `BackendSessionState.beginSession`; pruebas `BackendConcurrentLoginTest`, `BackendSessionFailureTest`, `BackendSessionRestoreTest`, `BackendSessionStateTest` | Login/restore incrementa generación; token viejo no invalida sesión nueva. Las instrumentadas focales fueron repetidas localmente; no son CI remota. |
| Sesión de laboratorio | Token actor-a en memoria; `Ready` del cliente ligado por identidad a su instancia | No hay conmutador de cuenta ni persistencia. Al cerrar Activity se descartan las referencias. El lab no se integra con `BackendSessionState` ni `SecureTokenStore`. |
| Respuesta tardía | `BackendProfileRepository` captura revisión/token para GET/PATCH y solo aplica resultado si la misma sesión sigue vigente; `BackendRecurringSessionInterceptor` bloquea bindings obsoletos antes del envío. `BackendProfileRepositorySessionTest` y `BackendRecurringSessionInterceptorTest`. | PASS local sintético. La UI del conductor aún no admite cambio de cuenta y las escrituras permanecen deshabilitadas. No acredita servidor real. |
| Recuperación tras desconexión | Pruebas MockWebServer de `Unknown` y reuso del mismo handle/cuerpo | Solo recuperación manual durante la vida del proceso. Recuperación tras cierre/reinicio está **NO IMPLEMENTADA** y no se propone persistir secretos C08 sin una política aprobada. |
| Reintentos y redirecciones | OkHttp `retryOnConnectionFailure(false)`, redirects HTTP(S) apagados, cuerpo one-shot; pruebas de driver y booking | PASS en pruebas locales aisladas. No prueba el comportamiento del servidor real. |
| Datos de reservas en conductor | `LabDriverBooking` solo conserva ID de reserva/viaje, asientos, estado y timestamps; rechaza PII en filas canceladas | MockWebServer verifica minimización; no acredita proyección del Backend desplegado. |

## Puertos de laboratorio

| Servicio | Puerto ratificado | Configuración observada | Resultado |
|---|---:|---|---|
| Backend principal | 8085 | `BuildConfig.BACKEND_BASE_URL` en `labInt05` | **PASS** |
| API y sesión de recurrencia | 8086 | `BuildConfig.RECURRING_HOST_BASE_URL` centraliza el host; `RECURRING_BASE_URL` se deriva de él y ambas pantallas lo reutilizan para API y `/lab/session` | **PASS**; regresión de BuildConfig añadida |
| Maps Mock en la variante QA | 8087 | `labMapsQa` apunta `BACKEND_BASE_URL` a `10.0.2.2:8087`; la variante hereda recurrencia `8086`. `MapsMockRepository` sigue utilizando la abstracción de API existente, no se agregó un cliente de Maps separado. | **Configuración por variante PASS; contrato/servicio NOT_VERIFIED.** No prueba que exista un servicio Maps en 8087. Mark/Ame deben confirmar si es un Backend alterno/mock o un servicio independiente. |

## Prueba reproducible con conductor y dos pasajeros sintéticos

Se agregó `RecurringThreeActorLabScenarioTest`, ejecutada solo contra MockWebServer local. Prepara publicación de conductor, crea una salida `SCHEDULED`, reserva con dos instancias de pasajero/token sintético, verifica el listado independiente de cada pasajero, capacidad restante y proyección de reservas visible al conductor. Comprueba los tres headers de autorización y que los nombres sintéticos no quedan en el modelo mostrado al conductor.

Comando reproducible desde `android/`:

```powershell
./gradlew --no-daemon :app:testLabInt05UnitTest --tests "mx.edu.uttt.rutitas.recurring.RecurringThreeActorLabScenarioTest"
```

La prueba es una simulación HTTP reproducible, no una mutación contra el host recurrente. **Host real: NOT_RUN.** No ejecutar nuevas escrituras conectadas del conductor hasta que Backend y Seguridad entreguen conformidad específica; el flag `DRIVER_WRITES_ENABLED` permanece `false`.

## CI experimental y costo

Se preparó `.github/workflows/labint05-check.yml`, manual (`workflow_dispatch`) y sin `assemble`, `upload-artifact`, caché de Gradle ni publicación de APK. Ejecuta solo `testLabInt05UnitTest` y `lintLabInt05` en runner estándar `ubuntu-latest`; su espacio efímero desaparece al finalizar.

El repositorio oficial está marcado **Public**. GitHub indica que los runners estándar hospedados por GitHub son gratuitos e ilimitados para repositorios públicos ([runner y uso](https://docs.github.com/en/actions/how-tos/write-workflows/choose-where-workflows-run/choose-the-runner-for-a-job), [facturación](https://docs.github.com/en/actions/concepts/billing-and-usage)). Este workflow no persiste artefactos o cachés. **No se activó ni publicó**: se conserva local para revisión; el workflow general existente sigue generando artefactos cuando se disparan sus eventos, por lo que no se lanzó un push que también los genere.

## Resultado de esta continuación

- Base preservada: commits `f95497b9ce52722c719ded6dbf18c8cdd3790ea6` y `61b46e1036ebe8d2f199d2b80caf894a3fee131b`.
- Código ajustado: recurrencia lee su URL desde BuildConfig; mutaciones de conductor cerradas por defecto.
- Pruebas nuevas: regresión de puertos/gate de escritura y flujo de tres actores en MockWebServer.
- No se conectó al host recurrente ni se ejecutaron mutaciones conectadas.
- No push, PR, merge, despliegue ni costo remoto.
- Requiere conformidad de Backend y Seguridad para reabrir mutaciones, decisión Ame/Mark sobre Maps Mock `8087`, y política SDD aprobada antes de integrar a componentes productivos.

## Resultado previo a QA-001 — 2026-12-07 (histórico)

- Comando final: `:app:testLabInt05UnitTest :app:lintLabInt05 :app:assembleLabInt05` con `ANDROID_HOME` y `ANDROID_SDK_ROOT` apuntando solo a la instalación existente en esta sesión. El primer intento terminó antes de ejecutar Gradle por SDK no configurado en este clon; la repetición con SDK existente sí completó.
- JUnit `testLabInt05UnitTest`: **124/124 PASS**, 0 fallidas, 0 errores, 0 omitidas en 20 suites. Se conservan los 122 casos previos más dos regresiones de esta consolidación, incluida la secuencia de tres actores.
- `lintLabInt05`: **PASS**, 0 errores y 83 advertencias del conjunto de la app; no se silenciaron. El build produjo los reportes locales en `android/app/build/reports/` (ignorados por Git).
- `assembleLabInt05`: **PASS**; artefacto local no incluido en Git ni subido.
- `python scripts/verify_project.py`: PASS. `git diff --check`: PASS. `git diff --cached --check`: PASS.
- El workflow nuevo fue revisado manualmente: `workflow_dispatch`, runner hospedado estándar, sin `assemble`, caché persistente o `upload-artifact`. `actionlint` y parser YAML no están instalados localmente; no se declara validación sintáctica automatizada ni CI remoto. No se activó el workflow.
- Se centralizó también el endpoint sintético `/lab/session` con la misma base de recurrencia, evitando que ambas pantallas mantengan un puerto literal independiente.
- No se modificó la configuración de Maps Mock para forzar `8087`: la app existente lo envía por `BackendApiService` al Backend en `8085`. La discrepancia requiere decisión de Mark/Ame.
- Estado final: componentes probados **localmente contra MockWebServer**; host recurrente **NOT_RUN**; mutaciones conectadas del conductor bloqueadas (`DRIVER_WRITES_ENABLED=false`); CI remoto **NOT_RUN**; Gate SDD-1 **NOT_APPROVED**.

## Actualización con evidencia QA-001 ANDROID-067.23–.34 — 2026-12-07

La matriz de compatibilidad, el manejo del checkpoint y los resultados actualizados se detallan en [`QA001_Consolidacion_06723_06734.md`](QA001_Consolidacion_06723_06734.md). Esa evidencia **supersede** los recuentos locales anteriores de 124/124 y la descripción previa que indicaba que no existía configuración 8087; ambas se conservan arriba como registro histórico.

- Se separa sesión nueva (`beginSession`, incrementa generación) de actualización de perfil (`setUser`, misma identidad); repositorio de perfil y `BackendRecurringSessionInterceptor` impiden aplicar o enviar respuestas/solicitudes ligadas a una sesión obsoleta.
- Se conserva `BackendBookingIntentStore` de Ame como único almacén cifrado para el flujo regular compatible; no se duplica ni se extiende a C08 porque el contrato está restringido a `CREATE_BOOKING` y falta endpoint de reconciliación. Intenciones C08 recurrentes siguen efímeras en memoria.
- `labInt05` asigna Backend `8085` y recurrencia/sesión `8086`; `labMapsQa` configura Backend/origen de mapas `8087` mientras recurrencia permanece en `8086`. Esto no acredita un servicio real ni la existencia de un cliente Maps independiente.
- Resultado local repetido: `testLabInt05UnitTest` **146/146** y `testLabMapsQaUnitTest` **134/134**, ambos sin fallos/errores/omitidas. Lint, ambos ensamblados de variante y compilación de AndroidTest: PASS. Pruebas instrumentadas focales: 23 finalizadas. El host real y CI remoto no se ejecutaron.
- Registro sintético solo en `labInt05`; `labMapsQa` mantiene `ALLOW_SYNTHETIC_REGISTRATION=false`. Driver writes siguen deshabilitadas. Gate SDD-1 permanece NO APROBADO.

## Actualización de cierre funcional — 2026-12-07

Esta actualización supersede los estados anteriores de C08, Maps y conteos que se muestran arriba como historia.

| Área | Estado consolidado | Pendiente concreto |
|---|---|---|
| Paquetes de Ame | Cotejados por hash, CRC, manifiesto, rutas y contenido. Se preservaron las interfaces Compose, ViewModels y el almacén cifrado existentes; se evitaron copias indiscriminadas. | El paquete ZIP no aporta historial Git para afirmar un merge-base/merge de tres vías; solo se acredita el cotejo de archivos/manifiesto. Se excluyeron respaldos `.bak` y fuentes no manifestadas. |
| C08 | Reutiliza `C08Intent`, `C08Fingerprint`, canonicalización y clientes existentes. El `BackendBookingIntentStore` AES-GCM/Keystore de Ame se amplió en el mismo almacén para identidad, ambiente, `intentId`, operación, recurso nullable, fingerprint y estados `PREPARED`, `ISSUANCE_UNKNOWN`, `CREDENTIALED`, `SUBMISSION_UNKNOWN`. | Sin endpoint de reconciliación aprobado; no se reemiten claves automáticamente ni se ejecutan mutaciones conectadas. Retención y reconciliación esperan a Ame/Mark/Seguridad. |
| Consultas recurrentes | Se prepararon seis GET con Authorization y `BackendSessionBinding`: publicaciones, detalle de publicación, viajes de publicación, detalle de viaje, `/bookings/me` y reservas de viaje. Se valida sesión antes/después, cuenta/token vigentes y respuesta tardía. | Hilt fija `CandidateRecurringReadAccess=false`. Host sin consultar. `/published-routes` no acredita “mis publicaciones”; esquemas de respuestas y minimización aún requieren ratificación. |
| Puertos y Maps | Backend 8085, recurrencia 8086 y `MapsMockApiService` aislado en 8087; `labMapsQa` mantiene Backend 8085. | 8087 es una configuración de Maps Mock, no evidencia de servidor Maps desplegado ni integración de Google Maps real. |
| DEMO/Mock | El modo por defecto conserva `DEMO_MODE=true`, seed de Room, cuentas/datos demo y flujos locales de rutas, reservas, solicitudes, reseñas y conducción. El push simulado y los mapas/mock de laboratorio no son proveedores reales. | No se sustituyeron flujos ordinarios sin contrato/servicio normal aprobado. Android no se debe presentar como MVP conectado. |

Ver la matriz final, pruebas, APK y bloqueos en [`ANDROID006_Cierre_Funcional_2026-12-07.md`](ANDROID006_Cierre_Funcional_2026-12-07.md).
