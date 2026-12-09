# Pruebas manuales y conectadas de Rutitas Android

Este documento respalda las preguntas 11, 13, 15 y 20 de la auditoría. Fecha: 9 de diciembre de 2026, rama `feature/android-071-integracion-dara`.

No contiene URLs privadas, credenciales, tokens, IPs ni datos personales. Las evidencias detalladas se entregaron a Infraestructura y Seguridad y se identifican por su SHA-256.

## 1. Prueba conectada contra Azure Testing (pregunta 13)

| Dato | Valor |
| --- | --- |
| Revisión del Backend | `91959de`, ambiente Testing |
| Variante Android | `labAzureReads`: lecturas encendidas; escrituras, Maps y registro sintético apagados |
| Dispositivo | Emulador Android 17 |
| Ventana | 17:54 a 18:47 UTC, autorizada por Seguridad |
| Cuentas | Dos cuentas sintéticas (pasajero y conductor) entregadas por Seguridad y rotadas al terminar |

| Caso | Pasajero | Conductor |
| --- | --- | --- |
| Inicio de sesión | 200 | 200 |
| GET-01 `published-routes?scope=visible` | 200 | — |
| GET-02 `published-routes/{PUB}` | 200 (VISIBLE, $12, 60 min) | — |
| GET-03 `published-routes/{PUB}/trips` del 16 de diciembre | 200 (08:00, 2 de 3 lugares) | — |
| GET-04 `trips/{TRIP}` | 200 | — |
| GET-05 `trips/{TRIP}/bookings` | 404, sin exponer el manifiesto | 200, 1 reserva |
| GET-06 `bookings/me` | 200, 2 reservas | 200, sin la reserva ajena |
| GET-07 `users/me` | 200, perfil propio | 200, perfil propio |
| Sesión persistente | 200 en un proceso nuevo, sin volver a iniciar sesión | — |
| Cierre de sesión | 204 | 204 |
| GET-EXTRA-01 `routes` (autorizado aparte) | 200 | 200 |
| Escrituras fuera de login y logout | 0 | 0 |

Evidencias, con host oculto y sin cabeceras:

| Archivo | SHA-256 |
| --- | --- |
| `Rutitas_labAzureReads_evidencia_P.txt` | `8E18E3DD3DD7E3C5EC10BD675DD757B1A2D52108935CE39147A75F6F75BB603E` |
| `Rutitas_labAzureReads_evidencia_P_GET04.txt` | `BB382DC34085912595178D5C0FAE051B4080C170D36FAACE48529BB06ACDC77D` |
| `Rutitas_labAzureReads_evidencia_final.txt` | `37C7659DB159AFBB26BCBF0F38F7E21F1071712A5F6BE40623A9D1EDCD411D24` |

Hallazgo de la corrida: las contraseñas con `+` y `=` no llegaban completas al pegarlas en el emulador. Se resolvió rotándolas por contraseñas sin esos símbolos.

## 2. Pruebas manuales de fotos (preguntas 15 y 20)

| Dispositivo | Versión | Resultado |
| --- | --- | --- |
| Emulador Medium Phone | Android 17 | Sin permiso de cámara; captura con la cámara del sistema, cancelación y Photo Picker en perfil, credencial, vehículo y documentos; consentimiento obligatorio en credencial; 0 temporales en `cache/photos` |
| Huawei STK-LX3 (físico) | Android 10 | Sin permiso de cámara; captura, cancelación y galería correctas; la foto tomada desde Rutitas no aparece en la galería del teléfono |

Rutitas guarda su copia en almacenamiento privado. Una app de cámara externa puede guardar su propia copia (pasó en el emulador, no en el Huawei); Rutitas no la controla y el aviso de la credencial lo indica.

## 3. Pruebas automatizadas en `fc46b51` (pregunta 11)

| Tipo | Resultado |
| --- | --- |
| Unitarias | 294 casos únicos, ejecutados en 5 variantes (1346 ejecuciones con solapamiento), 0 fallas |
| Instrumentadas | 151/151 en Android 17, incluidas 13 de aislamiento de fotos por sesión |
| Lint Debug y Release | Sin errores |
| Pruebas de pantallas Compose (`0c4a260`, `EndpointScreensUiTest`) | 15/15 en Android 17, corrida separada: Mis reservaciones y tarjeta de foto de perfil con ViewModels reales contra MockWebServer local (datos, vacío, paginación, 401, 404, 429, 500, 503, sin conexión y variante deshabilitada) |
| Gitleaks v8.30.0 (imagen fijada por digest) | Sin hallazgos en los commits `fb9f7c5`, `74dda46` y `fc46b51` |

Las ejecuciones se cuentan por variante; los casos únicos son la medida correcta del tamaño de la suite.

## 4. Limitaciones

- La corrida conectada cubre solo lecturas autorizadas; las escrituras siguen bloqueadas.
- Sin conexión, Mis reservaciones muestra el mensaje técnico de la librería de red en lugar de un texto fijo; se reportó a la responsable de la pantalla y la prueba no lo marca como falla.
- No hay prueba de UI automatizada del cambio de cuenta con la cámara abierta; se cubre con pruebas de la lógica de decisión y de repositorio con fotos reales.
