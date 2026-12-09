# Hoja de estilo del español

[English](../spanish-style.md) <!-- source: sha256 b14caf5b505f2899 -->

Cómo se escribe el español de los documentos, del panel y de sus imágenes, para quien lo escribe o lo cambia. Las
palabras del producto son las del [glosario](glossary.md), que da el español de cada una; el
[ADR 282](adr/0282-every-document-has-its-spanish-pair-and-make-lint-keeps-them-together.md) dice dónde vive el español
y cómo `make lint` lo mantiene junto al inglés.

## A quién le habla

- El español de Colombia, como lo escribe allí alguien de la contabilidad y los pagos, y nunca un calco del inglés: lee
  la frase, entiende qué afirma y dilo en español con la misma fuerza, ni más ni menos. Donde el inglés dice «at least
  once», el español dice «al menos una vez», nunca «exactamente una vez».
- Al lector se le habla de «tú», nunca de «usted» ni de «vos», y no hay modismos regionales.
- Frases cortas y voz activa, como en inglés.
- Las mismas afirmaciones, cifras y límites que el inglés, y el mismo «lo que no es»: nada añadido, nada quitado, y nada
  agrandado ni achicado.

## Palabras

- Cada palabra del [glosario](glossary.md) tiene una palabra en español, siempre la misma, y una palabra en español nunca
  nombra dos cosas. Una palabra que los documentos necesiten y que el glosario no tenga se le agrega primero, en los dos
  idiomas.
- «hold» y «withholding» nunca comparten palabra: «hold» es «reserva», y «retención en la fuente» es solo el impuesto.
- Las imágenes del panel son «imágenes del panel», porque «captura» es lo que toma el dinero de una reserva.
- Una palabra que en inglés nombra varias cosas conserva una sola en español, con el complemento que le da el inglés:
  «trabajo del CI» y «trabajo de fondo», «línea del asiento» y «línea del registro», «corte del lote» y «corte del
  archivo».
