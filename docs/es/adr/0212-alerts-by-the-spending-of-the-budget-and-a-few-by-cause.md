# 212. Alertas por el gasto del presupuesto, y unas pocas por causa

[English](../../adr/0212-alerts-by-the-spending-of-the-budget-and-a-few-by-cause.md) <!-- source: sha256 4ff943b00a90016a -->

- Estado: aceptada; modifica [ADR 143](0143-the-full-stack-under-test-is-a-compose-profile.md)
- Fecha: 4 de diciembre de 2026

## Contexto

Una alerta solo debería despertar a una persona por lo que amenaza lo que necesitan los usuarios, y debería decir qué
hacer. Las alertas por cada causa que a alguien se le ocurra (una cola por encima de un número, un pool por encima de
una proporción) se disparan en momentos inofensivos, y no ven la causa en la que nadie pensó. Los objetivos (ADR 209)
dicen qué necesitan los usuarios y cuánto de un mes malo puede permitirse el producto.

Unas pocas fallas que el producto ya conoce merecen una alerta propia, porque detienen el trabajo en silencio y su
arreglo se conoce: un carril de la bandeja de salida detenido en un evento que Kafka rechazó (ADR 137), un consumidor
que guarda eventos fallidos, las conexiones de la base de datos agotadas, una invariante que no se cumple, sellos
que no avanzan, una conciliación que no corrió.

## Opciones consideradas

1. Solo alertas por umbrales de causas.
2. Una alerta cuando la proporción de errores de un objetivo en una ventana supera su meta.
3. Alertas por el ritmo al que se gasta el presupuesto de errores de cada objetivo, en dos ventanas cada una, más unas
   pocas alertas por causa para las fallas conocidas.

## Decisión

La opción 3, en `deploy/observability/rules/alerts.yaml`.

- **Gasto del presupuesto**, para cada uno de los cinco objetivos:
  - *rápido* (`critical`): la proporción de errores en la última hora y la de los últimos 5 minutos están ambas por
    encima de 14,4 veces la proporción del presupuesto: a ese ritmo, el presupuesto de 28 días se acaba en menos de dos
    días, y una hora así gasta el 2 % de él;
  - *lento* (`warning`): en las últimas 6 horas y en los últimos 30 minutos, ambas por encima de 6 veces: se acaba en
    menos de cinco días, y el 5 % de él en seis horas.
  La ventana larga evita que una ráfaga corta la dispare; la corta deja que la alerta se resuelva poco después de que
  termina la falla. Se disparan sin un tiempo en estado pendiente: las ventanas ya exigen que la falla dure.
- **Causas**, cada una a partir de una señal que existe:

  | Alerta | Gravedad | Se dispara cuando |
  |---|---|---|
  | `OutboxLaneStopped` | critical | un carril de la bandeja de salida está detenido, durante un minuto |
  | `ConsumerRefusingEvents` | warning | un consumidor guarda eventos en su tópico de fallidos, durante un minuto |
  | `DatabaseConnectionsExhausted` | critical | las solicitudes de un servicio esperan una conexión de su pool, durante un minuto |
  | `InvariantFailing` | critical | una invariante no se cumple en al menos una organización, de inmediato |
  | `SealsNotAdvancing` | warning | el trabajo de sellado está mal en la salud del sistema, durante un minuto |
  | `ReconciliationNotRunning` | warning | el trabajo del buzón de la conciliación está mal en la salud del sistema, durante un minuto |

- Cada alerta lleva su gravedad, su significado en una frase (`summary`) y su guía de respuesta (`runbook_url`), una
  página de `docs/operations/runbooks` que dice qué significa la alerta, cómo confirmarla, qué hacer, cómo saber que ya
  pasó y qué no hacer. `ObservabilityAsCodeTest` falla ante una alerta sin guía de respuesta, una guía de respuesta sin
  alerta, una guía de respuesta sin sus cinco partes, o un target de `make` que una guía de respuesta o una guía nombra
  y que el Makefile no tiene.
- Las reglas se prueban con series inventadas (`deploy/observability/rules-tests/alerts-test.yaml`, que corren `make
  test-alert-rules` y, como primer paso, `make test-stack`): cada alerta se dispara cuando su falla está presente,
  se queda callada cuando no lo está y se detiene en cuanto la falla termina. También se disparan, llegan al receptor
  y se resuelven contra la pila real (ADR 213).

Ninguna alerta lee una línea del registro ni un nivel: PostgreSQL escribe en su registro un error por cada rechazo de
una restricción, como un `insufficient-funds` corriente, y los clientes de Kafka escriben una advertencia en cada
reconexión, así que una alerta por errores en los registros se dispararía con el trabajo corriente. Algunas fallas
conocidas no tienen una alerta propia porque un objetivo ya las ve: una cuenta cuya incorporación se detuvo (ADR 132)
deja sus deltas pendientes y envejeciendo, así que el trabajo de incorporación de los saldos se pone mal y el
presupuesto de background-work se consume, y el tablero Background work muestra el medidor
`ledger.balances.folding.stopped`; un Kafka ausente deja envejecer la bandeja de salida, lo que ve el presupuesto de
event-backlog. El límite de los totales acumulados del ADR 132 es el rango de un entero de 64 bits, en unidades
menores: nada mide cuánto se acerca una cuenta a él, y la base de datos rechaza un asiento que lo pasaría.

La opción 1 despierta a quien está de guardia por momentos que los usuarios nunca notaron. La opción 2 se dispara tarde
ante una falla brusca y temprano ante una lenta.

## Consecuencias

- Dieciséis alertas en total; un objetivo nuevo trae sus dos, y una falla conocida nueva, una por causa con su guía de
  respuesta.
- Una falla que gasta el presupuesto despierta a quien está de guardia aunque ninguna alerta por causa la nombre.
- `critical` pide a alguien ahora; `warning`, a alguien hoy. Adónde van es asunto del receptor (ADR 214).
