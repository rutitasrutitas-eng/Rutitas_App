# Memoria de trabajo — Rutitas Móvil

**Estado:** preparación documental para revisión docente. Constitución y AGENTS propuestos, **no ratificados**.

**Origen:** separación del paquete conjunto `Proyecto Rutitas.zip` entregado para esta tarea.

**Alcance:** proyecto Móvil únicamente.

## Actividad documental registrada

1. Se utilizó como fuente la Constitución conjunta candidata de Rutitas y se creó una Constitución autónoma para Móvil, manteniendo los 13 principios generales y delimitando su ámbito.
2. Se adaptó AGENTS a este proyecto y se separó la memoria factual.
3. Se conservaron los 12 requisitos, plan y 7 tareas futuras de arquitectura base extraídos de `Movil/arquitectura-base/` de la entrega previa; esa ruta histórica no está incluida en este paquete.
4. Se prepararon definiciones **documentales** de cinco subagentes y cinco skills propias.
5. Se crearon fuentes, estados, decisiones, trazabilidad, integración propuesta y matriz de alineación para que este paquete sea autocontenido.
6. Se creó el repositorio Git local y el commit `8b119b9` como respaldo verificable anterior a esta reorganización; los cambios documentales posteriores no están confirmados en Git.
7. Se migraron los cinco subagentes y cinco skills a `.opencode/` con permisos de solo lectura; no se invocaron para ejecutar tareas.
8. Se normalizaron estados, trazabilidad requisito-plan-tarea, referencias locales y el registro de decisiones sin aprobar decisiones humanas.

## Corrección de auditoría (2026-11-03)

- Se corrigieron hallazgos documentales AUD-01..AUD-20 sin aprobar decisiones ni ejecutar tareas.
- Se denegó `websearch` en la configuración y en los cinco agentes, además de `webfetch` y `bash`.
- Se añadieron actores genéricos, supuestos y criterios `AC-MOV-01..05` a la spec; se reforzó la trazabilidad y se evitó inventar probabilidades de riesgo.
- Se precisaron las dependencias de `MOV-AB-07` con `MOVIL-D06` y el acuerdo de integración.
- Antes de editar se creó un respaldo externo; el commit `8b119b9` sigue siendo un snapshot anterior.

## Qué NO se realizó

- No se ejecutó ninguna de las siete tareas del proyecto. Todos los estados son ejecución=`no_iniciado`, verificación=`no_ejecutada`, aprobación pendiente.
- No se implementó software, ni se crearon funcionalidades, endpoints o pantallas específicas.
- No se invocaron subagentes, skills ni herramientas para ejecutar tareas; la configuración OpenCode añadida es documental y de solo lectura.
- No se ejecutaron tests, builds, instalaciones o despliegues para este paquete documental.

## Antecedentes, no resultados de esta entrega

Los informes previos reportaron 83 pruebas de una aplicación experimental RU-03 en Fase 4.1; no pertenecen a esta entrega académica. La candidata móvil React/TypeScript/Vite/Capacitor no acredita una elección oficial de stack. Los ejemplos académicos de Kotlin, .NET y AWS no se consideran decisiones adoptadas.

## Decisiones pendientes y próxima actividad

Ratificar la Constitución propia y AGENTS, confirmar autoridad y repositorio canónico, acordar restricciones del proyecto, revisar integraciones propuestas con el otro equipo y obtener retroalimentación docente. Persisten las inconsistencias en [este reporte](docs/inconsistencias-pendientes.md). Después, esperar la autorización del profesor antes de especificar funcionalidades o ejecutar tareas.

Fuentes detalladas: [documentos consultados](docs/fuentes-consultadas.md). Estado de arquitectura: [spec](specs/000-arquitectura-base/spec.md), [plan](specs/000-arquitectura-base/plan.md), [task](specs/000-arquitectura-base/task.md).

## Preparación para publicación GitHub (2026-11-04)

- Se mantiene este proyecto en su raíz local independiente `Rutitas_Movil`.
- Repositorio oficial asignado: `https://github.com/rutitasrutitas-eng/Rutitas_App`; remoto local `origin` configurado para preparar la publicación.
- Se preparó un `.gitignore` local para archivos privados, temporales, editor, dependencias y artefactos generados; no excluye documentación SDD.
- Se actualizó `README.md` con el objetivo universitario, alcance, arquitectura conceptual, estructura y decisiones pendientes. El prototipo previo no se declara oficial.
- Preparación validada documentalmente; la publicación queda pendiente de commit y confirmación del push. No afirmar publicada hasta verificar HEAD remoto.
- Constitución pendiente de ratificación; 12 requisitos conservados; 7 tareas continúan `no_iniciado` / `no_ejecutada`.
- Los cinco agentes y cinco skills permanecen como definiciones documentales de OpenCode, sin ejecución ni compatibilidad Codex acreditada.
- No se implementó una app Android, no se crearon pantallas/funcionalidades, no se seleccionó stack y no se ejecutaron tareas.


