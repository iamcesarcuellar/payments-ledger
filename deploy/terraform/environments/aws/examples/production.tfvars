# The production size (ADR 251): everything spread across three zones, so that by design one can fail and the others go
# on; a database with a second machine standing by and a month of copies, three replicas of every event, and nothing
# that can be deleted by mistake. By design, never exercised: nobody has applied it, and no zone of it has failed. What
# it would cost is in docs/operations/cloud-cost.md.
#
# An example: whoever deploys copies it (production.tfvars, which git ignores) and writes the account, the domain, the
# people and the addresses; the ones here belong to nobody.

account_id  = "000000000000"
environment = "production"
region      = "us-east-2"
zones       = ["us-east-2a", "us-east-2b", "us-east-2c"]

network = {
  cidr         = "10.50.0.0/16"
  nat_gateways = 3
}

host        = "ledger.example.com"
dns_zone_id = "Z00000000000000000000"
clients     = ["203.0.113.0/24"]

operators = {
  roles = ["arn:aws:iam::000000000000:role/operator"]
  cidrs = ["203.0.113.0/24"]
}

cluster = {
  version = "1.37"
  nodes = {
    type        = "m7i.large"
    count       = 3
    disk_gib    = 50
    cpu_credits = null
  }
}

# The class is one that RDS's table of classes names for PostgreSQL 18 (ADR 243).
database = {
  version     = "18.7"
  class       = "db.m9g.large"
  storage_gib = 100
  multi_zone  = true
  backup_days = 35
}

database_authority = "us-east-2-bundle.pem"

kafka = {
  version          = "4.2.x.kraft"
  broker_type      = "kafka.m7g.large"
  brokers          = 3
  storage_gib      = 100
  replicas         = 3
  in_sync_replicas = 2
}

services = {
  api    = 3
  worker = 3
  web    = 3
}

log_days  = 90
protected = true

secrets = {
  revisions     = {}
  ledger_key    = "cloud-1"
  rail_key      = "cloud-1"
  recovery_days = 30
}

# The first step. The second names the version whose images are in the registry:
#   release = { version = "1.0.0", digests = { api = "sha256:…", worker = "sha256:…", simulator = "sha256:…", web = "sha256:…" } }
release = null
