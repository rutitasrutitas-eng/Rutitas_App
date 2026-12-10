# ML04 — Recomendador de rutas en Android (experimental)

| Dato | Valor |
|---|---|
| Contrato | 0.1.0-lab — `POST /api/v1/recommendations/routes` (Backend `feature/backend-ml04-cutoff`, PR #22) |
| Modelo | Publicado: `content-rules-v1`. Candidato local no conectado: `synthetic-logreg-v1` |
| Fuente de datos | Viajes sintéticos públicos (`X-Rutitas-Source: synthetic-public-fixtures`), laboratorio local aislado de Backend |
| Rama | `feature/android-ml04-recommendations` (separada del candidato de la corrida conectada) |
| Estado | PASS_LOCAL con servidor simulado · conectado: NOT_RUN · sin cablear en navegación ni DI |

## Separación entre IA y reglas de negocio

La IA solo **ordena** viajes que Backend ya consideró elegibles (programados, visibles, con conductor y vehículo elegibles, ventana de reserva abierta y lugares suficientes). Android nunca envía candidatos, nunca decide elegibilidad y nunca presenta las sugerencias como servicio productivo: la interfaz las rotula como «experimental» y, cuando Backend declara fuente sintética, como «datos sintéticos de laboratorio».

## Solicitud

Cuerpo exacto: `origin` y `destination` (`latitude`, `longitude`), `desiredDeparture` (ISO-8601 con zona horaria) y `requiredSeats`. Android valida antes de enviar: de 1 a 4 asientos, salida futura dentro de 30 días, coordenadas válidas y origen y destino separados al menos 50 m. Un solo intento, sin reintentos.

## Validación de la respuesta (falla cerrada)

`algorithmVersion` es dinámico (indicación de Seguridad/IA; hoy Backend publica `content-rules-v1` y `synthetic-logreg-v1` es candidato local no publicado). Se rechaza la respuesta completa si la versión falta o no tiene formato seguro, si un elemento declara otra versión, si hay más de 50 resultados, ids vacíos o repetidos, puntajes fuera de 0–100, distancias o diferencias no finitas o negativas, o asientos disponibles menores a los solicitados. Las razones desconocidas no se muestran; las conocidas se traducen a lenguaje del usuario.

| Respuesta | Android |
|---|---|
| 200 válida | Lista de sugerencias, o estado vacío |
| 200 fuera de contrato | «La respuesta no es válida»; no se muestra nada |
| 400 / 429 / 503 | Mensaje seguro (429 con Retry-After) |
| 401 | Sesión terminada |
| Sin conexión / timeout | Mensaje seguro, sin reintento |
| Respuesta de una cuenta anterior | Se descarta |

## Pruebas (servidor simulado y viajes sintéticos)

- `RouteRecommendationRepositoryTest` (13): deshabilitado, validación de entrada, forma exacta de la solicitud, respuesta del modelo, fallback por reglas, versión dinámica, lista vacía, ocho respuestas fuera de contrato, más de 50 resultados, asientos insuficientes, errores HTTP sin reintento, conexión perdida y ausencia de sesión.
- `RouteRecommendationsViewModelTest` (6): resultados, vacío, 401, deshabilitado, respuesta atrasada de otra cuenta y doble búsqueda.

## Pendiente

- Cablear la pantalla de búsqueda y la inyección de dependencias detrás de una bandera.
- Validación conectada: el endpoint de Backend solo existe en el laboratorio local aislado (loopback); no hay entorno Testing autorizado.
- Métricas del modelo frente al motor determinista: responsabilidad de Seguridad/IA (Uli).