## Publicación inicial verificada en GitHub (2026-11-04)

- Se confirmó el push normal de la rama main a https://github.com/rutitasrutitas-eng/Rutitas_App y se verificó que el HEAD remoto coincide con el commit local.
- El repositorio es público; la publicación de la autoría histórica fue autorizada por el usuario.
- Esta constancia registra únicamente la publicación documental. La Constitución sigue pendiente de ratificación, las siete tareas permanecen sin ejecutar y no se realizó implementación ni selección tecnológica.

## Registro exploratorio de dependencia Backend (2026-11-04)

- El usuario reportó la obligación académica de NoSQL y la restricción de nube a Azure, AWS o Google Cloud; no se aportó todavía fuente docente primaria.
- La preferencia por ASP.NET Core 10/C#, Cloud Run y Firestore corresponde al **proyecto Backend**, no al stack de esta app. Maps y Firebase Authentication son alternativas de integración, no decisiones aprobadas.
- Se añadió [anexo informativo de impacto](docs/propuestas-futuras/impacto-propuesta-backend.md) sin alterar especificaciones funcionales, 12 requisitos, 7 tareas ni la Constitución/espejo. No hubo código, despliegue ni ejecución de pruebas de producto; la actualización documental se publicó mediante push normal en main y se verificó el HEAD remoto.

## Publicación de anexos documentales verificada (2026-11-04)

- Se confirmó el push normal de esta actualización documental a la rama main del repositorio propio.
- El HEAD remoto se comprobó coincidente con el commit local; la revisión directa de GitHub confirmó los documentos del paquete.
- No se implementó software ni se ejecutaron tareas; propuestas tecnológicas y el inventario de endpoints y las alternativas tecnológicas permanecen exploratorios.

## Integración CI/CD-001 (2026-11-11)

- Fuente de archivos: `Rutitas_Pipelines_CI_CD_Preparados.zip`; se integró únicamente la carpeta Móvil a la rama `feature/ci-cd-001-bootstrap`, creada desde `main` tras volver a comparar `origin/main`.
- Se añadieron workflows SDD/Gitleaks, detección de Gradle Wrapper, compilación condicional y preparación manual de AAB; junto con `docs/CI_CD.md` y `specs/001-ci-cd/`.
- Se añadió `docs/trazabilidad-ci-cd.md` para relacionar CI-01..04, CD-01 y SEG-01 con controles, evidencia y límites. El empaquetado manual no se ejecutó.
- No existe Gradle Wrapper/proyecto Android ni código de app en este repositorio; no se afirma build/test de app. La ruta Android es condicional y no ratifica plataforma ni stack móvil.
- La Constitución y su espejo no se modificaron y siguen `PENDIENTE_RATIFICACION`. Se conservaron ARCH-MOV-01..12 y las siete tareas de arquitectura base (`no_iniciado` / `no_ejecutada`).
- El escaneo local de patrones de secretos encontró cero coincidencias. El PR #1 está abierto y el run PR 43058284454 pasó validación YAML, SDD y Gitleaks; detección Gradle aprobada y build/lint/tests omitidos por falta de proyecto. No se implementaron pantallas o funcionalidades, ni se publicó en Google Play.

## CI/CD-003 — Auditoría de integración y preparación (2026-11-11)

