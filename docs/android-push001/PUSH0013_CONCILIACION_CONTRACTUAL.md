# RUTITAS-PUSH-001.3 - Conciliacion contractual Etapa B

Estado: CANDIDATO DOCUMENTAL / NO IMPLEMENTADO / PENDIENTE_RATIFICACION

Fecha: 2026-12-06

Autorizacion: DaRa - Coordinacion General, exclusivamente documentacion y
casos de prueba de RUTITAS-PUSH-001.3 Etapa B.

Responsable Android: Ame.

Revision final: Mark (Backend), Ulises (seguridad), Byron (integridad) y
DaRa (coordinacion).

Rama: feature/android-push001-simulated.

HEAD verificado al preparar este documento:
c4d76155dbda4cb51ba300b839b2839fae745173.

Fuente de autorizacion:
docs/PUSH0013_AUTORIZACION_EXPERIMENTAL.md.

Este documento no ratifica la Constitucion, no aprueba el contrato de
PUSH-001.3 y no autoriza implementacion, merge, despliegue ni publicacion.
No se reviso el repositorio Backend durante esta etapa.

## 1. Objetivo

Registrar de forma trazable que comportamiento local existe hoy en Android,
que parte es solo simulada y que decisiones contractuales siguen abiertas
para la asociacion PUSH entre Android y Backend.

El documento separa hechos observados, propuestas candidatas y decisiones
pendientes de ratificacion. No convierte una observacion de codigo en un
contrato aprobado.

## 2. Alcance y exclusiones

Incluido:

- Operaciones logicas de inicio y confirmacion de asociacion.
- Modelos locales, fases y resultados observados.
- Persistencia local y recuperacion entre instancias.
- Relacion con cuenta, sesion, logout y mensajes.
- Seguridad y privacidad observadas.
- Preguntas contractuales que bloquean Etapa B.

Excluido:

- Metodos HTTP, rutas, DTO definitivos, codigos HTTP o catalogo de errores.
- Formato, vigencia, consumo o almacenamiento definitivo de proofTicket.
- Semantica definitiva de ETag, precondiciones o conflictos.
- Politica definitiva de idempotencia, expiracion o reconciliacion.
- Bytes criptograficos definitivos, SHA contractual o formato de firma final.
- Implementacion Backend, FCM real, navegacion, notificaciones reales,
  Azure, Firebase, AAB firmado, Google Play o despliegues.
- Pruebas nuevas, commit, push, merge o cambios de CI.

## 3. Fuentes y evidencia

Codigo Android revisado:

- android/app/src/main/java/mx/edu/uttt/rutitas/push001/PushP256KeyManager.kt
- android/app/src/main/java/mx/edu/uttt/rutitas/push001/association/PushAssociationModels.kt
- android/app/src/main/java/mx/edu/uttt/rutitas/push001/association/PushAssociationCoordinator.kt
- android/app/src/main/java/mx/edu/uttt/rutitas/push001/association/PushAssociationStore.kt
- android/app/src/main/java/mx/edu/uttt/rutitas/push001/association/PushAssociationGateway.kt
- android/app/src/main/java/mx/edu/uttt/rutitas/push001/association/PushAssociationKeySource.kt
- android/app/src/main/java/mx/edu/uttt/rutitas/data/SecureTokenStore.kt
- android/app/src/main/java/mx/edu/uttt/rutitas/data/BackendSessionState.kt
- android/app/src/main/java/mx/edu/uttt/rutitas/network/BackendApiService.kt
- android/app/src/main/java/mx/edu/uttt/rutitas/network/BackendAuthInterceptor.kt
- android/app/src/main/java/mx/edu/uttt/rutitas/network/BackendUnauthorizedInterceptor.kt
- android/app/src/main/java/mx/edu/uttt/rutitas/repository/BackendAuthRepository.kt
- android/app/src/main/java/mx/edu/uttt/rutitas/di/AppModule.kt
- android/app/src/main/AndroidManifest.xml

Pruebas y evidencia existentes:

