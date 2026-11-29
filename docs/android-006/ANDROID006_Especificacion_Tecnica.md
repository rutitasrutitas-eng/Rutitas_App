# ANDROID-006 — Gestion de salidas y reservas recurrentes

Estado: DISENO CANDIDATO / NO IMPLEMENTADO
Autorizacion: DaRa, solo documentacion y propuesta contractual.
Base actual: Room 6.
Migracion propuesta: Room 6 a 7 (NO EJECUTAR).

## 1. Objetivo

Separar las rutas publicadas de sus salidas individuales.
Garantizar una sola reserva activa por pasajero y salida,
sin impedir reservas en otras fechas.

## 2. Modelo propuesto

### routes
Conserva la publicacion y su patron de recurrencia.

### trip_instances
Nueva entidad candidata:
- id: identificador estable de la salida.
- routeId: ruta publicada asociada.
- serviceDate: fecha ISO YYYY-MM-DD.
- departureLocalTime: hora local estructurada.
- timeZoneId: identificador IANA.
- capacity: capacidad total de esa salida.
- availableSeats: disponibilidad de esa salida.
- status: estado operativo.

Restriccion candidata NO RATIFICADA:
UNIQUE(routeId, serviceDate, departureLocalTime)

Debe revisarse si una ruta admite mas de una salida
en la misma fecha y horario.

### bookings
Relacion candidata:
- tripInstanceId nullable para migracion historica.
- ownerUserId: pasajero propietario.
- status: estado persistido.
- seats: cantidad reservada.

## 3. Unicidad

Se permite solamente una reserva activa por:
(ownerUserId, tripInstanceId).

Estados de reserva remota v0.2: CONFIRMED y CANCELLED.
Estados locales separados: PENDING_SYNC y RESULT_UNKNOWN.
Retencion PENDING remota: pendiente de decision.

La restriccion debe considerar solo estados activos,
por ejemplo mediante indice unico parcial de SQLite.

Los registros historicos con tripInstanceId NULL
requieren una politica separada. No se inventaran fechas.

## 4. Reglas de reserva

La operacion debe ser transaccional:
1. Validar sesion y pasajero.
2. Validar salida y estado.
3. Verificar ausencia de reserva activa duplicada.
4. Descontar asientos de la salida, solo si hay capacidad.
5. Insertar reserva con identidad de salida.
6. Confirmar o revertir toda la transaccion.

Una solicitud duplicada rechazada no descuenta asientos.

## 5. Cancelacion

Cancelar una reserva activa una sola vez.
Restaurar asientos unicamente en su tripInstanceId.
Una cancelacion repetida no restaura asientos adicionales.
Una nueva reserva posterior sera posible si quedan lugares.

## 6. Datos historicos

Conservar integralmente las reservas #11 y #12:
- Sin cambios de ID, propietario ni estado.
- Sin asignar serviceDate artificial.
- Sin generar tripInstanceId artificial.
- Sin recalcular o devolver asientos automaticamente.

La migracion debera preservar registros previos.
Se requiere definir como presentar reservas historicas
sin salida individual y como validar sus codigos.

## 7. Migracion Room 6 a 7

Solo propuesta:
- Crear tabla trip_instances.
- Agregar vinculo nullable en bookings.
- Agregar indices y restricciones verificadas.
- Actualizar DAO y repositorios.
- Exportar y comprobar esquema.
- Probar migracion con datos historicos reales simulados.

Sin fallback destructivo.
No modificar AppDatabase ni Migrations.kt hasta autorizacion.

## 8. Matriz minima de pruebas

- Primera reserva activa: permitida.
- Duplicado en misma salida: rechazado.
- Distinta salida recurrente: permitido.
- Otro pasajero: permitido si hay capacidad.
- Cancelacion y nueva reserva: permitido.
- Concurrencia: una sola reserva activa por pasajero y salida.
- Sobreventa: imposible.
- Duplicado rechazado: asientos intactos.
- Cancelacion repetida: sin doble restitucion.
- Reinicio de aplicacion: datos persistentes.
- Cambio de cuenta: aislamiento de reservas.
- Migracion 6 a 7: conservacion de datos historicos.
- Reservas #11 y #12: intactas.

