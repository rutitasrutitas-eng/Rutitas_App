# ANDROID-006 - Matriz contractual Android-Backend

Estado: CANDIDATO DOCUMENTAL / NO IMPLEMENTADO.
Coordinacion: Ame (Android), Mark (Backend), Byron (integridad).
Autorizacion: DaRa, solo preparacion documental.

## 1. Objetivo

Definir correspondencia entre modelos locales Android y
contratos candidatos del Backend para rutas, salidas y reservas.

No se establecen endpoints HTTP definitivos.
Las operaciones requieren conciliacion OpenAPI.

## 2. Matriz de correspondencia

| Recurso | Android actual / propuesto | Backend candidato | Validacion necesaria |
|---|---|---|---|
| Ruta publicada | RouteEntity / Route | PublishedRoute | Propiedad del conductor |
| Recurrencia | days, recurring | RecurrenceRule | Dias y periodicidad |
| Horario | departure, arrival | DepartureSchedule | Hora estructurada |
| Salida individual | TripInstanceEntity (propuesta) | TripInstance | ID estable de salida |
| Fecha de servicio | serviceDate (propuesta) | ServiceDate | ISO YYYY-MM-DD |
| Zona horaria | timeZoneId (propuesta) | TimeZoneId | Zona IANA |
| Capacidad | capacity por salida (propuesta) | TotalCapacity | No negativa |
| Disponibilidad | availableSeats por salida | AvailableSeats | No sobreventa |
| Reserva | BookingEntity / Booking | Booking | Pasajero autenticado |
| Relacion reserva-salida | tripInstanceId nullable | TripInstanceId | Legacy explicito |
| Estado | BookingStatus | BookingStatus | Catalogo acordado |
| Cancelacion | BookingRepository.cancel | CancelBooking | Idempotencia |
| Autenticacion | Sesion Android / JWT | JWT Bearer | Identidad del servidor |
| Autorizacion | Comprobacion local | Politicas Backend | Propietario y roles |

## 3. Operaciones logicas iniciales de Android

La tabla siguiente conserva las nueve operaciones
identificadas durante la preparacion inicial de Android.

Las columnas "Por definir" son evidencia historica,
no el estado contractual actual.

La correspondencia candidata con las once operaciones
de BACKEND-RECURRENT-05 v0.2 se encuentra en la
seccion 10 de esta matriz.

| Operacion logica | Metodo HTTP | Ruta HTTP | Contrato |
|---|---|---|---|
| Consultar rutas publicadas | Por definir | Por definir | Pendiente de Mark |
| Publicar una ruta | Por definir | Por definir | Pendiente de Mark |
| Actualizar ruta propia | Por definir | Por definir | Pendiente de Mark |
| Consultar salidas | Por definir | Por definir | Pendiente de Mark |
| Consultar disponibilidad | Por definir | Por definir | Pendiente de Mark |
| Crear reserva | Por definir | Por definir | Pendiente de Mark |
| Consultar mis reservas | Por definir | Por definir | Pendiente de Mark |
| Consultar reservas de salida propia | Por definir | Por definir | Pendiente de Mark |
| Cancelar reserva | Por definir | Por definir | Pendiente de Mark |

## 4. Reglas de integridad

- Unica reserva activa por pasajero y tripInstanceId.
- Diferentes salidas pueden reservarse por separado.
- Diferentes pasajeros pueden reservar si hay capacidad.
- Duplicado rechazado no modifica disponibilidad.
- Reservar y cancelar deben ser operaciones atomicas.
- Concurrencia no puede generar sobreventa.
- Cancelacion repetida no devuelve asientos dos veces.
- Backend valida JWT, propietario y permisos.
- Solicitudes repetidas requieren estrategia de idempotencia.

## 5. Fechas y zona horaria

- serviceDate: fecha civil ISO YYYY-MM-DD.
- departureLocalTime: hora local estructurada.
- timeZoneId: identificador IANA.
- Representacion de instantes UTC: por definir con Backend.
- Reglas para cambios de zona horaria: por conciliar.
- No usar "Hoy" como identidad de una salida.

## 6. Datos historicos

- Conservar reservas #11 y #12 intactas.
- Sin asociacion artificial a tripInstanceId.
- Sin cambios de estado, propietario o cantidad.
- Sin recalculo de disponibilidad historica.
- Definir lectura y presentacion de registros legacy.
- Definir validacion de codigo para registros legacy.

## 7. Errores contractuales por conciliar

- Reserva duplicada activa.
- Salida sin disponibilidad.
- Salida inexistente o no reservable.
- Reserva de otro pasajero.
- Conductor no autorizado.
- Sesion expirada.
- Conflicto de concurrencia.
- Solicitud repetida con clave de idempotencia.

Los codigos HTTP, cuerpos y errores candidatos deben consultarse en OpenAPI v0.2. Su conciliacion con la interfaz Android, los resultados inciertos y las decisiones pendientes no esta cerrada.

## 8. Pruebas de aceptacion conjuntas

