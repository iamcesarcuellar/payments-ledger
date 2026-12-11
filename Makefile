# Local stack of payments-ledger. Every target acts only on the compose project "payments-ledger".
SHELL := /bin/sh
COMPOSE := docker compose
OBSERVABILITY := --profile observability
DEMO := --profile demo
TEST := --profile test
STACK := --profile stack
CHECKS := --profile checks

# Telemetry export follows the observability container: on while it runs, off otherwise.
LEDGER_TELEMETRY ?= $(if $(shell $(COMPOSE) $(OBSERVABILITY) ps --quiet --status running observability 2>/dev/null),true,false)
export LEDGER_TELEMETRY

# The commit the images are built from, for their labels (ADR 188); a working tree with changes not committed says so.
LEDGER_REVISION ?= $(shell git rev-parse HEAD 2>/dev/null)$(shell git diff --quiet HEAD -- 2>/dev/null || echo -dirty)
export LEDGER_REVISION

# The local cluster's tools (ADR 196, 226): kind, kubectl, Terraform and Argo Rollouts' chart at the versions
# deploy/cluster/tools.env pins, each under its version in LOCALBIN (bin/ by default, which git ignores). Another project
# may point LOCALBIN at the same folder and reuse a program of the same version without downloading it again.
include deploy/cluster/tools.env
LOCALBIN ?= $(CURDIR)/bin
export LOCALBIN

.DEFAULT_GOAL := help
.PHONY: help up down clean logs ps demo typecheck obs-up obs-down events projection-rebuild projection-fingerprint \
	reprocess-failed drill-on drill-off seals seals-verify invariants test test-unit test-guarantees test-properties \
	test-concurrency test-edge-cases test-security test-soak guarantees-doc test-run test-stack test-contracts \
	test-iso20022 openapi test-alert-rules test-dashboards test-alerts test-previous \
	test-web test-web-unit test-scan test-documents lint chart format coverage audit sbom ci-images-load ci-images-save \
	load load-up load-run load-down load-profile machine figures diagrams social-preview reference api-reference examples \
	fingerprint \
	captures capture benchmarks \
	cluster-tools cluster-up cluster-down cluster-change cluster-versions test-cluster test-versions \
	chaos chaos-up chaos-run chaos-bite chaos-down chaos-restore \
	cloud-test cloud-bites cloud-cost cloud-prices

# The operations of the events run inside the worker's container, on its management endpoint (ADR 83). make test-stack
# runs them in the stack under test's worker (WORKER_SERVICE=stack-worker, with COMPOSE_PROFILES=stack).
WORKER_SERVICE ?= worker
# Where the operations run: the development stack, or with ON=cluster the local cluster, in its own pods through
# kubectl exec (deploy/cluster/operate.sh, ADR 203): in the worker that runs the consumer at hand, in every replica of
# it where each keeps its own state (the drills, what a worker says of its consumers), and a rebuild only where its
# worker runs in one replica.
ON ?= compose
OPERATE := sh deploy/cluster/operate.sh
WORKER_CONSUMER = -
ifeq ($(ON),cluster)
WORKER_EXEC = $(OPERATE) worker $(WORKER_CONSUMER)
WORKERS_EXEC = $(OPERATE) workers $(WORKER_CONSUMER)
SINGLE_EXEC = $(OPERATE) single $(WORKER_CONSUMER)
else
WORKER_EXEC = $(COMPOSE) exec -T $(WORKER_SERVICE)
WORKERS_EXEC = $(WORKER_EXEC)
SINGLE_EXEC = $(WORKER_EXEC)
endif
# An operation answers when it has finished: evaluating the invariants of a large database takes minutes (an hour at
# most). It carries the worker's operations token, read inside the worker's container from its own environment (ADR
# 178) by a small Java class of the image, run by the image's Java runtime: the image has no shell and no wget (ADR 188).
WORKER_JAVA := java -XX:TieredStopAtLevel=1 -XX:+UseSerialGC -XX:-UsePerfData -Xmx64m -cp /app/tools \
	com.iamcesarcuellar.ledger.common.container.WorkerOperation
WORKER_OPERATION = $(WORKER_EXEC) $(WORKER_JAVA)
WORKER_ENDPOINT := http://127.0.0.1:8080/actuator/events
SEALS_ENDPOINT := http://127.0.0.1:8080/actuator/seals
INVARIANTS_ENDPOINT := http://127.0.0.1:8080/actuator/invariants
CONSUMER ?= movements-projection
BEFORE ?= all

