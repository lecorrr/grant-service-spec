# Everything a person starts by hand. "make" alone lists it.
SHELL := /bin/bash
.SHELLFLAGS := -euo pipefail -c
.DEFAULT_GOAL := help

# The service and the letters service do not need each other, so their tests run at the same time.
MVN := ./mvnw --batch-mode --no-transfer-progress --threads 2
ME := --user "$$(id -u):$$(id -g)"
# A tool sees this repository and has no network that it could send anything to.
IN_REPO := docker run --rm --network none $(ME) --volume "$$PWD:/repo"
TOOLS := $(IN_REPO) grant-service-spec/tools

.PHONY: help demo up drill down check documents java impact board trace tables pictures audit tools

help: ## this list
	@awk -F ':.*## ' '/^[a-z]+:.*## / {printf "  %-12s%s\n", $$1, $$2}' $(MAKEFILE_LIST)

# --- the stand

demo: ## plays all scenarios on an empty stand and leaves it running (needs only Docker)
	scripts/secrets.sh
	docker compose --profile by-hand build
	docker compose down --volumes
	docker compose up --detach --wait
	mkdir -p reports
	docker compose run --rm --no-TTY $(ME) story
	@echo
	@echo "Every application on the diagram: http://$$(docker compose port service 8420)/operaton/app/cockpit/default/"
	@echo "The user is observer, the password is COCKPIT_PASSWORD in .env."
	@echo "The letters that the applicants got: http://$$(docker compose port mail 8025)/"
	@echo "Next: make drill"

up: ## starts the stand with what is in its database
	scripts/secrets.sh
	docker compose up --detach --build --wait

drill: ## breaks the stand in five ways while applications and letters are on their way (two minutes)
	scripts/drill.sh

down: ## stops the stand and keeps its data
	docker compose down

# --- the checks

check: documents java demo ## what the pipeline runs: documents, code, scenarios, traceability (needs JDK 21 and Docker)
	$(TOOLS) node tools/trace.ts --check

documents: tools ## looks whether the models, the pictures, the tables, the contracts and the links are in order
	$(TOOLS) tsc -p tools
	$(TOOLS) node --test --test-reporter=dot tools/board.test.ts
	$(TOOLS) bpmnlint -c tools/.bpmnlintrc analysis/processes/as-is.bpmn analysis/processes/to-be.bpmn
	$(TOOLS) node tools/draw.ts --check
	$(TOOLS) node tools/tables.ts --check
	$(TOOLS) node tools/contracts.ts
	$(TOOLS) node tools/links.ts
	docker build --quiet --target oasdiff --tag grant-service-spec/oasdiff .
	git show v0.2.0:analysis/api/openapi.yaml | docker run --rm --interactive --network none \
		--volume "$$PWD/analysis/api:/api:ro" grant-service-spec/oasdiff breaking - /api/v1.openapi.yaml \
		--severity-levels /api/what-breaks.txt --fail-on WARN

# From scratch, because trace.ts reads the reports, and a test that is gone must not go on proving anything.
java: ## builds the service and runs its tests, with a real database in Docker
	$(MVN) clean verify

# Compiled, because Maven cannot list what a service uses before the modules that it shares with others are there.
audit: tools ## asks whether a library has a known serious hole (needs the network)
	docker run --rm grant-service-spec/tools node tools/audit.ts
	$(MVN) --quiet compile
	docker build --quiet --target trivy --tag grant-service-spec/trivy .
	for service in service letters; do \
		docker run --rm --volume "$$PWD/$$service/target/classes/META-INF/sbom:/sbom:ro" grant-service-spec/trivy \
			sbom --quiet --severity HIGH,CRITICAL --exit-code 1 /sbom/application.cdx.json; \
	done

# --- what the tools find in the documents and write into them

# A commit names the request that it belongs to in its last line: "Change: CR-03".
impact: tools ## what rests on a number (OF=RULE-05), or how well a finished change was foreseen (OF=CR-03)
	git log --format= --name-only --grep '^Change: $(OF)$$' | \
		$(IN_REPO) --interactive grant-service-spec/tools node tools/impact.ts $(OF)

# This one sends documents to somebody else's server. It sees them and its own two settings, but no password of the stand.
board: tools ## shows what the board in ClickUp does not have yet, SEND=yes sends it (analysis/changes/README.md)
	@git diff --quiet origin/main -- analysis || \
		{ echo "analysis is not what GitHub has, and the links on the board lead there. Push first." >&2; exit 1; }
	docker run --rm $(addprefix --env-file ,$(wildcard .clickup)) --volume "$$PWD/analysis:/repo/analysis:ro" \
		grant-service-spec/tools node tools/board.ts $(if $(filter yes,$(SEND)),--send)

trace: tools ## writes analysis/traceability.md from the last run of the tests and the scenarios
	$(TOOLS) node tools/trace.ts

tables: tools ## prints the decision tables of the engine and the register of changes into the documents
	$(TOOLS) node tools/tables.ts

pictures: ## draws the diagrams again after their sources have changed
	docker build --quiet --target uml --tag grant-service-spec/uml .
	docker build --quiet --target pictures --tag grant-service-spec/pictures .
	$(IN_REPO) --workdir /repo/analysis/uml grant-service-spec/uml -tsvg -nometadata '*.puml'
	$(IN_REPO) grant-service-spec/pictures node tools/draw.ts

tools:
	docker build --quiet --target tools --tag grant-service-spec/tools .
