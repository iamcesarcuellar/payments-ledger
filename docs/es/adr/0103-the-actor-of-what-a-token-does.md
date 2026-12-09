# 103. Lo que hace un token se registra a su nombre, y el tipo viaja en el identificador

[English](../../adr/0103-the-actor-of-what-a-token-does.md) <!-- source: sha256 90234b88a6ac9234 -->

- Estado: aceptada; modifica [ADR 5](0005-identifiers.md) y [ADR 48](0048-system-actor.md)
- Fecha: 27 de noviembre de 2026

## Contexto

Los asientos, las reservas, las dispersiones, los reembolsos, las tarifas, los webhooks y la conciliación registran
quién hizo cada cosa (`recorded_by`, `created_by`, `requested_by`, `proposed_by`...), siempre el usuario de una
persona o el actor del sistema (ADR 48). Lo que hace un token se debe registrar a nombre del token,
no de su creador: el creador no lo hizo, y puede irse. Quienes leen deben distinguir a una persona, un token y el
sistema, y nada de lo ya escrito puede cambiar.

## Opciones consideradas

1. Registrar al creador del token.
2. Una columna de tipo junto a cada columna de actor, llenada para el pasado con migraciones.
3. El identificador propio del token como actor, un UUID versión 8 armado como uno de versión 7, para que el
   identificador diga el tipo: el UUID nulo es el sistema, la versión 8, un token, y cualquier otro, una persona.

## Decisión

Opción 3. El identificador de un token es un UUID versión 8 cuyos primeros 48 bits
son el instante de su creación en milisegundos, como cualquier otro identificador; la base de datos comprueba la
versión en la tabla de los tokens. Lo que hace un token lleva su identificador como actor en cada una de esas
columnas, que ninguna clave foránea ata a los usuarios (ADR 48), así que no se migra nada. La API agrega, junto a
cada campo de actor de sus respuestas, un campo `...Kind` (`person`, `token` o `system`); el panel nombra un token
por su nombre donde quien lee puede ver tokens, y si no, como «Un token de API».

La pieza de idempotencia compara las claves dentro de la organización y para quien llama: para un token, el token
(ADR 24). Donde el ámbito era el usuario (crear una organización), un token no puede actuar en absoluto (ADR 102).

## Consecuencias

- Cada anotación dice con verdad quién lo hizo, en el pasado y en el futuro, sin agregar ninguna columna
  ni reescribir ninguna fila.
- Cualquier módulo, y cualquier lector de los eventos, reconoce el tipo de un actor
  sin leer las tablas de identity.
- Lo que cuesta: el significado de la versión de un UUID pasa a ser parte del contrato,
  documentado en la guía de la API; el nombre de un token se busca en identity, así que quien no puede ver tokens
  solo ve que fue un token.
