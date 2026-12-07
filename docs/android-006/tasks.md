# ANDROID-006 — Consolidación labInt05

**Fecha:** 2026-12-07
**Base:** `61b46e1036ebe8d2f199d2b80caf894a3fee131b`
**Gobernanza:** experimento local autorizado por coordinación; Gate SDD-1 sigue `NOT_APPROVED`.

| Tarea | Estado | Evidencia / límite |
|---|---|---|
| T-01 Cotejar modelos, Room, repositorios, ViewModels, pantallas y almacenamiento cifrado de Ame | Completada | `ANDROID006_Consolidacion_Compatibilidad.md`; determina incompatibilidades y reutilización posible. |
| T-02 Reutilizar clientes y canonicalización C08 existentes | Completada | Prueba de flujo de tres actores usa `RecurringDriverLabClient`, `BookingLabClient`, `RecurringReadLabClient` y emisión/fingerprint C08 existentes; sin segunda implementación de API. |
| T-03 Centralizar el host/API recurrente y bloquear mutaciones conectadas del conductor por defecto | Completada | `RECURRING_HOST_BASE_URL`, `RECURRING_BASE_URL`, `DRIVER_WRITES_ENABLED=false`; guardas UI y handlers; regresión `RecurringPortConfigurationTest`. |
| T-04 Prueba sintética conductor + dos pasajeros | Completada localmente | `RecurringThreeActorLabScenarioTest` contra MockWebServer únicamente. No demuestra comportamiento del host real. |
| T-05 Revisar sesión, identidad, respuestas tardías, retry, redirect y recuperación | Completada como análisis; límites pendientes | Tabla en `ANDROID006_Consolidacion_Compatibilidad.md`. No habilita mutaciones ni recuperación persistente. |
| T-06 Verificar configuración 8085/8086/8087 | Parcial | 8085 y 8086 cubiertos por BuildConfig/regresión. Maps Mock no configura cliente/base URL 8087; discrepancia registrada, sin redirigir el cliente de Ame. |
| T-07 Preparar CI mínimo labInt05 y comprobar costo | Preparada, no activada | `.github/workflows/labint05-check.yml`, manual, sin APK, artefactos ni caché persistente. No push ni run remoto. |
| T-08 Pruebas JUnit, lint, build, verificación estática y diff | Completada localmente | JUnit 124/124; lint PASS (0 errores, 83 advertencias); assemble PASS; `scripts/verify_project.py` PASS; `git diff --check` PASS. Primer intento no arrancó por falta de `ANDROID_HOME`; se repitió con SDK existente y sin guardar rutas locales. |

## Criterios de salida

- No se realizan mutaciones conectadas del conductor antes de conformidad específica de Backend y Seguridad.
- No se altera la historia ni se reescriben los commits previos.
- No se publica APK, artefactos ni cambio remoto desde esta tarea.
- La prueba sintética no se presenta como prueba de Backend desplegado.
- La integración productiva sigue bloqueada por Gate SDD-1 y la discrepancia pendiente de Maps Mock `8087`.
- La comprobación YAML automática del workflow, GitHub Actions remoto y coste efectivo de una ejecución no se probaron remotamente; el repositorio público y política oficial de runners estándar indican ejecución gratuita, y el workflow no persiste artefactos/cache. La CI preparada permanece sin activar.
