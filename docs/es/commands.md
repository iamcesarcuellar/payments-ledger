# Comandos

[English](../commands.md) <!-- source: sha256 b76ee167c6efb312 -->

Todos los comandos que lista `make help`, agrupados según lo que quieres hacer, cada uno con sus palabras. Para quien
trabaja en el repositorio o lo corre en un portátil.

`make help` es la fuente: `make reference` copia aquí sus palabras, y `make lint` falla cuando un comando de
`make help` falta en esta página o aparece dos veces, o cuando un documento nombra un comando que no existe
([ADR 278](adr/0278-lists-that-come-from-the-code.md)). Cada grupo enlaza al documento que explica su área. Los
parámetros de un comando van después de él, como en `make reprocess-failed CONSUMER=webhooks`.

## Córrelo en esta máquina

La pila local, sus datos de demostración y qué abrir: [la pila local](local-stack.md).

| Comando | Qué hace |
| --- | --- |
| `make help` | List the available targets |
| `make up` | Build the images, start the stack and wait until every service is healthy |
| `make down` | Stop and remove every container of the project (data volumes are kept) |
| `make clean` | Remove the project's containers, volumes and built images (shared base images stay) |
| `make demo` | Start the stack and load the synthetic demo data, safe to repeat (ON=cluster: into the local cluster, which must be up) |
| `make logs` | Follow the logs of every running service (ON=cluster: of the pods of the product's namespace in the local cluster) |
| `make ps` | Show the project's containers (ON=cluster: the pods of the product's namespace in the local cluster) |

## Obsérvalo

Grafana con los tableros y las alertas del producto, en la misma máquina:
[observabilidad](operations/observability.md).

