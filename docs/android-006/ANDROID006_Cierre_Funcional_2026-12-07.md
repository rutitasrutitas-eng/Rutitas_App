# ANDROID-006 — Cierre funcional experimental

**Fecha:** 2026-12-07
**Rama:** `codex/android-0631-consolidation`
**HEAD conservado:** `95cf7d9ce54711716a6b87dc036d0e81cde73513`
**Gate SDD-1:** NO APROBADO
**Alcance:** implementación y validación local; sin push, PR, merge, despliegue ni consumo remoto. Costo adicional: **$0 MXN**.

## Comparación y preservación del incremento de Ame

Se cotejaron `Rutitas_Android_Codigo_104_Limpio.zip` (SHA-256 `46a9719f9c972b90d0528eb71248850153234aa34ee4b524aa3a8544468fb0f9`) y `Rutitas_Android_QA_Evidencias_DaRa.zip` (SHA-256 `8433d51d12e21fdbfadf1cc912302630f77ed681ba625410fbdc9a263ec27e24`). Los paquetes tenían CRC válido y los hashes/tamaños de manifiesto revisados coincidían. El código ZIP tenía 218 entradas, sin objetos `.git`, 20 `.bak` y dos archivos de test fuera del manifiesto; estos elementos no se importaron. El ZIP QA conserva por separado los 18 XML del corte histórico 104/104.

La comparación se hizo por archivo, ruta y manifiesto contra la consolidación existente. Al no incluir objetos Git, el ZIP de Ame no permite reconstruir su merge-base ni afirmar una integración Git de tres vías. Se conservaron las pantallas Compose, ViewModels, modelos y el almacén cifrado existentes; se integraron solo los cambios compatibles y necesarios, sin sobrescritura masiva.

## Matriz de compatibilidad

| Componente | Resultado de consolidación | Evidencia | Bloqueo restante |
|---|---|---|---|
| Modelos, Room, repositorios, ViewModels y Compose de Ame | Conservados; no se duplicó la UI. Los flujos locales DEMO siguen separados de los clientes conectados de laboratorio. | Regresión de ambas variantes y prueba instrumentada. | Los contratos remotos no acreditan equivalencia completa con las operaciones Room existentes. |
| Canonicalización/clientes C08 | Se reutilizan `C08Intent`, `C08Fingerprint`, canonicalización y clientes HTTP existentes. | Unit tests C08 y regresiones labInt05. | Mutaciones conectadas siguen bloqueadas. |
| `BackendBookingIntentStore` | Se amplió el almacén AES-GCM/Android Keystore de Ame; no existe segundo almacén. Guarda identidad, ambiente, `intentId`, operación, recurso nullable, fingerprint, cuerpo y protocolo. Estados: `PREPARED`, `ISSUANCE_UNKNOWN`, `CREDENTIALED`, `SUBMISSION_UNKNOWN`. | Instrumentada: round-trip, aislamiento de cuenta/ambiente y estados inciertos. | Sin endpoint de reconciliación ratificado. No emitir/reemitir claves automáticamente ni repetir operaciones inciertas. Retención/recuperación final requiere acuerdo de Ame, Mark y Seguridad. |
| Restauración de sesión y cuenta | El intento de restauración no puede sobrescribir una sesión iniciada después. Los bindings incluyen cuenta/revisión/token; resultados tardíos se descartan tras cambio de cuenta. | `BackendAuthRestoreRaceTest`, `BackendRecurringReadRepositoryGuardTest`. | No prueba tokens reales ni runtime remoto. |
| Seis lecturas recurrentes | GET `/published-routes`, `/published-routes/{id}`, `/published-routes/{id}/trips?from&to`, `/trips/{id}`, `/bookings/me`, `/trips/{id}/bookings`. Se valida Authorization, cuenta/revisión vigente, sesión antes y después, rango de fechas hasta 30 días y cuerpo máximo de 1 MiB. | MockWebServer: las seis rutas, solo GET, expiración, gate cerrado, cambio de cuenta, respuesta tardía y errores de fecha. | `CandidateRecurringReadAccess=false` en Hilt; no hubo sesión/token autorizados para host. `/published-routes` no prueba “mis publicaciones” porque no tiene filtro de ownership confirmado. Los esquemas de respuesta de detalle/reservas y su minimización requieren contrato de Mark. |
| Reintentos y redirects | Clientes recurrentes y Maps desactivan retry automático y seguimiento de redirects; el interceptor rechaza solicitudes sin binding válido antes de llegar al host. | `BackendRecurringSessionInterceptorTest` y guard tests. | No valida proxies, TLS ni políticas del servidor desplegado. |
| Backend principal / recurrencia / Maps | Cliente principal separado de recurrencia y Maps; `MapsMockApiService` tiene base propia. | `RecurringPortConfigurationTest`, unit HTTP tests y BuildConfig. | Los puertos configurados no prueban que existan servicios escuchando. Maps sigue siendo Mock. |