- PushAssociationCoordinatorTest: 15 pruebas, 15 aprobadas, 0 fallidas,
  0 omitidas. XML: android/app/build/test-results/testDebugUnitTest/
  TEST-mx.edu.uttt.rutitas.push001.association.PushAssociationCoordinatorTest.xml
- PushAssociationStoreInstrumentedTest: 5 pruebas, 5 aprobadas, 0 fallidas,
  0 omitidas. Dispositivo reportado: Rutitas_ANDROID005_Tests(AVD) - 17.
  XML: android/app/build/outputs/androidTest-results/connected/debug/
  TEST-Rutitas_ANDROID005_Tests(AVD) - 17-_app-.xml
- PushP1VectorTest: 24 pruebas, 24 aprobadas, 0 fallidas, 0 omitidas.
  XML: PUSH001_P1_Evidencia_Android/
  TEST-mx.edu.uttt.rutitas.push001.PushP1VectorTest.xml
- PushP256KeyManagerInstrumentedTest existe con 9 pruebas, pero no se
  encontro XML de ejecucion en esta revision. No se declara aprobada.

Limites de la evidencia:

- La evidencia citada fue producida antes de este documento y no se
  reejecuto aqui.
- P1 es sintetica y no prueba red, FCM, asociacion real ni firma runtime
  desde la aplicacion.
- La suite instrumentada de store incluye una prueba con
  PushP256KeyManager, pero no cubre el ciclo completo de mensajes.
- No hay contrato Backend aprobado ni pruebas de contrato ejecutadas.

## 4. Convenciones de estado

- CONFIRMADO: comportamiento o estructura observada directamente en codigo
  o en resultados de prueba existentes. No implica aprobacion de producto.
- CANDIDATO: propuesta documental para revision. No es contrato ni decision.
- PENDIENTE_RATIFICACION: requiere decision humana de Mark, Ulises, Byron o
  DaRa, segun el tema.
- NO_OBSERVADO: no se encontro implementacion o evidencia en el alcance
  revisado; no equivale a demostrar que no exista en otro repositorio.

El documento usa decision=propuesto, ejecucion=no_iniciado,
verificacion=no_ejecutada y tipo=— para la Etapa B. La implementacion
experimental existente se cita solo como evidencia.

## 5. Modelo local observado

Fases definidas en PushAssociationModels.kt:

- IDLE
- START_PENDING
- CHALLENGE_READY
- CONFIRM_PENDING
- CONFIRMED
- RESULT_UNKNOWN
- ACCOUNT_CHANGED
- KEY_RECOVERY_REQUIRED
- FAILED

Estas fases son estados locales de Android. No son estados remotos
ratificados ni autorizan a presentar una asociacion como confirmada ante el
Backend.

Datos locales observados:

- PushAssociationKey: installationId, keyDigest.
- PushAssociationChallenge: challengeId, nonce, expiresAtUtc nullable.
- PushAssociationBinding: bindingId, etag nullable, proofTicket nullable.
- PushAssociationIntent: accountRef, installationId, keyDigest,
  idempotencyKey, phase, challenge, binding, lastError,
  createdAtEpochMillis, updatedAtEpochMillis.
- PushAssociationStartRequest: accountRef, installationId, keyDigest,
  idempotencyKey.
- PushAssociationConfirmRequest: accountRef, installationId, keyDigest,
  idempotencyKey, challengeId, nonce.

Los nombres anteriores son la forma local observada. No se declara que sean
el contrato HTTP definitivo ni que el Backend los acepte.

Resultados locales observados:

- Inicio: ChallengeReady, ResultUnknown, AlreadyConfirmed, AccountChanged,
  KeyRecoveryRequired, NoAuthenticatedAccount, Failed.
- Confirmacion: Confirmed, ResultUnknown, NoIntent, ChallengeMissing,
  AccountChanged, KeyRecoveryRequired, Failed.

## 6. Matriz de operaciones logicas

