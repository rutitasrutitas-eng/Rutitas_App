# Revisiones con agentes de IA (preguntas 1, 2 y 14 de la auditoría)

Registro de invocaciones reales de los subagentes de `.opencode/agents/` sobre Rutitas Android, con sus hallazgos y la decisión humana sobre cada uno. Los subagentes son de solo lectura: revisan y proponen, pero no editan, no ejecutan comandos y no aprueban. Las correcciones las hizo y verificó el equipo.

| Dato | Valor |
| --- | --- |
| Herramienta | OpenCode 1.19.6, agente primario `plan` (solo lectura) |
| Modelo | DeepSeek V4.1 Flash |
| Rama | `feature/android-071-integracion-dara` |
| Revisión humana | Ame (Android) |

## 1. `@movil-revisor-seguridad` (9 de diciembre de 2026)

**Solicitud:** revisión de solo lectura de permisos, almacenamiento local, secretos, sesión y red sobre `f1b7843`, usando `docs/SEGURIDAD_DEVSECOPS.md`, `docs/CIERRE_ANDROID_071.md`, el manifiesto y `network/`.

**Resultado del agente:** 0 hallazgos altos, 6 medios y 7 bajos. Revisión estática; el agente no ejecutó pruebas.

| # | Severidad | Hallazgo del agente | Decisión humana | Evidencia |
| --- | --- | --- | --- | --- |
| 1 | Media | El cliente de login, registro y perfil heredaba redirecciones y reintentos automáticos, aunque el control 10 los declara apagados | **Corregido** | `di/AppModule.kt` (ANDROID-071.23) |
| 2 | Media | La intención de reserva cifrada no tiene borrado por cuenta ni expiración aplicada | **Pendiente, área de DaRa**: el diseño conserva a propósito operaciones inciertas; se propone política de retención y borrado al cerrar sesión | `data/BackendBookingIntentStore.kt` |
| 3 | Media | Fotos privadas en el sandbox sin cifrado de aplicación | **Riesgo documentado**: sandbox privado, sin respaldo ni transferencia (`a2965b1`), borrado por cuenta. Cifrar con `EncryptedFile` queda propuesto a Seguridad | `data/PrivatePhotoStore.kt` |
| 4 | Media | Pinning apagado y sin pin de respaldo | **BLOCKED**, ya registrado: falta la CA de respaldo del proveedor | Control 16 |
| 5 | — | Texto no capturado completo en la copia de la sesión | Se volverá a solicitar al agente | — |
| 6 | Media | Play Integrity sin implementar | **BLOCKED**, ya registrado | Control 17 |
| 7 | Baja | DTO con contraseñas, tokens o claves de idempotencia sin `toString` redactado | **Corregido**, con prueba `SensitiveDtoRedactionTest` | `network/BackendDtos.kt`, `ApiService.kt`, `BackendIdempotencyDtos.kt`, `data/BackendBookingIntentStore.kt` |
| 8 | Baja | `ACCESS_NETWORK_STATE` declarado sin uso en el código propio | **Se mantiene**: es un permiso normal que también declaran las librerías de Google Maps; se verificará en el manifiesto final | `AndroidManifest.xml` |
| 9 | Baja | Actividades de laboratorio exportadas, protegidas con `android.permission.DUMP` | **Aceptado**: solo en variantes de laboratorio; `DUMP` no se concede a apps de terceros; Release no las contiene | `labInt05` y `labMapsQa` |
| 10 | Baja | Los registros incluían la consulta completa, con posibles direcciones o coordenadas | **Corregido** en el registro de evidencia: solo se muestran `scope`, `page`, `pageSize`, `from` y `to`; el resto se oculta. El registro HTTP de Debug sigue en `BASIC` y en Release está apagado | `network/ConnectedEvidenceInterceptor.kt` |
| 11 | Baja | Restricciones de la clave de Maps no verificables desde el repositorio | **Infraestructura**: restringir por paquete, SHA-1 y API en Google Cloud | `build.gradle.kts` |
| 12 | Baja | Métodos de escritura recurrente heredados sin `Authorization` ni `@Tag` | **Pendiente, Backend y Coordinación**: las escrituras siguen apagadas; se propone retirarlos al ratificar el contrato de escrituras | `network/BackendRecurringApiService.kt` |
| 13 | Baja | Datos DEMO en `SharedPreferences` sin cifrar | **Aceptado**: solo `DEMO_MODE`, sin datos reales ni respaldo | `data/DriverLocalStore.kt` |

