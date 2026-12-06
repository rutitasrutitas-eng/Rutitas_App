# RUTITAS-PUSH-001.3 - Matriz de pruebas Etapa B

Estado: CANDIDATO DOCUMENTAL / NO EJECUTADO / PENDIENTE_RATIFICACION

Fecha: 2026-12-06

Autorizacion: DaRa - Coordinacion General, exclusivamente documentacion y
casos de prueba de RUTITAS-PUSH-001.3 Etapa B.

Responsable Android: Ame.

Revision final: Mark (Backend), Ulises (seguridad), Byron (integridad) y
DaRa (coordinacion).

Rama: feature/android-push001-simulated.

HEAD verificado al preparar este documento:
c4d76155dbda4cb51ba300b839b2839fae745173.

Este documento no ejecuta pruebas, no crea codigo de prueba y no autoriza
implementacion. Los 24 casos siguientes son casos documentales de Etapa B;
no reemplazan ni reejecutan las pruebas existentes de Etapa A o P1.

## 1. Objetivo

Definir los casos que deberan validarse cuando Mark, Ulises, Byron y DaRa
ratifiquen el contrato y las condiciones de seguridad de PUSH-001.3.

Cada caso tiene un resultado esperado condicionado a una decision. No se
inventan codigos HTTP, formatos de proofTicket, TTL, bytes criptograficos ni
valores de contrato.

## 2. Reglas de la matriz

- Todos los casos usan datos sinteticos.
- Todos los casos permanecen no_ejecutada hasta autorizacion separada.
- Un caso bloqueado no se marca como aprobado por analogia con otra prueba.
- Un resultado esperado que depende de una decision se escribe como
  "segun PUSH-Dxx"; no se fija el valor definitivo.
- Los 15/15 unitarios, 5/5 instrumentados y 24/24 P1 existentes son
  evidencia previa, no resultados de esta matriz.
- No se crean endpoints, pantallas, DTO definitivos ni pruebas de producto
  en esta etapa.

## 3. Evidencia existente y cobertura

| Evidencia | Resultado citado | Cobertura | Limite |
|---|---|---|---|
| PushAssociationCoordinatorTest | 15/15, 0 fallidas, 0 omitidas | Coordinacion local, persistencia, idempotencia basica, cuentas | No contrato remoto ni proofTicket real |
| PushAssociationStoreInstrumentedTest | 5/5, 0 fallidas, 0 omitidas | Store, aislamiento, rechazo de proofTicket, recreacion | No logout, mensajes ni backup |
| PushP1VectorTest | 24/24, 0 fallidas, 0 omitidas | Transcript P1, firma DER, mutaciones y negativos | No red, FCM, Keystore runtime ni asociacion real |
| PushP256KeyManagerInstrumentedTest | 9 pruebas definidas; sin XML localizado | Key manager en dispositivo | No se declara ejecutada en esta revision |

Brechas que cubre Etapa B:

- Contrato remoto de start/confirm.
- proofTicket real.
- ETag y conflictos.
- Idempotencia, expiracion y reconciliacion.
- Recuperacion local, migracion y backup.
- Logout, cambio de cuenta offline y mensajes tardios.
- Seguridad, redaccion de logs y proteccion de metadatos.
- API 26 y flujo completo de asociacion.

## 4. Matriz de 24 casos

