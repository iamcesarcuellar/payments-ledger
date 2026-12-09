# The local cluster

[Español](../es/operations/cluster.md)

How to run the product on Kubernetes on a laptop, for whoever wants to see it deployed as it would be on a cluster.

The product runs on a Kubernetes cluster of one node on this machine's Docker, or of three (below), made with kind
([ADR 195](../adr/0195-a-local-cluster-on-kind-with-one-node.md)) and described in Terraform from end to end
([ADR 197](../adr/0197-the-local-environment-described-in-terraform.md)): the cluster, the images built here loaded
into it, one PostgreSQL and one Kafka of the environment's own, the Secrets with the local stack's example values, an
entrance over HTTPS, and the product from its [chart](chart.md). Everything lives inside the cluster and goes with it.
It is a local environment: one machine, synthetic data, nothing of a cloud.

## What it needs

- Docker and `make`, as the development stack does, with `curl`, `sha256sum` and `unzip`, which download the tools.
- Docker able to give the cluster's node its memory limit, 12 GB, and the disk of its footprint (below).
- The development stack down (`make down`): one stack at a time. `make cluster-up` refuses while it runs, and the
  development stack should not be started while the cluster is up.
- The product's images, as `make up` builds them: `make up` then `make down` (the images stay), or
  `docker compose build api worker simulator web`.
- Port 8704 free on 127.0.0.1.

## Step by step

1. `make cluster-up`. The first time, `make cluster-tools` downloads kind, kubectl, Terraform and the charts of Argo
   Rollouts and of Strimzi into `bin/`, each at its pinned version and checked against the checksum its project publishes
   ([ADR 196](../adr/0196-the-clusters-tools-downloaded-pinned-and-checked.md)); nothing is installed in the system and
   nothing written into the home folder. Then Terraform creates the cluster on a Docker network of its own, loads the
   images into its node ([ADR 200](../adr/0200-the-clusters-images-are-loaded-never-pulled.md)), creates the namespace,
   PostgreSQL, Kafka, the Secrets and the entrance, and installs the chart, whose migration jobs run before any service.
   Every workload is waited for by its probes, and the first pod that cannot start stops the command, named, with why
   ([ADR 203](../adr/0203-the-clusters-commands-and-the-deployment-rehearsal.md)). It ends with the addresses, the
   synthetic account and the time it took.
2. `make demo ON=cluster` loads the synthetic demo data, the people by SQL in the database's pod and the rest through
   the entrance; it is safe to repeat.
3. Open <https://payments-ledger.localhost:8704> and sign in as `demo@example.com`, password `password`. The
   certificate is signed by an authority of the environment's own: the browser warns once, unless the authority's
   certificate, `target/cluster/authority.crt`, is trusted
   ([ADR 201](../adr/0201-an-https-entrance-of-the-environments-own.md)). What opens is the same panel as on the
   development stack, with the same demo data, over HTTPS: the Simulator section, the API
   (<https://payments-ledger.localhost:8704/api/v1>) and its OpenAPI document (`/api/v1/openapi`) are on the same
   address. For curl: `export CURL_CA_BUNDLE=target/cluster/authority.crt`, from the repository's folder.
4. The operations of the development stack take `ON=cluster`: `make invariants`, `make events`, `make seals`,
   `make seals-verify`, `make projection-fingerprint`, `make reprocess-failed`, `make drill-on` and `make drill-off`
   run in the cluster's own pods, each naming the pod and the version it runs in; `make logs ON=cluster` follows the
   logs of the pods of the product's namespace, and `make ps ON=cluster` lists them. `make projection-rebuild ON=cluster` runs only where the movements
   projection's worker has one replica, and says how to scale it to one and back; in the blue-green form it refuses
   while a change of version is under way ([versions](versions.md)).
5. kubectl, as the end of `make cluster-up` prints it:
   `bin/kubectl-v1.37.0 --kubeconfig target/cluster/kubeconfig --context kind-payments-ledger --namespace payments-ledger get pods`.
6. A change to the product: build its images again (`make up`, then `make down`) and run `make cluster-up` again. The
   images are loaded under a new tag, and the chart is upgraded: the migrations run again before the new pods. In the
   blue-green form (below) a version changes only by `make cluster-change`; `make cluster-up` keeps the version that
   serves, the form and, unless `CLUSTER_ANALYSIS` names others, the windows of the analyses.
7. `make cluster-down` destroys everything with Terraform, the cluster last and its data with it, then checks that
   nothing of it is left: no container, network, volume or kubeconfig context. It is harmless when nothing is up.

`make test-cluster` does all of it from nothing to nothing, with its checks, as the CI does at every change
([testing](../testing.md)).

## Two versions at once

`make cluster-up CLUSTER_BLUE_GREEN=on` brings the cluster up in the blue-green form of the chart, with the
observability inside it, whose Prometheus the analyses read, and Argo Rollouts' controller in a namespace of its own
([ADR 225](../adr/0225-versions-change-blue-green-not-by-percentages.md),
[ADR 226](../adr/0226-argo-rollouts-as-the-controller-of-the-changes.md)). With one node, each service runs one replica
there, so that two versions fit the node during a change. `CLUSTER_ANALYSIS=rehearsal` gives the analyses their short windows,
for a rehearsal; the operating ones are the default. A cluster that is up keeps its form, the version it
serves and, unless `CLUSTER_ANALYSIS` names others, its windows: another form means `make cluster-down` first. [Versions](versions.md) says how a version changes, what
you see, and how to go back.

## Three nodes, on request

`make cluster-up CLUSTER_NODES=3` makes the cluster of three nodes, and its Kafka of three brokers, one on each, which
Strimzi's operator runs ([ADR 262](../adr/0262-three-brokers-and-the-copies-of-an-event.md) to
[265](../adr/0265-the-authority-of-kafkas-certificates.md)). It is what [the chaos experiments](chaos.md) run on, with the
blue-green form (`make chaos-up`), and it is off by default. A cluster that is up keeps the nodes it has.