| Operacion logica | Evidencia Android | Datos locales observados | Contrato remoto | Estado |
|---|---|---|---|---|
| Iniciar asociacion | PushAssociationCoordinator.start(); SimulatedPushAssociationGateway.start() | accountRef, installationId, keyDigest, idempotencyKey; devuelve challengeId, nonce, expiresAtUtc=null | No definido. No hay operacion PUSH en BackendApiService.kt | PENDIENTE_RATIFICACION |
| Confirmar asociacion | PushAssociationCoordinator.confirm(); SimulatedPushAssociationGateway.confirm() | accountRef, installationId, keyDigest, idempotencyKey, challengeId, nonce; devuelve bindingId, etag=null, proofTicket=null | No definido. No hay operacion PUSH en BackendApiService.kt | PENDIENTE_RATIFICACION |

Hechos confirmados:

- El gateway disponible es simulado: genera identificadores con prefijo
  "sim-" y no realiza red.
- No se observan endpoints PUSH en BackendApiService.kt.
- No se observa cableado Hilt, ViewModel, pantalla o repositorio de producto
  que use PushAssociationCoordinator fuera del paquete push001.
- No se observa deduplicacion de eventos, navegacion autorizada ni recepcion
  simulada de notificaciones en el alcance revisado.

Pendiente de decision:

- Contrato de ambas operaciones: identificacion, entradas, salidas,
  validacion, errores, autorizacion, versionado y compatibilidad.
- Relacion entre operacion logica y cualquier futuro metodo o ruta HTTP.
- Errores de cuenta, challenge, proofTicket, conflicto, repeticion y
  resultado incierto.

No se fija metodo HTTP, ruta, codigo de estado, cuerpo de error ni esquema
definitivo en este documento.

## 7. proofTicket

Observado:

- PushAssociationBinding.proofTicket es nullable y por defecto null.
- SimulatedPushAssociationGateway.confirm() devuelve proofTicket=null.
- SharedPreferencesPushAssociationStore.save() rechaza un proofTicket no
  nulo con IllegalArgumentException y el mensaje
  "proofTicket storage requires a security decision".
- La prueba rejectsNonNullProofTicketAndAcceptsNull verifica rechazo y
  aceptacion de null.
- No se observa generacion, validacion, consumo, expiracion, transporte ni
  almacenamiento seguro de proofTicket.

Pendiente de ratificacion:

- Formato y contenido.
- Ciclo de vida: emision, uso, consumo, renovacion, revocacion y expiracion.
- Almacenamiento permitido y proteccion requerida.
- Errores y comportamiento ante ticket invalido, expirado, reutilizado o
  ausente.
- Relacion con la firma P-256 y con la identidad de cuenta/sesion.

No se define ningun valor, formato ni TTL en este documento.

## 8. ETag y precondiciones

Observado:

- PushAssociationBinding.etag es nullable y por defecto null.
- SimulatedPushAssociationGateway.confirm() devuelve etag=null.
- El campo se serializa con el snapshot si existiera, pero no se observa
  lectura, comparacion, envio ni uso para control de concurrencia.
- No se observan cabeceras If-Match o If-None-Match en el paquete push001.
- No se observa recarga por conflicto ni resolucion de version.

Pendiente de ratificacion:

- Significado de ETag y recurso al que pertenece.
- Uso de precondiciones, conflicto y recuperacion.
- Comportamiento ante cambio concurrente de binding.
- Relacion con idempotencia y proofTicket.

No se define semantica de ETag ni codigo de conflicto en este documento.

## 9. Idempotencia y resultado incierto

Observado:

- PushAssociationCoordinator genera idempotencyKey al crear un intento nuevo.
- La misma clave se persiste y se reutiliza en start, confirm, reintentos y
  recreacion del coordinador.
- Una PushAssociationTransportException en start o confirm cambia la fase a
  RESULT_UNKNOWN, salvo cambio de cuenta, que produce ACCOUNT_CHANGED.
- El reintento de start o confirm reutiliza la clave persistida.
- No se observa consulta de resultado al Backend, reconciliacion,
  expiracion, retencion ni limpieza de claves.
