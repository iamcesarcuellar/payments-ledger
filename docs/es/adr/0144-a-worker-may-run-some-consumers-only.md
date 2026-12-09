# 144. Un worker puede correr solo algunos de los consumidores

[English](../../adr/0144-a-worker-may-run-some-consumers-only.md) <!-- source: sha256 3c2a125f8906efd3 -->

- Estado: aceptada
- Fecha: 1 de diciembre de 2026

## Contexto

Un solo proceso del worker corría todos los consumidores de eventos: la proyección de movimientos, los webhooks y los
movimientos de la conciliación. Matar el worker mataba a los tres a la vez, así que ninguna prueba podía mostrar que,
cuando un consumidor se detiene y arranca otra vez, los demás quedan intactos y los efectos de ese consumidor quedan
aplicados una vez.

## Opciones consideradas

1. Una imagen del worker por consumidor.
2. Una imagen, y un parámetro que nombra los consumidores que corre una instancia.

## Decisión

La opción 2. `ledger.events.consumers.names` lista los consumidores que corre un worker; si está vacío, el worker los
corre todos, como antes. Un nombre que el worker no tiene lo detiene al arrancar, con los nombres que sí tiene.
La pila completa de pruebas (ADR 143) corre tres workers, uno por consumidor; la pila de desarrollo conserva un solo
worker que los corre todos.

## Consecuencias

- Cada consumidor se puede matar por separado bajo carga, y la prueba de caos lo hace.
- Los trabajos del worker (el sellado, los vencimientos, las invariantes) y sus targets de make corren en cada
  instancia como antes; solo se reparten los consumidores.
- Un despliegue puede repartir los consumidores de la misma forma sin una imagen nueva.
