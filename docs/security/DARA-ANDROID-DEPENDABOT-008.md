# DARA-ANDROID-DEPENDABOT-008 — autorización y trazabilidad local

**Fecha de autorización:** 2026-12-11  
**Autorizó:** DaRa — Coordinación General de Rutitas, por instrucción escrita en esta conversación.  
**Alcance:** remediación local de dependencias Android; sin publicación remota.

## Fuente y línea base

- Repositorio: `rutitasrutitas-eng/Rutitas_App`.
- Línea base confirmada: `27547a2378d31daaf1f64593fbb50a21da3ac9ff`.
- Rama local autorizada: `fix/android-dependabot-008`.
- Inventario fuente: `Android-Dependabot-Alerts.json`, SHA-256 `27079AD7DC5384504BF4F1AB18C1762FB42196574963B7A90AF0E1D54F267FE6`.
- 57 alertas de dependencias; siete alertas CodeQL de certificate pinning permanecen fuera de alcance.

## Registro de autoridad

La instrucción de coordinación autoriza expresamente cambios de Gradle y dependencias, builds, pruebas, lint, ensamblados sin firma, SBOM, Gitleaks y commits locales para esta misión. Esta autorización acotada prevalece sobre la restricción documental anterior únicamente para el trabajo descrito aquí y conforme a sus exclusiones. No cambia el estado `PENDIENTE_RATIFICACION` de la Constitución, no aprueba Gate SDD-1 y no crea autorización general para otras tareas.

## Trazabilidad

- Riesgo/control existente: `docs/SEGURIDAD_DEVSECOPS.md`, control 3 (SCA) y OWASP M2 (cadena de suministro).
- Requisitos de automatización relacionados: `specs/001-ci-cd/spec.md`, CI-02/CI-03; el primero cubre secretos, no sustituye SCA.
- Tareas limitadas de esta autorización: `specs/001-ci-cd/tasks.md`, `DARA-DEP-01` y `DARA-DEP-02`.
- Principios aplicables propuestos: P06, P09 y P10; su cita no constituye ratificación.

## Límites

Solo cambios compatibles a toolchain y dependencias necesarios para reducir las alertas. Mantener DEMO/guards, contratos, funcionalidades y flujos intactos. No modificar DELETE, PUSH, C08, Maps, Seven Reads, Control 16, Firebase, versionCode/versionName, firma ni workflows de publicación. No incluir credenciales, no descartar alertas, y no ejecutar push, PR, merge, firma, publicación, despliegue ni cambios cloud. Presupuesto adicional: `$0 MXN`.

## Estado de ejecución

**Resultado local:** 55 alertas `FIXED_LOCAL`; 2 `NOT_AFFECTED_EVIDENCED` en la matriz individual. Esto no cierra ni descarta las alertas remotas. Las siete alertas CodeQL de certificate pinning continúan fuera de esta misión.

- Toolchain: Gradle 9.6.0 (wrapper con SHA-256 fijado), AGP 9.4.1, Compose/Kotlin 2.4.21, KSP 2.3.15, Hilt 2.61.
- Dependencias de app: Room 2.8.5. La versión 2.6.1 produjo un fallo reproducible de KSP (`unexpected jvm signature V`) en una DAO existente; con 2.8.5, `:app:kspDebugKotlin` pasó.
- Classpath de plugins, actualizado mediante reglas precisas limitadas a `buildscript.configurations.classpath`: Bouncy Castle 1.87, Guava 33.7.2-jre, jose4j 0.9.6 y JDOM 2.0.6.1. Netty ya no aparece en el classpath resuelto tras actualizar AGP. Protobuf Java queda en 3.25.5, ya resuelto así en la línea base; protobuf Kotlin no aparece en classpaths resolubles ni SBOM de app.
- `:app:test`: 332/332, 46 XML, 0 fallos/errores/omitidas. Lint Debug, LabInt05, LabMapsQa, LabRecurringGet y Release: PASS. `assembleDebug`, `assembleDebugAndroidTest`, `assembleLabInt05`, `assembleLabMapsQa` y `assembleLabRecurringGet`: PASS. El APK instrumentado se compiló, no se ejecutó en dispositivo.
- `:app:assembleRelease`: BLOCKED por la guarda preexistente que requiere `RUTITAS_BACKEND_URL`; no se inventó valor ni se eludió la protección. No se firmó ni publicó artefacto Release.
- SBOM de Release antes/después: 140/145 componentes; cambios atribuibles a Room 2.8.5/Hilt 2.61/Kotlin 2.4.21 y transitivas. Ningún paquete de las alertas de esta misión aparece en el SBOM de Release ni en los classpaths runtime Debug/Release.
- Gitleaks 8.30.1: 1 `generic-api-key` preexistente en `PushP1VectorTest.kt:148`, asociado al fixture `CANDIDATE_KEY_SHA`; se conservó intacto y queda pendiente de disposición de Seguridad. No se añadió excepción.
- Coste adicional: `$0 MXN`. Sin push/PR/merge, firma, publicación, despliegue, acciones remotas ni cambios cloud.

La evidencia completa y sanitizada, la matriz de las 57 alertas y el parche aplicable se entregan en `DARA-ANDROID-DEPENDABOT-008-FINAL.zip`. Los resultados pertenecen exclusivamente al candidato local derivado de la base indicada; no implican aceptación de Gate SDD-1 ni cierre administrativo de alertas.
