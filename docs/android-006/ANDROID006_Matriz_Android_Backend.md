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

## 3. Operaciones candidatas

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

Codigos HTTP, cuerpos y nombres de error: por definir.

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
Sin commit, push, PR, merge o despliegue.
Presupuesto adicional: 0 MXN.