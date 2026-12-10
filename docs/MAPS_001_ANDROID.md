# MAPS-001 — Validación de Azure Maps real desde Android

| Dato | Valor |
|---|---|
| Variante | `labAzureMapsQa` (laboratorio, depurable; nunca Release) |
| Rama | `feature/android-mapsqa-lab` (separada del PR #20 y de la variante `labAzureReads`) |
| Destino | Revisión Maps QA de Azure Testing (URL fuera de Git: `RUTITAS_MAPSQA_URL`, HTTPS y `/api/v1/`) |
| Estado | PASS_LOCAL (pruebas) · conectado: pendiente de la ventana autorizada |

## Qué hace
- `MapsMode.REAL` solo en `labAzureMapsQa` (`MAPS_REAL_ENABLED`). Debug, DEMO y Release no lo usan.
- Candado con perfil `MAPS_QA`, distinto del de las 7 lecturas (que no se amplió): solo `GET maps/search`, `GET maps/geocode`, `GET maps/reverse-geocode`, `POST maps/directions` (cálculo sin persistencia), `GET users/me` y `POST auth/login` / `auth/logout`. Todo lo demás se bloquea antes de la red. Exige el origen HTTPS exacto de Maps QA.
- Pantalla «Mapas reales — validación QA»: ejecuta las 4 operaciones una vez, con lugares públicos fijos (UTTT y centro de Tula). No usa la ubicación del dispositivo y solo muestra estado, proveedor y conteos.
- Android solo envía el JWT de la sesión; nunca una clave de Azure Maps.
- Evidencia: el interceptor de campos cerrados registra método, ruta enmascarada y estado; la consulta (q, coordenadas) no se registra.

## Pruebas
- `LabReadOnlyGuardInterceptorTest`: +3 (perfil de mapas permite 7, bloquea 10; el perfil de lecturas sigue bloqueando mapas).
- `MapsModeRealTest` (3): REAL solo con bandera en debug; nunca en Release ni DEMO; comportamiento anterior intacto.

## Condiciones para la ventana
Preflight de Seguridad (Uli), ingreso permitido para el equipo de prueba, cuentas sintéticas y ratificación de Coordinación. Sin acreditar la conexión, el resultado se registra como NOT_RUN.
