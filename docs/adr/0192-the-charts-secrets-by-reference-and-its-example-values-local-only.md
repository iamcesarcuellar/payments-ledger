# 192. The chart's secrets by reference, and its example values local only

[Español](../es/adr/0192-the-charts-secrets-by-reference-and-its-example-values-local-only.md)

- Status: accepted
- Date: 2026-12-03

## Context

The services and the migration jobs take eight secrets: the database administrator's password, one password per
service role (ADR 176), the keys that seal the ledger's and the rail's secrets (ADR 173, 174), the worker's
operations token (ADR 178) and the rail's old signing root, which the jobs need only while a database keeps
participants enrolled before each had a key of its own (ADR 174). Compose gives them example values that only
the local stack may hold: anywhere else the product refuses to start with them (ADR 160). A chart could carry such
values too, in its defaults or in an example file, and a value given to Helm is kept in the release's own record, in
the cluster, readable by whoever can read that record.

## Considered options

1. The chart creates the Secrets from its values.
2. The chart takes each secret by reference to a Secret that already exists: its name, and the key inside it.
3. The chart reads them from an external secrets manager through an operator it requires.

## Decision

Option 2.

- **By reference only.** `secrets.<secret>.name` and `secrets.<secret>.key` (with a default key) name a Secret of the
  release's namespace; every variable that carries a secret is a `secretKeyRef` to it. The chart creates no Secret and
  no value of it holds a secret. The schema requires each name a deployment needs: the simulator's and the rail's only
  where the simulator is deployed, and the old signing root never, since a new database needs none and a job that
  needs it fails and says so. How those Secrets come to exist (by hand, by an operator of external secrets, by
  sealed secrets) is the cluster's matter: any of them works, as long as the Secret has the name given.
- **Each container takes what it uses.** The jobs take the administrator's password and the roles' (to set them);
  each service, its role's password and the keys it seals with; the worker, its operations token.
- **No secret by another door.** A service's `environment` map, for the settings that have no value of their own, refuses
  a name that ends in `PASSWORD`, `SECRET`, `KEY`, `KEYS` or `TOKEN`, and any setting the chart sets itself.
- **No local environment by default.** `environment` has no default and is required: a deployment says where it runs.
  `test`, the tests' own environment, which allows the examples too (ADR 160), is refused.
- **The example values stay local.** `deploy/chart/values-local.yaml`, for a local cluster, names Secrets whose names
  end in `-local-only`, the mark of the local stack's examples. The chart refuses to draw any value set that names
  such a Secret unless `environment` is `local`, and says which values name them and what to do: set
  `environment=local` on a local cluster, or name Secrets of one's own anywhere else. The product's own refusal of
  example secrets outside the local stack (ADR 160) stays behind it.

## Consequences

- The chart's values and its release record hold no secret; whoever can read the Secrets of the namespace can read
  them, as with any Secret.
- A Secret missing at install time keeps the migration job's pod from starting: the install fails at Helm's timeout
  or at the job's deadline, and no service starts (ADR 191).
- A local cluster has to create the Secrets the example values name, from the local stack's examples.
- Rotating a password or a key is changing its Secret and running an upgrade, whose migration job sets the roles'
  passwords and seals again under the active key (ADR 173, 176). A new active key is a value, so the services' pods
  are replaced with it; a Secret changed alone is not seen by pods already running, which read it at their start, so
  they are restarted after the upgrade (`kubectl rollout restart`).
