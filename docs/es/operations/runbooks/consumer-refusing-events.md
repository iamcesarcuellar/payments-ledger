# Un consumidor rechaza eventos

[English](../../../operations/runbooks/consumer-refusing-events.md) <!-- source: sha256 7115b122b7dff013 -->

Para quien opera el producto: qué significa la alerta de abajo, cómo confirmarla, qué hacer y cómo saber que ya pasó.

Alertas: `ConsumerRefusingEvents`

Gravedad: warning.

## Qué significa

Un consumidor de eventos no pudo aplicar un evento después de sus tres reintentos, separados por 5 segundos,
20 segundos y un minuto, y lo envió a su tópico de fallidos, `ledger.<consumer>.failed`, con el motivo en sus
encabezados. El tópico de fallidos se conserva para siempre: el evento espera allí, sin perderse nunca, hasta que se
reprocesa ([ADR 77](../../adr/0077-retry-topics-and-a-failed-topic.md)). La alerta se dispara, por consumidor,
cuando su tópico de fallidos lleva un minuto con eventos sin reprocesar.

Hasta que se reprocesan, falta su efecto:

- `movements-projection`: el movimiento no está en la proyección, el extracto de la cuenta lo deja por fuera y la
  invariante projection-matches-ledger no se cumple.
- `webhooks`: no se crea ninguna entrega para el evento.
- `reconciliation-movements`: a la copia del libro mayor de la cuenta de compensación del riel le falta la línea, y
  los archivos de liquidación cuyo corte viene después de ella esperan.

En la salud del sistema, el consumidor aparece mal. En la pila local, un simulacro encendido con `make drill-on`
hace que un consumidor rechace eventos a propósito.

## Cómo se confirma

1. `make events` muestra cada consumidor con el nombre de su tópico de fallidos, y los simulacros que están
   encendidos.
2. En Explore, con Prometheus: `max by (consumer) (ledger_events_consumer_failed)`.
3. Por qué. El worker escribe en su registro cada intento fallido, y luego el mensaje que envía al tópico de
   fallidos, con su tópico, su partición y su offset. En Explore, con Loki,
   `{service_name="ledger-worker"} |= "could not apply the record"` y
   `{service_name="ledger-worker"} |= "after its retries"`.
4. Grafana en <http://127.0.0.1:8703>, carpeta Payments ledger: Events. En el panel, la pantalla Salud del sistema
   (<http://127.0.0.1:8701/health>) muestra los eventos fallidos del consumidor.

## Qué hacer

1. Un simulacro encendido: `make drill-off CONSUMER=<consumer>`, y luego el paso 3.
2. Si no, primero corrige la causa:
   - La base de datos no respondió en ninguno de los reintentos: cuando responda, no hace falta nada más.
   - Una versión de un evento que este código no conoce, y que `movements-projection` y `reconciliation-movements`
     rechazan: despliega el código que la conoce.
   - Un defecto: corrígelo en el código y despliégalo.
3. Aplica una vez los eventos fallidos, a través de la bandeja de entrada del consumidor:

   ```sh
   make reprocess-failed CONSUMER=<consumer>
   ```

   `<consumer>` es `movements-projection`, `webhooks` o `reconciliation-movements`. Lee el tópico de fallidos desde
   donde se detuvo la última vez que se reprocesó hasta su final en ese momento, durante dos minutos como máximo; lo
   que vuelve a fallar regresa al tópico de fallidos con su nuevo motivo. Una copia no cambia nada: la bandeja de
   entrada la absorbe.

## Cómo saber que ya pasó

- `max by (consumer) (ledger_events_consumer_failed)` es 0, y la alerta se resuelve en la siguiente evaluación de
  Prometheus.
- La pantalla Salud del sistema muestra «Bien» para el consumidor.
- Cuando la proyección se haya puesto al día, `make invariants` termina sin error.
- Los eventos que volvieron a fallar están otra vez en el tópico de fallidos con su nuevo motivo, y la alerta se
  sigue disparando: la causa sigue ahí.

## Qué no hacer

- No reproceses antes de corregir la causa: los eventos vuelven a fallar y regresan al tópico de fallidos.
- No te saltes los eventos fallidos, no muevas los offsets del grupo con el que se reprocesa ni borres el tópico de
  fallidos: cada evento que está allí sin reprocesar es uno que su consumidor no pudo aplicar.
- No dejes un simulacro encendido, y no desactives la alerta.