- **Kafka** is version 4.2 and asks for TLS and for a user and a password of each service, as
  [the cloud environment](cloud.md) describes its Kafka. Each event is on the three brokers, and a write is confirmed when two have it.
- **Where the pods run.** Each node has a broker and a controller of Kafka. What there is one of stays on the first:
  PostgreSQL, the entrance, the observability and the operators. The product's pods spread over the other two.
- **What it needs.** The three nodes may take 20,736 MiB of memory: Docker must have more than that.

## Observability in the cluster

Off by default: the services export no telemetry and no alert is evaluated. `make cluster-up CLUSTER_OBSERVABILITY=on`
(or `CLUSTER_BLUE_GREEN=on`, whose analyses ask its Prometheus), which sets the environment's `observability` variable
(`TF_VAR_observability`), brings up the observability container and its Alertmanager inside the cluster, in a namespace
of their own, `observability`, and turns the services' telemetry on towards its collector (ADR 217). In the default
form, a later `make cluster-up` without it takes both away and turns the telemetry off again; the blue-green form keeps
them.

- **The same as compose's.** The images `compose.yaml` pins for the observability container and for Alertmanager are
  loaded into the node from this machine's Docker, as every other image, and one this machine lacks is pulled first
  ([ADR 200](../adr/0200-the-clusters-images-are-loaded-never-pulled.md)). The container gets compose's environment
  and the files of `deploy/observability` at the paths compose mounts them: the collector's, Prometheus's, Tempo's and
  Loki's settings, the rules and the operating windows, Grafana's data sources and the dashboards. Alertmanager runs
  with compose's command and settings, and sends its notifications to the collector, as on compose.
- **Its data** stay in the pod, in a folder of 2 GiB at most, within each program's own retention, and go with the pod.
  The container takes 2 GiB of memory, as on compose, and Alertmanager 64 MiB.
- **Its own Pod Security.** Its all-in-one image starts its programs as root and writes inside its own folders
  ([ADR 177](../adr/0177-containers-run-without-privileges-on-read-only-file-systems.md)): its namespace enforces the
  `baseline` level and warns of the `restricted` one. The container runs without capabilities and unable to gain
  privileges; Alertmanager keeps to `restricted`, and so does the product's namespace.
- **Terraform waits for both** by their probes before it installs or upgrades the chart.
- **Grafana** is reached through a port-forward, from the repository's folder:
  `bin/kubectl-v1.37.0 --kubeconfig target/cluster/kubeconfig --context kind-payments-ledger --namespace observability port-forward --address 127.0.0.1 service/observability 8703:3000`,
  then <http://127.0.0.1:8703>, the same address as on compose, with the dashboards in the folder Payments ledger.
  `make cluster-up` prints it at its end, and the environment's output `grafana` holds it while the container is up. Prometheus (9090), Tempo
  (3200) and Loki (3100) are on the same Service, for a port-forward of their own.
- **Who reaches whom**, by network policies ([ADR 202](../adr/0202-the-network-policies-are-enforced-and-proven.md)):
  the collector's OTLP port, 4318, admits only the API, the worker and the simulator of the product's namespace, and its
  receiver of notifications, 8088, only Alertmanager; Alertmanager admits only the observability container, on 9093.
  In the blue-green form, Prometheus's port, 9090, admits Argo Rollouts' controller alone, whose analyses read it
  ([ADR 228](../adr/0228-what-the-analyses-measure-and-their-thresholds.md)); the rehearsal of the changes of version
  checks that a pod with no business there does not reach it.
  Each reaches the cluster's DNS and the other, and nothing outside the cluster. The services send their telemetry to
  the collector's pod alone: with telemetry on, the chart requires its collector named as the peer of their policies
  (`networkPolicy.telemetry`, [chart](chart.md)). A port-forward crosses no network policy.

## Its footprint

What the cluster takes of this machine, and until when:

| What | How much | Until |
| --- | --- | --- |
| The node's memory | in the blue-green form, with two versions up at the peak of a change, at most 5.3 GiB of its 12 in the runs of the rehearsal of the changes of version on the development laptop, and 5.7 GiB in the CI's first run ([ADR 225](../adr/0225-versions-change-blue-green-not-by-percentages.md)) | `make cluster-down` |
| Argo Rollouts' controller, in the blue-green form | its image, 135 MB ([ADR 226](../adr/0226-argo-rollouts-as-the-controller-of-the-changes.md)), loaded into the node, and 192 MiB of memory at most; the checks' image, curl | `make cluster-down` |
| The node's volume: the images loaded into it, PostgreSQL's and Kafka's data | a second copy of each image loaded, the observability's 2.8 GB among them when it is on ([ADR 200](../adr/0200-the-clusters-images-are-loaded-never-pulled.md), [ADR 217](../adr/0217-the-observability-inside-the-local-cluster.md)) | `make cluster-down` |
| The node's image, `kindest/node:v1.37.0` | close to a gigabyte ([ADR 195](../adr/0195-a-local-cluster-on-kind-with-one-node.md)) | removed by hand, as any image |
| The tools and Terraform's providers, in `bin/`, with the cloud environment's provider once its checks have downloaded it | | removed by hand |
| Terraform's state and working data, the kubeconfig, the tools' caches and the authority's certificate, in `target/cluster` | | `make cluster-down` removes the state, the kubeconfig and the certificate; the rest is removed by hand |

## If it does not start

- **Containers of the compose project are running**: `make down` first.
- **A pod that cannot start** is named by `make cluster-up`, which stops there:
  - its image is not in the node: run `make cluster-up` again, which loads every image this machine has; an image of
    the product this machine has not built stops `make cluster-up` at its start, named: build it (`make up`,
    `make down`);
  - it does not stay up: its last lines are printed; `make logs ON=cluster` or kubectl's `logs --previous` show more;
  - a Secret, a key or a setting is missing: `kubectl describe pod <pod>` says which;
  - a migration job failed: its last lines are printed. The services keep their previous version; fix the cause and run
    `make cluster-up` again.
- **Port 8704 is taken**: kind cannot publish the entrance and the cluster is not created; free the port, then run
  `make cluster-down` and `make cluster-up`.
- **Not enough memory**: the node's limit is 12 GB; on WSL, Docker's memory is the one WSL gives its machine.
- **An interrupted `make cluster-up`**, or anything a failed run left: `make cluster-down` removes it, also a cluster
  Terraform did not record, and checks that nothing is left. A state that names a cluster that is gone starts again
  empty at the next `make cluster-up`.

## Its values beside compose's

The cluster's values are [deploy/chart/values-local.yaml](../../deploy/chart/values-local.yaml), which the
environment installs with `environment=local` and the images' tag.

| What | Development stack (compose) | Local cluster |
| --- | --- | --- |
| Panel | <http://127.0.0.1:8701> | <https://payments-ledger.localhost:8704> |
| API | <http://127.0.0.1:8700/api/v1> | <https://payments-ledger.localhost:8704/api/v1> |
| Simulator | <http://127.0.0.1:8702/api/v1/transfers> | through the panel, under `/simulator/api/` |
| Telemetry | `make obs-up` (Grafana on port 8703) | off; `make cluster-up CLUSTER_OBSERVABILITY=on` brings up the same observability container inside the cluster (Grafana on port 8703, by a port-forward) |
| The environment | `LEDGER_ENVIRONMENT: local` | `environment=local`, set by the environment's Terraform |
| The secrets | the defaults of `compose.yaml`, the repository's examples | the same values, in the Secret `payments-ledger-local-only` ([ADR 198](../adr/0198-the-local-state-and-the-example-secrets.md)) |
| PostgreSQL | `postgres:5432`, one container, 60 connections | `postgres:5432`, one pod, 150 connections ([ADR 199](../adr/0199-one-postgresql-and-one-kafka-of-the-environments-own.md)) |
| Kafka | `kafka:9092`, one broker | `kafka:9092`, one pod, the same settings |
| The services | one API, one worker, one panel server, the simulator | two of the API, two of the worker that runs the movements projection, one that delivers the webhooks, one for the reconciliation, two of the panel, the simulator |
| Cookies | not `Secure`, over plain HTTP | `Secure`, under the `__Host-` prefix, over HTTPS |
| Proxies the API trusts | Docker's private networks, where the panel's server is | the pods' network: the entrance and the panel's server |
| Who reaches whom | compose's networks | the network policies, enforced ([ADR 202](../adr/0202-the-network-policies-are-enforced-and-proven.md)) |
| Processes | `pids_limit: 512` for each service of the product | the kubelet's `podPidsLimit: 512` for each pod |
| Restarts | `restart: "no"` | the cluster restarts a container that ends; the node itself does not start or restart by itself |
| Images | built by compose | the same, loaded into the node under `local-` and their identifiers, never pulled |
| Data | volumes kept across `make down` | the cluster's volume, gone with `make cluster-down` |
