# ANDROID-006 - Decisiones contractuales pendientes

Estado: PENDIENTE DE CONCILIACION.

## Mark / Backend
- Confirmar identificadores y tipos de rutas y salidas.
- Proponer operaciones y contratos OpenAPI candidatos.
- Definir estados y catalogos de errores.
- Definir fechas, horarios y representacion UTC.
- Precisar autenticacion, permisos e idempotencia.
- Establecer compatibilidad con contratos existentes.

## Byron / Integridad
- Validar control transaccional de disponibilidad.
- Revisar reserva unica activa por salida y pasajero.
- Revisar restricciones ante condiciones de carrera.
- Validar cancelacion y restitucion de capacidad.
- Acordar tratamiento de registros historicos.

## Ame / Android
- Conciliar DTO con contratos propuestos.
- Definir interfaz de seleccion de fecha y salida.
- Diseñar Room 7 y migracion no destructiva.
- Definir pruebas Android aisladas.
- Conservar evidencia ANDROID-005 por separado.

## DaRa / Coordinacion
- Aprobar modelo contractual final.
- Resolver alcance de ANDROID-006.
- Autorizar por separado implementacion y migracion.
- Autorizar por separado futura integracion API.

## Preguntas abiertas
- Horizonte de generacion de salidas recurrentes.
- Zona horaria definida por ruta o por servicio.
- Capacidad de salida y cambios posteriores.
- Semantica de reservas legacy sin tripInstanceId.
- Catalogo definitivo de estados activos.
- Formato y ciclo de vida de idempotency keys.
- Contratos vigentes que requieren compatibilidad.

Commit, push y CI documentales autorizados solo en PR Draft #13. No hay autorizacion de implementacion, merge o despliegue.

## Revision documental 839-EM.2 - acuerdos y pendientes

### Principios con conformidad favorable de Ame, Mark y Byron

- Separar RouteTemplate, RideOffer, TripInstance,
  SeatRequest y Booking.
- Una reserva activa por pasajero y salida individual.
- Capacidad independiente por TripInstance.
- Evitar sobreventa y doble devolucion.
- Backend como fuente de verdad en modalidad conectada.
- Separar estados locales de sincronizacion de Booking.
- Conservar #11 y #12 sin alterar datos ni asientos.

Estos principios no equivalen a aprobacion definitiva
del contrato ni del Gate SDD-1.

### Decisiones aun abiertas

- DaRa: estados activos definitivos, retenciones temporales
  y ciclo de vida de SeatRequest.
- DaRa y equipo: salidas coincidentes y cambios de horario.
- Byron: mecanismo de indices, transacciones y recuperacion
  de commit incierto; retencion de idempotencia.
- Mark y Ame: mapping persistente de Long y String.
- Mark y Ame: DTO de coordenadas, encuentro, precio,
  vehiculo y conductor, incluidos privacidad y snapshots.
- Equipo: expiracion, reconciliacion y versionado.
- DaRa: ratificacion posterior de discrepancias resueltas.

### Restricciones vigentes

DaRa autoriza cambios exclusivamente documentales en
el PR Draft #13: commit, push y CI controlado.

El PR debe permanecer Draft. No hay autorizacion de merge.

No implementar ANDROID-006, ni ejecutar Room 6 a 7,
ni modificar endpoints o AAB firmado, Google Play,
infraestructura o despliegues productivos.

OpenAPI v0.2 permanece sin modificaciones.
Los 50 escenarios funcionales permanecen NOT_RUN.
Presupuesto adicional autorizado: 0 MXN.
