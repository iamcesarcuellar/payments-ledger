# The cloud

[Español](../es/operations/cloud.md)

[deploy/terraform/environments/aws](../../deploy/terraform/environments/aws) describes, as Terraform code, an environment for
the product in AWS; this page explains it to whoever evaluates it or would deploy it. The code is validated, tested
with a simulated provider and reviewed for security at every change, and
its cost is [estimated](cloud-cost.md) with AWS's public list prices of one day.

**It has never been applied: no resource was created and no account was used.** Everything below is a design. What the
checks show of it, and what they do not, is said piece by piece.

- [The design in a diagram](#in-a-diagram)
- [What the product asks of a cloud](#what-the-product-asks-of-a-cloud), and who gives it
- [The design](#the-design), decision by decision
- [The code](#the-code): its modules, its two sizes, and what the chart receives
- [What is checked](#what-is-checked), and how to run it
- [What is not shown](#what-is-not-shown)
- [The first deployment](cloud-deployment.md), step by step, and [the estimate of its cost](cloud-cost.md)

## In a diagram

Where each part is in the design, and the one way in for whoever uses it; whoever operates the cluster also reaches EKS's
own address, from the addresses allowed (`operators.cidrs`). None of it exists: each box names the module of
[the code](#the-code) that describes it.

<!-- names:
deploy/terraform/modules: aws-cluster, aws-database, aws-entrance, aws-kafka, aws-key, aws-logs, aws-network, aws-registry, aws-secrets, aws-workloads
-->

```mermaid
flowchart TB
  people(["Whoever is allowed, by address"])
  subgraph network ["aws-network"]
    subgraph public ["Public subnets"]
      entrance["aws-entrance<br/>a load balancer, with TLS"]
    end
    subgraph private ["Private subnets"]
      nodes["aws-cluster, aws-workloads<br/>EKS, with the chart and the observability"]
    end
    subgraph data ["Subnets for the data, with no way out"]
      database[("aws-database<br/>PostgreSQL, from RDS")]
      kafka[["aws-kafka<br/>Kafka, from MSK"]]
    end
  end
  registry["aws-registry<br/>the images"]
  secrets["aws-secrets, aws-key<br/>the secrets, and the keys that encrypt"]
  logs["aws-logs<br/>what AWS's services say"]
  people -->|"HTTPS"| entrance
  entrance -->|"TLS again"| nodes
  nodes -->|"TLS"| database
  nodes -->|"TLS, and a user for each service"| kafka
  registry -.-> nodes
  secrets -.-> nodes
  network -.-> logs
```

## What the product asks of a cloud

Taken from `compose.yaml`, the chart and the local environment. The last two columns are what can be known without an
account, and what cannot.

| What it needs | On the laptop | In AWS | Shown without an account | Not shown |
| --- | --- | --- | --- | --- |
| Somewhere to run its services | containers of compose; or a cluster of one node, or of three, with the services as `deploy/terraform/environments/local` sets them | EKS, with two or three nodes, in as many zones; one of each service, or three of the API, the worker and the panel, and one simulator | the nodes are private, encrypted and in every zone; the chart gets everything it asks for, and each size's number of each service | that it starts, how long it takes and how much it bears |
| PostgreSQL | one container of 18.7, or a pod on the local cluster, in the clear and with a superuser | RDS, 18.7, its certificate checked | encrypted, private, over TLS alone, copied; the migrations run with an administrator that is no superuser | that AWS accepts the machine; that the second machine takes over |
| Kafka | one broker of 4.4.0, in the clear, with one replica; or, [on three nodes](cluster.md#three-nodes-on-request), three brokers and three controllers of 4.2, over TLS and with a user, with three replicas | MSK, 4.2, with two or three brokers and as many replicas | encrypted, private, only over TLS and with a user; how many replicas each event has; that the product works with a Kafka like that, and that [it may lose a broker](chaos.md), on the laptop | that the product's clients talk to MSK's, and what losing one of its brokers does |
| Its secrets, and the keys that seal | examples of `compose.yaml`, accepted because the environment is `local`, and refused elsewhere; on the local cluster, they and the entrance's keys, which Terraform draws, are in Terraform's state, and on three nodes Strimzi draws Kafka's passwords | Secrets Manager, KMS and the cluster's Secrets: drawn by AWS, the entrance's private key by Terraform, and kept in no state; the environment has its own name, and an example secret stops the start | each one the chart reads is there, encrypted; none is in the code or in a plan; an environment called `local` is refused | that they are written and read, and that changing one works |
| A way in, with TLS | a web server on port 8704, with a certificate of its own, which nobody else trusts | a load balancer with AWS's certificate, in front of the same web server | 443 alone, from whoever is allowed, with the TLS versions written; every connection recorded | that the certificate is issued and a browser arrives |
| A name | `payments-ledger.localhost` | a record in a zone of the account's | the record points to the load balancer | that the name is somebody's |
| Its images | Docker's, loaded into the node | ECR, the account's registry | tags written once, scanned and encrypted; the product's images by their digest | copying them: none has been published yet |
| Who reaches whom | on the local cluster, the chart's network policies, which kind's network plugin enforces: the database's and Kafka's only doors | the same network policies, which EKS's network plugin is set to enforce; and, in front of the database and Kafka, the network itself: private subnets and security groups | the plugin is set to enforce them; the database and Kafka are reached from the cluster alone | that the plugin enforces them |
| Something to watch it with | the observability container, on demand | the same one, always, inside the cluster; CloudWatch and a bucket for what AWS's services say | the same module, with the same dashboards and rules; every log encrypted, with an end | how much it holds with real traffic |
| Copies | none: a volume of Docker's | the database's, every night and every five minutes | they are on, encrypted, for the days written; in production they outlive the database | restoring one, and how long that takes |
| Where Terraform keeps its state | a file in the build folder | a bucket of the account's, with a lock | the code declares it, and has no way to put a secret in it | the bucket |
| Changing its version | blue-green on the local cluster, judged by the objectives' indicators; `make cluster-change` follows it and undoes it | the same, with the same chart and the same controller, by an apply and [the commands of a change](cloud-deployment.md#changing-it-afterwards) | the chart draws the same Rollouts and analyses, with the cloud's Prometheus and images | a change of version there |
| Deleting it | the local cluster, by `make cluster-down` | `tf destroy`; in production, not by mistake ([undoing it](cloud-deployment.md#undoing-it)) | in production, the cluster, the database and the load balancer are protected from deletion, and the database leaves a last copy | deleting it |
| What it costs | nothing | [an estimate](cloud-cost.md) | what each size's plan would cost, by AWS's public prices | a bill: nobody has been billed |

What is the same on the local cluster and in AWS has been proven on the first: the chart, with its workloads, probes,
limits, security contexts, disruption budgets and network policies; the migrations, as jobs before the services; the
changes of version, blue-green with Argo Rollouts, and what judges them; the dashboards, the rules, the alerts and the
objectives; the entrance's web server and its rules; the simulated rail and bank; and the versions pinned, Kubernetes
1.37 and PostgreSQL 18.7.

## The design

| What | Decided | Why |
| --- | --- | --- |
| The shape | the same chart on EKS, with PostgreSQL from RDS and Kafka from MSK | [ADR 240](../adr/0240-in-the-cloud-the-same-chart-on-managed-services.md) |
| The region | Ohio, `us-east-2`: the nearest to Colombia by the times looked up, at the lowest price | [ADR 241](../adr/0241-the-region-is-ohio.md) |
| The network | in each zone a public subnet, a private one for the nodes and one for the data, which has no way out; one way in | [ADR 242](../adr/0242-a-network-with-one-way-in.md) |
| PostgreSQL | 18.7, the laptop's own version | [ADR 243](../adr/0243-postgresql-from-rds.md) |
| Kafka | 4.2, the newest MSK offers; the laptop runs 4.4.0 | [ADR 244](../adr/0244-kafka-from-msk-at-an-older-version.md) |
| The secrets and the keys | drawn by AWS, but for the entrance's private key, which Terraform's provider of keys draws; kept by Secrets Manager, written into the cluster by Terraform without passing through its state | [ADR 245](../adr/0245-the-secrets-stay-out-of-the-code-and-the-state.md) |
| The images | copied to the account's registry; the product's, by their digest | [ADR 246](../adr/0246-the-images-come-from-the-accounts-registry.md) |
| The way in | a network load balancer with AWS's certificate, and TLS again as far as the nodes | [ADR 247](../adr/0247-the-way-in-is-a-network-load-balancer.md) |
| The observability | the repository's own, inside the cluster | [ADR 248](../adr/0248-the-observability-in-the-cloud-is-the-same.md) |
| Terraform's state | in a bucket made by hand, locked while somebody applies | [ADR 249](../adr/0249-the-clouds-state-in-a-bucket-of-the-account.md) |
| The copies | 35 days in production; the goals of a recovery are goals, never measured | [ADR 250](../adr/0250-the-copies-and-the-goals-of-a-recovery.md) |
| The sizes | two, one for a demonstration and one for production, told apart by their values | [ADR 251](../adr/0251-two-sizes-by-their-values-alone.md) |
| The identities | none for the product's pods; the least for the rest | [ADR 252](../adr/0252-each-identity-may-do-the-least-it-needs.md) |
| The tests | with a simulated provider, and rules over the whole plan | [ADR 253](../adr/0253-the-cloud-is-tested-without-an-account.md) |
| The cost | what the plan holds, by the public prices | [ADR 254](../adr/0254-the-cost-from-the-plan-and-public-prices.md) |
| What is left out | what belongs to the account and not to the product | [ADR 255](../adr/0255-what-belongs-to-the-account.md) |

## The code

`environments/aws` puts these modules together, all in [deploy/terraform/modules](../../deploy/terraform/modules):

| Module | What it describes |
| --- | --- |
| `aws-key` | a key that encrypts, which rotates every year and names each thing that may be done with it: one for the data, one for the secrets and one for the logs |
| `aws-logs` | where what AWS's services say goes, encrypted and with an end: CloudWatch's groups, and a closed bucket |
| `aws-network` | the VPC, its subnets, its ways out and the record of every connection |
| `aws-registry` | a repository for each image |
| `aws-secrets` | the secrets, drawn by AWS but for the entrance's private key, which Terraform's provider of keys draws |
| `aws-cluster` | EKS, its nodes, its add-ons and who operates it |
| `aws-database` | RDS |
| `aws-kafka` | MSK and its users |
| `aws-entrance` | the load balancer, its certificate and the name |
| `aws-workloads` | what runs inside the cluster, once there is a release: the namespace, its Secrets, and the local environment's own modules, `product` (which installs the chart), `entrance`, `observability` and `rollouts` |

**The variables** have no defaults: whatever costs money is written in the file of its size,
[small.tfvars](../../deploy/terraform/environments/aws/examples/small.tfvars) or
[production.tfvars](../../deploy/terraform/environments/aws/examples/production.tfvars).
[ADR 251](../adr/0251-two-sizes-by-their-values-alone.md) puts the two side by side. Every resource of AWS carries the
tags `Product` and `Environment`.

**What the chart receives** is the output `chart_values`: the images by their digests, the database's address with the
authority that signs its certificate, Kafka's brokers with the user of each service, the sealing keys in use, the
references to the Secrets, where the telemetry goes, the blue-green form and the peers of the network policies. The
output `chart_objects` names the Secret and the ConfigMap the chart finds ready. A test draws the chart with both, and
fails if it asks for something they do not give.

The other outputs are for whoever deploys: where the panel is (`url`), the load balancer's own name (`load_balancer`),
the cluster's name (`cluster`), where each image goes (`repositories`), and Kafka's brokers (`kafka_brokers`).

## What is checked

None of this needs an account or a credential. Once Terraform and its providers are downloaded, only
`make cloud-prices` and the OpenTofu validation of `make lint` download something more.

The commands are in [their group](../commands.md#check-the-cloud-environment), and
[static analysis](../testing.md#static-analysis) says what `make lint` checks of the cloud environment and its cost at
every change.

`make cloud-test` says how many tests each file of tests has when all of them pass, and names each run that does not
(`the_database_is_encrypted`, `a_database_without_copies_is_refused`). Then come the rules over each size's plan, the
last over all of it and the others over its resources of AWS:

- every resource of AWS that takes tags says its product and its environment;
- no permission has a wildcard;
- nothing is reached but as it is written;
- nothing but the way in and the way out has a public address;
- everything that is kept is encrypted;
- no secret is in the plan.

**That no account is used** is checked, too. The tests run in a container with no network, where Terraform gets no
variable of whoever runs it. In every file the repository runs (its code, its commands and the CI's workflows), a search
fails at the name of a credential's variable, a profile, a cloud's own program or a secret. Only documents may name
them, as [the one of the first deployment](cloud-deployment.md) does.

## What is not shown

A plan says what the code asks AWS for, not that AWS gives it or that it works:

- **That it starts.** Nothing of it has run: how long it takes to create, how much it bears and what AWS refuses are
  unknown. Three things nobody has confirmed: that `db.t4g.small` runs PostgreSQL 18, MSK's version `4.2.x.kraft`, and
  the versions of EKS's add-ons, which are AWS's choice.
- **A managed Kafka.** The product has worked with a Kafka of MSK's version, over TLS and with a user for each service,
  on [the local cluster's three nodes](cluster.md#three-nodes-on-request); never with MSK's.
- **What happens when something fails there.** The production size is spread across three zones by design, and nobody
  has exercised it: no zone has failed, and neither MSK nor RDS has lost anything. [The chaos experiments](chaos.md) and
  [the database's way back to a copy](restore.md) were made on a laptop, with containers in the place of machines.
- **The network policies**, which EKS's network plugin is set to enforce. The ones proven are the same, on the local cluster,
  by another plugin.

And these are limits of the design itself:

- Inside the network, from the entrance to the panel and the API, the requests travel over plain HTTP, as on the local
  cluster.
- The simulated rail and bank are in both sizes, because there are no others. Their own API asks nobody who they are, and
  whoever can open the panel reaches it: the addresses in `clients` are what keeps the rest out.
- There is no web firewall in front, and the environment has no detector of threats: those are the account's
  ([ADR 255](../adr/0255-what-belongs-to-the-account.md)).
- The observability's history lasts as long as its pod, and its alerts reach nobody until somebody names a receiver.
- A secret that changes reaches the services when they restart, which is done by hand; and so is changing the nodes for
  others with a newer system.
- The copies are in the same region. No other region stands by ([the roadmap](../roadmap.md)).
- What AWS's own policies allow is AWS's to say: they have wildcards that the product's have not.
