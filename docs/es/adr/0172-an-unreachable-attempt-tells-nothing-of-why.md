# 172. Un intento que no llegó a su destino no dice nada del porqué

[English](../../adr/0172-an-unreachable-attempt-tells-nothing-of-why.md) <!-- source: sha256 e06c300e63ec5744 -->

- Estado: aceptada
- Fecha: 2 de diciembre de 2026

## Contexto

Los intentos de una entrega se le muestran a la organización: un intento que no recibió respuesta decía si se
acabó el tiempo o si falló la conexión, con el texto del error del cliente y cuánto tardó. Esas diferencias son
lo que necesita quien escanea una red: un puerto que rechaza la conexión responde de inmediato, uno filtrado
hace esperar; un texto de error nombra lo que había al otro lado. Aun con los destinos fuera de la red
(ADR 170), un destino no debería ser una herramienta para saber qué escucha dónde.

## Opciones consideradas

1. Conservar el detalle, ya que ahora solo se llega a direcciones públicas.
2. Mostrar un solo resultado, `unreachable`, sin estado, sin duración y sin texto, para cada intento que no
   recibió respuesta; guardar el motivo en el registro del worker, para quien opera el servicio.

## Decisión

La opción 2, aplicada cuando la API responde, así que los intentos anotados antes del cambio se muestran de la
misma forma. Un intento nuevo sin respuesta se anota con un texto genérico, y el registro del worker guarda solo
el tipo de falla, nunca el mensaje del cliente. Un intento que recibió respuesta muestra su estado y su
duración, como antes.

## Consecuencias

- Una organización sabe que no se llegó a su receptor, y debe mirar de su lado para saber por qué.
- `outcome` toma `delivered`, `http_error` o `unreachable`; `timeout` y `connection_error` ya no se muestran,
  y `durationMs` es null en un intento que no llegó: declarado en `docs/api/declared-changes.md`.
