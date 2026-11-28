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

No hay autorizacion de implementacion o despliegue.