**Controles positivos que confirmó el agente:** token cifrado con AndroidKeyStore; interceptores de sesión y 401 que fallan cerrado; manifiesto sin respaldo y sin tráfico en claro; errores sin URL, IP ni tokens; validación de respuestas; `FLAG_SECURE` en pantallas de credencial y documentos; Release con HTTPS, R8 y sin registro HTTP.

## Pruebas asistidas por IA (pregunta 14)

- Las suites `EndpointScreensUiTest`, `BackendErrorHandlerSafetyTest`, `BackendRecurringReadValidationTest`, `CertificatePinningTest`, `AccountDeletionRepositoryTest`, `VehicleSelectorRepositoryTest`, `ConnectedEvidenceInterceptorTest` y `SensitiveDtoRedactionTest` se diseñaron con asistencia de IA (Claude) y se revisaron y ejecutaron por el equipo. Los conteos están en `docs/PRUEBAS_MANUALES_Y_CONECTADAS.md`.
- La auditoría de ensayo de 25 preguntas y esta revisión de seguridad se ejecutaron con agentes de OpenCode. Sus hallazgos se triaron con decisión humana en este documento.
- La IA no aprueba resultados: cada PASS proviene de una ejecución reproducible (Gradle, emulador o dispositivo físico) o de la acreditación de Seguridad.

## Anexo 2026-12-10 — Revisión con los cuatro subagentes restantes

Herramienta: OpenCode, modo plan (solo lectura), modelo DeepSeek V4.1 Flash. Los agentes no modificaron archivos ni ejecutaron Gradle, CI o emulador. Una persona (Ame, Android) clasificó los hallazgos con apoyo de Claude, comparándolos con el código del candidato `9a16556`. Ningún agente emitió aprobación.

| Subagente | Ámbito | Hallazgos |
|---|---|---|
| `@movil-arquitecto` | network, repository, viewmodel, ui, di | 12 (H-01..H-12) |
| `@movil-revisor-integracion` | Android–Backend, variantes de laboratorio | 13 (INT-01..INT-13) |
| `@movil-revisor-sdd` | specs/, docs/ y pruebas | 12 (SDD-01..SDD-12) |
| `@movil-revisor-accesibilidad` | pantallas Compose | 13 (A-01..A-13) |

### Triage humano

**Confirmados y priorizados (seguridad o alcance)**

| ID | Hallazgo | Verificación humana | Decisión |
|---|---|---|---|
| INT-01 / SDD-01 | `PATCH /users/me` alcanzable desde "Guardar cambios" de Perfil en `labAzureReads` y `labRecurringGet`. No hay bandera de variante que lo bloquee. | Confirmado en `BackendProfileRepository.updateProfile` y `BackendApiService`. | **Corregido en `36af94d`:** candado de solo lectura en `labAzureReads` (interceptor previo a la red con lista cerrada) y edición de perfil oculta. 8/8 pruebas: lo prohibido nunca llega al servidor. |
| INT-02 | `POST /auth/register` alcanzable en ambas variantes. `ALLOW_SYNTHETIC_REGISTRATION=false` solo bloquea dominios sintéticos; un correo institucional válido registra. | Confirmado en `AppConfig` y `BackendAuthRepository.register`. | **Corregido en `36af94d`:** registro bloqueado en red y Crear cuenta oculto en la interfaz. |
| INT-12 | `LabFeatureIsolationTest` no cubre escrituras. | Confirmado. | **Corregido en `36af94d`:** `LabReadOnlyGuardInterceptorTest`. |
| INT-13 | `DELETE /users/me/photo` quedaría disponible si se cablea `ProfilePhotoCard`. Hoy no es alcanzable. | Confirmado latente. | **Cubierto en `36af94d`:** DELETE de foto bloqueado por el candado. |

