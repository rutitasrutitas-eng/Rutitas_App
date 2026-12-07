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
| Sesión y C08 | `BackendAuthRepository`, `BackendSessionState`, `BackendAuthInterceptor`, `BackendUnauthorizedInterceptor` | El flujo principal tiene token cifrado y estado de usuario en memoria. El lab usa actores locales sintéticos independientes y no es una sesión de Backend real. | La variante continúa con credencial efímera en memoria. No copiar token real ni convertir el flujo sintético a autenticación productiva. La UI bloquea las mutaciones conectadas del conductor (`DRIVER_WRITES_ENABLED=false`). |
| Token y recuperación | `SecureTokenStore` | **Compatible solo con token de Backend.** Usa Android Keystore AES-GCM, vencimiento y `clearIfMatches`; no almacena la intención/clave C08 ni permite recuperar un resultado incierto tras reiniciar. | No duplicar almacenes cifrados. Recuperación persistente de comandos C08 queda pendiente de especificación aprobada: ciclo de vida, cifrado, retención, account binding y reconciliación server-side. |
| Canonicalización y emisión | `C08Fingerprint`, `C08IssuerClient`; `BookingLabClient` | **Compatible y reutilizado.** Publicación, edición, programación y booking usan la misma canonicalización/emisión C08; la lectura no inventa una segunda capa de idempotencia. | Se conserva el cuerpo inmutable y el mismo `Ready` para recuperación explícita en memoria; sin retry automático ni redirect. |

### Seguridad de sesión y transporte

| Control | Evidencia disponible | Estado y límite |
|---|---|---|
| Cambio de cuenta / 401 tardío en Backend | `BackendAuthRepository.loginAttemptId`, `SecureTokenStore.clearIfMatches`, `BackendUnauthorizedInterceptor`; pruebas `BackendConcurrentLoginTest`, `BackendSessionFailureTest`, `BackendSessionRestoreTest` | El diseño de Ame evita que un login reemplazado o un 401 de token viejo borre la sesión nueva. Es código existente; estas instrumentadas no se repitieron en esta tarea. |
| Sesión de laboratorio | Token actor-a en memoria; `Ready` del cliente ligado por identidad a su instancia | No hay conmutador de cuenta ni persistencia. Al cerrar Activity se descartan las referencias. El lab no se integra con `BackendSessionState` ni `SecureTokenStore`. |
| Respuesta tardía | Las llamadas de UI ocurren en `lifecycleScope`; el cliente tiene timeout de 10 s | No existe mecanismo de cambio de cuenta en esta pantalla. Las escrituras del conductor ahora están deshabilitadas a nivel de BuildConfig y en handlers. El manejo de respuesta tardía ante una futura sesión intercambiable requiere prueba dedicada antes de habilitar mutaciones. |
| Recuperación tras desconexión | Pruebas MockWebServer de `Unknown` y reuso del mismo handle/cuerpo | Solo recuperación manual durante la vida del proceso. Recuperación tras cierre/reinicio está **NO IMPLEMENTADA** y no se propone persistir secretos C08 sin una política aprobada. |
| Reintentos y redirecciones | OkHttp `retryOnConnectionFailure(false)`, redirects HTTP(S) apagados, cuerpo one-shot; pruebas de driver y booking | PASS en pruebas locales aisladas. No prueba el comportamiento del servidor real. |
| Datos de reservas en conductor | `LabDriverBooking` solo conserva ID de reserva/viaje, asientos, estado y timestamps; rechaza PII en filas canceladas | MockWebServer verifica minimización; no acredita proyección del Backend desplegado. |

## Puertos de laboratorio

| Servicio | Puerto ratificado | Configuración observada | Resultado |
|---|---:|---|---|
| Backend principal | 8085 | `BuildConfig.BACKEND_BASE_URL` en `labInt05` | **PASS** |
| API y sesión de recurrencia | 8086 | `BuildConfig.RECURRING_HOST_BASE_URL` centraliza el host; `RECURRING_BASE_URL` se deriva de él y ambas pantallas lo reutilizan para API y `/lab/session` | **PASS**; regresión de BuildConfig añadida |
| Maps Mock independiente | 8087 | No existe una URL 8087 ni cliente independiente. `BackendMapsMockViewModel` → `MapsMockRepository` → `BackendApiService`, cuyo Retrofit usa `BACKEND_BASE_URL` 8085. El `BASE_URL` heredado es 8080 y corresponde a `ApiService`, no al cliente de Maps Mock. | **DISCREPANCIA ABIERTA.** No cambiada porque redirigir Maps a otro host alteraría el contrato y autenticación implementados por Ame. Mark/Ame deben confirmar si Maps Mock es endpoint de Backend:8085 o servicio separado:8087. |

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

## Resultado de la consolidación local — 2026-12-07

- Comando final: `:app:testLabInt05UnitTest :app:lintLabInt05 :app:assembleLabInt05` con `ANDROID_HOME` y `ANDROID_SDK_ROOT` apuntando solo a la instalación existente en esta sesión. El primer intento terminó antes de ejecutar Gradle por SDK no configurado en este clon; la repetición con SDK existente sí completó.
- JUnit `testLabInt05UnitTest`: **124/124 PASS**, 0 fallidas, 0 errores, 0 omitidas en 20 suites. Se conservan los 122 casos previos más dos regresiones de esta consolidación, incluida la secuencia de tres actores.
- `lintLabInt05`: **PASS**, 0 errores y 83 advertencias del conjunto de la app; no se silenciaron. El build produjo los reportes locales en `android/app/build/reports/` (ignorados por Git).
- `assembleLabInt05`: **PASS**; artefacto local no incluido en Git ni subido.
- `python scripts/verify_project.py`: PASS. `git diff --check`: PASS. `git diff --cached --check`: PASS.
- El workflow nuevo fue revisado manualmente: `workflow_dispatch`, runner hospedado estándar, sin `assemble`, caché persistente o `upload-artifact`. `actionlint` y parser YAML no están instalados localmente; no se declara validación sintáctica automatizada ni CI remoto. No se activó el workflow.
- Se centralizó también el endpoint sintético `/lab/session` con la misma base de recurrencia, evitando que ambas pantallas mantengan un puerto literal independiente.
- No se modificó la configuración de Maps Mock para forzar `8087`: la app existente lo envía por `BackendApiService` al Backend en `8085`. La discrepancia requiere decisión de Mark/Ame.
- Estado final: componentes probados **localmente contra MockWebServer**; host recurrente **NOT_RUN**; mutaciones conectadas del conductor bloqueadas (`DRIVER_WRITES_ENABLED=false`); CI remoto **NOT_RUN**; Gate SDD-1 **NOT_APPROVED**.