- Se comprobó en GitHub que los PR #1 y #2 de CI/CD de Rutitas Móvil aparecen **fusionados** en sus respectivas ramas destino; esto no prueba que CI/CD-002 se encuentre en `main` (el PR #2 estaba dirigido a la rama CI/CD-001).
- En el árbol revisado de `main` continúan únicamente el SDD y los workflows; **no se halló código de aplicación ni proyectos compilables**. No se generan proyectos ficticios ni se afirman pruebas de producto.
- Sigue sin Gradle Wrapper ni código Android en main; queda pendiente integrar el proyecto real y comprobar lint, tests y APK.
- La nueva rama de trabajo CI/CD-003 no autoriza automáticamente un merge a `main`, publicación en Google Play ni despliegue a nube. La Constitución permanece `PENDIENTE_RATIFICACION`; se conservan requisitos/tareas de arquitectura base.
- Antes de editar, el worktree estaba limpio. Se respaldaron todas las refs en ../_Rutitas_CI_CD_003_Backups/2026-11-11_ci003/Rutitas_App.bundle (SHA-256 3463E5CB3F103D6412D8C5A85267239D40864252C90E06C9B31FC3394DDE8467) y se verificó el bundle. Las versiones originales de .github/workflows/ci.yml y memoria.md quedaron fuera del repo en ../_Rutitas_CI_CD_003_Backup_local/Rutitas_Movil/ con SHA-256 4D34A3CD72B246F8B79226B0476A15933495DC0B23D3BE7531902F2E468E1717 y 853B8CCB114381EFF5F9965E0449D074155A035757293455DCCC0D45A6E35CEF.

### Publicación y verificación remota

- Rama: feature/ci-cd-003-mobile-integration; commit verificado: d30aa2a51f2449e0927cfda54a7c2975c9a55db9.
- PR #3: https://github.com/rutitasrutitas-eng/Rutitas_App/pull/3, abierto hacia main y sin fusionar.
- Actions PR run: https://github.com/rutitasrutitas-eng/Rutitas_App/actions/runs/43081378215. Validación YAML, SDD y Gitleaks: success; detección Gradle: success; build/lint/tests: skipped por ausencia de Gradle Wrapper/proyecto Android.
- No se afirma que pruebas de producto hayan pasado. Pendientes: integrar proyecto Android real, aprobar SDK/stack, habilitar Dependency Graph y revisar CI con evidencia por SHA. No se cambió main, Constitución, requisitos ni estados de arquitectura base; no hubo publicación a Google Play.


## Auditoría de seguridad Android Play (2026-11-12)

- Se auditó android-play-internal en GitHub Settings. Configuración guardada y comprobada tras recargar: revisor requerido DxRxXgSo (cuenta confirmada por el usuario), Prevent self-review activado, bypass administrativo desactivado, despliegues limitados a main.
- La página Actions mostró cero secretos de repositorio y cero secretos del entorno consultado; no se abrió ni registró ningún valor. El endpoint de permisos de colaborador del conector respondió 403; el selector de GitHub ofreció el revisor como opción, y el usuario confirmó la identidad autorizada.
- En main, play-internal.yml no existe. El PR #4 (head 264d4f3c73682900b41ce7c39174ee93dbd2d451) lo propone, pero sigue abierto y sin fusionar. Su workflow manual requiere confirmación explícita, rama main, environment y carga como draft; no se ejecutó.
- android-release no aparece en la lista de entornos aunque package-release.yml de main lo referencia. Debe configurarse antes de usar empaquetado; la versión del workflow en el PR #4 propone firma y requiere secretos que no están presentes en la vista de Settings.
- Se detectaron etiquetas mutables de acciones externas en los workflows; revisar y fijar a SHA completo antes de uso sensible.
- GitHub indicó que main no tiene protección de rama; se registró sin modificarla.
- No se ejecutaron workflows, pruebas, builds, publicación Play ni merge. La Constitución continúa PENDIENTE_RATIFICACION. La auditoría completa está en [docs/AUDITORIA_ANDROID_PLAY_INTERNAL.md](docs/AUDITORIA_ANDROID_PLAY_INTERNAL.md) y su PR documental #5.


### Precisión de ejecución automática del PR documental
Al abrir el PR #5, GitHub ejecutó automáticamente CI (run 43332604438, success): validación SDD/YAML y Gitleaks, detección Gradle aprobadas; build Android omitido porque main no contiene wrapper. No se despacharon workflows manuales ni de distribución.


### Protección de main y android-release — 2026-11-12

Se verificó tras recargar el ruleset activo `Rutitas main: PR review y protección`: aplica solo a `main`, exige PR y 1 aprobación; invalida aprobaciones antiguas, pide aprobación de alguien distinto al último push, requiere resolver conversaciones, bloquea force-push/eliminación y no tiene bypass. Status checks aún no son obligatorios porque los nombres de jobs difieren entre main y PR #4.

`android-release` quedó con reviewer requerido `DxRxXgSo`, prevención de auto-revisión, bypass administrativo apagado y solo `main` permitido (1 rama, 0 tags). No hay secretos ni variables. `android-play-internal` se revalidó sin cambios con sus protecciones previas. #4 y #5 siguen abiertos/sin merge. No se accedió a secretos ni se ejecutó publicación. Detalle y evidencia: [reporte de seguridad](docs/AUDITORIA_ANDROID_PLAY_INTERNAL.md).

