# Everything a person starts by hand. "make" alone lists it.
SHELL := /bin/bash
.SHELLFLAGS := -euo pipefail -c
.DEFAULT_GOAL := help

ME := --user "$$(id -u):$$(id -g)"
# A tool sees this repository and has no network that it could send anything to.
IN_REPO := docker run --rm --network none $(ME) --volume "$$PWD:/repo"
TOOLS := $(IN_REPO) grant-service-spec/tools

.PHONY: help check documents tables pictures tools

help: ## this list
	@awk -F ':.*## ' '/^[a-z]+:.*## / {printf "  %-12s%s\n", $$1, $$2}' $(MAKEFILE_LIST)

# --- the checks

check: documents ## everything at once (needs Docker)

documents: tools ## looks whether the models, the pictures, the tables and the links are in order
	$(TOOLS) tsc -p tools
	$(TOOLS) bpmnlint -c tools/.bpmnlintrc analysis/processes/as-is.bpmn analysis/processes/to-be.bpmn
	$(TOOLS) node tools/draw.ts --check
	$(TOOLS) node tools/tables.ts --check
	$(TOOLS) node tools/links.ts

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