help: ## List the available targets
	@grep -hE '^[a-z0-9-]+:.*## ' $(MAKEFILE_LIST) | awk 'BEGIN {FS = ":.*## "}; {printf "  %-24s %s\n", $$1, $$2}'

up: ## Build the images, start the stack and wait until every service is healthy
	$(COMPOSE) up --detach --build --wait
	@echo "Panel http://127.0.0.1:8701 | API http://127.0.0.1:8700 | Simulator http://127.0.0.1:8702"

down: ## Stop and remove every container of the project (data volumes are kept)
	@# The checks' profile too: their network for downloads is removed with the others.
	$(COMPOSE) $(OBSERVABILITY) $(DEMO) $(TEST) $(STACK) $(CHECKS) down --remove-orphans

clean: ## Remove the project's containers, volumes and built images (shared base images stay)
	$(COMPOSE) $(OBSERVABILITY) $(DEMO) $(TEST) $(STACK) $(CHECKS) down --volumes --rmi local --remove-orphans
	@# --rmi local removes the images compose names after their services; those built under a name of their own (the
	@# tools of the checks and of the tests, and the rehearsals' versions) go by that name.
	@docker image ls --format '{{.Repository}}:{{.Tag}}' --filter 'reference=payments-ledger-*' \
		| xargs -r docker image rm >/dev/null

logs: ## Follow the logs of every running service (ON=cluster: of the pods of the product's namespace in the local cluster)
ifeq ($(ON),cluster)
	@$(OPERATE) logs
else
	$(COMPOSE) $(OBSERVABILITY) logs --follow --tail=200
endif

ps: ## Show the project's containers (ON=cluster: the pods of the product's namespace in the local cluster)
ifeq ($(ON),cluster)
	@$(OPERATE) ps
else
	$(COMPOSE) $(OBSERVABILITY) ps
endif

demo: $(if $(filter cluster,$(ON)),,up) ## Start the stack and load the synthetic demo data, safe to repeat (ON=cluster: into the local cluster, which must be up)
ifeq ($(ON),cluster)
	@$(OPERATE) demo
	@echo "Sign in at https://payments-ledger.localhost:8704 as demo@example.com with the password: password"
else
	$(COMPOSE) exec -T postgres psql --quiet --username=ledger --dbname=ledger < deploy/local/demo-data.sql
	$(COMPOSE) $(DEMO) run --rm demo
	@echo "Sign in at http://127.0.0.1:8701 as demo@example.com with the password: password"
endif

typecheck: ## Type-check the panel, its tests and its configuration, in the panel's tools' container
	@$(COMPOSE) --profile checks build --quiet web-tools
	@$(COMPOSE) --profile checks run --rm web-tools sh -c \
		'tsc -p tsconfig.app.json && tsc -p tsconfig.node.json && tsc -p tsconfig.tests.json'

obs-up: ## Start the observability container and its Alertmanager (Grafana on http://127.0.0.1:8703) and export telemetry to them
	LEDGER_TELEMETRY=true $(COMPOSE) $(OBSERVABILITY) up --detach --build --wait
	@echo "Grafana http://127.0.0.1:8703 (dashboards in the folder Payments ledger; docs/operations/observability.md)"

obs-down: ## Stop the observability container and its Alertmanager, keep their data, and switch telemetry export off
	$(COMPOSE) $(OBSERVABILITY) rm --stop --force observability alertmanager
	LEDGER_TELEMETRY=false $(COMPOSE) up --detach --wait

# Every operation of the events, the seals and the invariants takes ON=cluster too. Each ends its answer with a new line
# and with the operation's own status: one refused or failed ends make with an error.
events: ## Show the consumers of events, the movements projection and the drills (in every worker)
	@$(WORKERS_EXEC) $(WORKER_JAVA) $(WORKER_ENDPOINT); code=$$?; echo; exit $$code

projection-rebuild: WORKER_CONSUMER = movements-projection
projection-rebuild: ## Rebuild the movements projection from the start of its topic (ON=cluster: where its worker has one replica)
	@$(SINGLE_EXEC) $(WORKER_JAVA) --post-data='{}' $(WORKER_ENDPOINT)/rebuild/movements-projection/now; code=$$?; echo; exit $$code

