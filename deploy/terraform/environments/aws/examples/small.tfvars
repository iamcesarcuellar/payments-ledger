# The small size (ADR 251): the least that still runs the whole product for a demonstration, its changes of version
# included, on the same services as the production size. One machine for the database and one way out to the internet:
# a zone that fails takes the demonstration with it. It is meant to be created, shown and deleted, and leaves nothing.
# What it would cost is in docs/operations/cloud-cost.md.
#
# An example: whoever deploys copies it (small.tfvars, which git ignores) and writes the account, the domain, the people
# and the addresses; the ones here belong to nobody.

account_id  = "000000000000"
environment = "demo"
region      = "us-east-2"
zones       = ["us-east-2a", "us-east-2b"]

network = {
  cidr         = "10.40.0.0/16"
  nat_gateways = 1
}

host        = "ledger.example.com"
dns_zone_id = "Z00000000000000000000"
clients     = ["203.0.113.0/24"]

operators = {
  roles = ["arn:aws:iam::000000000000:role/operator"]
  cidrs = ["203.0.113.0/24"]
}

# The t3 machines share their processor: unlimited lets one use more than its share while the Java services start, and
# is billed only if it goes on for a day.
cluster = {
  version = "1.37"
  nodes = {
    type        = "t3.large"
    count       = 2
    disk_gib    = 20
    cpu_credits = "unlimited"
  }
}

database = {
  version     = "18.7"
  class       = "db.t4g.small"
  storage_gib = 20
  multi_zone  = false
  backup_days = 7
}

database_authority = "us-east-2-bundle.pem"

kafka = {
  version          = "4.2.x.kraft"
  broker_type      = "kafka.t3.small"
  brokers          = 2
  storage_gib      = 10
  replicas         = 2
  in_sync_replicas = 1
}

services = {
  api    = 1
  worker = 1
  web    = 1
}

log_days  = 7
protected = false

secrets = {
  revisions     = {}
  ledger_key    = "cloud-1"
  rail_key      = "cloud-1"
  recovery_days = 0
}

# The first step. The second names the version whose images are in the registry:
#   release = { version = "1.0.0", digests = { api = "sha256:…", worker = "sha256:…", simulator = "sha256:…", web = "sha256:…" } }
release = null
