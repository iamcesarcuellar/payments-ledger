# The Spanish style sheet

[Español](es/spanish-style.md)

How the Spanish of the documents, the panel and its pictures is written, for whoever writes or changes it. The product's
words are those of the [glossary](glossary.md), which gives each its Spanish;
[ADR 282](adr/0282-every-document-has-its-spanish-pair-and-make-lint-keeps-them-together.md) says where the Spanish
lives and how `make lint` keeps it with the English.

## Who it speaks to

- The Spanish of Colombia, as someone of accounting and payments writes it there, and never a calque of the English:
  read the sentence, understand what it claims, and say it in Spanish with the same force, no more and no less. Where the
  English says "at least once", the Spanish says «al menos una vez», never «exactamente una vez».
- The reader is «tú», never «usted» nor «vos», and there is no regional slang.
- Short sentences and the active voice, as in English.
- The same claims, figures and limits as the English, and the same "what it is not": nothing added, nothing dropped, and
  nothing made larger or smaller.

## Words

- Each word of the [glossary](glossary.md) has one Spanish word, always the same, and a Spanish word never names two
  things. A word that the documents need and the glossary has not is added to it first, in both languages.
- "hold" and "withholding" never share a word: a hold is a «reserva», and «retención en la fuente» is only the tax.
- The panel's pictures are «imágenes del panel», because «captura» is what takes a hold's money.
- A word that names several things in English keeps one Spanish word, with the complement the English gives it: «trabajo
  del CI» and «trabajo de fondo», «línea del asiento» and «línea del registro», «corte del lote» and «corte del archivo».