**Documentación SDD (corregir sin tocar código)**

| ID | Hallazgo | Decisión |
|---|---|---|
| SDD-02 | `specs/005` cita `migration3To5PreservesExistingRows`, pero la prueba real es `migration3To6PreservesExistingRows` (esquema v6). | Corregir nombre y checklist 3→4→5→6. |
| SDD-03 / SDD-04 | R-AND-06 y la trazabilidad de 004 siguen "pendiente/sin ejecutar", aunque hay 172/172 instrumentadas. | Actualizar estados con SHA y reporte. |
| SDD-07 / SDD-08 | CI/CD-001 conserva "no_ejecutada" y dice que no hay app Android. | Actualizar con los CI #114 y siguientes del PR #20. |
| SDD-09..SDD-12 | Evidencia de 005 anclada a otra base; pruebas sin requisito en specs; matriz sin índice completo; conteos sin tabla requisito→prueba→SHA. | Byron (documentación) consolida la matriz requisito→prueba→resultado→SHA. |

**Calidad e integración (aceptados como deuda, sin riesgo inmediato)**

INT-03..INT-11: validación tipada de rutas y perfil, eco de paginación, limpieza de sesión al expirar el token local, 401 silencioso al reiniciar revisión, `requiresLogin` sin consumir, métodos de escritura heredados (fallan cerrados antes de red), `Retry-After` solo como entero, cuerpos de error sin cota y orden de guardado del token. Se registran como backlog técnico. Ninguno permite escrituras ni expone datos con las banderas actuales.

**Arquitectura (deuda técnica reconocida)**

H-01..H-12: arquitecturas DEMO y Backend paralelas, `AuthRepository` con demasiadas responsabilidades, DTOs en la UI, cuatro clientes HTTP duplicados, ViewModels grandes (`BackendRecurringTripsViewModel`), navegación monolítica, banderas consultadas desde la UI, fronteras de paquetes y contratos preparados sin cablear (`AccountDeletionRepository`, `VehicleSelectorRepository`). Se aceptan como deuda: refactorizar antes de la evaluación pondría en riesgo el candidato probado. El orden propuesto por el agente (H-01/H-08 → H-02/H-05/H-06 → H-03/H-09 → H-04/H-07/H-11 → H-10/H-12) queda como plan posterior.

**Accesibilidad (corregir en un incremento de UI)**

| ID | Hallazgo | Prioridad |
|---|---|---|
| A-01 | Contraste insuficiente: texto blanco sobre Coral ≈ 2.78:1 (`PrimaryButton`, errores); Yellow y Line no cumplen contraste no textual. | Alta |
| A-02 | Errores de pantalla sin `liveRegion` ni anuncio (Auth, Home, Perfil, Mis reservaciones, Maps, panel de conductor). | Alta |
| A-03 | Mapa DEMO en Canvas sin semántica para TalkBack. | Media |
| A-04 | `StarRow` sin grupo ni estado seleccionado; en modo lectura `contentDescription = null` pierde la calificación. | Media |
| A-05 | Toggle de contraseña siempre anuncia "Mostrar". | Media |
| A-06 | Botón de foto de 34 dp y estrellas de 42 dp (mínimo 48 dp). | Media |
| A-07..A-13 | Splash clicable sin rol, `TimeField` con overlay sin rol, selector de punto con doble foco, navegación inferior con anuncio duplicado, títulos sin `heading()`, `Card` con `RadioButton` anidado y botones de 52 dp que pueden recortar texto grande. | Baja |

Limitación declarada por el agente y confirmada: no se ejecutó TalkBack ni se midió contraste con herramienta; los ratios son cálculo estático sobre los colores del tema.

### Pruebas asistidas por IA

Los hallazgos INT-01, INT-02 e INT-12 originaron una prueba nueva (candado de escrituras por variante, `LabReadOnlyGuardInterceptorTest`), implementada en `36af94d` antes de la corrida conectada a petición de Coordinación. La IA detectó el caso; la persona verificó el código, decidió el alcance y no aceptó cambios automáticos.
