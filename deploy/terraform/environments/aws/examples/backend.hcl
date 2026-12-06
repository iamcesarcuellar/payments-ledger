# Where the cloud environment's state would be (ADR 249), as terraform init -backend-config=<file> takes it. An example:
# the bucket does not exist. Whoever deploys makes one by hand before the first terraform init (versioned, encrypted and
# closed to the public), copies this file (backend.hcl, which git ignores) and writes its name. While somebody applies, a
# file beside the state keeps everybody else from doing it.
bucket       = "payments-ledger-state-000000000000"
key          = "payments-ledger/demo.tfstate"
region       = "us-east-2"
encrypt      = true
use_lockfile = true
