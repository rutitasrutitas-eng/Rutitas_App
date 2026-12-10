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