## 2026-11-12 — Preparación de correcciones técnicas Android (PR #4, SIN merge)

- Responsable de integración local: Ame; revisión humana final: pendiente.
- Rama solicitada: `feature/integracion-android-ci-cd`. PR: https://github.com/rutitasrutitas-eng/Rutitas_App/pull/4.
- SHA base revisado: `264d4f3c73682900b41ce7c39174ee93dbd2d451`.
- Evidencia CI **anterior a correcciones**: https://github.com/rutitasrutitas-eng/Rutitas_App/actions/runs/43287112859 (aprobó pipeline inicial; no demuestra pruebas de negocio).
- Entrada de trabajo preparada desde un ZIP proporcionado por la persona responsable. Respaldo privado local reportado y comprobación de presencia de `AuthRepository.kt` y `memoria.md`; no se verificó aquí restaurabilidad integral del respaldo.
- P0-A: se agregó `ownerUserId` a entidades, eliminación acotada por ID en `AuthRepository`, fotos de conductor por cuenta, y limpieza específica; los datos legados quedan con propietario `NULL` y no se atribuyen sin evidencia. Las rutas propias se marcan canceladas preservando reservas ajenas.
- P0-B: reserva transaccional Room, actualización condicional de asientos, validación de cantidad positiva y código basado en UUID; el servidor todavía no aplica estas garantías.
- P0-C: cancelación condicional e idempotente y aceptación transaccional de solicitudes pendientes. Prueba completa de aceptación repetida aún pendiente.
- P1-A/B: modo DEMO conservado, contraseñas SHA-256 locales no aptas para usuarios reales; Room sube a versión 4 con migración explícita desde versión 3. No se configuraron migraciones antiguas (1/2), requiere revisión.
- P1-C: no se tocaron ni ejecutaron workflows de firma o Play; `upload-google-play@v1` aún requiere fijación por SHA y aprobación de administradores.
- P1-D/P2: actualizados README y documentación de SDD/CI; agregados `BookingSafetyTest` y `AccountIsolationTest` instrumentados.
- **Estado de validación:** análisis y modificaciones locales preparados. **NO se ejecutó** compilación Android, lint, suite de pruebas, emulador, Gitleaks ni CI en un nuevo SHA en este entorno. Todo resultado nuevo queda PENDIENTE; no reportar como aprobado.
- **Estado Git:** no se creó commit nuevo, no hay SHA final ni run de GitHub Actions. Este paquete se entrega para aplicar/revisar en la rama existente, no sobrescribe `.git`.
- **Pendientes:** verificar migración y pruebas, validar la restauración funcional de DEMO sin sobrescribir registros existentes, filtros `ownedByMe`, operaciones heredadas y permisos del resto de rutas; remediar autorización backend; validar Play Environment y pin SHA; aprobación humana del equipo.
- Constitución y decisiones tecnológicas: **PENDIENTE_RATIFICACION**. No cambiar estado ni alterar la historia CI/CD-001, 002, 003.
- Merge `main`, Google Play y despliegue productivo: **no realizados** durante esta preparación.

### 2026-11-12 — Validación local de correcciones Android (PR #4)

- Responsable: Ame.
- Rama: feature/integracion-android-ci-cd.
- SHA base: 264d4f3c73682900b41ce7c39174ee93dbd2d451.
- Respaldo: Rutitas_Backup_PreCorrecciones_2026-11-12, almacenado fuera del repositorio; se comprobó la presencia de AuthRepository.kt y memoria.md.
- Compilación assembleDebug: BUILD SUCCESSFUL.
- Análisis lintDebug: BUILD SUCCESSFUL.
- Pruebas testDebugUnitTest: BUILD SUCCESSFUL.
- Pruebas connectedDebugAndroidTest: BUILD SUCCESSFUL; 7 pruebas ejecutadas, 0 fallidas y 0 omitidas, en Medium_Phone_API_37.0.
- Corrección de compilación: se completaron los cierres de las entidades en Entities.kt.
- Migración Room 3 a 4: se agregó una comprobación de existencia de columnas en Migrations.kt tras detectar ownerUserId duplicado. Las pruebas instrumentadas pasaron después de la modificación; aún falta validar explícitamente la preservación de datos en actualizaciones.
- Pruebas agregadas: BookingSafetyTest.kt y AccountIsolationTest.kt.
- Alcance: validación local de los casos cubiertos por las pruebas; no demuestra seguridad completa ni integración con backend.
- Gitleaks y GitHub Actions para un nuevo commit: pendientes.
- Persisten pendientes de revisión: autenticación productiva, migraciones antiguas, operaciones DEMO, permisos de rutas, seguridad del pipeline Play y aprobación humana.
- Constitución SDD: PENDIENTE_RATIFICACION.
- Nuevo commit SHA: pendiente.
- Merge a main, publicación Google Play y despliegue: no realizados.