- Primera reserva exitosa.
- Duplicado rechazado sin descontar asientos.
- Dos reservas simultaneas del mismo pasajero.
- Dos pasajeros compitiendo por ultimo asiento.
- Diferentes fechas de ruta recurrente.
- Cancelacion y nueva reserva.
- Cancelacion repetida.
- Reinicio y persistencia.
- Autorizacion y aislamiento entre cuentas.
- Compatibilidad con datos historicos.

## 9. Limites de esta fase

Solo documento candidato.
No ejecutar Room 6 a 7.
No modificar endpoints consolidados.
No integrar APIs reales en Android aun.
No modificar Backend, MAPS-001, Content Safety,
Google Play ni AAB firmado.
DaRa autoriza commit, push y CI exclusivamente documentales dentro del PR #13, que debe permanecer Draft. Sin merge, implementacion, migracion Room 6 a 7 ni despliegue.
Presupuesto adicional: 0 MXN.

## 10. Revision documental 839-EM.2 - operaciones 9 a 11

Correspondencia logica candidata con BACKEND-RECURRENT-05
v0.2. Prefijo HTTP: /api/v1.

| Operacion Android original | Operacion Backend candidata | Observacion |
|---|---|---|
| Consultar rutas publicadas | GET /published-routes | Filtros, visibilidad y paginacion |
| Publicar ruta | POST /published-routes | Solo conductor autorizado |
| Actualizar ruta propia | PATCH /published-routes/{publishedRouteId} | expectedVersion |
| Consultar salidas | GET /published-routes/{publishedRouteId}/trips | Fecha y paginacion |
| Consultar disponibilidad | GET /trips/{tripInstanceId} | Saldo informativo, no garantia |
| Crear reserva | POST /trips/{tripInstanceId}/bookings | Idempotencia y atomicidad |
| Consultar mis reservas | GET /bookings/me | Solo JWT sub |
| Consultar reservas de salida propia | GET /trips/{tripInstanceId}/bookings | Conductor titular |
| Cancelar reserva | POST /bookings/{bookingId}/cancel | Devolucion unica |

Operaciones Backend adicionales que Android no habia listado
de forma independiente:
- POST /published-routes/{publishedRouteId}/trips
  Crear salida individual.
- PATCH /trips/{tripInstanceId}
  Modificar salida con expectedVersion y restricciones.

Esta matriz es una correspondencia propuesta, no una
declaracion de compatibilidad DTO ejecutada.

## 11. Revision documental 839-EM.2 - modelos y datos

| Tema | Correspondencia o necesidad | Estado |
|---|---|---|
| RouteTemplate | Catalogo de recorridos del Backend Route | Mapping por verificar |
| RideOffer / RouteEntity | Publicacion del conductor PublishedRoute | Mapping por verificar |
| TripInstanceEntity | TripInstance remota y salida individual | Entidad Room candidata |
| SeatRequest | Solicitud, separada de Booking | Transiciones pendientes |
| BookingEntity | Booking remota o registro legacy local | No mezclar identidades |
| Long local | PK local estable de Room | No equivale a ID remoto |
| String remoto | ID opaco de API | Mapping por cuenta y recurso |
| CONFIRMED / CANCELLED | Estados de Booking remota v0.2 | Contrato candidato |
| PENDING_SYNC / RESULT_UNKNOWN | Estados de intencion local | No confirman asiento |
| Location | name, lat, lng | Origen verificable pendiente |
| Precio | Precio por asiento, moneda y snapshot | DTO pendiente |
| Vehiculo | Vehiculo del conductor y visibilidad | DTO pendiente |
| Conductor | Perfil minimo y autorizacion | Privacidad pendiente |
| Punto de encuentro | Lugar seleccionable por salida | DTO pendiente |

No inventar coordenadas, precio, vehiculo ni datos personales.
El Mock de MAPS-001 no equivale a geocodificacion real.
El contrato v0.2 permanece intacto durante la conciliacion.

## 12. Revision documental 839-EM.2 - conflictos

Las escrituras del contrato candidato requieren
Idempotency-Key. Android debe persistir la misma clave
para la misma intencion, incluso tras reinicio.

RESULT_UNKNOWN exige reconciliacion y no autoriza
confirmacion optimista ni reintentos ciegos.

expectedVersion y version requieren tratamiento de
conflictos 409 y recarga del estado autoritativo.

La disponibilidad mostrada por GET es informativa:
Backend valida el ultimo asiento al reservar.

La capacidad y el horario de una salida con reservas
no podran editarse silenciosamente. Las reglas precisas
de reprogramacion requieren conciliacion y ratificacion.

## 11. Excepción de implementación local experimental — 2026-12-07
La autorización escrita de DaRa permite ejecutar los requisitos `LAB-REC-DRIVER-01..05` y `LAB-PUSH-REG-01` definidos en [`ANDROID006_LabInt05_Conductor.md`](ANDROID006_LabInt05_Conductor.md). El código nuevo queda aislado en `labInt05`; el Backend OpenAPI v0.3 continúa siendo candidato. La lectura de reservas de conductor presenta solo estado y asientos. No se cubren cancelación integral, reprogramación ni recuperación persistente. Esta excepción no cambia el estado ANDROID-006, las decisiones pendientes ni Gate SDD-1.