| ID | Area | Caso documental | Resultado esperado | Dependencia | Estado |
|---|---|---|---|---|---|
| PUSH-TB-01 | Contrato | Validar la operacion logica start con el contrato ratificado. | Entradas, salidas, validacion, errores y autorizacion coinciden con el contrato aprobado; no se usa el gateway simulado como contrato. | PUSH-D01 | no_ejecutada |
| PUSH-TB-02 | Contrato | Validar la operacion logica confirm con el contrato ratificado. | Entradas, salidas, validacion, errores y autorizacion coinciden con el contrato aprobado; no se fija metodo ni ruta en esta matriz. | PUSH-D01 | no_ejecutada |
| PUSH-TB-03 | Contrato | Validar errores de start: sin cuenta, recuperacion de clave, digest distinto, fallo de transporte y fallo inesperado. | Cada resultado local se mapea al error o estado remoto aprobado sin confirmar una asociacion inexistente. | PUSH-D01, PUSH-D04 | no_ejecutada |
| PUSH-TB-04 | Contrato | Validar errores de confirm: sin intento, sin challenge, cuenta cambiada, recuperacion de clave, transporte incierto y binding ausente. | Cada resultado local se mapea al error o estado remoto aprobado; no se inventa un binding. | PUSH-D01, PUSH-D04 | no_ejecutada |
| PUSH-TB-05 | proofTicket | Validar emision y formato de proofTicket segun la decision de seguridad. | El ticket solo se acepta si cumple el formato y la vigencia aprobados; no se almacena ni presenta antes de esa decision. | PUSH-D02 | no_ejecutada |
| PUSH-TB-06 | proofTicket | Validar proofTicket ausente, invalido, expirado o reutilizado. | El sistema rechaza, renueva o solicita recuperacion segun PUSH-D02; no confirma de forma optimista. | PUSH-D02 | no_ejecutada |
| PUSH-TB-07 | proofTicket | Validar almacenamiento y transporte de proofTicket. | No hay ticket en texto plano, logs ni snapshot sin decision expresa; la proteccion coincide con PUSH-D02 y PUSH-D07. | PUSH-D02, PUSH-D07 | no_ejecutada |
| PUSH-TB-08 | ETag | Validar confirmacion con ETag vigente. | La operacion usa la precondicion aprobada y no sobrescribe un binding mas reciente. | PUSH-D03 | no_ejecutada |
| PUSH-TB-09 | ETag | Validar ETag obsoleto o conflicto concurrente. | Se recarga el estado autoritativo y se resuelve el conflicto segun PUSH-D03; no hay sobrescritura silenciosa. | PUSH-D03 | no_ejecutada |
| PUSH-TB-10 | ETag | Validar ETag ausente o desconocido. | El comportamiento es el aprobado por PUSH-D03; no se ejecuta una escritura incondicional por defecto. | PUSH-D03 | no_ejecutada |
| PUSH-TB-11 | Idempotencia | Repetir start tras fallo de transporte con la misma intencion. | Se reutiliza la misma idempotencyKey y no se crea una mutacion duplicada. | PUSH-D04 | no_ejecutada |
| PUSH-TB-12 | Idempotencia | Resolver RESULT_UNKNOWN mediante consulta o reconciliacion. | No se reintenta a ciegas ni se muestra CONFIRMED; el estado se resuelve con el mecanismo aprobado. | PUSH-D04 | no_ejecutada |
| PUSH-TB-13 | Idempotencia | Validar retencion y expiracion de idempotencyKey. | La clave se conserva, purga o renueva segun PUSH-D04; una clave expirada no se reutiliza como si fuera nueva. | PUSH-D04 | no_ejecutada |
| PUSH-TB-14 | Idempotencia | Diferenciar recuperacion idempotente de mutacion nueva tras FAILED. | La recuperacion conserva la intencion; una mutacion nueva obtiene una clave nueva segun PUSH-D04. | PUSH-D04 | no_ejecutada |
| PUSH-TB-15 | Idempotencia | Confirmar tras reinicio o RESULT_UNKNOWN. | Se conserva la misma intencion, challenge y clave; no se genera un binding duplicado. | PUSH-D04 | no_ejecutada |
| PUSH-TB-16 | Recuperacion local | Persistir y recargar la asociacion entre procesos e instancias. | La cuenta y la instalacion recuperan su estado sin mezclar datos de otra cuenta. | PUSH-D05 | no_ejecutada |
| PUSH-TB-17 | Recuperacion local | Validar version, migracion y snapshot corrupto. | El store aplica la politica aprobada; no borra ni reemplaza estado silenciosamente. | PUSH-D05 | no_ejecutada |
| PUSH-TB-18 | Recuperacion local | Validar persistencia de etag y proofTicket. | etag se usa segun PUSH-D03; proofTicket no se persiste sin PUSH-D02. | PUSH-D02, PUSH-D03, PUSH-D05 | no_ejecutada |
| PUSH-TB-19 | Cuenta/logout | Ejecutar logout durante o despues de una asociacion. | La asociacion se borra, conserva o marca segun PUSH-D06; no queda acceso cruzado entre cuentas. | PUSH-D06 | no_ejecutada |
| PUSH-TB-20 | Cuenta/logout | Cambiar de cuenta sin conexion durante start o confirm. | Se conserva el intento original como ACCOUNT_CHANGED y la nueva cuenta no hereda el binding. | PUSH-D06 | no_ejecutada |
| PUSH-TB-21 | Mensajes | Recibir un mensaje tardio, duplicado o en vuelo durante cambio de cuenta. | Se aplica deduplicacion y navegacion autorizada segun PUSH-D06; no se entrega a la cuenta equivocada. | PUSH-D06 | no_ejecutada |
| PUSH-TB-22 | Seguridad | Revisar logs, errores y trazas de asociacion. | No aparecen secretos, proofTicket, JWT, claves privadas ni datos personales innecesarios. | PUSH-D07 | no_ejecutada |
| PUSH-TB-23 | Seguridad | Revisar proteccion local, backup y extraccion de datos. | Los metadatos se protegen, retienen y eliminan segun PUSH-D05 y PUSH-D07; no se extraen sin decision. | PUSH-D05, PUSH-D07 | no_ejecutada |
| PUSH-TB-24 | Seguridad | Perder o invalidar la clave P-256 durante la asociacion. | Se exige recuperacion explicita; no se genera una asociacion nueva ni se conserva un binding incompatible sin decision. | PUSH-D02, PUSH-D07 | no_ejecutada |