### 2026-11-12 — Auditoría del entorno android-play-internal

- Evidencia del equipo: https://github.com/rutitasrutitas-eng/Rutitas_App/pull/5
- El líder confirmó que android-play-internal tiene como revisor obligatorio a DxRxXgSo.
- Prevención de autoaprobación: configurada.
- Bypass administrativo: desactivado.
- Ramas autorizadas: únicamente main.
- Estado de la revisión: configuración del entorno reportada como verificada por el equipo.
- Pendientes: configurar android-release y los secretos para una futura distribución.
- No se ejecutó publicación, firma de distribución ni merge a main.
- Esta evidencia no sustituye la revisión técnica ni la aprobación final del PR #4.


### 2026-11-12 — Prueba instrumentada de migración Room

- Prueba: RoomMigrationTest.kt.
- Objetivo: verificar la actualización de Room versión 3 a 4.
- Entorno: emulador Medium_Phone_API_37.0.
- Resultado: BUILD SUCCESSFUL; 1 prueba ejecutada.
- Duración: 1 minuto y 45 segundos.
- Alcance: escenario de migración cubierto por la prueba; no acredita todas las actualizaciones posibles.
- Pendientes: revisar migraciones desde versiones 1 y 2, restauración DEMO y pruebas adicionales.
- No se realizó commit, push, merge ni publicación.


### 2026-11-12 — Validación de inserciones DEMO

- Se agregaron métodos insertDemoIfAbsent() con OnConflictStrategy.IGNORE en los cuatro DAO.
- DemoSeeder utiliza estos métodos para evitar reemplazar registros con identificadores existentes.
- Compilación assembleDebug: BUILD SUCCESSFUL.
- Pruebas connectedDebugAndroidTest: 8/8 aprobadas, 0 fallidas.
- Emulador: Medium_Phone_API_37.0.
- Pendiente: prueba específica de restauración DEMO, aislamiento entre usuarios y revisión de registros faltantes.
- Sin commit, push, merge ni publicación.

### 2026-11-13 — Sprint de endurecimiento local Android APP-01/02/03

- Solicitud humana actual: corregir aislamiento y autorización de repositorios Android, código de abordaje, regresiones y SDD; no modifica el estado `PENDIENTE_RATIFICACION` de la Constitución.
- Base `main` verificada antes de trabajar: `8112b5bacd276bb0b9c3cf326bbf84946d2d5f73`; árbol limpio. PR #5 documental abierto y separado. Rama nueva `fix/android-ownership-hardening`.
- Estado anterior: listas globales de reservas/solicitudes/reseñas, ruta propia guiada por `ownedByMe`, operaciones directas sin comprobación de dueño y código de reserva reutilizable o aceptado en otra ruta.
- Primero se añadió `OwnershipHardeningTest.kt` (commit `bf3156b`). Luego se corrigieron repositorios, DAO, migración Room 4→5 y pruebas de migración (commit `b6802150ae74f3b4a8ba228025c3f24f3e22c739`). La matriz y archivos exactos constan en `docs/REPORTE_OWNERSHIP_HARDENING.md` y `specs/005-android-ownership-hardening/`.
- Resultado local final: `lintDebug`, `testDebugUnitTest` (6/6), `assembleDebug`, `assembleDebugAndroidTest`, `connectedDebugAndroidTest` (19/19 en Rutitas_Audit_API_37), y `scripts/verify_project.py` aprobados. Primera corrida instrumentada: 17/18 por comparación de código UUID con diferente uso de mayúsculas; se corrigió y repitió. Una corrida se interrumpió por un fallo nativo de Java 17; la repetición con `-XX:TieredStopAtLevel=1` aprobó.
- Room v5 conserva datos anteriores mediante migración explícita; datos históricos con propietario NULL no se atribuyen por nombre. DEMO y rutas públicas se mantienen. Las pruebas no acreditan autenticación ni borrado remoto, ni migraciones Room 1/2.
- GitHub Actions, Gitleaks, SHA final y URL del PR: pendientes de verificación tras publicar la rama. Revisión funcional a cargo de Ame y el equipo. Sin merge, distribución Play, cambios de secretos ni entornos.

