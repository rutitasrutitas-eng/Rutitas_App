# Seguridad DevSecOps de Rutitas Android

Este documento responde las preguntas 1 y 2 de la auditoría.

- **Medido en:** rama `feature/android-071-integracion-dara`, commit `909b835`, el 9 de diciembre de 2026.
- **Resultado:** Android tiene **16 de 21 controles en PASS (76 %)**; los 5 restantes están clasificados en la sección 1.1 y ninguno se resuelve solo con Android. En el commit `fc46b51` tenía 15 de 21 (71 %), en `13ece73` tenía 12 de 21 (57 %) y en `bc63397`, 5 de 21 (24 %).
- **OWASP:** Android cumple de forma **parcial** OWASP Mobile Top 10 (2024): 4 riesgos cubiertos, 5 parciales y 1 sin evaluar a fondo (M10).
- **Criterio:** solo cuenta como PASS lo que tiene evidencia en el repositorio o lo que Infraestructura y Seguridad acreditó. Las pruebas simuladas no cuentan como PASS para controles que requieren el proveedor real.

## 1. Porcentaje de seguridad

```
Seguridad = controles en PASS / controles aplicables x 100 = 16 / 21 x 100 = 76 %
```

| # | Control | bc63397 | 909b835 | Evidencia |
| --- | --- | --- | --- | --- |
| 1 | Escaneo de secretos en el historial | FAIL | PASS | `.github/workflows/ci.yml` (Gitleaks v8.30.0 fijado por digest); falso positivo CANDIDATE_KEY_SHA dictaminado FAVORABLE |
| 2 | SAST | FAIL | PASS | `ci.yml`, trabajo `sast-codeql` (CodeQL `security-extended`, java-kotlin) |
| 3 | SCA de dependencias | FAIL | PASS | `ci.yml`, trabajo `sca-dependencies` (`dependency-review-action`, `fail-on-severity: high`; `dependency-submission`) |
| 4 | Acciones de CI fijadas por SHA | FAIL | PASS | `ci.yml` |
| 5 | Firma Release protegida | FAIL | PASS | Tarea `verifyReleaseSigning` en `android/app/build.gradle.kts`: rechaza firma de depuración y variables faltantes |
| 6 | Ofuscación y reducción (R8) | FAIL | PASS | `isMinifyEnabled = true`; reglas en `android/app/proguard-rules.pro` |
| 7 | Token cifrado en el dispositivo | PASS | PASS | `data/SecureTokenStore.kt`: AES/GCM con clave en AndroidKeyStore |
| 8 | Logout con revocación en servidor | PASS | PASS | `POST auth/logout` en `network/BackendApiService.kt`; revocación acreditada 8/8 por Seguridad |
| 9 | Sesión ligada a cada solicitud | PASS | PASS | `network/BackendRecurringSessionInterceptor.kt` y sus pruebas |
| 10 | Sin redirecciones ni reintentos automáticos | PASS | PASS | Clientes en `di/AppModule.kt`, `maps/MapsModule.kt` y `profilephoto/ProfilePhotoModule.kt` |
| 11 | Funciones de laboratorio apagadas en Release | PASS | PASS | `LabFeatureIsolationTest`, `SyntheticRegistrationIsolationTest` |
| 12 | Respeto de límites del servidor (Retry-After) | FAIL | PASS | `maps/MapsRetryAfter.kt`; repositorios de Maps, foto y moderación |
| 13 | Acciones de CD fijadas por SHA | FAIL | PASS | `package-release.yml` y `play-internal.yml` (commit `73f7d90`) |
| 14 | SBOM del artefacto | FAIL | PASS | Plugin CycloneDX 3.6.1, tarea `cyclonedxDirectBom` sobre `releaseRuntimeClasspath`; CycloneDX 1.6 con 140 componentes; se adjunta al artefacto en `package-release.yml` (commit `a27c7fe`) |
| 15 | Mínimo privilegio en permisos | FAIL | PASS | CAMERA retirado (`fb9f7c5`); manifiestos finales de 5 APK y Release verificados con aapt2; `ManifestLeastPrivilegeTest` |
| 16 | Pinning de certificado | FAIL | BLOCKED | Mecanismo SPKI implementado y apagado, solo activable en `labAzureReads` (`network/CertificatePinning.kt`, `ab69e39`): pin de la CA intermedia actual (Microsoft TLS G2 RSA CA OCSP 16), sin pin de hoja; sin dos pines válidos falla al iniciar. `CertificatePinningTest` 8/8 con PKI sintética: cadena actual aceptada, CA confiable no fijada rechazada, rotación al respaldo aceptada. Falta la CA de respaldo independiente confirmada por el proveedor de Azure |
| 17 | Integridad del dispositivo y la app (Play Integrity) | FAIL | BLOCKED | Requiere configurar Play Console y Google Cloud, y la verificación del veredicto en el Backend |
| 18 | Moderación de imágenes con proveedor real | FAIL | BLOCKED | Cliente listo (`profilephoto/`, 422 `PHOTO_POLICY_REJECTED`, 429 y 503). Backend `6d88211` implementa PUT, GET y DELETE; falta validar la transacción en MongoDB y el ciclo de Blob real |
| 19 | Moderación de texto con proveedor real | FAIL | BLOCKED | Cliente listo (`moderation/`). Backend acreditó `POST moderation/text` con Content Safety real en Testing; falta la prueba desde Android, sujeta a que Backend acredite ausencia de persistencia y cuota |
| 20 | Eliminación de cuenta | FAIL | BLOCKED | Cliente del contrato `0.4.0-local-implementation` con acciones apagadas (`network/AccountDeletion.kt`, `ab69e39`): sin reintentos, respuesta perdida o 503 como resultado indeterminado, credencial de recuperación solo en memoria y consumida al cancelar. `AccountDeletionRepositoryTest` 11/11 simuladas. Falta acreditar el flujo conectado |
| 21 | Pruebas conectadas contra Azure Testing | FAIL | PASS | Corrida del 9 de diciembre, revisión `91959de`; ver `docs/PRUEBAS_MANUALES_Y_CONECTADAS.md` |