- No se valida expiresAtUtc del challenge.
- Tras FAILED, start reutiliza el intento existente y su idempotencyKey; no
  se observa distincion entre recuperacion idempotente y mutacion nueva.

Pendiente de ratificacion:

- Si la clave identifica solo una operacion o una intencion completa.
- Reutilizacion tras fallo definitivo, exito, cambio de cuenta o expiracion.
- Consulta de resultado y reconciliacion de RESULT_UNKNOWN.
- Retencion, purga y proteccion de claves.
- Regla para distinguir recuperacion de una operacion incierta de una
  mutacion nueva.

No se define TTL, cantidad de reintentos ni politica de reconciliacion.

## 10. Persistencia y recuperacion local

Observado:

- SharedPreferencesPushAssociationStore usa SharedPreferences
  "rutitas_push001_association", clave "snapshot".
- El snapshot se serializa como JSON con Gson y version=1.
- load filtra por accountRef e installationId.
- save reemplaza la entrada de la misma pareja cuenta/instalacion y conserva
  las demas.
- save usa commit() sincrono y exige accountRef e installationId no vacios.
- No se observa migracion, validacion de version, validacion de esquema,
  cifrado ni control de integridad del JSON.
- No se observa una politica de limpieza de asociaciones por logout o cambio
  de cuenta; la desinstalacion no se prueba en esta etapa.
- AndroidManifest declara allowBackup="false" y no declara
  dataExtractionRules ni fullBackupContent.
- PushP256KeyManager usa SharedPreferences "rutitas_push001" para
  installationId y marcadores de provision; la clave privada P-256 se
  mantiene en Android Keystore.

Pendiente de ratificacion:

- Necesidad de cifrado, integridad o almacenamiento adicional.
- Migracion y compatibilidad de versiones.
- Retencion y eliminacion por cuenta, logout o desinstalacion.
- Politica de backup/restauracion y datos extraidos.
- Manejo de snapshot corrupto o parcial.

No se modifica el store ni se define una migracion en este documento.

## 11. Cuenta, sesion, logout y mensajes

Observado:

- start y confirm capturan currentAccountRef y vuelven a comprobarlo antes y
  despues de preparar la clave y antes y despues de llamar al gateway.
- Si la cuenta cambia, el intento original se conserva con fase
  ACCOUNT_CHANGED; la nueva cuenta no hereda ese intento.
- La prueba accountsAreIsolated verifica aislamiento entre cuentas.
- BackendAuthRepository.logout() intenta limpiar el token local y la sesion
  Backend con comprobacion de coincidencia, pero no se observa llamada a
  PushAssociationCoordinator ni al store PUSH.
- BackendUnauthorizedInterceptor puede limpiar el token ante 401 si el bearer
  rechazado coincide con el actual, pero no se observa aviso a PUSH.
- No se observa FCM, receptor de mensajes, cola de eventos, deduplicacion ni
  navegacion autorizada para PUSH.

Pendiente de ratificacion:

- Si logout debe borrar, conservar o marcar la asociacion.
- Recuperacion segura cuando la cuenta cambia sin conexion.
- Tratamiento de mensajes tardios, duplicados o recibidos durante un cambio
  de cuenta.
- Si la asociacion sobrevive a logout, restauracion de sesion o reinstalacion.
- Autorizacion de navegacion y presentacion de notificaciones.

No se define comportamiento de logout ni de mensajes en este documento.

## 12. Seguridad y privacidad

Observado:

- PushP256KeyManager genera una clave EC P-256 en Android Keystore, usa
  SHA256withECDSA y valida que la firma sea ASN.1 DER.
- El alias se deriva de installationId con validacion de longitud y
  caracteres.
- SecureTokenStore protege el JWT con AES-256-GCM y una clave de Android
  Keystore; no se usa para el snapshot de asociacion.
- El snapshot de asociacion no esta cifrado y contiene accountRef,
  installationId, keyDigest, fases, challenge, binding, errores y fechas.