## Autorización experimental local — 2026-12-07
DaRa autorizó por escrito el experimento Android `labInt05` de conductor recurrente y la corrección binaria de fixtures PUSH P1. La trazabilidad, alcance y exclusiones están en `docs/android-006/ANDROID006_LabInt05_Conductor.md`. La autorización es local y experimental; no ratifica la Constitución móvil, ANDROID-006, OpenAPI v0.3 ni Gate SDD-1. No se autoriza merge, operación productiva, Firebase ni cambio de Backend/Room.

### Resultado experimental de conductor — 2026-12-07
- Implementado cliente C08 de publicación/edición/salida `SCHEDULED`, lecturas owner y reservas con proyección minimizada, y pantalla aislada en `labInt05`.
- `testLabInt05UnitTest`: 122/122 PASS; `lintLabInt05`: PASS, 0 errores y 83 advertencias; `assembleLabInt05`: PASS. APK instalado y pantalla de conductor abierta en emulador; capturas fuera del repositorio, referenciadas en el anexo.
- PUSH P1: dos fixtures restaurados de blobs originales (442 bytes, 15 LF, sin CR/BOM); causas de longitud corregidas mediante `.gitattributes` más restauración byte-exact, sin cambiar resultados esperados.
- Backend local no conectado desde la pantalla y no se ejecutaron escrituras; contrato candidato mantiene Gate SDD-1 no aprobado/C08 pendiente. Prueba host actor-a `NOT_RUN`. `.NET tests` continúa `BLOCKED` por Windows App Control `0x800711C7`; no se eludió.
- Sin push/PR: la CI existente no compila el source set `labInt05`, y el almacenamiento de artefactos de Actions no fue inspeccionado, así que no se acreditó costo cero de operación remota. No se modificó Backend ni servicios externos.

### Validación final de consolidación labInt05 — 2026-12-07

- Se preservan los commits aceptados `f95497b9ce52722c719ded6dbf18c8cdd3790ea6` y `61b46e1036ebe8d2f199d2b80caf894a3fee131b`.
- Después de localizar el SDK Android existente, se ejecutó `:app:testLabInt05UnitTest :app:lintLabInt05 :app:assembleLabInt05`: **124/124 JUnit PASS**, 0 fallidas, 0 errores, 0 omitidas; lint PASS, 0 errores y 83 advertencias; assemble PASS. El primer intento no arrancó por falta de `ANDROID_HOME`; se repitió con el SDK existente sin modificar `local.properties` ni incluir rutas locales en Git.
- El flujo sintético conductor + dos pasajeros se cubrió solo con MockWebServer, reutilizando los clientes C08 existentes. No se llamó al host ni se ejecutaron mutaciones conectadas; las mutaciones del conductor permanecen bloqueadas con `DRIVER_WRITES_ENABLED=false`.
- Backend y recurrencia están centralizados en `8085` y `8086`; Maps Mock `8087` sigue sin endpoint separado en el cliente de Ame y requiere confirmación. No se cambió su destino.
- `scripts/verify_project.py` y `git diff --check` PASS. CI remoto NOT_RUN; workflow manual preparado sin APK/artefactos/caché persistente y no activado. Sin push, PR, merge, despliegue ni uso de servicios externos.
- Detalles: `docs/android-006/ANDROID006_Consolidacion_Compatibilidad.md` y `docs/android-006/tasks.md`. Gate SDD-1 continúa NO APROBADO.

