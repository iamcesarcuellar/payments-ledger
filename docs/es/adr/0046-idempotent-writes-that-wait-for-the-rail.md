# 46. Las escrituras idempotentes que esperan al riel guardan su respuesta después de la respuesta del riel

[English](../../adr/0046-idempotent-writes-that-wait-for-the-rail.md) <!-- source: sha256 8d4b50967578e022 -->

- Estado: aceptada; modifica [ADR 24](0024-idempotency-by-header-and-fingerprint.md)
- Fecha: 26 de noviembre de 2026

## Contexto

El ADR 24 guarda la clave, el efecto y la respuesta de una escritura en una sola transacción. Registrar una llave y
devolver un pago no pueden hacerlo: su efecto necesita la respuesta del riel, y ninguna transacción puede quedar
abierta mientras se le pregunta al riel. Aun así, las dos operaciones exigen una Idempotency-Key, un reintento nunca
debe volver a preguntarle al riel por una operación que ya se hizo, y su respuesta debe ser la primera, byte por byte.

## Opciones consideradas

1. Responder 202 de inmediato con un recurso pendiente, y dejar que el programa cliente sondee.
2. Tomar la clave en una primera transacción y guardar la respuesta en otra posterior.
3. Buscar primero una respuesta guardada; luego preparar el efecto en una transacción propia, preguntarle al riel sin
   ninguna abierta, y guardar la respuesta bajo la clave, con la pieza del ADR 24, en la transacción que completa el
   efecto.

## Decisión

La opción 3. `Idempotency.replay` devuelve la respuesta guardada de una solicitud anterior con la misma clave y la
misma huella (422 idempotency-key-reused con otra huella), sin tomar la clave. Cuando no la hay, la operación prepara
su efecto en una transacción propia que un reintento reconoce (la llave pendiente, o la devolución pendiente, lleva la
clave de la solicitud), le pregunta al riel y llama a `Idempotency.execute` para completar el efecto y guardar la
respuesta a la vez. Dos solicitudes idénticas al mismo tiempo se encuentran en el índice único de la clave en ese
último paso, como en el ADR 24. Las fallas nunca se guardan: una llave rechazada se rechaza en una transacción propia
y se responde con su problema.

## Consecuencias

- La respuesta es el resultado que dio el riel (una llave activa, una devolución completada, rechazada o todavía
  pendiente), y un reintento la repite sin llamar al riel.
- Entre el paso de preparación y la respuesta, la operación se ve como pendiente; el worker la resuelve si la
  solicitud muere ahí (ADR 38, 40).
- Las escrituras que se completan dentro de una sola transacción siguen usando solo `execute`.
