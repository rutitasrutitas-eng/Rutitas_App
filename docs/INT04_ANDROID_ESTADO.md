# Rutitas Android - Integracion INT04

Fecha: 2026-12-02
Estado: Avance parcial para PR Draft

## Variantes Android

- labInt04: http://10.0.2.2:8082/api/v1/
- labInt05: http://10.0.2.2:8085/api/v1/
- DEMO_MODE=false para ambas variantes.
- DEMO independiente y conservada.
- 10.0.2.2 corresponde al anfitrion del emulador.
- Uso exclusivo en laboratorios autorizados con datos sinteticos.

## Inventario de las 11 operaciones INT04

| Metodo | Endpoint | Estado Android |
|---|---|---|
| POST | /auth/register | Declarado en Retrofit; prueba E2E pendiente |
| POST | /auth/login | Declarado; PASS reportado en laboratorio |
| POST | /auth/logout | Declarado; PASS reportado en laboratorio |
| GET | /users/me | Declarado; HTTP 200 Backend, Android pendiente |
| PATCH | /users/me | Declarado; Android E2E pendiente |
| GET | /routes | Declarado; PASS reportado en laboratorio |
| GET | /routes/{id} | Declarado; PASS reportado en laboratorio |
| GET | /maps/search | Integracion Android pendiente |
| GET | /maps/geocode | Integracion Android pendiente |
| GET | /maps/reverse-geocode | Integracion Android pendiente |
| POST | /maps/directions | Integracion Android pendiente |

Los estados describen la evidencia disponible y no equivalen
a una certificacion de todas las operaciones en Android.

## Evidencias disponibles

- labInt04: compilacion, instalacion y navegacion QA PASS.
- labInt05: compilacion Gradle PASS (43 tareas).
- labInt05: manifiesto y configuracion de seguridad revisados.
- Backend INT04 8085: 17/17 HTTP PASS reportado por Mark.
- Login, catalogo, detalle y logout: PASS reportados desde Android.
- GET /users/me: HTTP 200 comprobado por Backend.
- Persistencia y edicion de perfil desde Android: pendientes.
- Timeout de consulta perfil: 20 segundos.
- Timeout HTTP Backend: 25 segundos.
- Prueba E2E de la correccion de perfil: pendiente.

## Integridad de APK

labInt04 actualizado, SHA256:
087969E06346A7C3658A8E7EE2792B54D93368B8234F0FC0A4D892855F2AADD6

labInt05, SHA256:
2550F894DE03F0D791955D687CC8B727BF798F603FB75F81C13AC4BED90A59A2

Los APK son artefactos locales; no se agregan al PR.

## Backend y funciones pendientes

- Maps Mock: completar cliente, DTO, UI y pruebas E2E.
- Recomendador ML04.9: servicio experimental separado en 8083.
- Publicacion de viajes, reservas y cancelaciones:
  requieren contratos/endpoints funcionales autorizados.
- Capacidad, restitucion de asientos, concurrencia e
  idempotencia: sujetos a gates de seguridad y aceptacion.
- FUNCTIONAL-01.8 v0.4: dictamen Android favorable
  condicionado; pruebas de aceptacion pendientes.

## Trabajo local excluido de este PR

- Migraciones y pruebas Room 7.
- DTO, validadores, repositorios, ViewModels y pruebas
  de operaciones recurrentes todavia fuera del alcance INT04.
- Evidencias locales no destinadas a publicacion.

Los cambios excluidos se conservan en el entorno local;
no deben borrarse ni incorporarse accidentalmente a este PR.

## Controles

- Sin credenciales, JWT ni cuentas de laboratorio publicadas.
- Sin cambios a main, merges ni Google Play.
- No modificar validacion institucional de correos.
- No utilizar Azure, Atlas ni datos reales para estas pruebas.
- SHA de commit INT04: registrar despues del commit.
- PR: Draft hasta revision y autorizacion.