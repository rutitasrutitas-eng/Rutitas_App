# MCP (Model Context Protocol) usados en Rutitas

Este documento responde la pregunta 16 de la auditoría: qué servidores MCP se usaron y para qué. Registra solo lo que tiene evidencia. Lo que cada integrante usó por su cuenta lo completa esa persona en la tabla de pendientes.

## Resumen

- **La app Android no usa MCP en tiempo de ejecución.** MCP solo se usó como herramienta de desarrollo con asistentes de IA.
- **OpenCode** (`opencode.json`) no declara servidores MCP. Además, niega edición, `bash`, `webfetch`, `websearch` y acceso a directorios externos. Se usó en modo Plan, solo de lectura, para la autoevaluación.
- **Claude** (asistente de Ame, área Android) usó los servidores MCP de la tabla siguiente.

## Servidores MCP usados en el área Android

| Servidor MCP | Herramientas usadas | Para qué se usó | Límites aplicados |
| --- | --- | --- | --- |
| `remote-devices` (puente de la app de escritorio de Claude) | `device_list_dir`, `device_stage_files`, `device_commit_files`, `get_device_info` | Leer archivos del repositorio local y escribir archivos nuevos o cambios revisados. | Acceso solo a la carpeta del proyecto que Ame autorizó. Sin acceso al keystore, a contraseñas ni a tokens. Git, Gradle y las pruebas los ejecutó Ame en PowerShell. |
| `Claude_Docs` | `batch`, `update`, `guide` | Documentos de trabajo: plan de cierre y matriz de autoevaluación de la auditoría. | No contienen URLs privadas, credenciales ni IPs. |
| `widgets` | `message_compose` | Borradores de mensajes de coordinación con el equipo. | Ame revisa y envía cada mensaje. |

## Reglas que se siguieron

1. Ningún MCP recibió credenciales, JWT, claves privadas, la URL restringida de Azure Testing ni la IP pública.
2. Las escrituras al repositorio se verificaron con SHA-256 en PowerShell antes de cada commit local.
3. No hubo push, merge, publicación en Google Play ni cambios de rama desde MCP.
4. Las pruebas se ejecutaron con Gradle en la máquina de Ame. Los resultados se registran como locales, simulados o reales, según corresponda.

## Pendiente de completar por cada integrante

| Integrante | Área | Asistente o herramienta | MCP usados |
| --- | --- | --- | --- |
| Ame | Android, Release y Google Play | Claude; OpenCode | Ver tabla anterior; OpenCode sin MCP |
| DaRa | Coordinación y sesiones Android | Por completar | Por completar |
| Mark | Backend | Por completar | Por completar |
| Ulises | Infraestructura y Seguridad | Por completar | Por completar |
| Byron | Por completar | Por completar | Por completar |


## Actualización 2026-12-10 — Uso de MCP en el cierre de ANDROID-071

| Servidor MCP | Herramientas adicionales | Para qué se usó | Límites aplicados |
| --- | --- | --- | --- |
| `remote-devices` | `device_bash`, `device_request_folder_access` | Revisar el código y los resultados de pruebas (XML de JUnit, logcat del Huawei y artefactos de CI descargados por Ame), y editar archivos dentro de la carpeta autorizada. | Solo las carpetas que Ame aprobó (el repositorio y `Claude outputs (Rutitas)`). Sin keystore, contraseñas ni tokens. Git, Gradle, Docker y los push los ejecutó Ame con scripts revisados. |
| `Claude_Docs` | Hoja de cálculo | Horarios CDMX/UTC de la ventana conectada. | Sin URL, credenciales ni datos personales. |
| `widgets` | `message_compose` | Borradores de mensajes de coordinación (confirmaciones de 8 puntos, SHA y solicitudes de contratos). | Ame revisa y envía cada mensaje. |

### Cómo se usó en el ciclo de CI
1. Ame descargó desde GitHub Actions los registros y artefactos (`rutitas-ci-android`, `rutitas-emulator-results`) a una carpeta autorizada.
2. El asistente leyó los XML de JUnit con `remote-devices` y encontró la causa exacta de cada falla: `expected 2 but was 1` en CI #112 y el diagnóstico del clic fuera del área visible en CI #117.
3. La corrección se preparó como archivo. Ame la ejecutó, la probó en su equipo y la publicó.

### Regla actualizada
El punto 3 de las reglas sigue vigente para MCP: **ningún MCP hizo push, merge ni publicación**. Los push autorizados por Coordinación (PR #20 y ramas experimentales) los hizo Ame desde PowerShell, con Gitleaks fijado por digest antes de cada uno y sin force.

### OpenCode
`opencode.json` sigue sin declarar servidores MCP. Se usó en modo Plan, solo lectura, con los 5 subagentes (`movil-arquitecto`, `movil-revisor-accesibilidad`, `movil-revisor-integracion`, `movil-revisor-sdd` y `movil-revisor-seguridad`) y para el ensayo de auditoría.
