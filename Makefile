# Everything a person starts by hand. "make" alone lists it.
SHELL := /bin/bash
.SHELLFLAGS := -euo pipefail -c
.DEFAULT_GOAL := help

MVN := ./mvnw --batch-mode --no-transfer-progress
ME := --user "$$(id -u):$$(id -g)"
# A tool sees this repository and has no network that it could send anything to.
IN_REPO := docker run --rm --network none $(ME) --volume "$$PWD:/repo"
TOOLS := $(IN_REPO) grant-service-spec/tools

.PHONY: help up down check documents java tables pictures tools

help: ## this list
	@awk -F ':.*## ' '/^[a-z]+:.*## / {printf "  %-12s%s\n", $$1, $$2}' $(MAKEFILE_LIST)

# --- the stand

up: ## starts the stand with what is in its database (needs only Docker)
	scripts/secrets.sh
	docker compose up --detach --build --wait

down: ## stops the stand and keeps its data
	docker compose down

# --- the checks

check: documents java ## everything at once: documents and code (needs JDK 21 and Docker)

documents: tools ## looks whether the models, the pictures, the tables and the links are in order
	$(TOOLS) tsc -p tools
	$(TOOLS) bpmnlint -c tools/.bpmnlintrc analysis/processes/as-is.bpmn analysis/processes/to-be.bpmn
	$(TOOLS) node tools/draw.ts --check
	$(TOOLS) node tools/tables.ts --check
	$(TOOLS) node tools/links.ts

java: ## builds the service and runs its tests, with a real database in Docker
	$(MVN) verify

# --- what the tools write into the documents

tables: tools ## prints the decision tables of the engine into rules.md
	$(TOOLS) node tools/tables.ts

pictures: ## draws the diagrams again after their sources have changed
	docker build --quiet --target uml --tag grant-service-spec/uml .
	docker build --quiet --target pictures --tag grant-service-spec/pictures .
	$(IN_REPO) --workdir /repo/analysis/uml grant-service-spec/uml -tsvg -nometadata '*.puml'
	$(IN_REPO) grant-service-spec/pictures node tools/draw.ts

tools:
	docker build --quiet --target tools --tag grant-service-spec/tools .