projection-fingerprint: WORKER_CONSUMER = movements-projection
projection-fingerprint: ## The movements projection's fingerprint (BEFORE=<ISO instant> for entries recorded before it)
	@$(WORKER_OPERATION) $(WORKER_ENDPOINT)/fingerprint/$(BEFORE); code=$$?; echo; exit $$code

reprocess-failed: WORKER_CONSUMER = $(CONSUMER)
reprocess-failed: ## Apply once what a consumer's failed topic holds (CONSUMER=movements-projection, webhooks or reconciliation-movements)
	@$(WORKER_OPERATION) --post-data='{}' $(WORKER_ENDPOINT)/reprocess/$(CONSUMER)/all; code=$$?; echo; exit $$code

drill-on drill-off: WORKER_CONSUMER = $(CONSUMER)
drill-on: ## Make a consumer refuse events on purpose, on the local stack and the local cluster only (CONSUMER=..., ORGANIZATION=<id> to narrow it)
	@$(WORKERS_EXEC) $(WORKER_JAVA) --post-data='{}' $(WORKER_ENDPOINT)/drill/$(CONSUMER)/$(or $(ORGANIZATION),on); code=$$?; echo; exit $$code

drill-off: ## Switch a consumer's drill off (CONSUMER=...)
	@$(WORKERS_EXEC) $(WORKER_JAVA) --post-data='{}' $(WORKER_ENDPOINT)/drill/$(CONSUMER)/off; code=$$?; echo; exit $$code

seals: ## What waits for a seal over the whole ledger
	@$(WORKER_OPERATION) $(SEALS_ENDPOINT); code=$$?; echo; exit $$code

seals-verify: ## Recompute every chain of seals (ORGANIZATION=<id> for one) and end with an error if anything does not match
	@out=$$($(WORKER_OPERATION) $(SEALS_ENDPOINT)/verify/$(or $(ORGANIZATION),all)) || exit 1; echo "$$out"; \
	case "$$out" in *'"ok":true'*) ;; *) echo "The seals do not match: see the first mismatch of each organization above." >&2; exit 1 ;; esac

invariants: ## Evaluate the invariants of every organization now (ORGANIZATION=<id> for one) and end with an error if a rule fails or an organization could not be evaluated
	@out=$$($(WORKER_OPERATION) --post-data='{}' $(INVARIANTS_ENDPOINT)/$(or $(ORGANIZATION),all)) || exit 1; echo "$$out"; \
	case "$$out" in *'"ok":true'*) ;; \
	*'"outcome":"busy"'*) echo "No rule fails, but an organization was still being evaluated elsewhere after the wait and was not evaluated now: run it again." >&2; exit 1 ;; \
	*) echo "An invariant fails: see the organizations and rules above." >&2; exit 1 ;; esac

# The tests (docs/testing.md, ADR 123 to 131): Maven with the pinned JDK in the tests' container, as the host's user, over
# a test database created afresh for each run (in memory, on a network of its own) and removed at the end, also when the
# run fails. SEED=<number> repeats a run's random choices; every summary and every failure prints the seed it used.
SEED ?=
TEST_SIZE ?= normal
TEST_GROUPS ?=
TEST_DATABASE ?= required
export LEDGER_TEST_USER := $(shell id -u):$(shell id -g)
# The test database keeps its data in memory, within its own limit: the soak run, which keeps many more rows than the
# normal one, sets both higher.
export LEDGER_TEST_DATABASE_SPACE ?= 1200m
export LEDGER_TEST_DATABASE_MEMORY ?= 2g
TEST_COMPOSE := $(COMPOSE) $(TEST)
# A run of every set counts the problem types it provoked against the catalog (ADR 142).
TEST_COMPLETE := $(if $(or $(TEST_GROUPS),$(TEST_ONLY)),false,true)
# make coverage runs the same tests with JaCoCo's agent (ADR 149).
TEST_COVERAGE ?=
comma := ,
TEST_PROFILES := tests$(if $(TEST_COVERAGE),$(comma)coverage)
# How long one test may take before it counts as hung (longer at the soak size).
TEST_LIMIT ?= 10m
TEST_MAVEN := ./mvnw --batch-mode --no-transfer-progress --quiet -P $(TEST_PROFILES) -pl tests -am test \
	-Dsurefire.failIfNoSpecifiedTests=false -Dledger.tests.size=$(TEST_SIZE) -Dledger.tests.limit=$(TEST_LIMIT) \
	-Dledger.tests.seed=$(SEED) \
	-Dledger.tests.database=$(TEST_DATABASE) -Dledger.tests.complete=$(TEST_COMPLETE) \
	$(if $(TEST_GROUPS),-Dgroups=$(TEST_GROUPS)) $(if $(TEST_ONLY),-Dtest=$(TEST_ONLY))