### 1.1 Los 5 controles restantes

| # | Clasificación | Responsable | Requisito exacto para cerrarlo |
| --- | --- | --- | --- |
| 16 | Dependiente de validación externa | Seguridad (Ulises) con el proveedor de Azure | SPKI SHA-256 de una CA de respaldo independiente aplicable al host de Testing, pruebas de rotación y estrategia antes del 9 de marzo de 2027 |
| 17 | Dependiente de infraestructura y autorización | Coordinación e Infraestructura | Proyecto de Google Cloud, Play Integrity en Play Console y verificación del veredicto en el Backend |
| 18 | Dependiente de Backend | Backend (Mark) | Transacción en MongoDB y Blob real validados para `PUT users/me/photo`, y ventana conectada |
| 19 | Dependiente de Backend y autorización | Backend (Mark) y Seguridad | Acreditación de ausencia de persistencia y cuota, y ventana conectada para `POST moderation/text` |
| 20 | Dependiente de Backend y autorización | Backend (Mark) y Seguridad | Ejecutor de borrado fuera de MongoDB local, flujo conectado acreditado y autorización para habilitar la acción |

Con 16, 18 y 19 el resultado sería 19 de 21 (90 %).

Controles de base verificados que no entran en el conteo:
- `android:usesCleartextTraffic="false"`, `android:allowBackup="false"` y `android:dataExtractionRules` que excluye nube y transferencia entre dispositivos en Android 12 o superior (`a2965b1`, `ManifestLeastPrivilegeTest`).
- Mensajes de error fijos en español: sin texto de OkHttp, URL, IP, puertos, tokens ni cuerpos HTTP (`21db40a`, `BackendErrorHandlerSafetyTest`).
- Respuestas incompletas del Backend rechazadas como «respuesta no válida» en lugar de cerrar la app (`a2965b1`, `BackendRecurringReadValidationTest`).
- El registro HTTP es `BASIC` solo en Debug y `NONE` en Release (`di/AppModule.kt`).

## 2. OWASP Mobile Top 10 (2024)

