# 291. Un reintento que encuentra la llave que registró su gemelo la responde

[English](../../adr/0291-a-retry-that-meets-its-twins-key-answers-it.md) <!-- source: sha256 9dc74f628ab4fbe8 -->

- Estado: aceptada; modifica [ADR 40](0040-payment-keys-and-holder-documents.md)
- Fecha: 10 de diciembre de 2026

## Contexto

Una llave de pago se registra en tres pasos ([ADR 40](0040-payment-keys-and-holder-documents.md)): el libro mayor la
escribe pendiente, con la `Idempotency-Key` de la solicitud; el riel la registra en su directorio; el libro mayor la deja
activa. Un reintento de la misma solicitud encuentra su propia llave pendiente por esa `Idempotency-Key` y sigue con ella,
y la idempotencia de la respuesta se guarda solo cuando la llave está activa, para que a un reintento nunca se le diga un
resultado que no pasó.

Dos reintentos de una misma solicitud pueden llegar juntos, antes de que alguno encuentre algo propio. Los dos intentan
escribir la llave pendiente; la base de datos deja a uno, y el otro encuentra la llave tomada. Las semillas aleatorias de
las pruebas encontraron el caso que quedaba: la llave del otro reintento, ya activa para entonces, respondía
`409 key-already-registered`, con el nombre de la misma billetera que la pedía. La llave quedaba registrada, una vez, como
la solicitud quería, y al cliente se le decía que no.

## Opciones consideradas

1. Poner en fila las solicitudes de una misma `Idempotency-Key` antes de que lleguen a la llave: un bloqueo sobre la llave
   mientras el riel responde.
2. Responder como lo haría una repetición: una llave que es de la billetera, activa y registrada con la misma
   `Idempotency-Key`, es la llave que esta solicitud pidió.
3. Dejarlo así y decir en el catálogo que a un reintento se le puede decir que la llave está tomada.

## Decisión

La opción 2. Cuando escribir la llave pendiente falla, y la llave que se encuentra es de la billetera, está activa y su
`Idempotency-Key` es la de la solicitud, la solicitud responde `201` con esa llave, como responde la repetición de la
primera. Una llave pendiente de otra solicitud sigue siendo `key-registration-in-progress`; cualquier otra sigue siendo
`key-already-registered`. Un bloqueo mientras el riel responde tendría una fila de la base de datos tomada durante una
llamada a otro sistema, que es justo lo que el registro se hizo para evitar: nada del libro mayor queda tomado mientras el
riel registra la llave.

## Consecuencias

- Reintentar un registro tiene una sola respuesta, se encuentren como se encuentren los reintentos.
- La prueba que encontró el caso se queda como estaba; una prueba propia provoca el encuentro a propósito, con la llave
  del otro reintento retenida sin confirmar hasta que este la espera.
- El caso raro en que el rechazo de una llave y su activación compiten, y el libro mayor y el directorio del riel quedan
  en desacuerdo, no es este: queda como un límite conocido, en
  [la hoja de ruta](../roadmap.md#límites-conocidos-y-lo-que-los-levantaría).
