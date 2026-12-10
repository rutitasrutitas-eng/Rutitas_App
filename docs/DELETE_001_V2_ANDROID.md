# DELETE-001 V2 — Android (eliminación inmediata de cuenta)

| Dato | Valor |
|---|---|
| Decisión | DEC-DELETE-002 (Coordinación): eliminación inmediata, definitiva y en cascada, sin periodo de gracia |
| Contrato | OpenAPI v0.5.2 (Backend, PR #26) — `DELETE /api/v1/users/me` + `X-Confirm-Account-Deletion: true` |
| Rama | `feature/android-delete-001-v2` (separada del candidato de la corrida conectada) |
| Estado | PASS_LOCAL con servidor simulado · conectado: NOT_RUN · bandera `ACCOUNT_DELETION_ENABLED=false` en todas las variantes |

## Qué cambia respecto al contrato 0.4

Se retiraron la eliminación programada, los 7 días de gracia, la credencial de recuperación, la consulta de estado y la cancelación. No queda ningún texto sobre periodo de espera ni recuperación de cuenta (lo comprueba una prueba).

## Flujo

1. El usuario pulsa «Eliminar cuenta». No se envía nada.
2. Advertencia: «¿Estás seguro de que deseas eliminar tu cuenta? Esta acción es permanente e irreversible. Se eliminarán tu cuenta y los datos personales asociados. No podrás recuperar tu información». Botones «Cancelar» y «Eliminar definitivamente».
3. Al confirmar: estado «Eliminando tu cuenta…» (diálogo que no se puede cerrar) y una sola solicitud, sin reintentos.
4. Resultado:

| Respuesta | Android | Sesión local | Datos locales | Mensaje |
|---|---|---|---|---|
| 204 | `Deleted` | Se cierra | Se borran (tokens, sesión y limpieza por cuenta) | «Tu cuenta ha sido eliminada correctamente.» → login |
| 400 | `InvalidConfirmation` | Se conserva | Sin cambio | Confirmación requerida |
| 401 | `SessionInvalid` | Se cierra | Sin borrado de cuenta | «Tu sesión ya no es válida…» → login (no afirma borrado) |
| 409 | `Conflict` | Se conserva | Sin cambio | «Tu cuenta no se modificó…» |
| 429 | `RateLimited` | Se conserva | Sin cambio | Espera con Retry-After |
| 503 / timeout / sin conexión / 2xx distinto de 204 | `Uncertain` | Se cierra | Sin borrado de cuenta | «No pudimos confirmar la eliminación… inicia sesión para verificar» → login |

Una respuesta atrasada no cierra la sesión de otra cuenta que se haya iniciado mientras tanto (se compara la cuenta y la revisión de sesión).

## Pruebas (servidor simulado, cuentas sintéticas)

- `AccountDeletionRepositoryTest` (12): deshabilitado, sin confirmación, sin sesión, 204 (método, ruta, encabezados, sin cuerpo, limpieza), 400, 401, 409, 429 con Retry-After, 503 sin reintento, conexión perdida sin reintento, 200 inesperado y respuesta atrasada con cambio de cuenta.
- `AccountDeletionViewModelTest` (10): cancelar, confirmar sin advertencia, éxito solo con 204, doble pulsación, 503, sin conexión, 401, 409, función deshabilitada y textos sin periodo de gracia.

## Integración en Perfil y DI (detrás de la bandera)

- `AccountDeletionModule` (Hilt): cliente sin reintentos ni redirecciones, interceptores de sesión y de 401, y repositorio con `enabled = ACCOUNT_DELETION_ENABLED && !DEMO_MODE`.
- Limpieza local con 204: tokens y sesión (repositorio), la intención de reserva pendiente **solo si pertenece a la cuenta eliminada** (`BackendBookingIntentStore.clearIfOwnedBy`; si no puede leerla, no borra) y los temporales de cámara (ver OBS-01).
- Perfil muestra la sección «Eliminar cuenta» solo con la bandera encendida, nunca en la variante de solo lectura. Al terminar (204 o sesión cerrada) navega al login y limpia la pila.
- `AccountDeletionFlagTest`: la bandera sigue en `false` en todas las variantes.

## Observaciones de Coordinación atendidas (10-dic-2026)

**DELETE-ANDROID-OBS-01 — limpieza acotada a la cuenta.** Antes se vaciaba todo `context.cacheDir`, donde también viven la caché de imágenes de Coil y archivos que no son de la cuenta. Ahora `BackendAccountLocalDataCleaner` limpia solo:

| Dato local | Dónde | Qué se hace con 204 |
|---|---|---|
| Token y sesión | `SecureTokenStore`, `BackendSessionState` | Se borran solo si la sesión sigue siendo la misma cuenta y revisión |
| Intención de reserva pendiente | `BackendBookingIntentStore` | Se borra solo si pertenece a la cuenta eliminada |
| Temporales de cámara | `cache/photos/tmp_<número>.jpg` | Se borran solo si no hay otra sesión activa |
| Foto de perfil Backend | Servidor y memoria del ViewModel | No hay copia en disco; el ViewModel se destruye al volver al login |
| Fotos privadas locales | `files/private_photos` | Son de cuentas locales (DEMO/Room) con bloqueo propio por usuario; no se tocan |

**DELETE-ANDROID-OBS-02 — el resultado no desaparece.** Al cerrar la sesión, `user` pasa a `null`. La sección ya no depende solo de `user != null`: el diálogo «Cuenta eliminada» o «Sesión cerrada» sigue visible hasta que el usuario acepta, y entonces se regresa al login.

Pruebas nuevas:
- `BackendAccountLocalDataCleanerTest` (5, local): solo temporales de cámara e intención de esa cuenta; Coil, otros archivos y fotos de otras cuentas se conservan; con otra sesión activa no se borran temporales; identificador vacío no toca nada; nombres parecidos o anidados no se borran.
- `BackendAccountDeletionScreenUiTest` (4, dispositivo): flujo completo en Perfil con 204 (confirmación, encabezados, limpieza, diálogo visible con `user` en null, regreso al login); cancelar no envía nada; 503 cierra sesión sin afirmar borrado y el diálogo se conserva; cambio de cuenta durante la solicitud no toca la sesión, el token ni los temporales de la cuenta nueva.

La bandera solo se activa dentro de la prueba de pantalla mediante un parámetro. `ACCOUNT_DELETION_ENABLED` sigue en `false` en todas las variantes.

## Pendiente (no acreditado)

- Validación conectada con Backend en Testing y cuentas sintéticas (ventana autorizada por Seguridad).
- Mecanismo durable para resolver respuestas inciertas (Backend y Seguridad).
- Actualización visible de viajes y capacidad en la app de otros usuarios (depende del borrado en cascada de Backend).
