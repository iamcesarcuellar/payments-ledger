# 98. Los hechos de la conciliación salen como eventos de un tópico propio, con la cuenta de compensación como clave

[English](../../adr/0098-the-events-of-reconciliation.md) <!-- source: sha256 f3c77b98c488c511 -->

- Estado: aceptada; modifica [ADR 81](0081-webhooks.md)
- Fecha: 27 de noviembre de 2026

## Contexto

Cada hecho del libro mayor sale como un evento (ADR 70, 71). La conciliación agrega hechos: archivos recibidos,
rechazados y conciliados; diferencias abiertas y cerradas; ajustes propuestos, aprobados, rechazados y retirados.
Otros sistemas pueden quererlos por webhooks; su orden se debe declarar; las notas pueden nombrar personas.

## Opciones consideradas

1. Ponerlos en el tópico de pagos.
2. Un tópico propio, `ledger.reconciliation.v1`, con la cuenta de compensación del riel de la organización
   como clave.

## Decisión

Opción 2: un tópico de seis particiones, que se conserva para siempre como los demás tópicos de hechos. Tipos
(versión 1): `settlement_file.received`, `settlement_file.rejected`, `settlement_file.reconciled`,
`reconciliation_difference.opened`, `reconciliation_difference.closed` (con la forma en que se cerró: ajustada,
tardía o reversada, y la propuesta que canceló), `reconciliation_adjustment.proposed`, `.approved`, `.rejected` y
`.withdrawn`. Cada uno se escribe por la bandeja de salida en la transacción de su hecho; sus cuerpos llevan
identificadores, estados, tipos, referencias y montos, nunca una nota. Se les ofrecen a los webhooks. Los asientos
de ajuste no necesitan nada propio: sus líneas salen como `movement.recorded`, como las de cualquier asiento.

- **Orden.** Cada transacción que escribe estos eventos tiene bloqueada la fila de conciliación de la organización
  (ADR 99), así que los eventos de una organización salen en el orden en que sus transacciones los escribieron,
  dentro del tópico. No hay orden entre ellos y los movimientos o los pagos de las mismas operaciones,
  que están en otros tópicos.

## Consecuencias

- Un suscriptor se entera de las diferencias y las decisiones a medida que ocurren, y puede seguir en orden la
  conciliación de una organización.
- Lo que cuesta: un tópico más, y el consumidor de webhooks también lo lee.