| Riesgo | Estado | Controles y evidencia | Falta |
| --- | --- | --- | --- |
| M1 Uso indebido de credenciales | Cumple | Sin secretos en el código (Gitleaks en CI); la firma se lee de variables de entorno y no está en el repositorio; Android solo usa el JWT de la sesión, sin claves de Azure | — |
| M2 Cadena de suministro insegura | Parcial | CodeQL, `dependency-review`, `dependency-submission`, acciones de CI y CD fijadas por SHA, Gitleaks | Pinning de certificado y Play Integrity (SBOM y `labint05-check.yml` fijado resueltos en `a27c7fe`) |
| M3 Autenticación y autorización inseguras | Cumple | JWT por sesión, interceptor que rechaza solicitudes de otra sesión, logout con revocación, propietario resuelto por el servidor | — |
| M4 Validación insuficiente de entradas y salidas | Parcial | Validación estricta de respuestas (Maps, foto y moderación); límites de tamaño y formato de imagen; texto de 1 a 2000 caracteres | Moderación real de texto e imagen |
| M5 Comunicación insegura | Parcial | Solo HTTPS (`usesCleartextTraffic="false"`, validación HTTPS en Release y en `labAzureReads`); mecanismo de pinning listo y apagado | Segundo pin acreditado por Seguridad |
| M6 Controles de privacidad insuficientes | Parcial | Sin permiso de cámara; fotos en almacenamiento privado, sin GPS ni metadatos; cada foto queda ligada a la sesión que la tomó (`74dda46`, `fc46b51`); sin respaldo ni transferencia de datos locales (`a2965b1`); errores sin datos técnicos (`21db40a`) | Eliminación de cuenta conectada |
| M7 Protección insuficiente del binario | Parcial | R8 con ofuscación en Release | Play Integrity |
| M8 Configuración de seguridad incorrecta | Cumple | Funciones de laboratorio apagadas en Release y verificadas con pruebas; registro HTTP apagado en Release; componentes no exportados salvo el de inicio | — |
| M9 Almacenamiento de datos inseguro | Cumple | Token cifrado con AES/GCM y AndroidKeyStore; sin respaldo automático; foto solo en memoria | — |
| M10 Criptografía insuficiente | No evaluado a fondo | Se usa la criptografía estándar de AndroidKeyStore (AES/GCM); no hay criptografía propia | Revisión por Seguridad |

## 3. OWASP Top 10:2025, desde el cliente Android

Varias categorías se controlan sobre todo en el Backend. La tabla indica solo lo que aporta Android.

| Categoría | Aporte de Android |
| --- | --- |
| A01 Control de acceso roto | El propietario no se envía; lo resuelve el servidor desde el JWT. Respuestas de otra sesión se descartan. |
| A02 Configuración incorrecta | Variantes de laboratorio aisladas; Release solo HTTPS. |
| A03 Fallas de la cadena de suministro | CodeQL, revisión de dependencias y acciones fijadas por SHA en CI y CD, y SBOM CycloneDX del artefacto Release. |
| A04 Fallas criptográficas | AndroidKeyStore con AES/GCM. |
| A05 Inyección | Retrofit con parámetros tipados; no se arma SQL ni HTML con datos del servidor. |
| A06 Diseño inseguro | Especificaciones SDD y revisión de Seguridad (`specs/`, `constitution.md`). |
| A07 Fallas de autenticación | Logout con revocación, sesión ligada a cada solicitud. |
| A08 Integridad de software o datos | Firma Release verificada; falta Play Integrity. |
| A09 Registro y alertas | Sin registro de cuerpos HTTP en Release; las alertas son responsabilidad del Backend. |
| A10 Manejo de condiciones excepcionales | Errores 400 a 504 mapeados a mensajes seguros, sin reintentos automáticos, Retry-After respetado. |

## 4. Cómo volver a medir

1. Revisar cada control de la tabla 1 contra el commit actual.
2. Marcar PASS solo con evidencia en el repositorio o acreditación escrita de Seguridad.
3. Recalcular con la fórmula y actualizar la fecha y el commit de este documento.

## Fuentes

- [OWASP Mobile Top 10 (2024)](https://owasp.org/www-project-mobile-top-10/)
- [OWASP Top 10:2025](https://top10.owasp.org/2025/0x00_2025-Introduction/)
