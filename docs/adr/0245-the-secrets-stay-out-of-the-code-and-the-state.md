# 245. The secrets stay out of the code and the state

[Español](../es/adr/0245-the-secrets-stay-out-of-the-code-and-the-state.md)

- Status: accepted
- Date: 2026-12-06

## Context

The chart reads nine secrets from the cluster (ADR 192): four passwords of the database, two of Kafka, the token of the
worker's operations, and the two sets of keys that seal what the product reads back (ADR 173). The entrance needs the
private key of its certificate. On the laptop they are examples that anybody can read, and Terraform's state keeps them
(ADR 198). In a cloud they must be nobody's: not in the code, not in a plan, not in the state, and not in anybody's hands.

## Considered options

How they come to be:

1. Somebody makes them up and types them in.
2. Terraform draws them: easy, and they stay in its state for ever.
3. AWS draws them while Terraform applies, through resources that Terraform neither plans nor remembers (ephemeral
   resources and write-only arguments, since Terraform 1.11), and Secrets Manager keeps them.

How they reach the pods:

1. A controller in the cluster that copies them from Secrets Manager: one more program, with an identity that reads them
   all.
2. A driver that mounts them as files: the chart reads Secrets.
3. Terraform, when it applies, from Secrets Manager into the cluster's Secrets, through write-only arguments too.

## Decision

Option 3 of each. Ten secrets in Secrets Manager, encrypted with a key of the environment's own: the passwords and the
token are 64 letters and digits that AWS draws; the sealing keys, 32 bytes made from one of those; the private key, drawn
by Terraform's provider of keys. In the cluster, a Secret with the nine the chart reads and another with the
certificate, both encrypted by EKS with the same key.

Each value has a revision (`secrets.revisions`): raising it draws another, and the next apply writes it wherever it is
read, the database included. The sealing keys are the exception. They are drawn once, because a new one must be listed
beside the one before until everything is sealed again (ADR 173); a person adds it, and the revision says so.

## Consequences

- Whoever reads the code, a plan or the state reads no secret: the tests read the whole plan for one, and Terraform
  itself refuses to keep an ephemeral value (ADR 253).
- Whoever applies could read them all, and so could whoever administers the cluster: they are the operators (ADR 252).
- A changed secret reaches the pods when they start, because they read it as a variable: an apply changes the database's
  password, and the services have to be restarted right after it ([deployment](../operations/cloud-deployment.md)).
- The keys of the data, of the secrets and of the logs are three, and each turns every year. AWS keeps the old versions,
  and what they encrypted opens as before.
- A test of the state itself would need an account: what is proven is that the code has no way to put a secret there.
