# Autorización experimental Android `labInt05` — conductor recurrente

**Fecha:** 2026-12-07
**Autoridad y alcance:** instrucción escrita de DaRa — Coordinación General y QA en esta conversación. Autoriza código, builds, pruebas y commits experimentales locales para los componentes enumerados aquí.
**Estado SDD:** el alcance de experimento está autorizado; Constitución móvil y Gate SDD-1 permanecen pendientes. Este anexo no ratifica OpenAPI v0.3, no permite escrituras productivas ni amplía el producto público.
**Fuentes de comportamiento:** candidato Backend `specs/017-backend-recurring-bookings-contract/openapi-recurring-v03-candidate.yaml` (PR #21, consultado localmente), cliente de lectura Android existente y esta autorización. Las rutas se consumen solo contra host de laboratorio loopback.

## Tareas, aceptación y trazabilidad

| ID | Requisito experimental | Operación candidata | Criterio verificable | Estado inicial |
|---|---|---|---|---|
| LAB-REC-DRIVER-01 | Crear/actualizar una publicación sintética propia con credencial C08 explícita | `createPublishedRouteCandidate`, `updatePublishedRouteCandidate` | Bytes idénticos para fingerprint/envío, C08 explícito, `PATCH` para edición, sin retry automático ni credenciales en UI/logs | Implementado; MockWebServer PASS; host NOT_RUN por gate contractual |
| LAB-REC-DRIVER-02 | Leer publicaciones propias | `listPublishedRoutesCandidate`, `getPublishedRouteCandidate` | GET paginado autenticado, detalles owner-only y error distinto de lista vacía | Implementado; MockWebServer PASS; host NOT_RUN |
| LAB-REC-DRIVER-03 | Programar una salida individual manualmente | `createTripInstanceCandidate`, modo `SCHEDULED` | Validar fecha/hora/zona y límites; una sola salida, sin expansión, `PREPARED` ni reemplazo | Implementado; MockWebServer PASS; host NOT_RUN por gate contractual |
| LAB-REC-DRIVER-04 | Consultar reservas de una salida propia | `listDriverTripBookingsCandidate` | GET autenticado; proyección local solo estado, asientos y fechas; nunca retener/mostrar identidad, nombre o punto | Implementado; MockWebServer PASS; host NOT_RUN |
| LAB-REC-DRIVER-05 | Pantalla experimental de conductor | Adaptador de los requisitos anteriores | Solo source set/manifest `labInt05`; código de sesión en memoria; APK compilado, instalado y pantalla abierta | Implementado; build y evidencia visual PASS; sesión host NOT_RUN |
| LAB-PUSH-REG-01 | Preservar bytes firmados de fixtures P1 en Windows | `PushP1VectorTest` | Checkout byte por byte igual al objeto Git; LF, sin CR/BOM; expectativas/blobs intactos | Corregido; blob/bytes y regresión PASS |

## Exclusiones y decisiones abiertas

- No invocar `cancelTripCandidate` (`POST /trips/{tripInstanceId}/cancel`) ni implementar cancelación integral en esta pantalla hasta ratificar límites, atomicidad y efectos sobre reservas.
- No existe una operación de reprogramación aprobada que convierta en atómico cancelar y crear; no automatizarla ni ocultar el fallo parcial posible.
- No persistir credenciales/intenciones C08 ni reemitirlas automáticamente ante resultado incierto; retención/replay/recuperación siguen sujetos a decisiones técnicas pendientes.
- No modificar Backend, Room, datos históricos #11/#12, Android `main`, producción, Firebase, Azure, Atlas ni servicios externos.
- Toda evidencia usa actores/ubicaciones sintéticos del host local. Sin cuentas, viajes o datos personales reales.

## Verificación requerida

JUnit/MockWebServer: solicitud, canonicalización e idempotencia de POST/PATCH, autenticación, códigos de error, lectura propia y reserva de conductor con privacidad mínima. Build/test de variante `labInt05`; regresión Android sin alterar vectores. HTTP al host solo con una sesión sintética local habilitada y dentro del gate contractual. `BLOCKED` y `NOT_RUN` se conservan cuando Windows App Control o un límite contractual lo impiden.

## Resultado de ejecución local — 2026-12-07

- **PUSH:** working tree inicial = 457 bytes por vector, con 15 CRLF además de 15 LF; los objetos Git originales son 442 bytes, 15 LF, 0 CR, sin BOM. Ambos archivos eran ASCII válido (subconjunto UTF-8). Se restauraron desde los objetos de `HEAD` sin editar expectativas ni blobs. Hashes Git verificados: `original-transcript.bin` `7235d2d0ae71e12fe468ed3cae662a52d4a3de42`; `transcript.bin` `d8850c67104406bfb7216651af278e870867ad98`. `.gitattributes` protege futuras conversiones con `-text -diff`. La suite confirma los vectores; **122/122 JUnit PASS**.
- **Conductor:** `:app:testLabInt05UnitTest` PASS (122, 0 fallidas, 0 omitidas), `:app:lintLabInt05` PASS (0 errores; 83 advertencias del conjunto de la app, incluidas comprobaciones de librerías obsoletas), `:app:assembleLabInt05` PASS. El APK `app-labInt05.apk` mide 20,173,460 bytes; SHA-256 `E201EF7A2688EFAC994C8749F417A57831B168DCE40B77F702ECC53769839491`. Instalación en `emulator-5554` PASS. La pantalla de conductor se abrió navegando desde Pasajero LAB.
- **Pruebas nuevas MockWebServer:** 9 escenarios PASS: creación C08, PATCH con `expectedVersion`, salida `SCHEDULED`, emisión incierta sin mutación/retry automático, recuperación explícita con el mismo handle/cuerpo, bloqueo de redirect, lectura de detalle propio, minimización de reservas y rechazo de datos personales en reservas canceladas, y validación de entradas antes de red.
- **Hallazgo corregido:** la primera prueba detectó que la edición estaba saliendo como POST; el contrato requiere PATCH. Se corrigió y se repitió la suite completa. También se migró el callback Back del demostrador y se precisó `includeSubdomains="false"` para el dominio loopback; el Lint final quedó sin errores.
- **Capturas locales sin sesión ni datos reales:** almacenadas fuera del repositorio en `Rutitas_QA/Evidencias/Recurring-Integration-2026-12-07-driver/`: `01-pasajero-lab.png` (SHA-256 `D773C4BB4DC92F8EFEED46E364EE742EDA0EC3C8EC5EEDA2FAD7BFD86300C175`) y `02-conductor-lab.png` (SHA-256 `D2339B58BFC60922E0FEDCDFCAA27A7BCD4AB01C8F7EC3098525DC9E4090308A`).
- **Host local:** no se inició sesión ni se enviaron GET o mutaciones desde la app; por tanto el flujo conductor–pasajero contra el host queda **NOT_RUN**. Las escrituras conectadas siguen deshabilitadas en el contrato candidato (`x-official-acceptance: NOT_RUN`, `x-gate-sdd-1: NOT_APPROVED`, decisión C08 pendiente; el documento declara que no hay escrituras conectadas hasta validar idempotencia). La autorización experimental permite el código y las pruebas aisladas, no aprobar ese gate. La pantalla requiere que coordinación introduzca el código sintético local directamente en el emulador para una futura lectura permitida; no se guardó ni capturó código/token.
- **Windows App Control:** las pruebas .NET continúan **BLOCKED** por `0x800711C7`, ya observado en la ejecución anterior. No se reintentó ni se eludió la política; el nombre de la política no estaba disponible en la evidencia consultada.
- **Remote CI / publicación:** no ejecutados. `ci.yml` compila `debug`, corre tests/debug y smoke en emulador, y almacena APK/resultados por 14 días; no compila `labInt05`. Los workflows `package-release.yml` y `play-internal.yml` son `workflow_dispatch` y están limitados a `main`. No hay Preview/despliegue asociado a estos workflows. No se hizo push/PR: el CI existente no validaría el nuevo source set, y el uso/espacio de artefactos de Actions de la cuenta no se inspeccionó, así que no se puede garantizar que la operación remota no genere gasto por almacenamiento.
- **Alcance de evidencia:** MockWebServer y captura de UI verifican componentes de laboratorio; no acreditan operación real de Backend, autorización de ubicación/vehículo, interoperabilidad C08 aprobada ni aceptación SDD-1.

| ID | Código/evidencia final | Decisión | Ejecución | Verificación | Tipo |
|---|---|---|---|---|---|
| LAB-REC-DRIVER-01..05 | `RecurringDriverLabClient.kt`, `RecurringDriverLabActivity.kt`, manifest y `RecurringDriverLabClientTest.kt` | autorizado solo como experimento local | completa en laboratorio | 9 MockWebServer PASS; APK compilado, instalado y abierto; host conectado NOT_RUN | experimental; no es aceptación de API ni SDD-1 |
| LAB-PUSH-REG-01 | `.gitattributes` y los dos fixtures P1 cotejados contra objetos de `HEAD` | autorizado para restaurar fidelidad binaria | completa localmente | blobs iguales, 442 bytes, UTF-8 válido, 0 CR, sin BOM; suite Android PASS | regresión byte-exact |

La restricción contractual disponible para este checkout es el gate candidato exacto `x-gate-sdd-1: NOT_APPROVED` junto con `x-official-acceptance: NOT_RUN`; C08 permanece pendiente de ratificación. El OpenAPI candidato de Backend no está presente en este repositorio, por lo que no se atribuyen restricciones por `operationId` que no puedan verificarse aquí. Las mutaciones cubiertas por el cliente son la emisión `POST /api/v1/idempotency/keys`, creación `POST /api/v1/published-routes`, edición `PATCH /api/v1/published-routes/{id}` y programación única `POST /api/v1/published-routes/{id}/trips`. No se invocaron contra host. Las lecturas propias/reservas tampoco se ejecutaron contra host porque no se abrió una sesión sintética vigente; no se reutilizó código visto en una captura.