- [Palabras del oficio](#palabras-del-oficio) da el español de las palabras que rodean a las del glosario.

## Números, fechas y dinero

- Un número se escribe como lo escribe Colombia, y como lo muestra el panel en español: punto entre los miles y coma
  antes de los decimales, `1.234.567,89`, y `1.234` también con cuatro cifras.
- Un porcentaje lleva un espacio antes de su signo, como en inglés: `19 %`, `35,5 %`.
- Una fecha se escribe completa, `4 de diciembre de 2026`, `4 de diciembre` o `diciembre de 2026`, también en las
  tablas; la forma `2026-12-04` queda solo en el código.
- Una hora se escribe con 24 horas, como en inglés, `15:00` o `01:32:07`, con UTC donde el inglés lo dice.
- El dinero se escribe como lo muestra el panel en español, con el código de la moneda antes del monto: `COP 200.000`,
  `COP 150.000,50`, `USD 12,50`.
- Una unidad conserva su símbolo, después de un espacio: `14 ms`, `2 GB`, `768 MiB`.
- Una versión, un identificador, un puerto y un número dentro del código quedan como están: `4.4.0`, `8704`.

## Mayúsculas y comillas

- Un encabezado, un título, un botón y un menú empiezan con mayúscula y siguen en minúscula, salvo los nombres propios:
  `Cómo se ejecuta`, no `Cómo Se Ejecuta`.
- Los días, los meses y los idiomas van en minúscula: lunes, diciembre, español.
- Las palabras citadas en una frase van entre comillas angulares, «así», y una cita dentro de otra, entre comillas
  dobles, “así”. El código va entre comillas invertidas, nunca entre comillas.

## Lo que no se traduce

- El código y sus comentarios: un bloque de código es el mismo en los dos idiomas.
- Los nombres de comandos, archivos y carpetas, claves, campos, valores, métricas, eventos, tópicos y parámetros de la
  configuración; la ayuda de `make`; los registros; los encabezados de un CSV; y el
  [documento OpenAPI](../api/openapi.json).
- Los nombres de los servicios (`ledger-api`, `ledger-worker`, `rail-simulator`) y de los productos y las herramientas
  (Kafka, PostgreSQL, Grafana).
- El nombre del archivo de un documento: el español de `docs/architecture.md` es `docs/es/architecture.md`. El nombre es
  lo que los empareja.
- La API responde en inglés: el título y el detalle de un problema son valores de su contrato. El panel dice el título
  en el idioma del lector, según el tipo del problema, y muestra tal como llega un tipo que no conoce.

## El estado de un acta de decisión

La línea del estado tiene una sola forma, y cada acta la dice con las mismas palabras:

- `- Estado: aceptada`, o `- Estado: reemplazada por` y las actas que la reemplazan;
- luego, en este orden y cada una después de `; `: `reemplaza`, `modifica` y `modificada por`, cada una con sus actas;
- las actas de cada una, enlazadas, como `[ADR 1](…), [ADR 2](…) y [ADR 3](…)`.

La línea de la fecha es `- Fecha: 26 de noviembre de 2026`. Un decision record es un «acta de decisión», y sus
encabezados son `Contexto`, `Opciones consideradas`, `Decisión` y `Consecuencias`.

## Cómo se mantienen una página y su par

- Debajo del título, una página en inglés enlaza `[Español](…)`, y una en español enlaza `[English](…)` seguido de
  `<!-- source: sha256 … -->`: la huella del inglés que dice.
- Los enlaces de una página en español llevan al español de lo que lo tiene, y al encabezado del mismo lugar; los que van
  al código van adonde van los del inglés.
- Una imagen con palabras tiene su archivo en español: `docs/es/drawings`, `docs/es/performance/charts` y
  `docs/captures/es`.
- Cuando el inglés cambia, lleva el cambio al español, lee los dos y luego corre
  `make fingerprint DOCUMENTS=docs/es/…`. `make lint` falla hasta entonces.

## Palabras del oficio

El español de las palabras que rodean a las del glosario, en los documentos y en el panel.

| Inglés | Español |
| --- | --- |
| merchant; customer; payer; payee | comercio; cliente; pagador; beneficiario |
| member; owner, admin, operator, viewer | miembro; propietario, administrador, operador, observador |
| a person's account; sign in, sign out | cuenta de usuario («cuenta» sola es la del libro mayor); iniciar sesión, cerrar sesión |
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
| a seal's set of entries | conjunto de asientos («lote» es el de las dispersiones) |
| failure; failed | falla; fallido |
| screenshot of the panel | imagen del panel («captura» es la de la reserva) |
| decision record | acta de decisión («registro» es un log) |
| log | registro |
| command | comando |
| snapshot; position; in transit | instantánea; posición; en tránsito |
| tenant | inquilino |
| request; answer; header; body | solicitud; respuesta; encabezado; cuerpo |
| a client of the API, a program | programa cliente («cliente», a secas, es el customer) |
| setting of the configuration | parámetro («ajuste» es el de la conciliación) |
| constraint; trigger | restricción; trigger |
| transaction of the database; lock; deadlock; statement of SQL | transacción; bloqueo; interbloqueo; sentencia |
| record of Kafka; key of an event; consumer group; partition; offset; broker; leader; replica | mensaje; clave del evento; grupo de consumidores; partición; offset; bróker; líder; réplica |
| signing key; sealed (encrypted) | clave de firma; cifrado (nunca «sellado», que es el sello del libro mayor) |
| mailbox entry | entrada del buzón |
| to reprocess; replay | reprocesar; relectura |
| hash | hash |
| trace; span; metric; dashboard; alert | traza; span; métrica; tablero; alerta |
| target of an objective; burn rate; on call | meta; ritmo de consumo; de guardia |
| runbook | guía de respuesta |
| rollback | rollback («reversión» es la del asiento) |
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
| a card of the panel | recuadro («tarjeta» se leería como una tarjeta de pago) |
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
| a security deposit (of a rental) | depósito de garantía («consignación» es la del banco) |
| income tax | renta (su retención: «retención en la fuente por renta») |
| back office | área de operaciones |
| engine (the product) | motor |
| outside traffic; test traffic | tráfico externo; tráfico de prueba |
| the CI; a job, a run and a workflow of the CI; its runner | el CI; trabajo, ejecución y flujo del CI; runner |
| a job of Kubernetes, the migration job | trabajo de Kubernetes, trabajo de migración («trabajo de fondo» es el del worker) |
| a run (of the tests, a command, the load, an experiment) | corrida |
| to push; push protection; a commit, a fast-forward (of git) | subir; protección de push; commit, fast-forward |
| to commit a transaction or an offset | confirmar, confirmación («commit» es el de git) |
| check (of make lint, of the CI); mechanical check; health check, healthy | comprobación («verificación» es la de los sellos); comprobación mecánica; comprobación de salud, sano |
| a bite, to bite (a defence lowered on purpose to show that a check fails) | mordida, morder |
| smoke test; property test; seed; edge case; set of tests | prueba de humo; prueba de propiedades; semilla; caso límite; conjunto de pruebas |
| build (of the code); build (of an image); target (of make) | compilación; construcción; target |
| tag (of an image, of git, of AWS); label | tag; etiqueta |
| registry (of images); digest (of an image) | registry («registro» es un log); digest («huella» es la de una solicitud) |
| pinned (an image, a version); pinned (a virtual thread) | fijada; anclado |
| collector (of the telemetry); garbage collector | colector; recolector de basura |
| instrument; gauge; counter; timer; histogram; bucket | instrumento; medidor; contador; temporizador; histograma; bucket |
| signal; series; recording rule, recorded series; to record a span | señal; serie; regla de grabación, serie grabada; grabar un span |
| sampling; tail sampling; exemplar; timestamp | muestreo; muestreo de cola; exemplar; marca de tiempo |
| severity (of an alert, of a log record) | gravedad (sus valores, como `critical`, quedan en inglés) |
| a log line | línea del registro |
| an alert fires, resolves; to page whoever is on call; to quiet an alert | se dispara, se resuelve; despertar a quien está de guardia; acallar («silencio» es el de Alertmanager) |
| the line of a burn rate | umbral |
| an objective judges; ratio | juzga; proporción |
| the switch to the new version; the analysis before, the analysis after; a version holds; takes over | paso a la versión nueva; análisis previo, análisis posterior; queda en firme; toma el relevo |
| rolling (a change of version); upgrade, release (of Helm) | forma gradual; actualización, release |
| a release of the product | versión publicada («liberación» es la de una reserva) |
| workload; probe, readiness probe; disruption budget | carga de trabajo; sonda, sonda de preparación; presupuesto de interrupciones |
| entrance (of the cluster), way out; load balancer; peer (of a network policy) | entrada, salida; balanceador de carga; par |
| operator (of Kubernetes); whoever runs the product | operador de Kubernetes; quien opera el producto («operador», a secas, es el rol) |
| an AWS account; managed (a database, Kafka); standby | cuenta de AWS; administrado; de respaldo |
| costed (the cloud environment) | con su costo estimado |
| to draw (a secret, the chart's manifests); to drain (a node); to freeze (a process) | generar; vaciar; congelar |
| timeout; pool of connections | tiempo límite; pool de conexiones |
| an orderly stop; killed outright; the stop of an outbox lane, to clear it | detención ordenada; matar de golpe; detención, levantar la detención |
| delivery (of an event, a webhook, a message); to expire (a message, a session) | entrega; vencer |
| polling, to poll (the outbox) | sondeo, sondear |
| replay (of a stored answer, of a message) | repetición («relectura» es la de un tópico) |
| envelope (of an event); producer; in-sync replica; rebalance | sobre; productor; réplica sincronizada; rebalanceo |
| the publisher of the tests (in Kafka's place) | emisor («publicador» es el relay) |
| invariant | invariante, en femenino: «la invariante» |
| an evaluation claims its organization | toma |
| batch (of deltas, of keys) | tanda («lote» es el de las dispersiones) |
| to match, matching (in reconciliation); element; direction | emparejar, emparejamiento; elemento; sentido |
| cut (of a settlement file); photo (of a reconciled file) | corte, como el del lote; foto |
| a payout settled by the bank; late payouts | pagada por el banco («liquidación» es la del riel); dispersiones demoradas («tardía» es un tipo de diferencia) |
| to place a hold; starter chart (of accounts) | crear una reserva; plan de cuentas inicial |
| step; spike; sustained load; burst | escalón; pico; carga sostenida; ráfaga |
| measures (of the load, of the chaos); flight recording; native memory tracking | mediciones; grabación de vuelo; seguimiento de la memoria nativa |
| to register, registration (a person); to remove a member | registrarse, creación de la cuenta de usuario; quitar |
| endpoint; management endpoint; the API's edge | endpoint; endpoint de gestión; perímetro de la API |
| threat model; asset (that it protects); boundary; security control; second line of defence | modelo de amenazas; bien protegido; frontera; control de seguridad; segunda barrera |
| scan, passive scan; finding | escaneo, escaneo pasivo; hallazgo |
| owner (of the database's objects); rights, grants | dueño («propietario» es el rol); privilegios, privilegios otorgados |
| bearer token; query string; origin | token de portador; cadena de consulta; origen |
| inventory of components; attestation; checksum; lockfile | inventario de componentes; atestación; suma de comprobación; lockfile |
| backup; restore | copia de seguridad; restauración |
| string, integer, object, array (the type of a field) | cadena, entero, objeto, arreglo |
| the Bre-B seal (a brand mark) | distintivo de Bre-B («sello» es el del libro mayor) |
| roadmap; laptop; library; breaking change | hoja de ruta; portátil; librería; cambio que rompe la compatibilidad |
| a walk through the panel | un paseo por el panel |
| namespace; hook; port-forward; heap; kernel; sandbox; shell; benchmark | namespace; hook; port-forward; heap; kernel; sandbox; shell; benchmark |
| what a tool shows or writes: Grafana's dashboards, GitHub's buttons, the lines of oasdiff | como lo muestra la herramienta, en inglés |
