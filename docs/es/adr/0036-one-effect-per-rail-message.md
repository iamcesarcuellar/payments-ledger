# 36. Cada mensaje del riel tiene un solo efecto

[English](../../adr/0036-one-effect-per-rail-message.md) <!-- source: sha256 7a4021fa3d20f80c -->

- Estado: aceptada
- Fecha: 26 de noviembre de 2026

## Contexto

Un riel vuelve a entregar lo que no está seguro de que llegó: la misma orden dos veces, la misma confirmación dos
veces, copias en el mismo instante, respuestas que llegan tarde o se pierden. El libro mayor debe responder lo mismo al
mismo mensaje, registrar un pago y un asiento llegue lo que llegue, rechazar un mensaje que contradiga lo que ya sabe, y
aun así terminar cada pago cuando una confirmación nunca llega. La pieza `Idempotency-Key` del ADR 24 sirve a los
programas clientes de la API; los mensajes del riel traen identificadores propios.

## Opciones consideradas

1. Guardar cada mensaje recibido y comparar mensajes enteros.
2. Usar los identificadores que el riel le da a cada operación, con la fila del pago como constancia de lo que se
   decidió.
3. Hacer que el riel nunca repita nada (entrega exactamente una vez).

## Decisión

La opción 2.

- **Órdenes.** El identificador de transacción del riel (`TxId`) es único por organización en
  `payments.incoming_payments`. Una copia espera en ese índice hasta que la transacción de la primera se confirma, y
  luego la lee: si tiene el mismo contenido (un SHA-256 de lo que dice la orden, guardado con el pago), responde la
  misma decisión; si tiene otro contenido, responde RJCT AM05 y no cambia nada.
- **Avisos.** Un aviso de liquidación bloquea la fila del pago, y su estado decide: un pago aceptado queda completado,
  sin aplicar o fallido; un pago que ya terminó como dice el aviso se deja como está (y se cuenta como repetido); un
  aviso que contradice cómo terminó, o que es de un pago que nunca se aceptó o que no se conoce, se rechaza con 409
  rail-message-rejected y se cuenta. De todos modos, el libro mayor mantiene un asiento por pago: un índice único sobre
  el origen de los asientos de tipo incoming_payment (ADR 35).
- **Silencio.** Por un pago aceptado cuya confirmación no llega en 30 segundos, el worker pregunta (pacs.028) y aplica
  la respuesta bajo el mismo bloqueo de la fila, así que un aviso demorado y el trabajo nunca se aplican ambos.
- **Firmas.** Un mensaje interceptado no se puede repetir más tarde: las firmas valen por 30 segundos (ADR 42). Dentro
  de esa ventana, una repetición es el mismo mensaje, y se aplican las reglas de arriba.

## Consecuencias

- Los duplicados, las copias simultáneas y las confirmaciones perdidas terminan todos en un pago y como mucho un
  asiento.
- Se compara la huella, no el mensaje tal como llegó, así que una nueva entrega con un nuevo instante del mensaje es la
  misma orden.
- Un riel que cambió de opinión a posteriori se ve en las métricas y en los registros, y nunca se aplica en silencio.