### Puertos configurados

| Variante | Backend principal | Recurrencia/sesión | Maps Mock | Escrituras de conductor |
|---|---:|---:|---:|---|
| `labInt05` | 8085 | 8086 | 8087 | `DRIVER_WRITES_ENABLED=false` |
| `labMapsQa` | 8085 | 8086 | 8087 | `DRIVER_WRITES_ENABLED=false` |
| `release` | HTTPS configurado por entorno; default `example.invalid` si no se aporta URL | Cliente candidato no habilitado por esta tarea | Mock desactivado | Sin operación conectada acreditada |

Maps Mock ya no redirige `BackendApiService` al puerto 8087. `labMapsQa` conserva el Backend principal en 8085. Su configuración Android de red declara `includeSubdomains="false"`; la excepción de cleartext es solo para el host local del emulador y no aplica a Release.

## DEMO, Mock y simulación que aún forman parte de la app

- `defaultConfig` mantiene `DEMO_MODE=true`; el arranque carga `DemoSeeder` y usa Room/local para cuentas, rutas, viajes, reservas, solicitudes y reseñas de demostración.
- Autenticación/restauración de cuentas DEMO y el perfil de la cuenta de muestra son locales; no equivalen a identidades de Backend.
- Panel del conductor, solicitudes, etapas del recorrido, indicadores/ingresos e incidencias se apoyan en estado local y `DemoData`.
- Los componentes de mapa existentes incluyen visualización/datos locales; `MapsMockApiService` es expresamente un Mock aislado, no Google Maps.
- `SimulatedPushAssociationGateway` simula asociación de Push; no representa Firebase ni entrega real de notificaciones.
- `RecurringPassengerLabActivity` y `RecurringDriverLabActivity` son pantallas de laboratorio con actores sintéticos. El flujo conductor+dos pasajeros corre contra MockWebServer.
- Las seis lecturas HTTP candidatas están implementadas con guardas, pero el gate de acceso DI está cerrado. Las escrituras conectadas permanecen deshabilitadas.

No se sustituyeron los flujos DEMO generales porque el repositorio no contiene contratos/servicios comprobados para reemplazar íntegramente autenticación, publicación propia, reservas, operaciones normales de conductor y Maps. Con los datos disponibles no se puede describir Android como MVP multiusuario conectado.

## Validación local

