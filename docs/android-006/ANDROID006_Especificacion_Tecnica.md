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

Restriccion candidata:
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

Estados activos candidatos:
- CONFIRMED
- PENDING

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
Sin implementacion, migracion, despliegue, commit, push,
PR, merge ni modificacion del AAB firmado.
Presupuesto adicional: 0 MXN.