### Consolidación de evidencia QA-001 ANDROID-067.23–.34 — 2026-12-07
- Paquete aportado por coordinación: SHA-256 `06e4759d03cd665aa1060eef2493bf248cbd65ab9d3c1deb8c5d43fb426e0079`; CRC validado. Checkpoint .23 reporta 100/100; evidencia posterior reporta 104/104. Son snapshots históricos distintos, no se presentan como el resultado final.
- Actualización local: se conserva `BackendBookingIntentStore` cifrado de Ame sin duplicarlo. No se amplía su esquema para comandos C08: hoy valida `CREATE_BOOKING` regular y no existe endpoint autorizado de reconciliación. La recuperación C08 tras reinicio permanece bloqueada.
- Seguridad de sesión: login/restore incrementa generación; perfil actualiza solo la misma identidad. Los repositorios descartan respuestas GET/PATCH tardías cuando cambian generación/token; interceptor rechaza requests recurrentes obsoletos antes de enviar.
- Gradle: aliases recurrentes centralizados; labInt05 usa Backend 8085/recurrencia 8086. labMapsQa configura Backend/origen QA 8087 y mantiene recurrencia 8086; `ALLOW_SYNTHETIC_REGISTRATION=false` fuera de labInt05. No se afirma servicio Maps separado sin confirmación.
- Regresión local repetida: JUnit labInt05 146/146 y labMapsQa 134/134; lint, assemble de ambas variantes, compilación de AndroidTest y 23 pruebas instrumentadas focales PASS. APK debug experimental local, sin distribución. CI remoto y hosts no consultados.
- El incremento actualizado conserva pantallas/ViewModels de Ame y C08; driver writes continúan `false`; no se importaron `.git`, backups, logs ni temporales. Gate SDD-1 sigue NO APROBADO; sin push/PR/merge/deployment ni gastos.
- Evidencia detallada: `docs/android-006/QA001_Consolidacion_06723_06734.md`.
- Commit local de integración (padres: snapshot `eacbd9de5f6c3c89f73a01e87c19a087140812b7` y C08 `90474cd06e183fef534cb6c89ea4380dee31b55f`): `117665c4a330e91fc24eae15bc25fb8b9dd0e4a8`. Sin operaciones remotas.

### Cierre funcional Android-006 — 2026-12-07
- Rama `codex/android-0631-consolidation`, HEAD `95cf7d9ce54711716a6b87dc036d0e81cde73513`; se conservan los commits `117665c4a330e91fc24eae15bc25fb8b9dd0e4a8` y `95cf7d9ce54711716a6b87dc036d0e81cde73513`. Sin commit nuevo ni operaciones remotas.
- Maps Mock se separa en cliente/base 8087; Backend permanece 8085 y recurrencia 8086. La red de `labMapsQa` declara `includeSubdomains=false`; lint PASS.
- El `BackendBookingIntentStore` de Ame se amplía para intenciones C08 y estados inciertos en el mismo almacén cifrado, sin segundo almacén ni reemisión automática.
- Seis GET recurrentes tienen guardas de sesión/cuenta/token, expiración, respuesta tardía y transport; el gate Hilt sigue `false` y host NOT_RUN. Escrituras del conductor continúan `false`.
- Resultados actuales: 153/153 labInt05, 141/141 labMapsQa y 135/135 instrumentadas debug; builds y verificación estática PASS. APK experimental SHA-256 `EAA59F1099629A1C014D08C772871D65A2152D4B86A0393987B918A016B85D1C`.
- Reporte: `docs/android-006/ANDROID006_Cierre_Funcional_2026-12-07.md`. Paquete local SHA-256 `393490B064A0FC387D07530F2CFE9657371A45F0705DA8382B3B58CA1C8C4FFB`.
- Gitleaks: historial/archivos cambiados sin hallazgos; un falso positivo integral sobre `CANDIDATE_KEY_SHA`, SHA-256 de fixture de un test preexistente. Gate SDD-1 NO APROBADO; costo adicional `$0 MXN`.

### Contrato de lecturas de Mark — 2026-12-07
- ZIP verificado por CRC y seis hashes de manifiesto. Backend `3bd4f1375c7073ab6fc4bb0786e7a4c59d355511` abierto en worktree independiente; contrato `0.3.0-candidate.reads.1` define JWT normal, `scope=mine` y 30 fechas inclusivas.
- Cliente añade selección de alcance y corrige el límite de fechas; test focal MockWebServer 7/7 PASS. Se conserva gate de red cerrado, sin cambios de sesión o configuración de red. El JWT normal ya existe en `BackendAuthRepository`.
- Pendiente: modelos completos, paginación y pantallas ordinarias; confirmar con Ame y Ulises integración de guardas, URL Testing y bloqueo de escrituras. Sin host conectado, datos reales ni operaciones remotas.

### Vigencia de la auditoría del PR #5 — 2026-12-09

Las secciones del 2026-11-12 se conservan como registro histórico. Desde entonces el PR #4 se fusionó en `main` (`bcedcd2`), y la rama `feature/android-071-integracion-dara` fija por SHA las acciones de CI y CD (`73f7d90`, `a27c7fe`) y adjunta un SBOM CycloneDX al artefacto Release. Las protecciones de entornos y ramas en GitHub no se volvieron a verificar (NOT_RUN). Estado vigente: [vigencia del informe](docs/AUDITORIA_ANDROID_PLAY_INTERNAL.md#vigencia-de-este-informe--2026-12-09) y [seguridad DevSecOps](docs/SEGURIDAD_DEVSECOPS.md).


