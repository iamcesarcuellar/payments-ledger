# The first deployment in the cloud

**Nobody has ever executed this.** It is how a person would apply the [cloud environment](cloud.md) for the first time,
written from its code and from AWS's documentation as it was on 2026-12-06. Expect to correct it along the way. From the
first apply on it costs money, every hour ([the cost](cloud-cost.md)), until it is [undone](#undoing-it).

It goes in four steps: [everything that lives in AWS](#1-what-lives-in-aws), [the images](#2-the-images),
[the product](#3-the-product) and [Kafka's permissions](#4-kafkas-permissions). Each one says how to check it.

## Before

| What | Why |
| --- | --- |
| An account of AWS, with an alarm on its bill | the environment is in it; what else the account must bring is in [ADR 255](../adr/0255-what-belongs-to-the-account.md) |
| A role of that account, entered with a second factor, that may create networks, roles, keys and the rest | Terraform applies with it, and `operators.roles` names it: nobody else enters the cluster |
| AWS's command line, signed in with that role | Terraform and kubectl take the identity from it. Nothing of the repository installs or runs it |
| A domain, with its zone in Route 53 | the host (`host`) is a record in it, and so is the proof for its certificate |
| Quotas | a new account may run machines with 5 processors in all ([AWS's default](https://docs.aws.amazon.com/ec2/latest/instancetypes/ec2-instance-quotas.html), read on 2026-12-06): the small size runs two `t3.large` and the production size three `m7i.large` ([ADR 251](../adr/0251-two-sizes-by-their-values-alone.md)). Asking for more takes AWS a while |
| A published version of the product | its images are what runs. There is none yet ([ADR 194](../adr/0194-the-images-are-signed-and-attested-with-the-first-version.md)) |

Then, in a clone of the repository, the programs, where they keep what they keep, and two shortcuts for the commands below:

```sh
make cluster-tools
. deploy/cluster/tools.env
mkdir -p target/cloud/deployment
export TF_VAR_repository=$PWD
export TF_VAR_rollouts_chart=$PWD/bin/argo-rollouts-$ARGO_ROLLOUTS_CHART_VERSION.tgz
export TF_PLUGIN_CACHE_DIR=$PWD/bin/terraform-providers
export TF_DATA_DIR=$PWD/target/cloud/deployment
export KUBECONFIG=$TF_DATA_DIR/kubeconfig
tf() { "$TF_VAR_repository/bin/terraform-$TERRAFORM_VERSION" -chdir="$TF_VAR_repository/deploy/terraform/environments/aws" "$@"; }
kubectl() { "$TF_VAR_repository/bin/kubectl-$KUBECTL_VERSION" "$@"; }
```

The bucket for Terraform's state, once for the account ([ADR 249](../adr/0249-the-clouds-state-in-a-bucket-of-the-account.md)):

```sh
bucket=payments-ledger-state-<account>
aws s3api create-bucket --bucket "$bucket" --region us-east-2 --create-bucket-configuration LocationConstraint=us-east-2
aws s3api put-bucket-versioning --bucket "$bucket" --versioning-configuration Status=Enabled
aws s3api put-public-access-block --bucket "$bucket" --public-access-block-configuration \
  BlockPublicAcls=true,IgnorePublicAcls=true,BlockPublicPolicy=true,RestrictPublicBuckets=true
```

And the files of this environment, which git ignores. The last one holds the authorities that sign the database's
certificate in the region:

```sh
cd deploy/terraform/environments/aws
cp examples/small.tfvars small.tfvars        # or production.tfvars, here and below
cp examples/backend.hcl backend.hcl
curl --fail --remote-name https://truststore.pki.rds.amazonaws.com/us-east-2/us-east-2-bundle.pem
cd -
```

In `small.tfvars`, the values that belong to nobody: the account, the host and its zone, the operators, and the
addresses people come from (`clients`). Keep `clients` to the few that must come in: whoever can open
the panel can register in it, and can use the simulator. In `backend.hcl`, the bucket.

## 1. What lives in AWS

With `release = null`, as the example says:

```sh
tf init -backend-config=backend.hcl
tf plan -var-file=small.tfvars -out="$TF_DATA_DIR/step.tfplan"    # read it whole: it is what will be paid
tf apply "$TF_DATA_DIR/step.tfplan"
```

**To check it:**

```sh
tf plan -var-file=small.tfvars                                        # No changes
aws eks update-kubeconfig --region us-east-2 --name "$(tf output -raw cluster)"
kubectl get nodes                                                     # every one Ready, in different zones
kubectl --namespace kube-system get pods                              # every one Running
```

In AWS's console, the database is available, Kafka is active and the certificate is issued. The load balancer has no
healthy target yet: nothing answers behind it.

**If it fails halfway**, read why, correct it and apply again: Terraform goes on from where it was. It may be one of the
values that [nobody has confirmed](cloud.md#what-is-not-shown).

## 2. The images

Nine repositories wait for them: `tf output repositories`. They are copied with a tool that keeps the digest, such as
skopeo.

The product's four, once their signatures are verified ([ADR 194](../adr/0194-the-images-are-signed-and-attested-with-the-first-version.md)):

```sh
registry=<account>.dkr.ecr.us-east-2.amazonaws.com
environment=demo    # or production, as in the values
aws ecr get-login-password --region us-east-2 | skopeo login --username AWS --password-stdin "$registry"
for image in api worker simulator web; do
  gh attestation verify "oci://ghcr.io/iamcesarcuellar/payments-ledger-$image:1.0.0" --repo iamcesarcuellar/payments-ledger
  skopeo copy --preserve-digests "docker://ghcr.io/iamcesarcuellar/payments-ledger-$image:1.0.0" \
    "docker://$registry/payments-ledger-$environment/$image:1.0.0"
  skopeo inspect --format "$image = \"{{.Digest}}\"" "docker://$registry/payments-ledger-$environment/$image:1.0.0"
done
```

The other five are the images `compose.yaml` pins as `web-server`, `observability`, `alertmanager`, `rollouts` and
`curl`, each to the repository of its name and with its own tag.

**To check it:** `skopeo list-tags` shows one tag in each of the nine. Nothing runs yet, and there is nothing to undo.

## 3. The product

In `small.tfvars`, the version and the digests printed above:

```hcl
release = {
  version = "1.0.0"
  digests = { api = "sha256:…", worker = "sha256:…", simulator = "sha256:…", web = "sha256:…" }
}
```

```sh
tf plan -var-file=small.tfvars -out="$TF_DATA_DIR/step.tfplan"
tf apply "$TF_DATA_DIR/step.tfplan"
```

The apply waits for the migrations, which are the chart's first jobs, and not for the services.

**To check it:**

```sh
kubectl --namespace payments-ledger get rollouts.argoproj.io            # every one Healthy
kubectl --namespace observability get pods                              # every one Running
curl --fail "$(tf output -raw url)/healthz"                             # ok: the name, its certificate and the entrance
curl --fail --output /dev/null "$(tf output -raw url)/api/v1/openapi"   # the API, behind it
```

Then open the panel and register: the first person has an organization of their own, and invites the others. Check that
its System health screen has every job and consumer in green. **The demonstration's data are not for a
cloud**: the password of its people is in this repository (`make demo`).

Grafana is an operator's: `kubectl --namespace observability port-forward service/observability 8703:3000` brings it to
<http://127.0.0.1:8703>. Until somebody changes the receiver in `deploy/observability/alertmanager.yaml`, nobody is told of an alert
([alerts](alerts.md)).

**If a migration fails**, the apply stops there and no service starts:
`kubectl --namespace payments-ledger logs job/<the job>` says why.

## 4. Kafka's permissions

Until this step, the API's user and the worker's may each do anything in Kafka. This leaves each with what its service
uses. It takes Kafka's own tools, in a pod that lasts as long as the session, and the password of one of the users, which
is in Secrets Manager:

```sh
kubectl run kafka-tools --rm --stdin --tty --restart Never --image apache/kafka:4.4.0 -- bash
```

```sh
cat > /tmp/client.properties     # security.protocol=SASL_SSL, sasl.mechanism=SCRAM-SHA-512 and sasl.jaas.config=…
acls="/opt/kafka/bin/kafka-acls.sh --bootstrap-server <tf output -raw kafka_brokers> --command-config /tmp/client.properties"
$acls --add --allow-principal User:ledger-api --resource-pattern-type prefixed --topic ledger. \
  --operation Create --operation Describe --operation Write
$acls --add --allow-principal User:ledger-worker --resource-pattern-type prefixed --topic ledger. \
  --operation Create --operation Describe --operation Read --operation Write
$acls --add --allow-principal User:ledger-worker --resource-pattern-type prefixed --group ledger. \
  --operation Describe --operation Read
```

Then `allow.everyone.if.no.acl.found=false` in [the module](../../deploy/terraform/modules/aws-kafka/main.tf), and an
apply. From then on nobody can change these rules: to do it, the setting goes
back to `true` for as long as that takes.

**To check it:** the System health screen stays green, and a payment made with the simulator reaches its wallet's
movements. The names of the principals are Kafka's own custom: AWS's pages do not say them.

## Changing it afterwards

**Its version.** The test traffic that judges a new version has an identity of its own, made once, before the first
change:

```sh
docker run --rm --env LEDGER_PANEL_URL="$(tf output -raw url)" \
  --volume "$PWD/deploy/cluster/version-checks.mjs:/version-checks.mjs:ro" \
  "$(awk '$2 == "&node-image" { print $3 }' compose.yaml)" node /version-checks.mjs \
  | kubectl --namespace payments-ledger create secret generic payments-ledger-version-checks --from-env-file=/dev/stdin
```

Copy the four new images, name the new release and apply. The migrations run, the new API comes up beside the one that
serves, is measured, and switches by itself ([changes of version](versions.md)). When the API's Rollout is `Healthy`, the
worker, the panel and the simulator are told to switch:

```sh
for name in worker web simulator; do
  kubectl --namespace payments-ledger patch rollout.argoproj.io "payments-ledger-$name" --type merge \
    --subresource status --patch '{"status":{"promoteFull":true}}'
done
```

If the API's is `Degraded`, the version before still serves: put its release back in the values and apply, so that
Terraform says what runs.

**A password.** Raise its revision (`secrets.revisions`, such as `{ "api-database-password" = 2 }`), apply, and restart
the services at once: their new connections fail until they read it ([rotating a secret](chart.md#rotating-a-secret)).

**A sealing key.** Three applies ([ADR 173](../adr/0173-secrets-the-product-reads-back-are-sealed-by-the-application.md),
[ADR 245](../adr/0245-the-secrets-stay-out-of-the-code-and-the-state.md)).
In Secrets Manager, write the new key beside the old one (`cloud-1:…,cloud-2:…`, each 32 random bytes in Base64) and raise
the revision of that secret; apply, and restart the services. Name it as the one in use (`ledger_key = "cloud-2"`) and
apply: the migration job seals everything again, and the services change as they do with a version. Last, take the old
one out, raise the revision and apply.

**The database, back to a moment before**, after a mistake ([ADR 250](../adr/0250-the-copies-and-the-goals-of-a-recovery.md)):
stop the product (`release = null`, and apply); have RDS restore it to that moment, which makes another database; give the
new one the old one's name; and have Terraform forget the old one and adopt the new one (`tf state rm`, `tf import`). A
plan with no changes says it is the one. Then, the release again, with the payouts' jobs off: `LEDGER_PAYOUTS_JOBS_ENABLED=false`
in the chart's `worker.environment`, which the module `aws-workloads` leaves empty. A worker that starts without it cuts
again the batches that the database lost, and the bank pays them twice. Kafka will hold events of what the database lost,
and its consumers will be past some that they had not applied: [after the database goes back](restore.md) says what to do,
exercised on a laptop. Evaluate the invariants on the System health screen before anybody uses it, and do not rebuild a
projection.

**The nodes' system.** `aws eks update-nodegroup-version` changes them for others, one at a time.

## Undoing it

| What | How | What is left |
| --- | --- | --- |
| The product alone (step 3) | `release = null`, and apply | everything in AWS, the data in the database and in Kafka, and the bill but for the traffic |
| The small size | `tf destroy -var-file=small.tfvars` | three keys, which go in seven days |
| The production size, keeping a last copy | by hand, take off the protection of the cluster, the database and the load balancer, and empty the images' repositories and the logs' bucket; then `tf destroy` | the database's last copy (`payments-ledger-production-last`) and its nightly ones, the keys that open them, which go in thirty days, and the secrets, which can be recovered for as long. **Keep the keys of the copies** (cancel their deletion) |
| The production size, for good | `protected = false` and `recovery_days = 0` in the values, apply, then `tf destroy` | three keys, which go in seven days |
| The state | delete its bucket by hand, when no environment has its state there | nothing |

**To check it:** AWS's console finds nothing with the tag `Product` = `payments-ledger` but what the table says is left,
and the next day's bill has nothing new. The domain's zone and the account are as they were.

## From the laptop to the cloud

What is the same on the local cluster and in the cloud, and has been proven on the first:

| What | Where it comes from |
| --- | --- |
| The chart: its workloads, probes, limits, security contexts, disruption budgets and network policies | `deploy/chart` |
| The migrations, as jobs before the services | the chart |
| Changing version blue-green, and what judges it | the chart, with Argo Rollouts (`modules/rollouts`) |
| The dashboards, the rules, the alerts and the objectives | `deploy/observability` (`modules/observability`) |
| The entrance's web server and its rules | `modules/entrance` |
| The simulated rail and bank | the chart |
| Kubernetes 1.37 and PostgreSQL 18.7 | the versions pinned |

And what changes:

| What | On the local cluster | In the cloud |
| --- | --- | --- |
| Where | a container that is a node, on a laptop | machines of AWS's, in two or three zones |
| What it says it is (`environment`) | `local`: the example secrets are accepted | its own name: they stop the start |
| PostgreSQL | a pod, in the clear, with a superuser | RDS, over TLS, its certificate checked, with an administrator that is none |
| Kafka | a pod of 4.4.0, in the clear, one replica; on three nodes, three brokers and three controllers of 4.2, over TLS and with users, three replicas | MSK at 4.2, over TLS and with users, two or three replicas |
| The secrets | the examples of `compose.yaml`, and the entrance's keys drawn by Terraform, all in Terraform's state; on three nodes, Kafka's passwords drawn by Strimzi | drawn by AWS, the entrance's private key by Terraform; in Secrets Manager, in no state |
| The images | this machine's, loaded into the node | the account's registry's; the product's, by their digests |
| The way in | port 8704 of this machine, with a certificate nobody else trusts | port 443 of a load balancer, with AWS's certificate |
| Who enforces the network policies | kind's network plugin | EKS's |
| The database's and Kafka's own doors | only the network policies | the network policies, and the network itself: private subnets and security groups |
| The services | as `deploy/terraform/environments/local` sets them | one of each; or three of the API, the worker and the panel, and one simulator |
| The observability | on demand | always |
| Changing version | `make cluster-change` follows it and undoes it | an apply, and the commands above |
| Terraform's state | a file of this machine's | a bucket, with a lock |
| Copies | none | the database's |
| Deleting it | `make cluster-down` | `tf destroy`; in production, not by mistake |
| What it costs | nothing | [an estimate](cloud-cost.md) |
