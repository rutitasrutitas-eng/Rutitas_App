# Cierre técnico de Android: ANDROID-071

Entrega única para Coordinación (DaRa) y Seguridad (Ulises), según la autorización integral del 9 de diciembre de 2026. Sin push, merge, despliegue, publicación ni firma de distribución. Gate SDD-1: NO APROBADO.

Estados: PASS (evidencia real), PASS_LAB_ONLY (local o simulado), FAIL, BLOCKED (depende de otra área) y NOT_RUN.

## 1. Rama y candidato

- Rama: `feature/android-071-integracion-dara`.
- Candidato de código: `909b835`. El commit de este documento solo agrega documentación sobre él; su SHA completo, el del parche y el del informe van en el mensaje de entrega.

## 2. Base y trazabilidad

- Base: `origin/main` `472f075` (merge del PR #18).
- Integración previa a este bloque: PUSH-001 simulado (`a637fda`, `8930605`, `c4d7615`, `b28601e`), C08 y lecturas recurrentes de DaRa (`85d25c1` a `90474cd`), QA001 (`117665c`, `95cf7d9`), consolidación (`c093221`), lecturas en Testing (`3b7669f` a `1d8b183`), CI y QA (`bc63397`), DARA-072 sobre mapas (`a560f52`), variante `labAzureReads` (`4a895f5`), CodeQL (`ec4bf03`) y R8 (`7938f97`).
- Bloque ANDROID-071: `2e7c9f1`, `7041fbe`, `13ece73`, `12b617a`, `73f7d90`, `fb9f7c5`, `74dda46`, `fc46b51`, `3de073e`, `a27c7fe`, `0c4a260`, `ea42c7d`, `21db40a`, `a2965b1`, `ab69e39`, `909b835`.

## 3 y 4. Parche y SHA-256

Se entregan dos parches por separado, con su SHA-256 en el mensaje de entrega:
- Acumulado completo: `472f075..` candidato.
- Incremental desde el último dictamen favorable: `fc46b51..` candidato.

## 5. Inventario de este cierre (desde `fc46b51`)

| Área | Archivos |
| --- | --- |
| Errores seguros | `network/BackendErrorHandler.kt`, `network/BackendClientErrors.kt`, `network/BackendRecurringSessionInterceptor.kt`, `repository/BackendRecurringReadRepository.kt`, ViewModels de Mis reservaciones, viajes recurrentes, Maps QA y autenticación, `BackendMyBookingsScreen.kt` |
| Validación de respuestas | `network/BackendRecurringReadValidation.kt` |
| Privacidad | `AndroidManifest.xml`, `res/xml/data_extraction_rules.xml` |
| Pinning (apagado) | `network/CertificatePinning.kt`, `di/AppModule.kt`, `build.gradle.kts` |
| Contratos preparados (apagados) | `network/AccountDeletion.kt` (v0.4), `network/VehicleSelector.kt` (018) |
| Evidencia conectada | `network/ConnectedEvidenceInterceptor.kt` (solo `labAzureReads`) |
| SBOM y CD | `build.gradle.kts`, `.github/workflows/package-release.yml`, `labint05-check.yml` |
| Pruebas nuevas | `EndpointScreensUiTest` (21), `BackendErrorHandlerSafetyTest` (9), `BackendRecurringReadValidationTest` (7), `CertificatePinningTest` (8), `AccountDeletionRepositoryTest` (11), `VehicleSelectorRepositoryTest` (6), `ConnectedEvidenceInterceptorTest` (5), `ManifestLeastPrivilegeTest` (+1), `RecurringPortConfigurationTest` (labInt04) |
| Documentación | `docs/SEGURIDAD_DEVSECOPS.md`, `docs/PRUEBAS_MANUALES_Y_CONECTADAS.md`, `docs/AUDITORIA_ANDROID_PLAY_INTERNAL.md` (PR #5 conciliado), `docs/CI_CD.md`, `docs/trazabilidad-ci-cd.md`, `memoria.md`, `specs/001-ci-cd/*` |

## 6. Matriz de pruebas

| Prueba | Alcance | Estado |
| --- | --- | --- |
| Unitarias, 7 variantes | 336 casos únicos, 2166 ejecuciones, 0 fallas (`ab69e39`) | PASS_LAB_ONLY |
| Instrumentadas | 172/172 en Android 17 (`ab69e39`) | PASS_LAB_ONLY |
| Pantallas Compose | 21/21: datos, vacío, paginación, 401/403/404/409/429/500/503, timeout, JSON inválido, sin conexión, reintento, variante apagada | PASS_LAB_ONLY |
| Sesión y concurrencia | Cambio de cuenta y respuestas tardías (DaRa), aislamiento de fotos 13/13 | PASS_LAB_ONLY |
| Contratos y errores | Lecturas v0.3, eliminación v0.4, vehículos 018 contra servidor simulado | PASS_LAB_ONLY |
| Idempotencia local | Eliminación y cancelación sin reintentos; credencial consumida; resultado indeterminado | PASS_LAB_ONLY |
| Lint | 7 variantes sin errores | PASS |
| Manifiestos | Release sin CAMERA, `dataExtractionRules` presente | PASS |
| Gitleaks, `diff --check`, `fsck`, worktree limpio | `7938f97..ab69e39` | PASS |
| Revisión de dependencias | SBOM CycloneDX generado localmente; `dependency-review` de CI sin ejecutar sobre esta rama | PASS_LAB_ONLY / NOT_RUN |
| Controles DARA-072 | Dictamen de DaRa en `fc46b51`; pruebas de DaRa incluidas en la regresión | PASS_LAB_ONLY |
| Lecturas conectadas | Corrida del 9 de diciembre (`91959de`); corrida con el candidato nuevo programada el 10 de diciembre, de 14:00 a 14:45 UTC | PASS (9 dic) / NOT_RUN (candidato nuevo) |
| Pruebas manuales de fotos | Emulador y Huawei STK-LX3 (`fc46b51`), sin regresión en ese bloque | PASS |

## 7. Controles de seguridad

16 de 21 en PASS (76 %). Los 5 restantes están en BLOCKED, con su clasificación en `docs/SEGURIDAD_DEVSECOPS.md`, sección 1.1.

## 8. Pantallas conectadas

| Pantalla | Estado | Evidencia |
| --- | --- | --- |
| Inicio de sesión y registro | Errores diferenciados; credenciales incorrectas sin enumerar cuentas | PASS_LAB_ONLY |
| Perfil Backend | Errores del traductor central; reintento | PASS_LAB_ONLY |
| Rutas | Errores del traductor central; 429 con espera | PASS_LAB_ONLY |
| Viajes recurrentes (publicaciones, viajes, detalle, reservaciones del titular) | Errores seguros, cambio de cuenta y respuestas tardías | PASS_LAB_ONLY |
| Mis reservaciones | Datos, vacío, paginación, errores, reintento, cambio de cuenta | PASS_LAB_ONLY |
| Foto de perfil | Con y sin foto, quitar, 401/429/503, sin conexión, variante apagada | PASS_LAB_ONLY |
| Maps QA | Errores seguros | PASS_LAB_ONLY |
| Eliminación de cuenta y selector de vehículos | Sin pantalla; cliente apagado | BLOCKED |

Ninguna pantalla conserva datos de otra cuenta tras cambiar de sesión o cerrarla (pruebas de DaRa y `EndpointScreensUiTest`).

## 9. Release y CI/CD

- `DEMO_MODE` apagado en Release; URL HTTPS obligatoria (`verifyConnectedRelease`); firma protegida (`verifyReleaseSigning`); R8 activo; sin secretos en el código.
- Pinning, eliminación de cuenta, vehículos y evidencia conectada están apagados en Release.
- Workflows de CI y CD fijados por SHA; SBOM adjunto al artefacto. No se ejecutaron sobre esta rama (NOT_RUN): requieren push autorizado.
- Firma de distribución, AAB 1.0.2 y Play: BLOCKED (autorización de Coordinación).

## 10. DARA-ANDROID

- Bundles de DaRa verificados con `git bundle verify`: `bc63397` y `90474cd` están contenidos en el candidato.
- DARA-069 (conciliación Backend v0.2): sus cambios están presentes (DTO tipados, paginación, datos de pasajero ocultos, acceso a lecturas cerrado por configuración).
- DARA-072: integrado en `a560f52` desde el parche `32e18697`.
- DARA-070 y DARA-071: no se encontraron entregables con ese nombre. Se solicita a Coordinación el SHA o archivo de referencia.
- Gestores de sesión: `SessionManager` (DEMO local) y `BackendSessionState` (Backend), separados a propósito; no hay duplicados. Sin marcadores de conflicto.

## 11. Riesgos residuales y limitaciones

- La corrida conectada del candidato nuevo está pendiente (programada).
- CI y CD no se han ejecutado sobre esta rama.
- La conciliación del PR #5 conserva evidencia del 12 de noviembre; las protecciones de GitHub no se volvieron a verificar (NOT_RUN).
- Los mensajes de error de los flujos DEMO locales (Room) no pasan por el traductor central; no consumen endpoints.
- PUSH-001 sigue separado, como implementación experimental.

## 12. Bloqueos externos

| Bloqueo | Responsable | Requisito exacto |
| --- | --- | --- |
| Pinning (control 16) | Seguridad con el proveedor de Azure | CA de respaldo independiente para el host de Testing y pruebas de rotación |
| Play Integrity (17) | Coordinación e Infraestructura | Google Cloud, Play Console y verificación en el Backend |
| Moderación de imagen (18) | Backend | Transacción MongoDB y Blob real validados, y ventana conectada |
| Moderación de texto (19) | Backend y Seguridad | Ausencia de persistencia y cuota acreditadas, y ventana conectada |
| Eliminación de cuenta (20) | Backend y Seguridad | Ejecutor fuera de MongoDB local, flujo conectado y autorización |
| Vehículos | Backend | `Vehicles__EnableReads` y un vehículo acreditado en Testing |
| Escrituras recurrentes y C08 | Backend y Coordinación | Contrato ratificado y autorización |
| Firebase y PUSH-001 | Coordinación, Backend y Seguridad | Variante ratificada, `google-services.json` fuera de Git, contrato PUSH y permiso de notificaciones |
| Merge y CI sobre la rama | Coordinación | Autorización de push y PR |

## 13. Dictamen técnico de Android

No quedan defectos bloqueantes locales conocidos. La regresión aplicable es satisfactoria (PASS_LAB_ONLY y PASS según la matriz). Las actividades pendientes dependen de autorizaciones, contratos, infraestructura o validaciones externas, identificadas en la sección 12. Se propone: **listo para la revisión de Coordinación, condicionado a la corrida conectada del 10 de diciembre**.

## 14. Propuesta de preparación para merge

1. Corrida conectada del 10 de diciembre con su expediente y SHA.
2. Verificación independiente del parche incremental por Coordinación.
3. Con autorización: push de la rama y PR hacia `main`, con CI completa (Gitleaks, CodeQL, revisión de dependencias, Lint, unitarias y emulador).
4. Revisión humana del PR, sin activar funciones bloqueadas.
5. Merge solo con aprobación de Coordinación. Los PR #15 a #18 de Backend siguen el cierre por sustitución del #21.
