# RUTITAS-PUSH-001.3 - Decisiones pendientes Etapa B

Estado: CANDIDATO DOCUMENTAL / PENDIENTE_RATIFICACION

Fecha: 2026-12-06

Autorizacion: DaRa - Coordinacion General, exclusivamente documentacion y
casos de prueba de RUTITAS-PUSH-001.3 Etapa B.

Responsable Android: Ame.

Revision final: Mark (Backend), Ulises (seguridad), Byron (integridad) y
DaRa (coordinacion).

Rama: feature/android-push001-simulated.

HEAD verificado al preparar este documento:
c4d76155dbda4cb51ba300b839b2839fae745173.

Este registro no aprueba ninguna decision. Todas permanecen en estado
propuesto hasta que la autoridad humana correspondiente las ratifique con
evidencia y alcance identificables.

## 1. Reglas del registro

- decision=propuesto para las ocho decisiones.
- ejecucion=no_iniciado y verificacion=no_ejecutada para Etapa B.
- tipo=— porque este documento no implementa comportamiento.
- Una recomendacion no vinculante no equivale a decision.
- Ninguna opcion se selecciona por aparecer en un ejemplo, una prueba o una
  conversacion.
- Un agente no puede aprobar, autoaprobar ni sustituir a Mark, Ulises, Byron
  o DaRa.
- Las decisiones deben registrar fecha, alcance, evidencia, aprobador y
  consecuencias.
- Las decisiones que afecten seguridad, datos o contrato requieren revision
  de las areas correspondientes.

## 2. Resumen

| ID | Tema | Responsable | Estado | Bloquea |
|---|---|---|---|---|
| PUSH-D01 | Contrato de operaciones start/confirm | Mark / DaRa | propuesto | Contrato y pruebas de contrato |
| PUSH-D02 | proofTicket: formato, ciclo y almacenamiento | Ulises / Mark | propuesto | Seguridad y pruebas de ticket |
| PUSH-D03 | ETag, precondiciones y conflicto | Mark / Byron | propuesto | Concurrencia y recuperacion |
| PUSH-D04 | Idempotencia, resultado incierto y expiracion | Mark / Byron | propuesto | Reintentos y reconciliacion |
| PUSH-D05 | Persistencia, cifrado, migracion y retencion | Ulises / Byron | propuesto | Almacenamiento local y datos |
| PUSH-D06 | Cuenta, logout, mensajes y navegacion | DaRa / Ulises | propuesto | Ciclo de sesion y mensajes |
| PUSH-D07 | Seguridad, logs y minimizacion de datos | Ulises | propuesto | Amenazas y privacidad |
| PUSH-D08 | Criterios de aceptacion y ratificacion | DaRa | propuesto | Cierre de Etapa B |

## 3. PUSH-D01 - Contrato de operaciones start/confirm

Pregunta: que contrato regira las operaciones logicas de inicio y
confirmacion de asociacion, y como se relacionan con la forma local actual?

Opciones sin seleccionar:

- Mantener las operaciones logicas actuales y definir un contrato remoto
  nuevo.
- Adaptar las operaciones locales a un contrato Backend ya existente.
- Separar contrato de asociacion y contrato de renovacion en documentos
  distintos.

Evidencia requerida:

- Contrato revisado por Mark y DaRa.
- Identificacion de operaciones, entradas, salidas, validaciones, errores,
  autorizacion y versionado.
- Correspondencia con BackendApiService.kt y con los modelos locales.
- Confirmacion de que no se reutiliza un endpoint ajeno sin acuerdo.

Recomendacion no vinculante: no fijar metodo HTTP, ruta ni DTO definitivo
hasta que Mark y DaRa acuerden el contrato. Mantener los nombres locales
como evidencia, no como contrato.

Consecuencia si permanece abierta: no se pueden ejecutar pruebas de contrato
ni implementar integracion real; Etapa B permanece bloqueada.

Aprobador: Mark (Backend) y DaRa (coordinacion).

Dependencias y casos: PUSH-D04; PUSH-TB-01 a PUSH-TB-04.

Estado: propuesto.

## 4. PUSH-D02 - proofTicket

Pregunta: que formato, ciclo de vida, proteccion y reglas de consumo tiene
proofTicket, y donde puede almacenarse?