Validación local 2026-12-07: `testLabInt05UnitTest` 122/122; `lintLabInt05` PASS (0 errores, 83 advertencias del conjunto); `assembleLabInt05` PASS; APK instalado y modo conductor abierto en emulador. Los dos vectores PUSH comparan byte por byte con sus blobs `HEAD` de 442 bytes. Las pruebas HTTP con MockWebServer pasan; el host recurrente no se conectó y las escrituras conectadas no se habilitan mientras el gate candidato indique `x-gate-sdd-1: NOT_APPROVED` y C08 siga pendiente. Evidencia visual sanitizada y hashes se encuentran referenciados en el anexo experimental; no se incluyen códigos o tokens.

## 12. Continuación de consolidación autorizada — 2026-12-07
Matriz de compatibilidad entre DTO/clientes recurrentes y componentes de Ame: [`ANDROID006_Consolidacion_Compatibilidad.md`](ANDROID006_Consolidacion_Compatibilidad.md). La decisión no integra ni adapta Room/UI principal; los modelos recurrentes (`String` IDs y TripInstance) no son equivalentes a `Route`/`Booking` DEMO (`Long` IDs y repositorio local).

Verificación de puertos: Backend `8085` PASS; recurrencia `8086` centralizada como `BuildConfig.RECURRING_HOST_BASE_URL` (de la que deriva `RECURRING_BASE_URL`) para llamadas API y sesión sintética. Maps Mock independiente `8087` no configurado: los endpoints de Maps están hoy en `BackendApiService` vía el Backend `8085`. Se deja como discrepancia para Mark/Ame; no se cambió el diseño de su cliente.

Las escrituras de conductor quedan protegidas por `DRIVER_WRITES_ENABLED=false` y handlers defensivos. La integración con dos pasajeros es MockWebServer local; no ejecuta la operación contra host. Regresión final: 124/124 JUnit, lint PASS (0 errores, 83 advertencias), assemble PASS, `scripts/verify_project.py` PASS y `git diff --check` PASS. El workflow `labint05-check.yml` es manual, omite APK y caché persistente, y no se activó ni publicó. Gate SDD-1 permanece NO APROBADO.

## Addendum QA-001 — ANDROID-067.23–.34 (2026-12-07)

Esta actualización local documenta el código consolidado y no ratifica el contrato candidato ni Gate SDD-1. El checkpoint de .23 informó 100/100; el log posterior informó 104/104. La regresión de este candidato está desglosada en `QA001_Consolidacion_06723_06734.md`.

- Se conserva la canonicalización C08. `BackendBookingIntentStore` permanece como único almacén AES-GCM/Keystore para el flujo regular `CREATE_BOOKING`; no se copia ni se extiende al flujo recurrente. Persistencia y reconciliación C08 tras reinicio quedan bloqueadas por falta de contrato y endpoint aprobados.
- Login/restore abre una generación nueva; perfil solo puede actualizar la identidad activa. Respuestas GET/PATCH tardías y bindings recurrentes obsoletos se descartan antes de aplicarse/enviarse.
- Gradle compone los puertos por variante: `labInt05` Backend 8085 + recurrencia 8086; `labMapsQa` origen Backend/QA 8087 + recurrencia 8086. La configuración 8087 no acredita un servidor Maps disponible ni un cliente separado.
- JUnit repetido: 146/146 `labInt05`, 134/134 `labMapsQa`; todos los fallos/errores/omitidos en cero. Driver writes continúan deshabilitadas.

## 13. Cierre funcional experimental — 2026-12-07

Esta matriz se actualiza localmente; la sección previa permanece como historial del checkpoint. La matriz completa de compatibilidad, seis lecturas, componentes DEMO/Mock, pruebas y bloqueos está en [`ANDROID006_Cierre_Funcional_2026-12-07.md`](ANDROID006_Cierre_Funcional_2026-12-07.md).

- Backend principal `8085`, recurrencia `8086`, Maps Mock independiente `8087`; `labMapsQa` no redirige el servicio principal a Maps.
- Se amplía el mismo `BackendBookingIntentStore` cifrado para C08 y estados inciertos; no se crea otro almacén ni se autoriza reconciliación/reemisión.
- Seis GET candidate protegidos por generación de sesión, cuenta/token, expiración, resultado tardío y gate cerrado; la compuerta DI continúa `false`. No se hicieron llamadas al host.
- JUnit nuevo: labInt05 153/153, labMapsQa 141/141, instrumentadas debug 135/135; lint, builds y verificación estática PASS. APK debug de laboratorio SHA-256 `EAA59F1099629A1C014D08C772871D65A2152D4B86A0393987B918A016B85D1C`.
- Mapas, autenticación, datos Room y operaciones ordinarias de rutas/reservas/conductor mantienen componentes DEMO/locales; el push sigue simulado. No se acredita MVP conectado.
- Gate SDD-1 permanece NO APROBADO; escrituras conectadas deshabilitadas; CI y runtime remoto NOT_RUN.