- No se observan logs PUSH en el paquete push001.
- AppModule configura HttpLoggingInterceptor en BASIC para debug y NONE para
  release; PUSH no tiene cliente HTTP propio.
- AndroidManifest declara usesCleartextTraffic="false".

Pendiente de ratificacion:

- Clasificacion y minimizacion de accountRef, installationId, keyDigest,
  challenge y binding.
- Proteccion del snapshot local y de los metadatos de asociacion.
- Redaccion de errores y prohibicion de secretos en logs.
- Amenazas aplicables: perdida de clave, cambio de cuenta, dispositivo
  comprometido, replay, ticket reutilizado y conflicto concurrente.
- Controles exigidos antes de una integracion real.

No se declara que los controles actuales sean suficientes para produccion.

## 13. Pruebas existentes y cobertura

Cobertura local observada:

- 15 pruebas unitarias de coordinacion: persistencia, reutilizacion de clave,
  fallo de transporte, confirmacion, aislamiento de cuentas, cambio de
  cuenta, recuperacion de clave, falta de sesion, falta de challenge,
  digest distinto, recreacion, fallo de guardado y estado ya confirmado.
- 5 pruebas instrumentadas de store: persistencia entre instancias,
  aislamiento cuenta/instalacion, rechazo de proofTicket no nulo,
  recreacion del coordinador y reutilizacion de instalacion/digest.
- 24 pruebas P1: transcript base, firma candidata, 16 mutaciones de campo y
  6 negativos de codificacion/clave/firma.
- PushP256KeyManagerInstrumentedTest: 9 pruebas definidas, sin XML de
  ejecucion localizado.

Fuera de cobertura:

- Contrato Backend y pruebas de contrato.
- FCM, mensajes, deduplicacion y navegacion.
- Logout y cambio de cuenta offline de extremo a extremo.
- ProofTicket real, ETag real y reconciliacion de resultado incierto.
- API 26; la evidencia instrumentada reporta API 37.
- Keystore runtime desde la aplicacion en un flujo completo de asociacion.

## 14. Riesgos y limites

| Riesgo | Evidencia | Control propuesto | Responsable |
|---|---|---|---|
| Tomar la simulacion por contrato | Gateway simulado y ausencia de endpoints PUSH | Mantener estado PENDIENTE_RATIFICACION y no publicar contrato | Mark / DaRa |
| Perdida de actualizaciones por ETag no usado | etag persistido sin lectura ni precondicion | Definir semantica y conflicto | Mark / Byron |
| Resultado incierto indefinido | RESULT_UNKNOWN sin consulta ni expiracion | Definir reconciliacion y retencion | Mark / Byron |
| Reintento no idempotente | Clave reutilizada tambien tras FAILED | Distinguir recuperacion de mutacion nueva | Mark / Ulises |
| Metadatos locales sin cifrar | Snapshot JSON plano | Decidir proteccion, retencion y borrado | Ulises / Byron |
| Asociacion tras logout | Sin hook de logout hacia PUSH | Definir politica de logout y cuenta | DaRa / Ulises |
| Mensajes tardios o duplicados | Sin FCM, cola ni deduplicacion observada | Definir contrato y pruebas | DaRa / Ulises |
| Evidencia P1 no runtime | P1 sintetica | No usarla como aceptacion de produccion | Ame / Ulises |
| Cobertura instrumentada incompleta | Key manager sin XML localizado | Registrar como no ejecutada | Ame |
| API 26 no probada | Solo API 37 en evidencia | Declarar limite y planificar prueba | Ame |

## 15. Decisiones pendientes

Las decisiones completas se registran en
PUSH0013_DECISIONES_PENDIENTES.md. Resumen:

| ID | Tema | Responsable | Estado |
|---|---|---|---|
| PUSH-D01 | Contrato de operaciones start/confirm | Mark / DaRa | propuesto |
| PUSH-D02 | proofTicket: formato, ciclo y almacenamiento | Ulises / Mark | propuesto |
| PUSH-D03 | ETag, precondiciones y conflicto | Mark / Byron | propuesto |
| PUSH-D04 | Idempotencia, resultado incierto y expiracion | Mark / Byron | propuesto |
| PUSH-D05 | Persistencia, cifrado, migracion y retencion | Ulises / Byron | propuesto |
| PUSH-D06 | Cuenta, logout, mensajes y navegacion | DaRa / Ulises | propuesto |
| PUSH-D07 | Seguridad, logs y minimizacion de datos | Ulises | propuesto |
| PUSH-D08 | Criterios de aceptacion y ratificacion | DaRa | propuesto |

Ninguna decision queda aprobada por este documento.

## 16. Trazabilidad

| Elemento | Fuente observada | Decision relacionada |
|---|---|---|
| Fases y modelos locales | PushAssociationModels.kt | PUSH-D01 |
| Inicio y confirmacion | PushAssociationCoordinator.kt | PUSH-D01, PUSH-D04 |
| Gateway simulado | PushAssociationGateway.kt | PUSH-D01 |
| proofTicket | PushAssociationModels.kt; PushAssociationStore.kt | PUSH-D02 |
| ETag | PushAssociationModels.kt; PushAssociationGateway.kt | PUSH-D03 |
| Idempotencia y RESULT_UNKNOWN | PushAssociationCoordinator.kt | PUSH-D04 |
| Snapshot local | PushAssociationStore.kt | PUSH-D05 |
| Clave P-256 e instalacion | PushP256KeyManager.kt | PUSH-D05, PUSH-D07 |
| JWT y sesion | SecureTokenStore.kt; BackendAuthRepository.kt | PUSH-D06, PUSH-D07 |
| Logout y 401 | BackendAuthRepository.kt; BackendUnauthorizedInterceptor.kt | PUSH-D06 |
| Logging HTTP | AppModule.kt | PUSH-D07 |
| Backup | AndroidManifest.xml | PUSH-D05 |
| Evidencia unitaria | PushAssociationCoordinatorTest.kt | PUSH-D01, PUSH-D04 |
| Evidencia instrumentada | PushAssociationStoreInstrumentedTest.kt | PUSH-D05 |
| Evidencia P1 | PushP1VectorTest.kt | PUSH-D02, PUSH-D07 |

Referencias:

- docs/PUSH0013_AUTORIZACION_EXPERIMENTAL.md
- docs/decisiones-pendientes.md (MOVIL-D06 y MOVIL-D07)
- docs/integracion-entre-proyectos.md
- docs/standards/estados-y-transiciones.md
- PUSH0013_MATRIZ_PRUEBAS_ETAPA_B.md
- PUSH0013_DECISIONES_PENDIENTES.md

## 17. Criterios de aceptacion documental

Este documento podra considerarse completo para revision cuando:

- Mantenga el estado CANDIDATO DOCUMENTAL / NO IMPLEMENTADO /
  PENDIENTE_RATIFICACION.
- No presente endpoints, codigos, proofTicket, TTL, bytes ni contratos como
  aprobados.
- Distinga evidencia observada de propuesta y de decision pendiente.
- Tenga trazabilidad hacia codigo, pruebas, autorizacion y decisiones.
- No contenga secretos, credenciales, datos personales ni valores
  criptograficos definitivos.
- No haya modificado codigo, pruebas, CI, configuracion ni memoria.
- Sea revisado por Mark, Ulises, Byron y DaRa.

La aceptacion de este documento no autoriza implementacion. Cualquier cambio
de codigo, prueba, CI o contrato requiere autorizacion separada.

## 18. Restricciones vigentes

- Solo rama experimental independiente.
- Datos sinteticos.
- Emisor simulado.
- Sin merge a main.
- Sin Firebase real.
- Sin despliegues Azure.
- Sin firma AAB.
- Sin Google Play.
- Presupuesto adicional: 0 MXN.
- Sin commit, push, merge ni ejecucion de pruebas en esta etapa.
- Sin cambios en memoria.md hasta autorizacion separada.