Opciones sin seleccionar:

- Mantener proofTicket fuera del almacenamiento local hasta una decision
  posterior.
- Persistir un ticket opaco con proteccion adicional y ciclo definido.
- No usar proofTicket en la primera version del contrato.

Evidencia requerida:

- Revision de Ulises sobre formato, integridad, replay y proteccion.
- Definicion de emision, uso, consumo, renovacion, revocacion y expiracion.
- Regla de errores para ticket ausente, invalido, expirado o reutilizado.
- Decision de almacenamiento y transporte.
- Relacion con la firma P-256 y con la identidad de cuenta/sesion.

Recomendacion no vinculante: conservar el rechazo actual de proofTicket no
nulo en el store hasta que exista decision de seguridad. No definir formato,
TTL ni bytes en este documento.

Consecuencia si permanece abierta: no se puede completar una asociacion real
ni probar el ciclo de ticket; el store no debe relajarse.

Aprobador: Ulises (seguridad) y Mark (Backend).

Dependencias y casos: PUSH-D01, PUSH-D07; PUSH-TB-05 a PUSH-TB-07,
PUSH-TB-18.

Estado: propuesto.

## 5. PUSH-D03 - ETag y precondiciones

Pregunta: que representa ETag, que precondiciones se usan y como se resuelve
un conflicto concurrente?

Opciones sin seleccionar:

- Usar ETag con precondicion y recarga autoritativa ante conflicto.
- No usar ETag en la primera version.
- Sustituir ETag por otro mecanismo de version acordado con Backend.

Evidencia requerida:

- Definicion de recurso y version por Mark.
- Regla de conflicto, recarga y resolucion por Byron.
- Prueba de concurrencia y de ausencia de sobrescritura silenciosa.
- Correspondencia con el contrato y con el estado local.

Recomendacion no vinculante: no tratar el ETag actual como control de
concurrencia hasta que exista semantica aprobada. Mantener el campo como
observado, no como garantia.

Consecuencia si permanece abierta: una actualizacion concurrente puede
perder o duplicar estado; no se puede validar recuperacion.

Aprobador: Mark (Backend) y Byron (integridad).

Dependencias y casos: PUSH-D01, PUSH-D04; PUSH-TB-08 a PUSH-TB-10.

Estado: propuesto.

## 6. PUSH-D04 - Idempotencia y resultado incierto

Pregunta: como se conserva, reutiliza, expira y reconcilia idempotencyKey, y
cuando una operacion es recuperacion idempotente o mutacion nueva?

Opciones sin seleccionar:

- Reutilizar la misma clave para toda la intencion hasta un resultado
  definitivo.
- Emitir una clave nueva para cada intento de mutacion.
- Usar una clave por operacion con consulta de resultado y expiracion
  definida.

Evidencia requerida:

- Regla de ciclo de vida y retencion por Mark y Byron.
- Mecanismo de consulta o reconciliacion de RESULT_UNKNOWN.
- Regla para start tras FAILED y para confirm tras reinicio.
- Prueba de ausencia de mutacion duplicada y de reintento ciego.
- Decision sobre expiracion y limpieza.

Recomendacion no vinculante: mantener RESULT_UNKNOWN sin confirmacion
optimista ni reintento ciego. No fijar TTL ni cantidad de reintentos hasta
la decision.

Consecuencia si permanece abierta: no se puede garantizar que un reintento
no duplique una asociacion; las pruebas de idempotencia permanecen
bloqueadas.

Aprobador: Mark (Backend) y Byron (integridad).

Dependencias y casos: PUSH-D01; PUSH-TB-11 a PUSH-TB-15.

Estado: propuesto.

## 7. PUSH-D05 - Persistencia, cifrado, migracion y retencion

Pregunta: que proteccion, formato, migracion, retencion y borrado requiere
el estado local de asociacion?

Opciones sin seleccionar:

- Mantener SharedPreferences JSON plano con allowBackup=false y controles
  adicionales.
- Cifrar el snapshot y definir migracion y rotacion.
- Mover el estado a otro almacenamiento aprobado.

Evidencia requerida:

