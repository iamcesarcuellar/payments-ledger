# 82. El receptor de prueba de webhooks vive en el simulador

[English](../../adr/0082-webhook-test-receiver-in-the-simulator.md) <!-- source: sha256 f9b1942c7260877b -->

- Estado: aceptada; modifica [ADR 43](0043-simulator-state.md)
- Fecha: 27 de noviembre de 2026

## Contexto

Los webhooks necesitan un destino en la pila local que compruebe las firmas como debería hacerlo un receptor real, y
que pueda fallar a propósito: responder errores, o responder después del tiempo límite del libro mayor. La pila no debe
sumar un contenedor.

## Opciones consideradas

1. Un contenedor propio para el receptor.
2. Un servicio público de inspección de solicitudes.
3. Receptores dentro del servicio del simulador, con su estado en un esquema propio.

## Decisión

Opción 3. El simulador atiende `POST /webhooks/<name>` (que el servidor web del panel no reenvía) y, en su propia API,
`/api/v1/webhook-receivers`: darle un secreto a un receptor lo crea; sus dos fallas simuladas responden 500 a las N
entregas siguientes y esperan más que el tiempo límite (10 s por defecto) antes de responder a las N siguientes.
Comprueba cada entrega como dice docs/events/webhooks.md (HMAC-SHA256 sobre el identificador, la marca de tiempo y el
cuerpo; una ventana de cinco minutos; una comparación en tiempo constante), guarda lo que recibió, si la firma era
válida y qué respondió (200, 401 por una firma inválida, 400 sin los encabezados, 500 por la falla simulada), y nunca
vuelve a mostrar su secreto. Su estado está en el esquema `receiver`, que se migra con el historial propio del
simulador (V003).

## Consecuencias

- Todo el camino, desde un pago hasta una entrega comprobada, sus reintentos y su falla, corre en el portátil.
- Lo que cuesta: el simulador suma un papel, y su API no tiene autenticación, como antes (ADR 34): es una herramienta
  solo de la pila local. No comparte código con el libro mayor, así que la comprobación está escrita dos veces, como la
  escribiría un receptor.