TEST_SUMMARY := backend/tests/target/test-summary.txt

test: ## Run every set of tests against a test database created afresh, and print the run's summary
	@$(MAKE) --no-print-directory test-run

test-unit: ## Run the tests that need no database (no test database is started)
	@$(MAKE) --no-print-directory test-run TEST_GROUPS=unit TEST_DATABASE=none

test-guarantees: ## Try to break each guarantee of the database by SQL, one at a time, on the test database
	@$(MAKE) --no-print-directory test-run TEST_GROUPS=guarantees

test-properties: ## Check the rules of the money for generated cases (SEED=<n> repeats a run)
	@$(MAKE) --no-print-directory test-run TEST_GROUPS=properties

test-concurrency: ## Release many operations at once on the same wallets, holds, batches and seals, in rounds
	@$(MAKE) --no-print-directory test-run TEST_GROUPS=concurrency

test-edge-cases: ## Run the backend's edge cases, one test per case
	@$(MAKE) --no-print-directory test-run TEST_GROUPS=edge-cases

test-security: ## Run the tests of the security controls, each of which fails if its control is taken away
	@$(MAKE) --no-print-directory test-run TEST_GROUPS=security

test-soak: ## The long run, apart from make test: every set with more cases, threads and rounds
	@$(MAKE) --no-print-directory test-run TEST_SIZE=soak TEST_LIMIT=40m LEDGER_TEST_DATABASE_SPACE=2500m \
		LEDGER_TEST_DATABASE_MEMORY=4g

guarantees-doc: ## Write docs/guarantees.md and its Spanish from the inventory of the test database's guarantees
	@$(MAKE) --no-print-directory test-run TEST_ONLY=GuaranteeDocument
	@cp backend/tests/target/guarantees.md docs/guarantees.md && echo "docs/guarantees.md written from the inventory."
	@# Its Spanish, from the same inventory (deploy/docs/guarantees.mjs, ADR 282).
	@LEDGER_TEST_USER=$$(id -u):$$(id -g) $(COMPOSE) --profile checks run --rm -T --volume "$$PWD/docs:/repository/docs" \
		check-documents node deploy/docs/guarantees.mjs

test-run:
	@rm -f $(TEST_SUMMARY)
	@mkdir -p backend/tests/target && touch backend/tests/target/test-run.started
	@$(TEST_COMPOSE) run --rm --no-deps --user 0:0 --entrypoint chown tests $(LEDGER_TEST_USER) /maven
	@if [ "$(TEST_DATABASE)" = required ]; then \
		$(TEST_COMPOSE) up --detach --wait --force-recreate test-database >/dev/null 2>&1 \
			|| { echo "The test database did not start." >&2; exit 1; }; fi
	@status=0; $(TEST_COMPOSE) run --rm --no-deps tests $(TEST_MAVEN) || status=$$?; \
	$(TEST_COMPOSE) rm --stop --force --volumes test-database >/dev/null 2>&1; \
	if [ -f $(TEST_SUMMARY) ]; then cat $(TEST_SUMMARY); else echo "No summary: the run stopped before its tests."; fi; \
	sh deploy/test/class-times.sh backend/tests/target/test-run.started; \
	if [ "$(TEST_DATABASE)" = required ] && [ -f $(TEST_SUMMARY) ] && ! grep -q 'counted 0 deadlocks' $(TEST_SUMMARY); then \
		echo "The test database counted deadlocks: a concurrency defect (ADR 126)." >&2; status=1; fi; \
	if [ -f $(TEST_SUMMARY) ] && grep -q 'problem types never provoked' $(TEST_SUMMARY); then \
		echo "Documented problem types were never provoked by the tests (ADR 142)." >&2; status=1; fi; \
	if [ -f $(TEST_SUMMARY) ] && grep -q 'answered but not documented' $(TEST_SUMMARY); then \
		echo "The API answered problem types docs/api/problems.md does not document (ADR 142)." >&2; status=1; fi; \
	exit $$status