- Revision de Ulises y Byron sobre datos, amenazas y proteccion.
- Definicion de version, migracion, corrupcion y recuperacion.
- Politica de retencion y borrado por cuenta, logout y desinstalacion.
- Decision de backup/extraccion y pruebas correspondientes.

Recomendacion no vinculante: no migrar, cifrar ni cambiar el store sin
decision. Mantener allowBackup=false y el rechazo de proofTicket no nulo
como estado observado, no como solucion definitiva.

Consecuencia si permanece abierta: los metadatos locales y su ciclo de vida
no tienen aceptacion de seguridad; no se puede cerrar Etapa B.

Aprobador: Ulises (seguridad) y Byron (integridad).

Dependencias y casos: PUSH-D02, PUSH-D07; PUSH-TB-16 a PUSH-TB-18,
PUSH-TB-23.

Estado: propuesto.

## 8. PUSH-D06 - Cuenta, logout, mensajes y navegacion

Pregunta: que ocurre con la asociacion al cerrar sesion, cambiar de cuenta o
recibir mensajes tardios, duplicados o en vuelo?

Opciones sin seleccionar:

- Borrar la asociacion al logout.
- Conservarla por cuenta y revalidarla al restaurar sesion.
- Marcarla como inactiva y requerir recuperacion explicita.

Evidencia requerida:

- Decision de DaRa sobre ciclo de sesion y navegacion.
- Revision de Ulises sobre aislamiento y mensajes.
- Regla para logout, cambio de cuenta offline, mensajes tardios y
  deduplicacion.
- Pruebas de no entrega a la cuenta equivocada.

Recomendacion no vinculante: definir primero el hook de logout y la
revalidacion de cuenta; no implementar mensajes ni navegacion antes de esa
decision.

Consecuencia si permanece abierta: el estado PUSH puede sobrevivir a logout
sin politica aprobada y los mensajes no tienen comportamiento seguro.

Aprobador: DaRa (coordinacion) y Ulises (seguridad).

Dependencias y casos: PUSH-D05; PUSH-TB-19 a PUSH-TB-21.

Estado: propuesto.

## 9. PUSH-D07 - Seguridad, logs y minimizacion de datos

Pregunta: que amenazas, datos, logs y controles aplican a la asociacion PUSH
y a su evidencia?

Opciones sin seleccionar:

- Mantener el nivel actual y documentar limites.
- Endurecer redaccion, minimizacion y proteccion antes de integracion.
- Requerir un analisis de amenazas y controles adicionales por etapa.

Evidencia requerida:

- Revision de Ulises sobre amenazas y datos.
- Lista de datos permitidos y prohibidos en logs.
- Regla de redaccion de errores y evidencia.
- Pruebas de ausencia de secretos y datos personales innecesarios.
- Decision sobre retencion de evidencia.

Recomendacion no vinculante: no registrar secretos, proofTicket, JWT, claves
privadas ni datos personales innecesarios. Mantener la evidencia saneada y
separar resultados reales de simulados.

Consecuencia si permanece abierta: no se puede declarar seguridad ni
privacidad aceptadas; la integracion real permanece bloqueada.

Aprobador: Ulises (seguridad).

Dependencias y casos: PUSH-D02, PUSH-D05; PUSH-TB-22 a PUSH-TB-24.

Estado: propuesto.

## 10. PUSH-D08 - Criterios de aceptacion y ratificacion

Pregunta: que criterios permiten aceptar Etapa B y quien ratifica el cierre?

Opciones sin seleccionar:

- Aceptar solo cuando D01 a D07 esten resueltas y la matriz este revisada.
- Aceptar con pendientes no bloqueantes documentados y responsables.
- Rechazar Etapa B y devolverla a analisis.

Evidencia requerida:

- Revision de Mark, Ulises, Byron y DaRa.
- Decisiones D01 a D07 registradas con evidencia.
- Matriz de pruebas revisada.
- Confirmacion de que no hubo cambios de codigo, pruebas, CI ni
  configuracion.
- Confirmacion de que no se ejecutaron pruebas, commit, push, merge,
  Firebase, Azure ni despliegues.

Recomendacion no vinculante: no declarar aceptada Etapa B mientras existan
decisiones bloqueantes abiertas. La aceptacion documental no autoriza
implementacion.