- [Words of the trade](#words-of-the-trade) gives the Spanish of the words around the glossary's.

## Numbers, dates and money

- A number is written as Colombia writes it, and as the panel shows it in Spanish: a dot between thousands and a comma
  before the decimals, `1.234.567,89`, and `1.234` also for four digits.
- A percentage keeps a space before its sign, as in English: `19 %`, `35,5 %`.
- A date is written whole, `4 de diciembre de 2026`, `4 de diciembre` or `diciembre de 2026`, in tables too; the form
  `2026-12-04` stays only in code.
- A time of day is written with 24 hours, as in English, `15:00` or `01:32:07`, with UTC where the English says it.
- Money is written as the panel shows it in Spanish, the currency's code before the amount: `COP 200.000`,
  `COP 150.000,50`, `USD 12,50`.
- A unit keeps its symbol, after a space: `14 ms`, `2 GB`, `768 MiB`.
- A version, an identifier, a port and a number inside code stay as they are: `4.4.0`, `8704`.

## Capitals and quotation marks

- A heading, a title, a button and a menu begin with a capital and go on in lower case, but for proper names:
  `Cómo se ejecuta`, not `Cómo Se Ejecuta`.
- Days, months and languages are in lower case: lunes, diciembre, español.
- Words quoted in a sentence go between angle quotation marks, «así», and a quotation inside another between double
  ones, “así”. Code goes between backticks, never between quotation marks.

## What is not translated

- Code and its comments: a block of code is the same in both languages.
- The names of commands, files and folders, keys, fields, values, metrics, events, topics and settings of the
  configuration; the help of `make`; logs; the headings of a CSV; and the [OpenAPI document](api/openapi.json).
- The names of the services (`ledger-api`, `ledger-worker`, `rail-simulator`) and of products and tools (Kafka,
  PostgreSQL, Grafana).
- A document's file name: the Spanish of `docs/architecture.md` is `docs/es/architecture.md`. The name is what pairs them.
- The API answers in English: the title and the detail of a problem are values of its contract. The panel says the
  title in the reader's language, by the problem's type, and shows as it arrives a type that it does not know.

## The status of a decision record

The status line has one form, and each record says it with the same words:

- `- Estado: aceptada`, or `- Estado: reemplazada por` and the records that supersede it;
- then, in this order and each after `; `: `reemplaza`, `modifica` and `modificada por`, each with its records;
- the records of each, linked, as `[ADR 1](…), [ADR 2](…) y [ADR 3](…)`.

The date line is `- Fecha: 26 de noviembre de 2026`. A decision record is an «acta de decisión», and its headings are
`Contexto`, `Opciones consideradas`, `Decisión` and `Consecuencias`.

## How a page and its pair are kept

- Under the title, an English page links `[Español](…)`, and a Spanish one links `[English](…)` followed by
  `<!-- source: sha256 … -->`: the fingerprint of the English it says.
- The links of a Spanish page lead to the Spanish of what has one, and to the heading of the same place; those that go to
  the code go where the English's go.
- A picture with words has its Spanish file: `docs/es/drawings`, `docs/es/performance/charts` and `docs/captures/es`.
- When the English changes, carry the change into the Spanish, read both, and then run
  `make fingerprint DOCUMENTS=docs/es/…`. `make lint` fails until then.

## Words of the trade

The Spanish of the words around the glossary's, in the documents and in the panel.

| English | Spanish |
| --- | --- |
| merchant; customer; payer; payee | comercio; cliente; pagador; beneficiario |
| member; owner, admin, operator, viewer | miembro; propietario, administrador, operador, observador |
| a person's account; sign in, sign out | cuenta de usuario («cuenta» alone is the ledger's); iniciar sesión, cerrar sesión |
| ledger; double entry | libro mayor; partida doble |
| debit, credit; to debit, to credit | débito, crédito; debitar, acreditar |
| normal side | naturaleza (débito o crédito) |
| opening balance, closing balance | saldo inicial, saldo final |
| amount | monto |
| rate of a fee or of a tax | porcentaje |
| a measured rate, such as requests or errors per second | tasa |
| in force | vigente |
| held (by a hold) | reservado |
| a rule that holds, that fails | se cumple, no se cumple |
| to reverse an entry | reversar |
| to fold deltas into a balance | incorporar |
| class of a chart; T account | clase; cuenta T |
| withholding agent; taxable year; legal name; check digit | agente de retención; año gravable; razón social; dígito de verificación (DV) |
| taxed, excluded, exempt | gravado, excluido, exento |
| payable; unidentified | por pagar; por identificar |
| citizenship card, foreigner's card, tax number, passport | cédula de ciudadanía, cédula de extranjería, NIT, pasaporte |
| bank account; savings, checking | cuenta bancaria; ahorros, corriente |
| to deposit at the bank; a deposit | consignar; consignación |
| instant payment; clearing house | pago inmediato; cámara de compensación |
| status report; return notice | reporte de estado; aviso de devolución |
| reserves (of a rule); safeguarding of funds | encaje; salvaguarda de los fondos |
| management report; financial statements | informe gerencial; estados financieros |
| the five types of difference | falta en el libro mayor, falta en el riel, monto distinto, duplicada, tardía |
| the trail of an operation; the security trail | recorrido; bitácora de seguridad |
| a seal's set of entries | conjunto de asientos («lote» is the payouts') |
| failure; failed | falla; fallido |
| screenshot of the panel | imagen del panel («captura» is the hold's) |
| decision record | acta de decisión («registro» is a log) |
| log | registro |
| command | comando |
| snapshot; position; in transit | instantánea; posición; en tránsito |
| tenant | inquilino |
| request; answer; header; body | solicitud; respuesta; encabezado; cuerpo |
| a client of the API, a program | programa cliente («cliente» alone is a customer) |
| setting of the configuration | parámetro («ajuste» is the reconciliation's) |
| constraint; trigger | restricción; trigger |
| transaction of the database; lock; deadlock; statement of SQL | transacción; bloqueo; interbloqueo; sentencia |
| record of Kafka; key of an event; consumer group; partition; offset; broker; leader; replica | mensaje; clave del evento; grupo de consumidores; partición; offset; bróker; líder; réplica |
| signing key; sealed (encrypted) | clave de firma; cifrado (never «sellado», which is the ledger's seal) |
| mailbox entry | entrada del buzón |
| to reprocess; replay | reprocesar; relectura |
| hash | hash |
| trace; span; metric; dashboard; alert | traza; span; métrica; tablero; alerta |
| target of an objective; burn rate; on call | meta; ritmo de consumo; de guardia |
| runbook | guía de respuesta |
| rollback | rollback («reversión» is the entry's) |
| backlog; outage | acumulación; caída |
| data retention | conservación de los datos |
| stack; local stack; stack under test | pila; pila local; pila de pruebas |
| cluster; chart of Helm; chart of figures | clúster; chart; gráfica |
| deployment; rehearsal; load test; chaos | despliegue; ensayo; prueba de carga; caos |
| hot accounts and spread accounts (of a load test) | cuentas de alta concurrencia y cuentas repartidas |
| coverage; threshold | cobertura; umbral |
| demo data; synthetic | datos de demostración; sintéticos |
| front page | portada |
| the money core; the money path | el núcleo del dinero; el camino del dinero |
| at least once; exactly once | al menos una vez; exactamente una vez |
| branch; issue; pull request | rama; issue; pull request |
| the API; the worker; the panel; the simulator | la API; el worker; el panel; el simulador |
| a card of the panel | recuadro («tarjeta» would be read as a payment card) |
| parent group; parent account | cuenta agrupadora superior; cuenta superior |
| the kind of an account, group or posting | tipo, agrupadora o auxiliar |
| pricing; a pricing exception; the organization's default | tarifas; excepción de tarifas; valor general de la organización |
| breakdown; concept; net | desglose; concepto; neto |
| payout bank; payouts in transit | banco de dispersiones; dispersiones en tránsito |
| end-to-end identifier; merchant code; external reference; rail reference | identificador de extremo a extremo; código de comercio; referencia externa; referencia del riel |
| control sum; status query; the acknowledgement of a file | suma de control; consulta de estado; acuse de recibo |
| a client of the bank; business date; the bank's close | cliente del banco; fecha del día hábil; cierre del banco |
| signing secret; to rotate; masked | secreto de firma; rotar; enmascarado |
| read model; event log; materialized balance; the generation of a projection | modelo de lectura; registro de eventos; saldo materializado; generación |
| omitted, phantom, altered amount, repeated file (what the simulator puts in a file) | omitida, fantasma, monto alterado, archivo repetido |
| holder kind; the holder's document | tipo de titular; documento del titular |
| primary key; foreign key; column; schema of the database | clave primaria; clave foránea; columna; esquema |
| a planted (injected) difference or fault | una diferencia o una falla puesta a propósito |
| a top-up of a wallet; charges given back with a return | recarga; cargos devueltos |
| a security deposit (of a rental) | depósito de garantía («consignación» is the bank's) |
| income tax | renta (its withholding: «retención en la fuente por renta») |
| back office | área de operaciones |
| engine (the product) | motor |
| outside traffic; test traffic | tráfico externo; tráfico de prueba |
| the CI; a job, a run and a workflow of the CI; its runner | el CI; trabajo, ejecución y flujo del CI; runner |
| a job of Kubernetes, the migration job | trabajo de Kubernetes, trabajo de migración («trabajo de fondo» is the worker's) |
| a run (of the tests, a command, the load, an experiment) | corrida |
| to push; push protection; a commit, a fast-forward (of git) | subir; protección de push; commit, fast-forward |
| to commit a transaction or an offset | confirmar, confirmación («commit» is git's) |
| check (of make lint, of the CI); mechanical check; health check, healthy | comprobación («verificación» is the seals'); comprobación mecánica; comprobación de salud, sano |
| a bite, to bite (a defence lowered on purpose to show that a check fails) | mordida, morder |
| smoke test; property test; seed; edge case; set of tests | prueba de humo; prueba de propiedades; semilla; caso límite; conjunto de pruebas |
| build (of the code); build (of an image); target (of make) | compilación; construcción; target |
| tag (of an image, of git, of AWS); label | tag; etiqueta |
| registry (of images); digest (of an image) | registry («registro» is a log); digest («huella» is a request's) |
| pinned (an image, a version); pinned (a virtual thread) | fijada; anclado |
| collector (of the telemetry); garbage collector | colector; recolector de basura |
| instrument; gauge; counter; timer; histogram; bucket | instrumento; medidor; contador; temporizador; histograma; bucket |
| signal; series; recording rule, recorded series; to record a span | señal; serie; regla de grabación, serie grabada; grabar un span |
| sampling; tail sampling; exemplar; timestamp | muestreo; muestreo de cola; exemplar; marca de tiempo |
| severity (of an alert, of a log record) | gravedad (its values, such as `critical`, stay in English) |
| a log line | línea del registro |
| an alert fires, resolves; to page whoever is on call; to quiet an alert | se dispara, se resuelve; despertar a quien está de guardia; acallar («silencio» is Alertmanager's) |
| the line of a burn rate | umbral |
| an objective judges; ratio | juzga; proporción |
| the switch to the new version; the analysis before, the analysis after; a version holds; takes over | paso a la versión nueva; análisis previo, análisis posterior; queda en firme; toma el relevo |
| rolling (a change of version); upgrade, release (of Helm) | forma gradual; actualización, release |
| a release of the product | versión publicada («liberación» is a hold's) |
| workload; probe, readiness probe; disruption budget | carga de trabajo; sonda, sonda de preparación; presupuesto de interrupciones |
| entrance (of the cluster), way out; load balancer; peer (of a network policy) | entrada, salida; balanceador de carga; par |
| operator (of Kubernetes); whoever runs the product | operador de Kubernetes; quien opera el producto («operador» alone is the role) |
| an AWS account; managed (a database, Kafka); standby | cuenta de AWS; administrado; de respaldo |
| costed (the cloud environment) | con su costo estimado |
| to draw (a secret, the chart's manifests); to drain (a node); to freeze (a process) | generar; vaciar; congelar |
| timeout; pool of connections | tiempo límite; pool de conexiones |
| an orderly stop; killed outright; the stop of an outbox lane, to clear it | detención ordenada; matar de golpe; detención, levantar la detención |
| delivery (of an event, a webhook, a message); to expire (a message, a session) | entrega; vencer |
| polling, to poll (the outbox) | sondeo, sondear |
| replay (of a stored answer, of a message) | repetición («relectura» is a topic's) |
| envelope (of an event); producer; in-sync replica; rebalance | sobre; productor; réplica sincronizada; rebalanceo |
| the publisher of the tests (in Kafka's place) | emisor («publicador» is the relay) |
| invariant | invariante, feminine: «la invariante» |
| an evaluation claims its organization | toma |
| batch (of deltas, of keys) | tanda («lote» is the payouts') |
| to match, matching (in reconciliation); element; direction | emparejar, emparejamiento; elemento; sentido |
| cut (of a settlement file); photo (of a reconciled file) | corte, like a batch's; foto |
| a payout settled by the bank; late payouts | pagada por el banco («liquidación» is the rail's); dispersiones demoradas («tardía» is a type of difference) |
| to place a hold; starter chart (of accounts) | crear una reserva; plan de cuentas inicial |
| step; spike; sustained load; burst | escalón; pico; carga sostenida; ráfaga |
| measures (of the load, of the chaos); flight recording; native memory tracking | mediciones; grabación de vuelo; seguimiento de la memoria nativa |
| to register, registration (a person); to remove a member | registrarse, creación de la cuenta de usuario; quitar |
| endpoint; management endpoint; the API's edge | endpoint; endpoint de gestión; perímetro de la API |
| threat model; asset (that it protects); boundary; security control; second line of defence | modelo de amenazas; bien protegido; frontera; control de seguridad; segunda barrera |
| scan, passive scan; finding | escaneo, escaneo pasivo; hallazgo |
| owner (of the database's objects); rights, grants | dueño («propietario» is the role); privilegios, privilegios otorgados |
| bearer token; query string; origin | token de portador; cadena de consulta; origen |
| inventory of components; attestation; checksum; lockfile | inventario de componentes; atestación; suma de comprobación; lockfile |
| backup; restore | copia de seguridad; restauración |
| string, integer, object, array (the type of a field) | cadena, entero, objeto, arreglo |
| the Bre-B seal (a brand mark) | distintivo de Bre-B («sello» is the ledger's) |
| roadmap; laptop; library; breaking change | hoja de ruta; portátil; librería; cambio que rompe la compatibilidad |
| a walk through the panel | un paseo por el panel |
| namespace; hook; port-forward; heap; kernel; sandbox; shell; benchmark | namespace; hook; port-forward; heap; kernel; sandbox; shell; benchmark |
| what a tool shows or writes: Grafana's dashboards, GitHub's buttons, the lines of oasdiff | as the tool shows it, in English |