# The full stack under test, with real Kafka (docs/testing.md, ADR 143): its own database, Kafka and volume, created for
# the run and removed at its end. The development stack must be down (make down): one stack at a time.
test-stack: ## Start the full stack under test (its own database, Kafka and volume), run its tests, kill pieces of it under load, and remove it
	@sh deploy/test/stack.sh

# The objectives, dashboards and alerts as code (docs/operations/observability.md, ADR 211 to 213). make test-stack runs
# the first two checks; the rehearsal is long and runs only here, on a stack under test of its own.
test-alert-rules: ## Check the observability settings without a stack: the collector's, Prometheus's rules, the alerts' tests with made-up series, Alertmanager's, Loki's and Tempo's
	@sh deploy/test/observability.sh

test-dashboards: ## Start a stack under test, load the demo data, and check every dashboard against it: titles, units, names that exist and data
	@STACK_ONLY=dashboards sh deploy/test/stack.sh

test-alerts: ## Rehearse the alerts on a stack under test: provoke each fault under load; each alert must fire, reach the local test receiver and resolve
	@LEDGER_OBSERVABILITY_WINDOWS=rehearsal LEDGER_STACK_SETTINGS=deploy/observability/rehearsal.env \
		STACK_ONLY=alerts,dashboards sh deploy/test/stack.sh

# The contracts (docs/testing.md, ADR 142): what a branch publishes against what main publishes, after the command's own
# verdicts, checked against a stand-in for Docker.
test-contracts: ## Compare the OpenAPI document and the events' schemas with main's (CONTRACTS_BASE=<commit> for another base)
	@sh deploy/test/contracts-verdicts.sh
	@sh deploy/test/contracts.sh

# The rule of the migrations (ADR 227): the version that keeps serving during a change of version works on the schema
# of the new one. Runs only when a migration changed since the previous version.
test-previous: ## Run the previous version's smoke tests against this version's schema (PREVIOUS=<commit>, origin/main by default)
	@sh deploy/test/previous.sh

# The official ISO 20022 schemas are downloaded by a person, never copied into the repository (ADR 145, 153).
test-iso20022: ## Validate the rail's messages and the bank's files against the official ISO 20022 schemas a person downloaded (ISO20022_SCHEMAS=<folder>)
	@sh deploy/test/iso20022.sh

openapi: ## Write docs/api/openapi.json from what the API serves (an API and a database of their own, removed at the end)
	@sh deploy/test/openapi.sh

# The panel's tests (docs/testing.md, ADR 146, 147): unit tests in its tools' container, then the browser against the
# stack under test. The development stack must be down (make down).
test-web: ## Run the panel's unit tests, then its paths, edge cases and mechanical check in a browser against the stack under test, and the documents' pictures
	@sh deploy/test/web.sh

test-web-unit: ## Run the panel's unit tests and their coverage only (no stack)
	@LEDGER_WEB_UNIT_ONLY=true sh deploy/test/web.sh

# The passive scan (docs/testing.md, ADR 183): make test-web runs it after the browser; this runs it alone.
test-scan: ## Scan the stack under test passively with ZAP, as make test-web does after its browser, then check its logs
	@LEDGER_WEB_SCAN_ONLY=true sh deploy/test/web.sh

# What the documents show (docs/testing.md, ADR 274): make test-web draws it and measures it with the rest; this, alone.
test-documents: ## Draw every diagram of the documents in the browser, and measure the texts of their drawings and charts, as make test-web does (no stack)
	@$(COMPOSE) $(STACK) build --quiet web-browser
	@$(COMPOSE) $(STACK) run --rm --no-deps web-browser playwright test documents

# The captures of the panel (docs/testing.md, ADR 276): the development stack must be down (make down).
captures: ## Make the panel's pictures, the front page's GIF and the video, with a script that drives the panel, in each language (CAPTURE_LANGUAGE="en es", CAPTURE_THEMES=light,dark)
	@SCENE= sh deploy/captures/captures.sh

capture: ## Make one of them alone: SCENE=dashboard, payment, t-accounts, settlement, reconciliation, difference, health, simulator, payment-arrives (the GIF) or tour (the video)
	@test -n "$(SCENE)" || { echo "Which one? make capture SCENE=<scene>" >&2; exit 1; }
	@sh deploy/captures/captures.sh

