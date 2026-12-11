# payments-ledger

[English](README.md) <!-- source: sha256 a006f8ac811e5a58 -->

[![CI](https://github.com/iamcesarcuellar/payments-ledger/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/iamcesarcuellar/payments-ledger/actions/workflows/ci.yml)

Un motor de libro mayor y de pagos para una billetera o un marketplace en Colombia. Registra cada movimiento de dinero
como un asiento que cuadra y nunca cambia, recibe pagos inmediatos, hace dispersiones a cuentas bancarias, cobra
comisiones y sus impuestos, publica como eventos lo que pasa, y concilia cada día contra el archivo de liquidación del
riel de pagos. Java, PostgreSQL y Kafka, con un panel web en React.

**Nunca ha corrido en producción.** Su primera versión es la [`1.0.0`](docs/es/releases/1.0.0.md), el riel y el banco
son simulados, los datos son sintéticos y su entorno de nube nunca se creó ([qué no es](#qué-no-es)).

## Cinco cosas para mirar

<!-- given: 200 transfers; 99 out -->

1. **Ni un peso más, ni un peso menos.** La propia base de datos rechaza un asiento que no cuadra, o una billetera
   en negativo ([sus reglas](docs/es/guarantees.md)). En una corrida que mató la base de datos bajo carga, la API
   respondió <!-- figure: chaos/database kept -->2.515<!-- end --> operaciones: todas estaban en el libro mayor, sin
   duplicados ([el experimento](docs/es/operations/chaos.md#database)).
2. **Cada evento, un efecto.** En una corrida que mató dos de tres brókeres de Kafka bajo carga, Kafka terminó
   con <!-- figure: chaos/brokers repeated.extraRecords -->4<!-- end --> eventos duplicados, pero cada evento se aplicó
   una vez ([el experimento](docs/es/operations/chaos.md#brokers)).
3. **La conciliación encuentra cada diferencia puesta a propósito.** Una prueba genera días de pagos y pone
   diferencias de cinco tipos en sus archivos de liquidación. El producto debe encontrar esas y ninguna otra, y dejar
   cero pesos sin explicar
   ([la prueba](backend/tests/src/test/java/com/iamcesarcuellar/ledger/tests/properties/ReconciliationPropertyTest.java),
   [cómo funciona](docs/es/reconciliation.md)).
4. **Una versión que falla su análisis previo no recibe tráfico externo.** Las versiones cambian en
   azul-verde, en Kubernetes: la nueva se mide primero con tráfico de prueba. Al subir cambios,
   [el CI](.github/workflows/ci.yml) despliega una dañada a propósito, y comprueba que respondió cero solicitudes
   externas ([cómo una versión nueva toma el relevo](docs/es/operations/versions.md)).
5. **Medido, aun con una sola cuenta en cada transferencia.** Con 200 transferencias por segundo sobre la cuenta
   bancaria de dispersiones de la organización, 99 de cada cien tardaron como
   máximo <!-- figure: load/accounts scenarios.system.p99 -->19,6<!-- end --> ms. Sobre la billetera de un cliente, que
   cada transferencia debe bloquear, esa proporción tardó como
   máximo <!-- figure: load/accounts scenarios.wallet.p99 -->1.090,2<!-- end --> ms
   ([por qué](docs/es/performance/README.md#las-cuentas-de-alta-concurrencia-y-por-qué-no-detienen-al-resto)).

## Míralo funcionar

<!-- given: 200,000 pesos; 2,700; 513 and; 3,000; 193,787; 206,213 each -->

![El riel simulado le envía a un comercio un pago de 200.000 pesos. El pago paga una comisión de 2.700, su IVA de 513 y una retención de 3.000: el comercio se queda con 193.787. Al final, los débitos y los créditos suman 206.213 cada uno, y el panel dice que cuadran.](docs/captures/es/payment-arrives.gif)

*Llega un pago, paga su comisión y sus impuestos, y todo cuadra.* Hay más en [un paseo por el panel](docs/es/panel.md).

Para correrlo tú mismo necesitas Docker, con Compose, y `make`:

```sh
git clone https://github.com/iamcesarcuellar/payments-ledger.git
cd payments-ledger
make demo
```

La primera vez tarda más: descarga y construye todo. Luego abre el panel en <http://127.0.0.1:8701> e inicia sesión
como `demo@example.com` con la contraseña `password`. Empieza por **Asientos**, donde cada asiento también se puede ver
en cuentas T, y **Conciliación**, que tiene un día con una diferencia de cada tipo. `make down` detiene todo, y
[la pila local](docs/es/local-stack.md) cuenta el resto.

<!-- given: 127.0.0.1; 8701 -->

## Qué no es

- **No está en producción.** Nunca ha corrido allí ni atendido tráfico real.
- **Desconectado de todo.** El riel se basa en la arquitectura pública de Bre-B, el sistema de pagos inmediatos del
  banco central de Colombia, el Banco de la República. Nada aquí se conecta con ellos ni con ninguna institución, y no
  se usa el distintivo de Bre-B ([lo que se simula](docs/es/simulators.md)).
- **Fuera de la nube.** Su entorno de AWS es código que nunca se aplicó: no se creó ningún recurso ni se usó ninguna
  cuenta de AWS ([el diseño](docs/es/operations/cloud.md)).
- **Incompleto.** No hay conversión de monedas, crédito, tarjetas ni reglas de riesgo
  ([la hoja de ruta](docs/es/roadmap.md)), ni segundo factor ni recuperación de contraseña
  ([seguridad](docs/es/security/README.md#lo-que-no-hay)).

## Arquitectura

Cada movimiento de dinero se escribe con sus eventos, en una sola transacción de PostgreSQL. Un publicador en la API los
envía a Kafka, y el worker los aplica. Con Kafka caído, la API sigue moviendo dinero.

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

Este diagrama se genera a partir del código, y el CI falla cuando está desactualizado. Lo mismo pasa con los de los
módulos, los tópicos de Kafka y los estados de un pago, en [la arquitectura](docs/es/architecture.md). Por qué está hecho
así: [las decisiones](docs/es/adr/README.md).

## Cómo circula el dinero

Por partida doble. Un pago a un comercio crea este asiento, con porcentajes de comisión e impuestos de ejemplo:

<!-- given: 1100; 4100; 2400; 2500; 200,000; 200,000 and; 2,700; 513 and; 3,000; 193,787; 206,213 each -->

![Un asiento en cuentas T. Cuenta de compensación del riel (1100): débito de 200.000. Billetera del comercio: crédito de 200.000 y débitos por una comisión de 2.700, su IVA de 513 y una retención de 3.000; le quedan 193.787. Ingresos por comisiones (4100), IVA por pagar (2400) y retenciones por pagar (2500) reciben esos tres créditos. Débitos y créditos: 206.213 cada uno.](docs/es/drawings/payment-in-t-accounts.svg)

Y este es el camino de ese pago, del mensaje del riel a su último efecto:

<!-- names:
backend/pom.xml: ledger-api, ledger-worker
backend/common/src/main/java/com/iamcesarcuellar/ledger/common/telemetry/MoneyOperations.java: /rail/v1/transfers, /rail/v1/status-reports
backend/domain/payments/src/main/java/com/iamcesarcuellar/ledger/payments/web/RailEndpoints.java: pacs.008, pacs.002
-->

```mermaid
sequenceDiagram
  participant rail as El riel, simulado
  participant api as ledger-api
  participant kafka as Kafka
  participant worker as ledger-worker
  rail->>api: /rail/v1/transfers<br/>pacs.008: un pago
  Note over api: una transacción:<br/>el pago, aceptado
  api-->>rail: pacs.002: aceptado
  rail->>api: /rail/v1/status-reports<br/>pacs.002: se liquidó
  Note over api: una transacción:<br/>el asiento, el pago<br/>completado, y sus eventos
  api->>kafka: los eventos, enviados otra vez<br/>hasta que Kafka los confirma
  kafka->>worker: cada evento,<br/>al menos una vez
  Note over worker: una transacción:<br/>el evento se marca, y<br/>tiene su efecto, una vez
```

## Qué garantiza, y cómo se comprueba cada cosa

| Qué | Lo hace cumplir | Lo comprueba |
| --- | --- | --- |
| Un asiento cuadra, y nunca cambia | la base de datos | `make test-guarantees` intenta romper cada [regla](docs/es/guarantees.md) |
| Una billetera nunca queda en negativo | la base de datos | `make test-concurrency` envía muchas operaciones simultáneas |
| Una solicitud reenviada dentro de un día mueve su dinero una vez | la API, por su clave de idempotencia | `make test-properties` genera los casos |
| Un cambio en un asiento sellado se detecta | una cadena de hashes | `make seals-verify`, con [sus límites](docs/es/adr/0109-what-the-verification-detects.md) |
| Un evento tiene un efecto en cada consumidor | su bandeja de entrada | `make test-stack` mata Kafka, la API y los workers bajo carga |
| Ni la API ni los eventos rompen la compatibilidad sin declararlo | el CI | `make test-contracts` los compara con los de main |
| Cada [control de seguridad](docs/es/security/controls.md) está ahí | el producto | una prueba que falla sin él, la mayoría en `make test-security` |

Las pruebas muestran lo que pasó al correrlas, no que nada más pueda pasar
([qué puede afirmar cada una](docs/es/testing.md#qué-puede-afirmar-cada-conjunto)).

<!-- coverage:start -->
Del código que mueve dinero, las pruebas ejecutan el 93,0 % de las líneas y el 75,7 % de las ramas
([módulo por módulo](docs/es/testing.md#cobertura)).
<!-- coverage:end -->

## Cómo se opera

- **En Kubernetes.** `make cluster-up` crea un clúster en esta máquina con Terraform, e instala el chart de Helm
  ([el clúster local](docs/es/operations/cluster.md)).
- **Una versión nueva** toma el relevo con un comando, en un clúster en forma azul-verde, y hace rollback sola cuando
  un indicador falla ([cambios de versión](docs/es/operations/versions.md)).
- **Monitoreado** con cinco [objetivos de nivel de servicio](docs/es/operations/objectives.md), seis tableros y dieciséis
  [alertas](docs/es/operations/alerts.md), cada alerta con su guía de respuesta
  ([observabilidad](docs/es/operations/observability.md)).
- **En la nube**, solo [diseñado](docs/es/operations/cloud.md), [con su costo estimado](docs/es/operations/cloud-cost.md).

## Qué se midió

<!-- given: 100 requests; 400 requests; 600 a -->

En [un portátil](docs/es/performance/README.md#la-máquina),
el <!-- figure: load/machine taken day -->8 de diciembre de 2026<!-- end -->. Otra máquina daría otras cifras.

| Qué se hizo | Qué pasó |
| --- | --- |
| Cinco minutos a 100 solicitudes por segundo | La mitad de las transferencias tardó como máximo <!-- figure: load/sustained operations.transfer.p50 -->6,8<!-- end --> ms, y 99 de cada cien como máximo <!-- figure: load/sustained operations.transfer.p99 -->14,9<!-- end --> ms; <!-- figure: load/sustained requests.failed -->0<!-- end --> de <!-- figure: load/sustained requests.count -->30.005<!-- end --> solicitudes [fallaron](docs/es/performance/README.md#los-escenarios) |
| Un minuto a 400 solicitudes por segundo | 99 de cada cien transferencias tardaron como máximo <!-- figure: load/steps-400 operations.transfer.p99 -->63<!-- end --> ms, y se cumplieron los cinco objetivos. A 600 por segundo, [uno no se cumplió](docs/es/performance/README.md#lo-que-cedió-primero) |
| Matar la base de datos | Ninguna operación se respondió durante <!-- figure: chaos/database clients.gap.seconds -->3,6<!-- end --> s, y [todo lo que la API respondió estaba en el libro mayor](docs/es/operations/chaos.md#database) |
| Matar el único worker | Sus eventos esperaron como máximo <!-- figure: chaos/consumer events.worstAppliedSeconds -->16,8<!-- end --> s, y [cada uno se aplicó una vez](docs/es/operations/chaos.md#consumer) |

`make load` y `make chaos` repiten la medición.

## Cómo orientarte

| Para | Lee |
| --- | --- |
| evaluarlo | [qué hace](docs/es/product.md), [su arquitectura](docs/es/architecture.md), [cómo se prueba](docs/es/testing.md) |
| usar su API | [la guía](docs/es/api/README.md), [los eventos](docs/es/events/README.md), [los webhooks](docs/es/events/webhooks.md) |
| operarlo | [el clúster local](docs/es/operations/cluster.md), [las alertas](docs/es/operations/alerts.md) |
| entender una decisión | [las decisiones](docs/es/adr/README.md) |

El mapa completo está en [el índice de documentos](docs/es/README.md). El código está en [backend](backend) (Java),
[web](web) (el panel) y [deploy](deploy) (el chart de Helm, el Terraform, la observabilidad y las pruebas de carga y
caos).

## Licencia y seguridad

[MIT](LICENSE); lo que viene de terceros está en [NOTICE](NOTICE). Reporta una vulnerabilidad en privado, como dice
[SECURITY.md](SECURITY.es.md).
