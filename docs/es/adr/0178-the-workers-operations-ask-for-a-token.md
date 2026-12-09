# 178. Las operaciones del worker piden un token

[English](../../adr/0178-the-workers-operations-ask-for-a-token.md) <!-- source: sha256 18f6df47b70b327e -->

- Estado: aceptada; modifica [ADR 83](0083-event-operations-on-the-worker.md) y
  [ADR 160](0160-example-secrets-stop-the-start-outside-the-local-stack.md)
- Fecha: 2 de diciembre de 2026

## Contexto

El endpoint de gestión del worker lleva operaciones que cambian el estado o cuestan mucho: reconstruir la
proyección de movimientos, reprocesar eventos fallidos, encender y apagar las fallas de los simulacros, sellar y
verificar el libro mayor, evaluar las invariantes de cada organización. Su puerto no se publica, pero el
endpoint no pedía nada, así que cualquier cosa en la red de la pila podía llamarlas, incluidos el simulador y el
servidor web del panel.

## Opciones consideradas

1. Dejarlas abiertas en la red, a la que nadie de fuera de la pila llega.
2. Pedir un token que tiene la configuración del worker, en el encabezado `Authorization`, comparado en tiempo
   constante.
3. Llevar las operaciones a la API, detrás de sus sesiones y sus roles.

## Decisión

La opción 2. Cada ruta del endpoint de gestión, salvo la de salud, pide `Authorization: Bearer <token>`, el
token de `LEDGER_WORKER_OPERATIONSTOKEN`, de al menos 16 caracteres; sin él, o con otro, la solicitud se
responde con 401 `authentication-required` antes de llegar a la operación, y la respuesta nunca dice cuál de
los dos casos fue. Los targets de make leen el token dentro del contenedor del worker, de su propio entorno, así
que nunca pasa por la línea de comandos del host; las pruebas de la pila envían el suyo. Fuera de una pila
local, el token de ejemplo del repositorio detiene el arranque del worker (ADR 160).

La opción 3 pondría el trabajo largo de las operaciones en las solicitudes de la API y en sus roles, que el
ADR 83 mantuvo aparte.

## Consecuencias

- Un contenedor de la pila que no es el worker, o una persona sin la configuración del worker, no corre ninguna
  de ellas.
- Quien tiene la configuración del worker tiene el token: rotarlo es cambiar el parámetro y arrancar el worker.
- La ruta de salud queda abierta, porque Docker y un orquestador la consultan sin presentar nada.
