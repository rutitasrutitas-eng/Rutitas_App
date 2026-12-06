# RUTITAS-PUSH-001.3 - Autorizacion experimental

Fecha: 2026-12-05
Autoridad: DaRa - Coordinacion General
Responsable Android: Ame
Rama: feature/android-push001-simulated
Base inicial: 472f075

## Estado

IMPLEMENTACION_EXPERIMENTAL_AUTORIZADA

La autorizacion aplica exclusivamente a PUSH-001.3.

No ratifica globalmente la Constitucion SDD ni modifica
las autorizaciones de otros modulos.

## Alcance Android autorizado

- Gestion de claves mediante Android Keystore.
- Asociacion, renovacion y recuperacion segura.
- Aislamiento entre cuentas y sesiones.
- Deduplicacion de eventos.
- Navegacion autorizada.
- Recepcion simulada de notificaciones.
- Pruebas unitarias e instrumentadas.

## Condiciones previas

Antes de implementar mecanismos criptograficos afectados:

- Conciliar el SHA contractual definitivo con Backend.
- Fijar los bytes exactos de las firmas.
- Resolver las condiciones de seguridad de Ulises.
- Diferenciar recuperacion idempotente de mutacion nueva.
- Definir recuperacion segura del cambio de cuenta offline.

## Restricciones

- Solo rama experimental independiente.
- Datos sinteticos.
- Emisor simulado.
- Pruebas locales.
- Sin merge a main.
- Sin Firebase real.
- Sin despliegues Azure.
- Sin firma AAB.
- Sin Google Play.
- Presupuesto adicional: 0 MXN.

## Evidencia

Las pruebas PUSH Android y Backend permanecen NOT_RUN
hasta su ejecucion real.

La autorizacion de desarrollo no equivale a aceptacion
tecnica definitiva.