Consecuencia si permanece abierta: Etapa B no tiene cierre formal y no puede
pasar a una etapa de implementacion.

Aprobador: DaRa (coordinacion), con revision de Mark, Ulises y Byron.

Dependencias y casos: PUSH-D01 a PUSH-D07; PUSH-TB-01 a PUSH-TB-24.

Estado: propuesto.

## 11. Orden y dependencias

No hay un orden de aprobacion ratificado. El orden siguiente es una
propuesta no vinculante para reducir bloqueos:

1. PUSH-D01 y PUSH-D07: contrato y criterios de seguridad.
2. PUSH-D02 y PUSH-D04: ticket e idempotencia.
3. PUSH-D03 y PUSH-D05: concurrencia y persistencia.
4. PUSH-D06: ciclo de cuenta, logout y mensajes.
5. PUSH-D08: aceptacion y ratificacion.

Mark, Ulises, Byron y DaRa pueden agrupar, reordenar o rechazar este orden.

## 12. Criterios de cierre

Una decision puede pasar de propuesto a aprobado solo si:

- La autoridad humana correspondiente la aprueba de forma explicita.
- Se registra fecha, alcance y evidencia.
- Se identifican consecuencias y dependencias.
- Se actualiza la trazabilidad de la matriz.
- No se autoaprueba ni se infiere por silencio.
- No se presenta una recomendacion como decision.

Una decision rechazada debe registrar motivo y efecto sobre Etapa B. Una
decision supersedida debe conservar su sustituto trazable.

## 13. Trazabilidad

| Decision | Documento principal | Casos | Evidencia base |
|---|---|---|---|
| PUSH-D01 | PUSH0013_CONCILIACION_CONTRACTUAL.md | PUSH-TB-01 a PUSH-TB-04 | PushAssociationModels.kt; PushAssociationCoordinator.kt; BackendApiService.kt |
| PUSH-D02 | PUSH0013_CONCILIACION_CONTRACTUAL.md | PUSH-TB-05 a PUSH-TB-07, PUSH-TB-18 | PushAssociationModels.kt; PushAssociationStore.kt |
| PUSH-D03 | PUSH0013_CONCILIACION_CONTRACTUAL.md | PUSH-TB-08 a PUSH-TB-10 | PushAssociationModels.kt; PushAssociationGateway.kt |
| PUSH-D04 | PUSH0013_CONCILIACION_CONTRACTUAL.md | PUSH-TB-11 a PUSH-TB-15 | PushAssociationCoordinator.kt |
| PUSH-D05 | PUSH0013_CONCILIACION_CONTRACTUAL.md | PUSH-TB-16 a PUSH-TB-18 | PushAssociationStore.kt; AndroidManifest.xml |
| PUSH-D06 | PUSH0013_CONCILIACION_CONTRACTUAL.md | PUSH-TB-19 a PUSH-TB-21 | BackendAuthRepository.kt; BackendUnauthorizedInterceptor.kt |
| PUSH-D07 | PUSH0013_CONCILIACION_CONTRACTUAL.md | PUSH-TB-22 a PUSH-TB-24 | PushP256KeyManager.kt; SecureTokenStore.kt; AppModule.kt |
| PUSH-D08 | PUSH0013_CONCILIACION_CONTRACTUAL.md; PUSH0013_MATRIZ_PRUEBAS_ETAPA_B.md | PUSH-TB-01 a PUSH-TB-24 | Revision de Mark, Ulises, Byron y DaRa |

Referencias:

- PUSH0013_CONCILIACION_CONTRACTUAL.md
- PUSH0013_MATRIZ_PRUEBAS_ETAPA_B.md
- docs/PUSH0013_AUTORIZACION_EXPERIMENTAL.md
- docs/decisiones-pendientes.md
- docs/integracion-entre-proyectos.md
- docs/standards/estados-y-transiciones.md

## 14. Restricciones vigentes

- Solo documentacion y casos de prueba.
- Sin ejecucion de pruebas.
- Sin commit, push ni merge.
- Sin cambios en memoria.md hasta autorizacion separada.
- Sin Firebase, Azure, Backend real, AAB, Google Play ni despliegues.
- Presupuesto adicional: 0 MXN.
- La revision final corresponde a Mark, Ulises, Byron y DaRa.
