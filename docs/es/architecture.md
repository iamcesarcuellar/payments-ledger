# Arquitectura

[English](../architecture.md) <!-- source: sha256 07be1ea21db1c0c1 -->

De qué está hecho el producto, un diagrama para cada pregunta, para quien quiera orientarse en el código. Los que
pueden salir del código salen de él: `make diagrams` los escribe, y `make lint` falla cuando uno no es lo que da el
código. De los demás, comprueba los nombres que usan
([ADR 273](adr/0273-diagrams-as-text-generated-where-they-can-be.md)).

| La pregunta | De dónde sale su respuesta |
| --- | --- |
| [¿Qué lo rodea?](#qué-lo-rodea) | dibujado a mano |
| [¿Qué se despliega?](#qué-se-despliega) | `compose.yaml` y el servidor web del panel |
| [¿Qué módulo usa a cuál?](#qué-módulo-usa-a-cuál) | los `pom.xml` de los módulos |
| [¿Adónde va cada evento?](#adónde-va-cada-evento) | el catálogo de eventos, y el código que los escribe y los lee |
| [¿Por qué estados pasa un pago?](#por-qué-estados-pasa-un-pago) ¿Y una dispersión? | las reglas de la base de datos |
| [¿Qué camino sigue un pago?](../../README.es.md#cómo-circula-el-dinero) | dibujado a mano, en la portada |
| [¿Cómo cambia una versión?](operations/versions.md#en-un-diagrama) | dibujado a mano |
| [¿Cómo está diseñado su entorno en la nube?](operations/cloud.md#en-un-diagrama) | dibujado a mano |

## Qué lo rodea

Las personas llegan a él por el panel, y los sistemas por la API. El riel y el banco, que mueven el dinero afuera, son
[simuladores](simulators.md) de este repositorio.

<!-- names:
compose.yaml: payments-ledger
-->

```mermaid
flowchart LR
  person(["Una persona de una organización"]) -->|"el panel"| product["payments-ledger"]
  systems(["Los sistemas propios de la organización"]) -->|"la API, con un token"| product
  product -->|"webhooks, firmados"| systems
  rail["Un riel de pagos inmediatos, simulado"] <-->|"pagos, devoluciones y reembolsos"| product
  bank["Un banco, simulado"] <-->|"dispersiones y sus respuestas"| product
  rail -->|"el archivo de liquidación de cada día"| product
```

## Qué se despliega

Cuatro programas, una base de datos y un bróker de eventos. El dinero vive en PostgreSQL, y Kafka solo lleva lo que
PostgreSQL ya guarda.

<!-- diagram: pieces -->

```mermaid
flowchart TB
  web["web<br/>el panel, en React"]
  api["ledger-api<br/>la API HTTP, y el publicador de los eventos"]
  worker["ledger-worker<br/>los consumidores de eventos, y el trabajo programado"]
  simulator["rail-simulator<br/>un riel de pagos y un banco, los dos simulados"]
  postgres[("PostgreSQL")]
  kafka[["Kafka"]]
  web -->|"HTTP"| api
  web -->|"los controles del simulador"| simulator
  api <-->|"mensajes de pago, firmados"| simulator
  simulator <-->|"archivos del banco, archivos de liquidación"| worker
  api -->|"los eventos, publicados"| kafka
  kafka -->|"los eventos"| worker
  api -->|"asientos, con sus eventos"| postgres
  worker -->|"el efecto de cada evento, y asientos propios"| postgres
  simulator -->|"esquemas propios"| postgres
```

<!-- /diagram -->

En un clúster, los cuatro programas salen [del chart](operations/chart.md), el simulador solo cuando se pide, y
PostgreSQL y Kafka son los del entorno. Por qué un solo repositorio con tres servicios:
[ADR 1](adr/0001-one-repository-three-services.md). Por qué la API no espera a Kafka:
[ADR 75](adr/0075-the-api-does-not-depend-on-kafka.md).

## Qué módulo usa a cuál

Una flecha va de un módulo a otro que él usa. No se dibuja una flecha que otras ya implican: todos los módulos, por
ejemplo, usan `common`.

<!-- diagram: modules -->

```mermaid
flowchart TB
  subgraph services ["backend/services"]
    ledger-api
    ledger-worker
    rail-simulator
  end
  subgraph domain ["backend/domain"]
    identity
    accounts
    ledger
    payments
    payouts
    pricing
    reconciliation
    webhooks
  end
  identity --> common
  accounts --> identity
  ledger --> accounts
  payments --> ledger
  payments --> pricing
  payouts --> payments
  pricing --> accounts
  reconciliation --> payments
  webhooks --> identity
  ledger-api --> payouts
  ledger-api --> reconciliation
  ledger-api --> webhooks
  ledger-worker --> payouts
  ledger-worker --> reconciliation
  ledger-worker --> webhooks
  rail-simulator --> common
```

<!-- /diagram -->

Lo que permite una flecha entre dos módulos del dominio es poco: uno usa al otro a través del paquete propio de ese
módulo y de los cuerpos de sus eventos, nunca de su interior, y su SQL solo nombra su propio esquema.
[Una prueba](../../backend/tests/src/test/java/com/iamcesarcuellar/ledger/tests/contracts/ArchitectureTest.java) falla
cuando uno hace más, salvo en las excepciones que lista ([ADR 2](adr/0002-module-boundaries.md)). Los servicios, que
reúnen los módulos, sí entran en su interior.

## Adónde va cada evento

Un módulo escribe sus eventos en la bandeja de salida, en la transacción de lo que cada uno anuncia; el publicador de
`ledger-api` los envía a su tópico; y cada consumidor los aplica una vez
([el catálogo de eventos](events/README.md)). Un tópico del que no sale ninguna flecha es para otros sistemas, o para
que quede constancia: ninguno de los consumidores del producto lo lee.

<!-- diagram: topics -->

```mermaid
flowchart LR
  subgraph writers ["El módulo que escribe el evento"]
    ledger
    payments
    payouts
    reconciliation
  end
  subgraph kafka ["El tópico de Kafka"]
    MOVEMENTS[["ledger.movements.v1<br/>6 particiones"]]
    HOLDS[["ledger.holds.v1<br/>6 particiones"]]
    PAYMENTS[["ledger.payments.v1<br/>6 particiones"]]
    PAYOUTS[["ledger.payouts.v1<br/>6 particiones"]]
    RECONCILIATION[["ledger.reconciliation.v1<br/>6 particiones"]]
    SEALS[["ledger.seals.v1<br/>3 particiones"]]
  end
  subgraph readers ["El consumidor, en ledger-worker"]
    movements-projection
    webhooks
    reconciliation-movements
  end
  ledger --> MOVEMENTS
  ledger --> SEALS
  ledger --> HOLDS
  payments --> PAYMENTS
  payouts --> PAYOUTS
  reconciliation --> RECONCILIATION
  MOVEMENTS --> movements-projection
  PAYMENTS --> webhooks
  PAYOUTS --> webhooks
  RECONCILIATION --> webhooks
  MOVEMENTS --> reconciliation-movements
```

<!-- /diagram -->

## Por qué estados pasa un pago

Un pago que entra por el riel pasa por estos, y la base de datos no permite ningún otro paso. Sobre cada flecha entre
dos estados está el evento que anuncia el paso.

<!-- diagram: payment-states -->

```mermaid
stateDiagram-v2
  [*] --> received
  received --> accepted: payment.accepted
  received --> rejected: payment.rejected
  accepted --> completed: payment.completed
  accepted --> unapplied: payment.unapplied
  accepted --> failed: payment.failed
  completed --> returned: payment.returned
  unapplied --> returned: payment.returned
  rejected --> [*]
  failed --> [*]
  returned --> [*]
```

<!-- /diagram -->

Se acepta antes de que su dinero esté ahí, y se acredita cuando el riel liquida
([ADR 35](adr/0035-accept-then-credit-on-settlement.md)). `unapplied` es dinero que se liquidó cuando su billetera ya
estaba cerrada, y espera a que se devuelva ([ADR 37](adr/0037-unapplied-payments.md)).

Y una dispersión, que sale al banco en un lote:

<!-- diagram: payout-states -->

```mermaid
stateDiagram-v2
  [*] --> requested: payout.requested
  requested --> cancelled: payout.cancelled
  requested --> batched: payout.batched
  batched --> sent: payout.sent
  sent --> paid: payout.paid
  sent --> rejected: payout.rejected
  paid --> returned: payout.returned
  cancelled --> [*]
  rejected --> [*]
  returned --> [*]
```

<!-- /diagram -->

Su dinero sale de la billetera cuando se solicita; una cancelación, un rechazo o una devolución lo regresan a la
billetera, o a la cuenta 2700 cuando la billetera está cerrada
([ADR 59](adr/0059-payout-leaves-the-wallet-when-requested.md), [ADR 60](adr/0060-one-entry-per-payout-step.md)).
