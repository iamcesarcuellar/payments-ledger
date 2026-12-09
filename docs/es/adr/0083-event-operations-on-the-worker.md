# 83. Las operaciones de los eventos corren en el endpoint de gestión del worker, por medio de make

[English](../../adr/0083-event-operations-on-the-worker.md) <!-- source: sha256 7e852d265a7c6a03 -->

- Estado: aceptada; modificada por [ADR 178](0178-the-workers-operations-ask-for-a-token.md)
- Fecha: 27 de noviembre de 2026

## Contexto

Reconstruir una proyección, reprocesar un tópico de fallidos y leer la huella de una proyección actúan sobre los
consumidores, que corren en el worker. Un simulacro debe hacer fallar a un consumidor a propósito, para ver funcionar
los reintentos y el tópico de fallidos. El worker no expone ninguna API (ADR 45), y su puerto no se publica.

## Opciones consideradas

1. Un segundo proceso en el contenedor del worker para cada operación.
2. Comandos escritos en una tabla, para que el worker los recoja.
3. Un endpoint de gestión del worker, al que unos targets de make llaman desde dentro de su contenedor.

## Decisión

Opción 3. `/actuator/events` en el worker: su estado, la huella de la proyección de movimientos (toda, o los
movimientos de los asientos anteriores a un instante), una reconstrucción, un reproceso del tópico de fallidos de un
consumidor, y los simulacros. make los corre en el contenedor del worker (`make events`, `projection-rebuild`,
`projection-fingerprint`, `reprocess-failed`, `drill-on`, `drill-off`). Un simulacro hace que un consumidor rechace
cada evento, o los de una organización, como un efecto que no se puede aplicar, hasta que se apaga; los simulacros solo
existen donde `ledger.events.consumers.drills` vale true, el valor que compose fija para la pila local.

## Consecuencias

- Las operaciones actúan donde están los consumidores, en sus propios hilos, sin una segunda JVM en un contenedor con
  límite de memoria.
- Lo que cuesta: el endpoint no tiene autenticación, y cualquier cosa dentro de la red de la pila puede alcanzarlo;
  debe protegerse o moverse antes de cualquier otro entorno.