| Comando | Qué hace |
| --- | --- |
| `make obs-up` | Start the observability container and its Alertmanager (Grafana on http://127.0.0.1:8703) and export telemetry to them |
| `make obs-down` | Stop the observability container and its Alertmanager, keep their data, and switch telemetry export off |

## Opéralo

Los eventos, los sellos y las invariantes, en la pila local o en el clúster local: [los eventos](events/README.md),
[las invariantes](invariants.md) y [las guías de respuesta](operations/alerts.md).

| Comando | Qué hace |
| --- | --- |
| `make events` | Show the consumers of events, the movements projection and the drills (in every worker) |
| `make projection-rebuild` | Rebuild the movements projection from the start of its topic (ON=cluster: where its worker has one replica) |
| `make projection-fingerprint` | The movements projection's fingerprint (BEFORE=<ISO instant> for entries recorded before it) |
| `make reprocess-failed` | Apply once what a consumer's failed topic holds (CONSUMER=movements-projection, webhooks or reconciliation-movements) |
| `make drill-on` | Make a consumer refuse events on purpose, on the local stack and the local cluster only (CONSUMER=..., ORGANIZATION=<id> to narrow it) |
| `make drill-off` | Switch a consumer's drill off (CONSUMER=...) |
| `make seals` | What waits for a seal over the whole ledger |
| `make seals-verify` | Recompute every chain of seals (ORGANIZATION=<id> for one) and end with an error if anything does not match |
| `make invariants` | Evaluate the invariants of every organization now (ORGANIZATION=<id> for one) and end with an error if a rule fails or an organization could not be evaluated |

## Pruébalo

Qué cubre cada conjunto y qué puede afirmar: [pruebas](testing.md).

| Comando | Qué hace |
| --- | --- |
| `make test` | Run every set of tests against a test database created afresh, and print the run's summary |
| `make test-unit` | Run the tests that need no database (no test database is started) |
| `make test-guarantees` | Try to break each guarantee of the database by SQL, one at a time, on the test database |
| `make test-properties` | Check the rules of the money for generated cases (SEED=<n> repeats a run) |
| `make test-concurrency` | Release many operations at once on the same wallets, holds, batches and seals, in rounds |
| `make test-edge-cases` | Run the backend's edge cases, one test per case |
| `make test-security` | Run the tests of the security controls, each of which fails if its control is taken away |
| `make test-soak` | The long run, apart from make test: every set with more cases, threads and rounds |
| `make test-stack` | Start the full stack under test (its own database, Kafka and volume), run its tests, kill pieces of it under load, and remove it |
| `make test-contracts` | Compare the OpenAPI document and the events' schemas with main's (CONTRACTS_BASE=<commit> for another base) |
| `make test-previous` | Run the previous version's smoke tests against this version's schema (PREVIOUS=<commit>, origin/main by default) |
| `make test-iso20022` | Validate the rail's messages and the bank's files against the official ISO 20022 schemas a person downloaded (ISO20022_SCHEMAS=<folder>) |
| `make test-alert-rules` | Check the observability settings without a stack: the collector's, Prometheus's rules, the alerts' tests with made-up series, Alertmanager's, Loki's and Tempo's |
| `make test-dashboards` | Start a stack under test, load the demo data, and check every dashboard against it: titles, units, names that exist and data |
| `make test-alerts` | Rehearse the alerts on a stack under test: provoke each fault under load; each alert must fire, reach the local test receiver and resolve |
| `make test-web` | Run the panel's unit tests, then its paths, edge cases and mechanical check in a browser against the stack under test, and the documents' pictures |
| `make test-web-unit` | Run the panel's unit tests and their coverage only (no stack) |
| `make test-scan` | Scan the stack under test passively with ZAP, as make test-web does after its browser, then check its logs |
| `make test-documents` | Draw every diagram of the documents in the browser, and measure the texts of their drawings and charts, as make test-web does (no stack) |
| `make typecheck` | Type-check the panel, its tests and its configuration, in the panel's tools' container |

## Comprueba un cambio antes de que llegue a main

Las mismas comprobaciones que corre el CI: [análisis estático, cobertura y el CI](testing.md#análisis-estático).

| Comando | Qué hace |
| --- | --- |
| `make lint` | Run every static check: Java's compiler and Error Prone, the formats, the panel's types and linter, the Dockerfiles, the compose file, the workflows, the links, the OpenAPI document and its Spanish, the documents' figures and diagrams, the social preview, the front page,the captures, the documents' lists that come from the code, the API reference, the decision records, the two languages, the spelling, the version, the chart, the Terraform and the cloud environment's tests (LINT_ONLY=<check>,... for some) |
| `make format` | Write the format of the Java sources (palantir-java-format) and of the panel (Prettier) |
| `make chart` | Check the chart without a cluster: its shape, its values against its schema, every manifest but Argo Rollouts' against Kubernetes' schemas, its own tests and a review of security |
| `make coverage` | Measure the coverage of every backend test and of the panel's unit tests, write it into docs/testing.md and the README, and fail when the money core is below its threshold |
| `make audit` | Look for known vulnerabilities in the dependencies and the images, binding licenses, packages shipped without their line in NOTICE, and secrets in the history and the files (AUDIT_ONLY=<check>,... for some) |
| `make sbom` | Write the inventory of components (CycloneDX) of each image and of the repository into target/sbom |

## Escribe lo que muestran los documentos

Las partes generadas de los documentos: cada una la escribe su comando, y la comprueban `make lint` o las pruebas.

| Comando | Qué hace |
| --- | --- |
| `make reference` | Write the documents' lists that come from the code: the environment variables, the background jobs, the permissions, the problem types, and the commands' words from make help; and lead the Spanish documents' links to the Spanish of what they show |
| `make diagrams` | Write the documents' diagrams that come from the code: the pieces deployed, the modules, the topics, and the states of a payment and of a payout |
| `make social-preview` | Write the social preview, docs/social-preview.png: the picture a link to the repository shows, which GitHub takes by hand in the repository's settings |
| `make figures` | Write the documents' figures and charts from the data kept of the measures (KEEP="<set> <folder of target>..." keeps a run's first, as the set load, before, profile, benchmarks, chaos or restore) |
| `make guarantees-doc` | Write docs/guarantees.md and its Spanish from the inventory of the test database's guarantees |
| `make openapi` | Write docs/api/openapi.json from what the API serves (an API and a database of their own, removed at the end) |
| `make examples` | Record an example of each operation of the API against the stack under test with the demo data, into docs/api/examples (the stack is removed at the end) |
| `make api-reference` | Write the API reference's pages from the OpenAPI document and its recorded examples, in English and in Spanish, and the document in Spanish |
| `make spelling` | Write the English in American spelling, with one name for each thing, as deploy/docs/spelling.txt lists the words |
| `make version` | Write the product's version in every place that carries it, the API's document included (VERSION=<major.minor.patch>) |
| `make fingerprint` | Write in Spanish documents the fingerprint of their English as it is now, once its change is carried across (DOCUMENTS=docs/es/<document>...) |
| `make captures` | Make the panel's pictures, the front page's GIF and the video, with a script that drives the panel, in each language (CAPTURE_LANGUAGE="en es", CAPTURE_THEMES=light,dark) |
| `make capture` | Make one of them alone: SCENE=dashboard, payment, t-accounts, settlement, reconciliation, difference, health, simulator, payment-arrives (the GIF) or tour (the video) |

## Mídelo

La carga, los benchmarks y la máquina en la que corrieron: [rendimiento](performance/README.md).

| Comando | Qué hace |
| --- | --- |
| `make load` | Run every scenario of the load from nothing to nothing: sustained, spike, hot and spread accounts, and steps until an objective breaks |
| `make load-up` | Bring up the stack the load runs against, from this machine's sources, and leave it up (LOAD_TELEMETRY=off without telemetry, LOAD_PROFILE=on with flight recordings) |
| `make load-run` | Run one scenario of the load on the stack that is up, or bring it up (SCENARIO=sustained\|spike\|accounts\|steps) |
| `make load-down` | Remove the stack of the load, with its data (what it measured stays in target/load) |
| `make load-profile` | Say where the API's processor time goes at a step of the load, and the time of the consumer that writes the movements, from flight recordings, from nothing to nothing (PROFILE_RATE=<requests a second>, 600 by default) |
| `make benchmarks` | Measure with JMH what the money path does inside the process, each figure with its error (BENCHMARKS=<regex> for some of them) |
| `make machine` | The sheet of this machine, as each run of the load or of the chaos keeps it |

## Córrelo en un clúster local

El clúster que Terraform crea en esta máquina, y sus cambios de versión: [el clúster local](operations/cluster.md)
y [cambios de versión](operations/versions.md).

| Comando | Qué hace |
| --- | --- |
| `make cluster-tools` | Download kind, kubectl, Terraform and the charts of Argo Rollouts and of Strimzi into LOCALBIN, each at its pinned version and checked against its published checksum |
| `make cluster-up` | Bring up the local cluster with Terraform from this machine's images (make up builds them), and wait for every workload (CLUSTER_OBSERVABILITY=on with the observability inside it, CLUSTER_BLUE_GREEN=on in the blue-green form of the changes of version, CLUSTER_ANALYSIS=rehearsal with its analyses' short windows, CLUSTER_CPUS=<n> with a node of n processors, CLUSTER_NODES=3 with three nodes and a Kafka of three brokers) |
| `make cluster-down` | Destroy the local cluster with Terraform, its data with it, and check that nothing of it is left |
| `make cluster-change` | Change the local cluster to this machine's images, blue-green: the new version analyzed before and after it takes the traffic, which goes back by itself if an indicator breaks |
| `make cluster-versions` | Say which version the local cluster serves, which one waits, and what each analysis of the API said |
| `make test-cluster` | Rehearse the deployment on a local cluster from nothing: build, create, load, apply, check, kill pieces, destroy (CLUSTER_OBSERVABILITY=on and CLUSTER_CPUS=4, as the CI runs it) |
| `make test-versions` | Rehearse the changes of version on a local cluster from nothing, under load: to a good version, to one broken from birth, to one that breaks once it serves (VERSIONS_CASE=a\|b\|c for one case on the cluster that is up, VERSIONS_BITE=no-before\|no-after\|always-true\|migration to show a check bites, VERSIONS_HALFWAY=migration\|controller\|image for a change that cannot go on) |