# The static checks (docs/testing.md, ADR 148): every warning is an error, and the CI runs this same target.
lint: ## Run every static check: Java's compiler and Error Prone, the formats, the panel's types and linter, the Dockerfiles, the compose file, the workflows, the links, the OpenAPI document and its Spanish, the documents' figures and diagrams, the social preview, the front page,the captures, the documents' lists that come from the code, the API reference, the decision records, the two languages, the spelling, the version, the chart, the Terraform and the cloud environment's tests (LINT_ONLY=<check>,... for some)
	@sh deploy/test/lint.sh

# The chart's checks alone (ADR 193), as make lint runs them: without a cluster, each tool pinned in a container.
chart: ## Check the chart without a cluster: its shape, its values against its schema, every manifest but Argo Rollouts' against Kubernetes' schemas, its own tests and a review of security
	@LINT_ONLY=chart sh deploy/test/lint.sh

# The coverage (docs/testing.md, ADR 149): every set of the backend's tests with JaCoCo's agent, then the panel's unit
# tests, then docs/testing.md's table, written from both, and the README's line, the money core's total; the core's
# thresholds are in deploy/test/coverage-thresholds.txt.
coverage: ## Measure the coverage of every backend test and of the panel's unit tests, write it into docs/testing.md and the README, and fail when the money core is below its threshold
	@$(MAKE) --no-print-directory test-run TEST_COVERAGE=true
	@$(MAKE) --no-print-directory test-web-unit
	@sh deploy/test/coverage.sh

format: ## Write the format of the Java sources (palantir-java-format) and of the panel (Prettier)
	@$(TEST_COMPOSE) run --rm --no-deps --user 0:0 --entrypoint chown tests $(LEDGER_TEST_USER) /maven
	@$(COMPOSE) --profile test run --rm --no-deps tests ./mvnw --batch-mode --no-transfer-progress --quiet \
		-P tests,benchmarks spotless:apply
	@$(COMPOSE) --profile checks build --quiet web-tools
	@$(COMPOSE) --profile checks run --rm web-tools prettier --write --log-level warn .

# What the repository depends on and what it ships (docs/testing.md, ADR 150), the same here and in the CI.
audit: ## Look for known vulnerabilities in the dependencies and the images, binding licenses, packages shipped without their line in NOTICE, and secrets in the history and the files (AUDIT_ONLY=<check>,... for some)
	@sh deploy/test/audit.sh

# The inventory of components of each image and of the repository (ADR 189), into target/sbom, which git ignores.
sbom: ## Write the inventory of components (CycloneDX) of each image and of the repository into target/sbom
	@sh deploy/test/sbom.sh

# The load (docs/performance/README.md, ADR 256 to 258): k6 against the stack under test, with a durable database, and
# what it measured in target/load. The development stack must be down (docker compose stop): one stack at a time.
load: ## Run every scenario of the load from nothing to nothing: sustained, spike, hot and spread accounts, and steps until an objective breaks
	@sh deploy/load/load.sh all

load-up: ## Bring up the stack the load runs against, from this machine's sources, and leave it up (LOAD_TELEMETRY=off without telemetry, LOAD_PROFILE=on with flight recordings)
	@sh deploy/load/load.sh up

load-run: ## Run one scenario of the load on the stack that is up, or bring it up (SCENARIO=sustained|spike|accounts|steps)
	@sh deploy/load/load.sh run "$(SCENARIO)"

load-down: ## Remove the stack of the load, with its data (what it measured stays in target/load)
	@sh deploy/load/load.sh down

load-profile: ## Say where the API's processor time goes at a step of the load, and the time of the consumer that writes the movements, from flight recordings, from nothing to nothing (PROFILE_RATE=<requests a second>, 600 by default)
	@PROFILE_RATE="$(PROFILE_RATE)" sh deploy/load/profile.sh

machine: ## The sheet of this machine, as each run of the load or of the chaos keeps it
	@sh deploy/load/machine.sh

# The documents of the measures (ADR 258): what their figures and charts say comes from docs/performance/data alone, and make
# lint checks that it does.
figures: ## Write the documents' figures and charts from the data kept of the measures (KEEP="<set> <folder of target>..." keeps a run's first, as the set load, before, profile, benchmarks, chaos or restore)
	@LEDGER_TEST_USER=$$(id -u):$$(id -g) KEEP="$(KEEP)" sh deploy/load/figures.sh

