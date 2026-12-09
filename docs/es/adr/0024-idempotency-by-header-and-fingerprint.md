# 24. Idempotencia por encabezado y huella, guardada con el efecto

[English](../../adr/0024-idempotency-by-header-and-fingerprint.md) <!-- source: sha256 77dc9ae889cfb7b8 -->

- Estado: aceptada; modificada por [ADR 46](0046-idempotent-writes-that-wait-for-the-rail.md), [ADR 86](0086-replays-without-the-secret.md), [ADR 134](0134-rules-the-database-takes-over.md) y [ADR 156](0156-people-join-through-invitations.md)
- Fecha: 26 de noviembre de 2026

## Contexto

Los programas cliente reintentan: una respuesta perdida, un doble clic, un tiempo límite agotado. Una escritura
reintentada nunca debe mover dinero dos veces, y un reintento debe recibir la misma respuesta que el primer intento.
La regla la necesita cada módulo que escribe (identidad, cuentas y el libro mayor hoy; pagos, dispersiones y
comisiones después), sin hacerlos depender unos de otros. El encabezado es el tema de un borrador del IETF,
draft-ietf-httpapi-idempotency-key-header, un Internet-Draft activo (revisión 09, noviembre de 2026), no un RFC.

## Opciones consideradas

1. Solo claves naturales por recurso (una billetera por titular y moneda, y así sucesivamente).
2. Un encabezado `Idempotency-Key`, con las claves guardadas en una caché fuera de la base de datos.
3. Un encabezado `Idempotency-Key`, con la clave, la huella de la solicitud y la respuesta escritas en la misma
   transacción de la base de datos que el efecto, por una pieza del módulo common.

## Decisión

Opción 3, en `common` (`Idempotency`, `IdempotencyKey`), con su tabla `common.idempotency_keys` en un esquema propio,
creada por la migración V004.

- **Qué escrituras.** Es obligatoria al registrar un asiento y al reversarlo (400 `idempotency-key-required` si
  falta); se acepta y se respeta al crear organizaciones, miembros, cuentas y billeteras. Las acciones
  idempotentes de por sí (cerrar, reabrir, cambiar el nombre, cambiar un rol) no llevan ninguna.
- **Forma.** De 8 a 128 letras, dígitos, puntos, guiones bajos, dos puntos o guiones; tal cual o como una cadena de
  Structured Field, como el borrador define el encabezado. Cualquier otra cosa es 400 `idempotency-key-invalid`.
- **Ámbito.** La organización activa, o el usuario donde no la hay (al crear una organización).
- **Huella.** El SHA-256 de quien llama, el método, la ruta y el cuerpo en JSON canónico (los miembros de cada objeto
  ordenados por nombre, sin espacios en blanco no significativos), para que las diferencias de escritura no cuenten y
  sí cuente cualquier cambio de quien llama, de operación o de contenido.
- **La misma transacción.** La clave se toma insertando primero su fila; la respuesta se guarda antes de la
  confirmación. O quedan la clave, la respuesta y el efecto, o no queda ninguno: una solicitud que falla no deja
  nada, y repetirla la ejecuta otra vez. Solo se guardan las respuestas 2xx (una restricción check).
- **Respuestas.** La misma clave con la misma huella responde el estado, el encabezado Location y el cuerpo JSON
  guardados, byte por byte, con `Idempotent-Replayed: true`, y no ejecuta nada. Otra huella responde 422
  `idempotency-key-reused` y no ejecuta nada. Dos solicitudes idénticas a la vez: la segunda espera en el índice
  único de la clave hasta que termina la primera, y luego repite su respuesta (o se ejecuta, si la primera falló),
  donde el borrador sugiere un 409; la transacción que toma la clave es corta, así que esperar es la mejor respuesta.
- **Duración.** Una clave se respeta durante 24 horas desde su primer uso; después, la misma clave empieza una
  solicitud nueva. El worker borra por tandas las claves vencidas.

## Consecuencias

- Un reintento nunca puede registrar un asiento dos veces, y nunca ve un 500 por llegar en el momento equivocado.
- Cada escritura con clave cuesta una inserción y una actualización de la fila de la clave, y ocupa una conexión
  mientras un duplicado espera.
- La primera respuesta y sus repeticiones son los mismos bytes; de una respuesta solo se guardan esas tres partes.
- Las claves naturales (ADR 15) siguen protegiendo las escrituras que se envían sin clave.
