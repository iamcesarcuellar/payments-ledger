# 243. PostgreSQL from RDS

[Español](../es/adr/0243-postgresql-from-rds.md)

- Status: accepted
- Date: 2026-12-06

## Context

The ledger's guarantees rest on PostgreSQL 18: its locks, its constraints and the triggers that keep the past as it was.
In the cloud it must be that same database, copied and patched by somebody, and reached from the cluster alone.

## Considered options

1. PostgreSQL in the cluster, with an operator that replicates and copies it: its disks, its copies and its changes of
   version would be the product's to look after.
2. RDS for PostgreSQL: the database itself, looked after by AWS.
3. Aurora: AWS's own storage under PostgreSQL, on which nothing here has been tried.

## Decision

Option 2, at 18.7, the version the laptop runs, which RDS offers since 2026-11-26 (its calendar of versions, read on
2026-12-06).

- **Encrypted**, its disk and its copies with the environment's key and every connection with TLS (`rds.force_ssl`); the
  services check its certificate and its name (`sslmode=verify-full`) against the authorities AWS publishes.
- **Private**: no public address, in the subnets with no way out, open to the nodes alone.
- **Its administrator** is no superuser, and the migrations need none (ADR 239). Each service has its own role, as on the
  laptop (ADR 176).
- **Copied** every night, with what changes every five minutes (ADR 250). In the production size a second machine in
  another zone keeps the same data and takes its place; AWS says that takes a minute or two.
- **It changes version when the code says**, and never enters the support AWS charges for by the hour.
- **Its log** says who connects and who leaves, and the errors without the data of the rows or of the statements (ADR
  179).

The machine's class is a value. [RDS's table](https://docs.aws.amazon.com/AmazonRDS/latest/UserGuide/Concepts.DBInstanceClass.Support.html)
of which class runs which version names PostgreSQL 18 for `db.m9g`, the production size's, and does not for `db.t4g`, the
small size's; [a test published on 2026-11-28](https://dev.classmethod.jp/en/articles/rds-postgresql-18-7-minor-versions-cve-eol/)
created one of those with 18.7 all the same.

## Consequences

- Whether `db.t4g.small` runs PostgreSQL 18 is for the first deployment to confirm: if AWS refuses it, the small size
  takes another class, by one value, and costs more.
- The disk has the size the values say and does not grow by itself: growing is an apply.
- RDS's PostgreSQL is AWS's build of it. The product's tests run on the community's.
