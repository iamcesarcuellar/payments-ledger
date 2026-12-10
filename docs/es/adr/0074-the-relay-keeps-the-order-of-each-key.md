# 74. El publicador conserva el orden de cada clave: toma cada carril mientras lo publica y marca el prefijo confirmado

[English](../../adr/0074-the-relay-keeps-the-order-of-each-key.md) <!-- source: sha256 37f641141142c3e3 -->

- Estado: aceptada; modificada por [ADR 87](0087-the-relays-producer-never-gives-up-a-send-a-round-waits-for.md), [ADR 137](0137-a-lane-stops-at-an-event-refused-for-good.md), [ADR 267](0267-a-stopping-service-ends-what-it-began.md) y [ADR 292](0292-the-relay-no-longer-counts-copies.md)
- Fecha: 27 de noviembre de 2026

## Contexto

Dos publicadores que sondean fila por fila con `FOR UPDATE SKIP LOCKED` tomarían cada uno una porción distinta de la
bandeja de salida, y los eventos posteriores de una cuenta podrían llegar a Kafka antes que los anteriores. Un envío que
falla en mitad de una tanda, o un publicador que muere entre enviar y marcar, tampoco debe cambiar el orden de los
eventos de una cuenta.

## Opciones consideradas

1. Un solo publicador activo, elegido por medio de un bloqueo de la base de datos; los demás esperan.
2. Carriles: cada evento de una clave cae en el mismo carril, y un solo publicador a la vez publica un carril, el evento
   más antiguo primero.
3. Transacciones de Kafka alrededor de cada tanda, y la bandeja de salida marcada después.

## Decisión

La opción 2.

- **Carriles.** El carril de la bandeja de salida es una columna que la base de datos calcula a partir de la clave (su
  último byte, de un UUID versión 7, módulo 8). Cada ronda toma, con `FOR UPDATE SKIP LOCKED` sobre
  `common.outbox_lanes`, un carril que tenga eventos pendientes, primero el que lleva más tiempo sin que nadie lo tome, y
  lo tiene tomado, con sus eventos, en una sola transacción mientras publica; ningún otro publicador toma ese carril
  hasta que la ronda termina. Ninguna otra tabla apunta a los carriles, así que escribir un evento nunca espera a un
  publicador.
- **En orden.** La ronda envía los eventos más antiguos del carril, por posición, por medio de un solo productor
  idempotente (con la confirmación de todas las réplicas sincronizadas, y cinco solicitudes en vuelo como mucho), así
  que Kafka escribe cada partición en el orden de envío. Espera cada confirmación y marca como publicados los
  eventos anteriores al primero que no se confirmó; los demás quedan sin publicar y salen otra vez, en orden, en una
  ronda posterior, después de que el productor se crea de nuevo.
- **Acotada.** Los tiempos límite del productor (5 s por solicitud, 15 s por entrega, 5 s bloqueado esperando los
  metadatos de un tópico) y una espera de 20 s por las confirmaciones acotan una ronda. Una ronda deja de enviar en el
  primer evento que el productor rechaza de inmediato, así que un Kafka no disponible le cuesta un envío bloqueado, no
  uno por evento. La transacción de la ronda fija `idle_in_transaction_session_timeout` (60 s) para que un publicador
  que se cuelga suelte su carril.
- **Copias contadas.** Antes de enviar, una ronda anota la última posición que envía (`common.outbox_sent`), en una
  transacción propia: un evento en esa marca o por debajo de ella que sigue sin publicar se está publicando otra vez, y
  cuenta en `ledger.events.outbox.republished`.

## Consecuencias

- Los eventos de una clave salen en el orden en que se escribieron, con cualquier número de publicadores y después de
  cualquier caída; tras una caída, un consumidor puede ver un evento otra vez después de los eventos que lo siguieron, y
  la bandeja de entrada lo absorbe (ADR 76).
- Lo que cuesta: un carril lo publica un solo publicador a la vez, así que lo que se publica por segundo queda acotado
  por ocho carriles; la ronda lenta de un carril demora todas las claves que hay en él; una ronda tiene tomada una
  conexión de la base de datos mientras Kafka confirma. La opción 1 lo acotaría a un solo publicador; la opción 3
  agregaría transacciones de Kafka y aun así necesitaría la marca de la bandeja de salida.
- No se comprobó en una pila de una sola instancia: dos instancias del publicador que publican a la vez, y otro
  publicador que toma el carril de una ronda cortada por el límite de tiempo para tenerlo.
- Modificada por el ADR 87: el tiempo límite de entrega del productor se deriva de la espera de la ronda y del cierre
  del productor, así que el productor nunca abandona un envío mientras una ronda lo espera. Lo que esa regla no cubre
  está escrito allí tal como es: una tanda que Kafka rechaza de forma definitiva mientras toma una tanda posterior de la
  misma partición deja esa clave sin garantía de orden.