# The documents' diagrams (docs/architecture.md, ADR 273): make lint checks that they are what the code gives.
diagrams: ## Write the documents' diagrams that come from the code: the pieces deployed, the modules, the topics, and the states of a payment and of a payout
	@sh deploy/docs/diagrams.sh

# The social preview (ADR 304): make lint checks that docs/social-preview.png is what this draws.
social-preview: ## Write the social preview, docs/social-preview.png: the picture a link to the repository shows, which GitHub takes by hand in the repository's settings
	@sh deploy/docs/social-preview.sh

# The documents' lists that come from the code (docs/operations/configuration.md, ADR 278): make lint checks that they are
# what the code gives. The links of the Spanish documents lead to the Spanish of what they show (ADR 282).
reference: ## Write the documents' lists that come from the code: the environment variables, the background jobs, the permissions, the problem types, and the commands' words from make help; and lead the Spanish documents' links to the Spanish of what they show
	@sh deploy/docs/reference.sh

# The API reference (docs/api/reference, ADR 289): make lint checks that its pages and its Spanish document are what the
# OpenAPI document and its examples give, and that every text of the document has its Spanish.
api-reference: ## Write the API reference's pages from the OpenAPI document and its recorded examples, in English and in Spanish, and the document in Spanish
	@sh deploy/docs/api-reference.sh

# The API reference's examples (docs/api/examples, ADR 288): the development stack must be down (make down).
examples: ## Record an example of each operation of the API against the stack under test with the demo data, into docs/api/examples (the stack is removed at the end)
	@sh deploy/docs/examples.sh

# The version (ADR 301): one number in every place that carries it; make lint fails while one carries another.
version: ## Write the product's version in every place that carries it, the API's document included (VERSION=<major.minor.patch>)
	@test -n "$(VERSION)" || { echo "Which version? make version VERSION=<major.minor.patch>" >&2; exit 1; }
	@sh deploy/docs/version.sh $(VERSION)
	@$(MAKE) --no-print-directory openapi api-reference

# The English, each word written one way (ADR 300): make lint fails on a word of the list written otherwise.
spelling: ## Write the English in American spelling, with one name for each thing, as deploy/docs/spelling.txt lists the words
	@sh deploy/docs/spelling.sh

# The two languages (docs/spanish-style.md, ADR 282): make lint fails when an English document changed after its Spanish
# was written; once the change is carried across, this records it.
fingerprint: ## Write in Spanish documents the fingerprint of their English as it is now, once its change is carried across (DOCUMENTS=docs/es/<document>...)
	@sh deploy/docs/parity.sh --stamp $(DOCUMENTS)

# The core in the JVM (docs/performance/README.md, ADR 259): JMH, in the tests' container, into target/benchmarks.
benchmarks: ## Measure with JMH what the money path does inside the process, each figure with its error (BENCHMARKS=<regex> for some of them)
	@BENCHMARKS="$(BENCHMARKS)" BENCHMARK_OPTIONS="$(BENCHMARK_OPTIONS)" sh deploy/load/benchmarks.sh

# The local cluster (docs/operations/cluster.md, ADR 195 to 203): kind on this machine's Docker, one node on a network
# of its own, everything it publishes on 127.0.0.1. One stack at a time: the development stack must be down (make down).
cluster-tools: ## Download kind, kubectl, Terraform and the charts of Argo Rollouts and of Strimzi into LOCALBIN, each at its pinned version and checked against its published checksum
	@sh deploy/cluster/tools.sh "$(LOCALBIN)"

cluster-up: cluster-tools ## Bring up the local cluster with Terraform from this machine's images (make up builds them), and wait for every workload (CLUSTER_OBSERVABILITY=on with the observability inside it, CLUSTER_BLUE_GREEN=on in the blue-green form of the changes of version, CLUSTER_ANALYSIS=rehearsal with its analyses' short windows, CLUSTER_CPUS=<n> with a node of n processors, CLUSTER_NODES=3 with three nodes and a Kafka of three brokers)
	@sh deploy/cluster/up.sh

cluster-down: ## Destroy the local cluster with Terraform, its data with it, and check that nothing of it is left
	@sh deploy/cluster/down.sh

# The changes of version in the blue-green form (docs/operations/versions.md, ADR 225 to 234): the cluster brought up
# with CLUSTER_BLUE_GREEN=on.
cluster-change: ## Change the local cluster to this machine's images, blue-green: the new version analyzed before and after it takes the traffic, which goes back by itself if an indicator breaks
	@sh deploy/cluster/versions.sh change