## 9. Contrato Backend candidato

Coordinar con Mark y Byron:
- Identidad de ruta publicada.
- Identidad de salida tripInstanceId.
- Fechas, horas y zona horaria.
- Disponibilidad por salida.
- Reserva y cancelacion atomicas.
- Errores de duplicidad y falta de capacidad.
- Autorizacion del servidor.
- Concurrencia e idempotencia.

El Backend sera la autoridad final en la integracion real.

## 10. Pendientes para coordinacion

- Definir generacion y horizonte de salidas.
- Confirmar zona horaria de servicio por ruta.
- Definir estados finales e identificadores.
- Aprobar semantica de cancelacion y reprogramacion.
- Conciliar OpenAPI con Mark y Byron.
- Autorizar por separado la implementacion Room 7.

## 11. Restricciones

ANDROID-005 permanece separado.
No modificar reservas #11 y #12.
Solo se autorizan commit, push, PR Draft y CI documentales.
Sin implementacion, migracion, merge, despliegue ni AAB firmado.
Presupuesto adicional: 0 MXN.

## 12. Revision documental 839-EM.2 - estados y salidas

Estado: propuesta sujeta a conciliacion contractual.
Referencia: BACKEND-RECURRENT-05 v0.2 y BYRON-001.
No implica implementacion ni aprobacion del Gate SDD-1.

### Estados y solicitudes

En modalidad conectada, el contrato v0.2 contempla reservas
CONFIRMED y CANCELLED.

PENDING_SYNC y RESULT_UNKNOWN son estados locales de una
intencion de sincronizacion, no reservas confirmadas.

SeatRequest debe modelarse separadamente de Booking.
Su ciclo de vida y relacion con reservas requieren conciliacion.

No se implementara retencion temporal de asientos ni un estado
PENDING remoto sin decision de negocio de DaRa y revision de Byron.

La unicidad de reservas activas se define por pasajero y
tripInstanceId. El conjunto definitivo de estados activos y
su mecanismo de persistencia requieren ratificacion.
Una reserva cancelada no bloquea una nueva reserva valida.

### Salidas con horarios coincidentes

UNIQUE(routeId, serviceDate, departureLocalTime) es una
alternativa candidata, NO una restriccion aprobada.

Antes de definir un indice se debe acordar:
- Si una publicacion admite dos salidas a la misma hora.
- Si vehiculo, conductor u otro atributo distingue salidas.
- El identificador persistente de cada ocurrencia.
- La estrategia de generacion de salidas recurrentes.
- El comportamiento ante cambios de zona y horario.

La identidad estable de TripInstance no dependera de
etiquetas visuales como "Hoy".

### Concurrencia e idempotencia

Backend sera la fuente de verdad en modalidad conectada.
Crear o cancelar una reserva requiere atomicidad,
unicidad y control de capacidad independiente por salida.

Una cancelacion repetida no devolvera lugares dos veces.
Un duplicado rechazado no descontara disponibilidad.

La intencion local debera conservar Idempotency-Key,
cuenta, recurso, metodo, payload y expectedVersion cuando
corresponda, sin almacenar credenciales.

Ante RESULT_UNKNOWN no se mostrara CONFIRMED ni se
generara una clave nueva para reintentar a ciegas.
La reconciliacion, retencion y expiracion estan pendientes.

Un conflicto de expectedVersion requiere recargar datos
autoritativos y resolver el cambio con el usuario.
No se sobrescribira silenciosamente una version nueva.

### Preservacion historica

Las reservas #11 y #12 no se eliminan, reasignan ni
modifican. No reciben fechas ni tripInstanceId artificiales.
No se recalcula automaticamente su disponibilidad.

Room 6 a 7 sigue siendo exclusivamente una migracion
candidata no ejecutada.

### Validacion

Los 50 escenarios funcionales de BACKEND-RECURRENT
permanecen NOT_RUN. Los controles CI del PR documental
no constituyen ejecucion de esas pruebas.
