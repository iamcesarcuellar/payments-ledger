# 80. Los esquemas de los eventos son archivos JSON Schema versionados en el repositorio

[English](../../adr/0080-event-schemas-in-the-repository.md) <!-- source: sha256 22b26ca37e9fcedb -->

- Estado: aceptada; modificada por [ADR 140](0140-the-events-say-adjustment.md) y [ADR 142](0142-contracts-live-in-the-repository-and-are-compared-with-main.md)
- Fecha: 27 de noviembre de 2026

## Contexto

Los consumidores de dentro y de fuera del repositorio (entre ellos, los receptores de webhooks) necesitan el contrato
de cada evento, y un cambio que rompe a un lector debe verse, nunca pasar en silencio. Nada puede costar dinero ni
pedir una cuenta de usuario.

## Opciones consideradas

1. Un servicio externo de registry de esquemas, con formatos binarios.
2. Esquemas inferidos del código, sin documentar.
3. Archivos JSON Schema en el repositorio, uno por tipo y versión, con un documento que describe el catálogo.

## Decisión

Opción 3. `docs/events/schemas` guarda el sobre, los cuerpos compartidos y un archivo por tipo y versión
(`payment.completed.v1.json`, ...); `docs/events/README.md` describe cada tipo, su tópico, su clave, su cuerpo y su
orden. Los cuerpos son JSON. Agregar un campo opcional es compatible y conserva la versión; quitar o renombrar un campo,
cambiar su tipo o su significado, o volverlo obligatorio es una versión nueva del tipo, que se publica junto a la
anterior; un cambio de la clave o de lo que significa el orden es una versión nueva del tópico. Los consumidores
ignoran los campos que no conocen.

## Consecuencias

- El contrato se revisa con el código que lo cambia, y los lectores de fuera no necesitan nada más que el repositorio.
- Lo que cuesta: nada comprueba todavía que el código escriba lo que dicen los esquemas, ni que un cambio sea
  compatible; esa comprobación todavía está por agregarse al CI. JSON ocupa más que un formato binario.