cluster-versions: ## Say which version the local cluster serves, which one waits, and what each analysis of the API said
	@sh deploy/cluster/versions.sh status

# The chaos experiments (docs/operations/chaos.md, ADR 266): pieces of the cluster taken away under load, and the product
# checked after each. What each saw is in target/chaos.
chaos: ## Run every chaos experiment from nothing to nothing, with three nodes and a Kafka of three brokers, and both bites
	@sh deploy/chaos/chaos.sh all

chaos-up: ## Bring up the cluster the chaos experiments need: three nodes, a Kafka of three brokers, the form of the changes of version
	@sh deploy/chaos/chaos.sh up

chaos-run: ## Run one chaos experiment on the cluster that is up (EXPERIMENT=leader|brokers|relay|consumer|database|drain)
	@sh deploy/chaos/chaos.sh run "$(EXPERIMENT)"

chaos-bite: ## Lower one of the things that keep an event confirmed, and show the experiment that notices (BITE=replicas|acks; acks leaves the cluster's data broken)
	@sh deploy/chaos/chaos.sh bite "$(BITE)"

chaos-down: ## Destroy the cluster of the chaos experiments
	@sh deploy/chaos/chaos.sh down

chaos-restore: ## Take the load's database back to a copy of it, with Kafka where it was, and see what notices and what puts it right (its data is then only good for make load-down)
	@sh deploy/load/load.sh restore

# The deployment rehearsal (docs/testing.md, ADR 203), as the CI runs it: from nothing to nothing, the destruction and
# the check that nothing is left run last also when a check failed. The development stack must be down.
test-cluster: cluster-tools ## Rehearse the deployment on a local cluster from nothing: build, create, load, apply, check, kill pieces, destroy (CLUSTER_OBSERVABILITY=on and CLUSTER_CPUS=4, as the CI runs it)
	@sh deploy/test/cluster.sh

# The rehearsal of the changes of version (docs/testing.md, ADR 233), as the CI runs it: from nothing to nothing, under a
# steady load through the entrance. On a cluster that is up in the blue-green form with the rehearsal's windows, one case
# (VERSIONS_CASE), one bite (VERSIONS_BITE) or one change that cannot go on (VERSIONS_HALFWAY), the cluster left as it was.
test-versions: cluster-tools ## Rehearse the changes of version on a local cluster from nothing, under load: to a good version, to one broken from birth, to one that breaks once it serves (VERSIONS_CASE=a|b|c for one case on the cluster that is up, VERSIONS_BITE=no-before|no-after|always-true|migration to show a check bites, VERSIONS_HALFWAY=migration|controller|image for a change that cannot go on)
	@sh deploy/test/versions.sh

# The cloud environment (docs/operations/cloud.md, ADR 240 to 255): described and never applied. Its checks and its cost use
# no account and no credential, and run with no network (deploy/cloud/cloud.sh); make lint runs the first, and checks the
# cost.
cloud-test: ## Test the cloud environment without an account: every module and the whole, with a simulated provider and each size's values, and the rules its plan keeps
	@sh deploy/cloud/cloud.sh test

cloud-bites: ## Take away what protects the cloud environment, one thing at a time on a copy of its code, and check that the test that guards it fails
	@sh deploy/cloud/cloud.sh bites

cloud-cost: ## Calculate what each size of the cloud environment would cost, from its plan and the saved public prices, and write it into docs/operations/cloud-cost.md and its Spanish
	@sh deploy/cloud/cloud.sh cost

cloud-prices: ## Take the public prices of AWS again (their lists ask for no account), for make cloud-cost
	@sh deploy/cloud/cloud.sh prices

# The CI's cache of the pinned images (ADR 150): IMAGES_CACHE is the folder the CI keeps between runs.
IMAGES_CACHE ?=
ci-images-load: ## Load the pinned images written into IMAGES_CACHE=<folder>, but those IMAGES_LEAVE_OUT=<name>,... names
	@sh deploy/ci/images.sh load "$(IMAGES_CACHE)"

ci-images-save: ## Write each pinned image that is present into IMAGES_CACHE=<folder>, for the CI to keep (IMAGES_LEAVE_OUT too)
	@sh deploy/ci/images.sh save "$(IMAGES_CACHE)"