## Cierre ANDROID-071, CI de GitHub y ramas experimentales — 2026-12-09/10

Estados usados: PASS_LOCAL (máquina de Ame), PASS_DEVICE (teléfono físico), PASS_CI (GitHub Actions), PASS_CONNECTED (Azure real), BLOCKED y NOT_RUN. Ningún resultado se reclasifica sin evidencia.

### Candidato estable — PR #20 (`feature/android-071-integracion-dara`, Draft)

| SHA | Qué contiene | Evidencia |
|---|---|---|
| `3d76c58` | Pruebas UI con MockWebServer en HTTPS local | PASS_DEVICE: Huawei STK-LX3, Android 10, 172/172 instrumentadas |
| `9a16556` | Estabilidad de pruebas en CI (`MapsRepositoryTest`, `BackendRecurringAccountSwitchUiTest`) y JaCoCo | PASS_CI: #118 push y #119 PR, 5/5 (documentos/secretos, CodeQL, SCA, Kotlin/Android, emulador) |
| `36af94d` | Candado de solo lectura en `labAzureReads` (red e interfaz), a petición de Coordinación | PASS_LOCAL: 8/8 |
| **`721fbfa`** | Candado endurecido: origen HTTPS, host y puerto exactos, prefijo `/api/v1/` al inicio | PASS_LOCAL: 12/12 en debug y en `labAzureReads`. PASS_CI: #122/#123. Dictamen favorable de Coordinación |

- El candidato de la corrida conectada es `721fbfa`. La corrida sigue NOT_RUN: espera el preflight de Seguridad (Gateway OCI-001) y la ratificación de la hora.
- En CI #121, CodeQL falló al descargar el plugin de Hilt 2.52, antes del análisis (fallo de red del runner). Se volvió a ejecutar sin cambiar dependencias.
- Fallas de CI corregidas sin relajar aserciones:
  - En #111/#112, la prueba combinada de timeout y desconexión dio `expected 2 but was 1`; se separó en dos pruebas con aserción exacta.
  - En #117, el clic no llegaba porque el botón quedaba fuera del área visible en `pixel_5`; ahora se desplaza hasta él (diagnóstico `loading=false; selected=null; requests=1`).
- Cobertura JaCoCo (unitarias, debug): 18.5 % de líneas en total; network 66 %, recurring/read 99 %, recurring/c08 95 %.
- Revisión con los 5 subagentes de OpenCode (solo lectura): hallazgos de seguridad y otros 50, con triage humano en `docs/REVISIONES_AGENTES.md`. Los altos de alcance (INT-01, INT-02, INT-12 y SDD-01) se corrigieron con el candado.
- Controles 16 a 20: BLOCKED. El pinning sigue apagado por indicación de Seguridad. Las 5 observaciones de CodeQL sobre pinning se revisan con Seguridad antes de cerrarse.

### Ramas experimentales (separadas del PR #20; banderas apagadas)

| Rama | SHA | Contrato | Evidencia | Conectado |
|---|---|---|---|---|
| `feature/android-delete-001-v2` (PR #21) | `0dd2499` | DELETE-001 V2, OpenAPI 0.5.2-candidate.cascade (eliminación inmediata, sin periodo de gracia) | PASS_LOCAL 22/22 · PASS_CI 5/5 | NOT_RUN |
| `feature/android-ml04-recommendations` | `95f2d67` | ML04 0.1.0-lab, `POST /recommendations/routes`; `algorithmVersion` dinámico | PASS_LOCAL 19/19 · PASS_CI 5/5 (#125) | NOT_RUN (Backend publica `content-rules-v1`; `synthetic-logreg-v1` es candidato local) |
| `feature/android-mapsqa-lab` | `e8fae23` | MAPS-001: variante `labAzureMapsQa`, candado con perfil `MAPS_QA` | PASS_LOCAL: candado 15/15 y regresión | BLOCKED: falta un acceso aislado a Maps QA (el ingreso es compartido con Privacy) |

### Decisiones registradas
- La IA solo ordena candidatos que Backend ya declaró elegibles. Android nunca envía candidatos ni presenta el resultado como productivo.
- El candado de las 7 lecturas no se amplió para mapas: Maps QA usa un perfil y una variante propios.
- Las URL de Testing y de Maps QA viven fuera de Git (variables de entorno). Las evidencias conectadas no registran tokens, host, consultas ni ubicaciones.
- Gitleaks (v8.30.0, fijado por digest) se ejecuta antes de cada push. Sin force push ni merge desde Android.