## Rómpelo a propósito

Los experimentos de caos y la restauración de la base de datos: [caos](operations/chaos.md) y
[restauración](operations/restore.md).

| Comando | Qué hace |
| --- | --- |
| `make chaos` | Run every chaos experiment from nothing to nothing, with three nodes and a Kafka of three brokers, and both bites |
| `make chaos-up` | Bring up the cluster the chaos experiments need: three nodes, a Kafka of three brokers, the form of the changes of version |
| `make chaos-run` | Run one chaos experiment on the cluster that is up (EXPERIMENT=leader\|brokers\|relay\|consumer\|database\|drain) |
| `make chaos-bite` | Lower one of the things that keep an event confirmed, and show the experiment that notices (BITE=replicas\|acks; acks leaves the cluster's data broken) |
| `make chaos-down` | Destroy the cluster of the chaos experiments |
| `make chaos-restore` | Take the load's database back to a copy of it, with Kafka where it was, and see what notices and what puts it right (its data is then only good for make load-down) |

## Comprueba el entorno de la nube

Su código se prueba y queda con su costo estimado, y nunca se aplica en una cuenta de AWS:
[el entorno de la nube](operations/cloud.md).

| Comando | Qué hace |
| --- | --- |
| `make cloud-test` | Test the cloud environment without an account: every module and the whole, with a simulated provider and each size's values, and the rules its plan keeps |
| `make cloud-bites` | Take away what protects the cloud environment, one thing at a time on a copy of its code, and check that the test that guards it fails |
| `make cloud-cost` | Calculate what each size of the cloud environment would cost, from its plan and the saved public prices, and write it into docs/operations/cloud-cost.md and its Spanish |
| `make cloud-prices` | Take the public prices of AWS again (their lists ask for no account), for make cloud-cost |

## Guarda las imágenes del CI

El CI guarda las imágenes fijadas de una ejecución a otra: [el CI](testing.md#el-ci).

| Comando | Qué hace |
| --- | --- |
| `make ci-images-load` | Load the pinned images written into IMAGES_CACHE=<folder>, but those IMAGES_LEAVE_OUT=<name>,... names |
| `make ci-images-save` | Write each pinned image that is present into IMAGES_CACHE=<folder>, for the CI to keep (IMAGES_LEAVE_OUT too) |
