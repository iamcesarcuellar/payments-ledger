# Local stack of payments-ledger. Every target acts only on the compose project "payments-ledger".
SHELL := /bin/sh
COMPOSE := docker compose
OBSERVABILITY := --profile observability
DEMO := --profile demo

# Telemetry export follows the observability container: on while it runs, off otherwise.
LEDGER_TELEMETRY ?= $(if $(shell $(COMPOSE) $(OBSERVABILITY) ps --quiet --status running observability 2>/dev/null),true,false)
export LEDGER_TELEMETRY

.DEFAULT_GOAL := help
.PHONY: help up down clean logs ps demo typecheck obs-up obs-down events projection-rebuild projection-fingerprint \
	reprocess-failed drill-on drill-off seals seals-verify invariants

# The operations of the events run inside the worker's container, on its management endpoint (ADR 83).
WORKER_OPERATION := $(COMPOSE) exec -T worker wget -q -O - --header='Content-Type: application/json'
WORKER_ENDPOINT := http://127.0.0.1:8080/actuator/events
SEALS_ENDPOINT := http://127.0.0.1:8080/actuator/seals
INVARIANTS_ENDPOINT := http://127.0.0.1:8080/actuator/invariants
CONSUMER ?= movements-projection
BEFORE ?= all

help: ## List the available targets
	@grep -E '^[a-z-]+:.*## ' $(MAKEFILE_LIST) | awk 'BEGIN {FS = ":.*## "}; {printf "  %-24s %s\n", $$1, $$2}'

up: ## Build the images, start the stack and wait until every service is healthy
	$(COMPOSE) up --detach --build --wait
	@echo "Panel http://127.0.0.1:8701 | API http://127.0.0.1:8700 | Simulator http://127.0.0.1:8702"

down: ## Stop and remove every container of the project (data volumes are kept)
	$(COMPOSE) $(OBSERVABILITY) $(DEMO) down --remove-orphans

clean: ## Remove the project's containers, volumes and built images (shared base images stay)
	$(COMPOSE) $(OBSERVABILITY) $(DEMO) down --volumes --rmi local --remove-orphans

logs: ## Follow the logs of every running service
	$(COMPOSE) $(OBSERVABILITY) logs --follow --tail=200

ps: ## Show the project's containers
	$(COMPOSE) $(OBSERVABILITY) ps

demo: up ## Start the stack and load the synthetic demo data (safe to repeat)
	$(COMPOSE) exec -T postgres psql --quiet --username=ledger --dbname=ledger < deploy/local/demo-data.sql
	$(COMPOSE) $(DEMO) run --rm demo
	@echo "Demo data loaded. Sign in at http://127.0.0.1:8701 as demo@example.com with the password: password"

typecheck: ## Type-check the panel inside its build container
	LEDGER_WEB_TYPECHECK=true $(COMPOSE) build web

obs-up: ## Start the observability container (Grafana on http://127.0.0.1:8703) and export telemetry to it
	LEDGER_TELEMETRY=true $(COMPOSE) $(OBSERVABILITY) up --detach --build --wait
	@echo "Grafana http://127.0.0.1:8703"

obs-down: ## Stop the observability container and switch telemetry export off
	$(COMPOSE) $(OBSERVABILITY) rm --stop --force observability
	LEDGER_TELEMETRY=false $(COMPOSE) up --detach --wait

events: ## Show the consumers of events, the movements projection and the drills
	@$(WORKER_OPERATION) $(WORKER_ENDPOINT); echo

projection-rebuild: ## Rebuild the movements projection from the start of its topic
	@$(WORKER_OPERATION) --post-data='{}' $(WORKER_ENDPOINT)/rebuild/movements-projection/now; echo

projection-fingerprint: ## The movements projection's fingerprint (BEFORE=<ISO instant> for entries recorded before it)
	@$(WORKER_OPERATION) $(WORKER_ENDPOINT)/fingerprint/$(BEFORE); echo

reprocess-failed: ## Apply once what a consumer's failed topic holds (CONSUMER=movements-projection, webhooks or reconciliation-movements)
	@$(WORKER_OPERATION) --post-data='{}' $(WORKER_ENDPOINT)/reprocess/$(CONSUMER)/all; echo

drill-on: ## Make a consumer refuse events on purpose, local stack only (CONSUMER=..., ORGANIZATION=<id> to narrow it)
	@$(WORKER_OPERATION) --post-data='{}' $(WORKER_ENDPOINT)/drill/$(CONSUMER)/$(or $(ORGANIZATION),on); echo

drill-off: ## Switch a consumer's drill off (CONSUMER=...)
	@$(WORKER_OPERATION) --post-data='{}' $(WORKER_ENDPOINT)/drill/$(CONSUMER)/off; echo

seals: ## What waits for a seal over the whole ledger
	@$(WORKER_OPERATION) $(SEALS_ENDPOINT); echo

seals-verify: ## Recompute every chain of seals (ORGANIZATION=<id> for one) and end with an error if anything does not match
	@out=$$($(WORKER_OPERATION) $(SEALS_ENDPOINT)/verify/$(or $(ORGANIZATION),all)) || exit 1; echo "$$out"; \
	case "$$out" in *'"ok":true'*) ;; *) echo "The seals do not match: see the first mismatch of each organization above." >&2; exit 1 ;; esac

invariants: ## Evaluate the invariants of every organization now (ORGANIZATION=<id> for one) and end with an error if a rule fails
	@out=$$($(WORKER_OPERATION) --post-data='{}' $(INVARIANTS_ENDPOINT)/$(or $(ORGANIZATION),all)) || exit 1; echo "$$out"; \
	case "$$out" in *'"ok":true'*) ;; *) echo "An invariant fails: see the organizations and rules above." >&2; exit 1 ;; esac