## 5. Criterios de ejecucion futura

Antes de ejecutar cualquier caso:

- PUSH-D01 a PUSH-D08 deben tener decision registrada o una excepcion
  aprobada con alcance y vigencia.
- Debe existir contrato Backend revisado por Mark y Byron.
- Ulises debe aprobar las condiciones de seguridad aplicables.
- DaRa debe autorizar la ejecucion y el entorno.
- Los datos deben ser sinteticos.
- Debe existir evidencia reproducible y saneada.
- No se permite Firebase real, Azure, Backend real no autorizado, AAB
  firmado, Google Play ni despliegue.

Un caso puede ejecutarse de forma parcial solo si su dependencia esta
resuelta y el alcance parcial se registra. Un resultado parcial no se
presenta como aprobacion total.

## 6. Trazabilidad

| Grupo | Casos | Decisiones | Evidencia base |
|---|---|---|---|
| Contrato | PUSH-TB-01 a PUSH-TB-04 | PUSH-D01, PUSH-D04 | PushAssociationModels.kt; PushAssociationCoordinator.kt; PushAssociationGateway.kt |
| proofTicket | PUSH-TB-05 a PUSH-TB-07 | PUSH-D02, PUSH-D07 | PushAssociationModels.kt; PushAssociationStore.kt |
| ETag | PUSH-TB-08 a PUSH-TB-10 | PUSH-D03 | PushAssociationModels.kt; PushAssociationGateway.kt |
| Idempotencia | PUSH-TB-11 a PUSH-TB-15 | PUSH-D04 | PushAssociationCoordinator.kt; PushAssociationCoordinatorTest.kt |
| Recuperacion local | PUSH-TB-16 a PUSH-TB-18 | PUSH-D02, PUSH-D03, PUSH-D05 | PushAssociationStore.kt; PushAssociationStoreInstrumentedTest.kt |
| Cuenta/logout/mensajes | PUSH-TB-19 a PUSH-TB-21 | PUSH-D06 | BackendAuthRepository.kt; BackendUnauthorizedInterceptor.kt |
| Seguridad | PUSH-TB-22 a PUSH-TB-24 | PUSH-D05, PUSH-D07 | PushP256KeyManager.kt; SecureTokenStore.kt; AppModule.kt; AndroidManifest.xml |

Referencias:

- PUSH0013_CONCILIACION_CONTRACTUAL.md
- PUSH0013_DECISIONES_PENDIENTES.md
- docs/PUSH0013_AUTORIZACION_EXPERIMENTAL.md
- docs/standards/estados-y-transiciones.md

## 7. Criterios de aceptacion documental

Esta matriz podra considerarse completa para revision cuando:

- Tenga exactamente 24 casos con IDs unicos.
- Cada caso tenga area, resultado esperado, dependencia y estado.
- Ningun resultado dependa de un valor contractual inventado.
- Los casos existentes y los de Etapa B esten separados.
- Todos los casos permanezcan no_ejecutada hasta autorizacion.
- No se hayan creado ni modificado pruebas, codigo, CI o configuracion.
- Mark, Ulises, Byron y DaRa puedan aprobar, rechazar o reformular cada
  dependencia.

La aceptacion de esta matriz no autoriza ejecucion ni implementacion.

## 8. Restricciones vigentes

- Solo documentacion y casos de prueba.
- Sin ejecucion de pruebas.
- Sin commit, push ni merge.
- Sin cambios en memoria.md hasta autorizacion separada.
- Sin Firebase, Azure, Backend real, AAB, Google Play ni despliegues.
- Presupuesto adicional: 0 MXN.
