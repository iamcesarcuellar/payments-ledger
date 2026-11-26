# Local stack of payments-ledger. Every target acts only on the compose project "payments-ledger".
SHELL := /bin/sh
COMPOSE := docker compose
OBSERVABILITY := --profile observability
DEMO := --profile demo

# Telemetry export follows the observability container: on while it runs, off otherwise.
LEDGER_TELEMETRY ?= $(if $(shell $(COMPOSE) $(OBSERVABILITY) ps --quiet --status running observability 2>/dev/null),true,false)
export LEDGER_TELEMETRY

.DEFAULT_GOAL := help
.PHONY: help up down clean logs ps demo typecheck obs-up obs-down

help: ## List the available targets
	@grep -E '^[a-z-]+:.*## ' $(MAKEFILE_LIST) | awk 'BEGIN {FS = ":.*## "}; {printf "  %-10s %s\n", $$1, $$2}'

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
