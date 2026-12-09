# 81. Webhooks: una entrega por evento y destino, con reintentos, firma, rotación inmediata y desactivación tras fallas

[English](../../adr/0081-webhooks.md) <!-- source: sha256 04b8b213b691a8a9 -->

- Estado: aceptada; modificada por [ADR 98](0098-the-events-of-reconciliation.md), [ADR 170](0170-webhook-destinations-never-point-inside-a-network.md) y [ADR 173](0173-secrets-the-product-reads-back-are-sealed-by-the-application.md)
- Fecha: 27 de noviembre de 2026

## Contexto

Una organización quiere que los eventos de sus pagos, devoluciones, reembolsos y dispersiones se envíen a sus propios
sistemas. Los destinos fallan, responden lento o reciben dos veces el mismo evento; un receptor debe poder distinguir
un evento del libro mayor de una falsificación, y un secreto debe poder reemplazarse.

## Opciones consideradas

1. Enviar cada evento desde el consumidor, dentro de su transacción.
2. Que el consumidor cree las entregas, y que un trabajo de fondo las envíe fuera de toda transacción, con reintentos y
   una firma.

## Decisión

Opción 2, en el módulo webhooks.

- **Destinos.** Por organización: URL (http o https; cualquier dirección en la pila local), descripción, tipos (los de
  pagos, devoluciones, reembolsos y dispersiones; los movimientos y las reservas no se ofrecen), estado y un secreto de
  32 bytes aleatorios, que se muestra una sola vez, en la respuesta que lo creó o lo rotó. Los propietarios y los
  administradores los gestionan; cualquier miembro los lee.
- **Entregas.** El consumidor de webhooks crea, en su transacción con la bandeja de entrada (ADR 76), una entrega por
  cada evento y cada destino activo que recibe su tipo, única por destino y evento. Un trabajo de fondo del worker toma
  las que ya deben enviarse, con `FOR UPDATE SKIP LOCKED` y un lease, envía cada una en un hilo virtual, fuera de toda
  transacción, con un tiempo límite de 5 s, y anota cada intento. Un 2xx la deja entregada; cualquier otra cosa es un
  intento fallido, que se reintenta después de 5, 10, 20 y 40 s; tras cinco intentos, la entrega queda fallida.
  Después de tres entregas fallidas seguidas, el sistema desactiva el destino y lo dice (`consecutive_failures`). Todos
  estos valores son parámetros (`ledger.webhooks.*`).
- **Firma.** Los encabezados `Ledger-Event-Id`, `Ledger-Timestamp` (segundos Unix) y `Ledger-Signature: v1=<hex>`, el
  HMAC-SHA256 de `id.timestamp.body` con el secreto; el cuerpo es el evento tal como se publicó, con su versión. Los
  receptores comprueban una ventana de cinco minutos y comparan en tiempo constante (docs/events/webhooks.md). No sale
  ningún contexto de traza.
- **Rotación.** Un secreto nuevo reemplaza al anterior de inmediato: cada entrega firmada desde entonces, reintentos
  incluidos, usa el nuevo. Un receptor que no ha tomado el secreto nuevo las rechaza, y se reintentan.
- **Estados y reenvíos.** En pausa: no hay entregas nuevas, y las que esperan se quedan. Desactivado: no hay entregas
  nuevas, y las que esperan terminan fallidas. Un reenvío a mano es un solo intento, de inmediato, para un destino
  activo.

## Consecuencias

- Los webhooks se entregan al menos una vez, firmados y sin un orden particular; los receptores deben ser idempotentes
  según el identificador del evento.
- Lo que cuesta: una rotación sin traslape implica una ventana en la que el receptor rechaza las entregas hasta que
  tiene el secreto nuevo; los secretos se guardan tal cual en la base de datos, y los destinos pueden apuntar a
  cualquier parte, ambas cosas todavía pendientes, como dice el README; los eventos que ocurren mientras un destino está
  en pausa o desactivado no se le entregan después.
