# 171. La firma de un webhook se comprueba con un margen de cinco minutos, por detrás o por delante

[English](../../adr/0171-a-webhook-signature-is-checked-within-five-minutes.md) <!-- source: sha256 da8b4710a9368eb5 -->

- Estado: aceptada
- Fecha: 2 de diciembre de 2026

## Contexto

Cada entrega se firma con HMAC-SHA256 sobre el identificador del evento, el instante del intento y el cuerpo
(ADR 81). Una firma sola no impide que una solicitud interceptada se envíe otra vez más tarde: el receptor
también debe rechazar un instante demasiado lejos de su propio reloj. La guía lo pedía, pero nada comprobaba que
el propio ejemplo de la guía lo hiciera, ni con qué margen hacia cada lado.

## Opciones consideradas

1. Dejarle el margen a cada receptor.
2. Firmar un nonce que el receptor debe recordar: más estado para cada receptor, que de todos modos descarta los
   duplicados por el identificador del evento.
3. Un margen de cinco minutos, por detrás o por delante, que dice la guía y que aplican sus ejemplos.

## Decisión

La opción 3. Cinco minutos cubren el desfase normal entre relojes y las esperas propias de los intentos, y le
dejan una vida corta a una solicitud interceptada; dentro de ella, un receptor idempotente según
`Ledger-Event-Id` hace que una repetición no haga nada. El receptor de prueba del simulador aplica el mismo
margen. `WebhookSignaturesTest` compila el ejemplo en Java de la guía tal como está escrito y comprueba que
acepta una firma reciente y que rechaza una de otro instante, una de seis minutos atrás o adelante, y una sobre
otro cuerpo.

## Consecuencias

- Un receptor cuyo reloj está desfasado más de cinco minutos rechaza cada entrega, que falla y se reintenta
  hasta que su reloj esté bien.
- La prueba comprueba cada cambio al ejemplo de la guía, así que la guía no puede apartarse de lo que recomienda.