| Verificación | Resultado | Evidencia / nota |
|---|---|---|
| `:app:testLabInt05UnitTest` | **153/153 PASS** | 27 suites; 0 fallos, 0 errores, 0 omitidas. |
| `:app:testLabMapsQaUnitTest` | **141/141 PASS** | 25 suites; 0 fallos, 0 errores, 0 omitidas. |
| `:app:connectedDebugAndroidTest` | **135/135 PASS** | Variante `debug`, emulador API 37; no es `labInt05`. |
| `:app:lintLabInt05` | **PASS** | Advertencias existentes quedan visibles. |
| `:app:lintLabMapsQa` | **PASS** | Un error previo por atributo ausente se corrigió como `includeSubdomains="false"`; advertencias no bloqueantes conservadas. |
| `:app:assembleLabInt05`, `:app:assembleLabMapsQa` | **PASS** | Builds locales, sin publicar artefactos. |
| `python scripts/verify_project.py` | **PASS** | Estructura, API 36, permisos, HTTPS release y pruebas declaradas. |
| `git diff --check`, `git diff --cached --check` | **PASS** | Sin errores de whitespace; Git advierte conversión LF→CRLF en algunos archivos del worktree. |
| Gitleaks 8.30.1 | **Archivos cambiados e historial sin hallazgos** | El escaneo completo marcó una coincidencia `generic-api-key` en `CANDIDATE_KEY_SHA`, un SHA-256 de fixture en test PUSH preexistente y sin cambios. Se confirmó falso positivo; no se añadió excepción ni se ocultó el hallazgo. |
| Consultas al host recurrente | **NOT_RUN** | Gate cerrado, sin sesión/token autorizado. |
| Mutaciones conectadas | **BLOQUEADAS** | Flag de writes `false`; no se ejecutaron. |
| CI remoto / publicación de APK | **NOT_RUN** | Sin operación remota. |

Los XML originales de las tres suites se incluyen sin editar en el paquete local. Los 104/104 del ZIP QA son un checkpoint anterior y no se suman a las suites nuevas.

## APK experimental

- Origen: `android/app/build/outputs/apk/labInt05/app-labInt05.apk`.
- Tamaño: `20,558,561` bytes.
- SHA-256: `EAA59F1099629A1C014D08C772871D65A2152D4B86A0393987B918A016B85D1C`.
- `apksigner verify`: PASS, firma debug APK Signature Scheme v2; certificado Android Debug.
- `applicationId`: `mx.edu.uttt.rutitas.int05`; `versionCode=2`; `versionName=1.0.1-int05`; min SDK 26; compile/target SDK 36.
- No es AAB firmado para Play ni una clave de subida.
- Paquete local: `C:\Users\rafle\Downloads\Rutitas_Android_Cierre_Funcional_2026-12-07.zip`.

## Estado Git y bloqueos

Rama `codex/android-0631-consolidation`; HEAD sigue en `95cf7d9ce54711716a6b87dc036d0e81cde73513`. Se conservan sin reescritura los commits `117665c4a330e91fc24eae15bc25fb8b9dd0e4a8` y `95cf7d9ce54711716a6b87dc036d0e81cde73513`. Los cambios nuevos, incluidos este informe y la corrección de lint, quedan locales sin commit.

| Bloqueo | Resolución necesaria |
|---|---|
| Gate SDD-1 | Ratificación técnica de especificación/contratos; sigue NO APROBADO. |
| Publicaciones propias | Mark/Backend debe definir filtro de ownership, respuesta y permiso del endpoint. |
| Respuestas de reservaciones | Contrato y minimización ratificados para que la UI consuma detalles; no exponer payloads sin esquema. |
| Lecturas conectadas | Sesión sintética vigente autorizada y apertura humana del gate tras revisar las guardas; ejecutar después las seis GET, sin escrituras. |
| C08 incierto | Decisión de Ame/Mark/Seguridad y endpoint de reconciliación antes de resolver/repetir una intención. |
| Maps 8087 | Confirmar servicio/contrato; hoy es solo Mock. |
| MVP conectado | Contratos y runtime comprobados para las funciones ordinarias DEMO. |

**Dictamen:** integración local y candidato de laboratorio funcionales, con las pruebas indicadas. No se acredita un MVP Android conectado. Se mantuvieron cero operaciones remotas y `$0 MXN` de costo adicional.
