// Follows every requirement from its goal to the runs that proved it, and writes analysis/traceability.md. With --check
// it only says whether the page is still true. The tests and the scenarios have to run first: this reads their reports.
import { existsSync, globSync, readFileSync, writeFileSync } from "node:fs";
import { XMLParser } from "fast-xml-parser";
import { parse } from "yaml";
import project from "./package.json" with { type: "json" };

type Criterion = { id: string; text: string; tests: Set<string>; scenarios: Set<string> };
type Requirement = {
  id: string;
  title: string;
  link: string;
  goals: string[];
  sources: string[];
  version: string;
  steps: string[];
  operations: string[];
  criteria: Criterion[];
};
type Case = { name: string; classname: string; failure?: unknown; error?: unknown; skipped?: unknown };

const page = "analysis/traceability.md";
const version = project.version.split(".").slice(0, 2).join(".");
const problems: string[] = [];
const read = (file: string) => readFileSync(file, "utf8");
const ids = (text: string, pattern: RegExp) => [...new Set(text.match(pattern) ?? [])];

const goals = new Set(ids(read("analysis/vision.md"), /(?<=^### )BR-\d\d/gm));
const statements = new Set(globSync("analysis/interviews/*.md").flatMap((file) => ids(read(file), /(?<=^\| )INT-\d+\.\d+/gm)));
const requirements = ["functional", "non-functional"].flatMap((name) => readRequirements(`requirements/${name}.md`));
const criteria = new Map(requirements.flatMap((each) => each.criteria.map((criterion) => [criterion.id, criterion])));

for (const { id, goals: aims, sources, criteria: checks } of requirements) {
  if (aims.length === 0) problems.push(`${id} serves no goal`);
  if (checks.length === 0) problems.push(`${id} has no criterion`);
  for (const goal of aims) if (!goals.has(goal)) problems.push(`${id} names ${goal}, which is not in vision.md`);
  for (const source of sources) if (!statements.has(source)) problems.push(`${id} names ${source}, which nobody said`);
}
for (const goal of goals) if (!requirements.some((each) => each.goals.includes(goal))) problems.push(`nothing serves ${goal}`);

readModels();
readContract();
readTests();
readScenarios();

const due = requirements.filter((each) => each.version <= version);
const checks = due.flatMap((each) => each.criteria);
const proven = checks.filter(isProven);
for (const { id, text } of checks.filter((each) => !isProven(each))) problems.push(`nothing has proven ${id}: ${text}`);

const text = write();
if (problems.length > 0) {
  console.error(problems.join("\n"));
  process.exitCode = 1;
} else if (existsSync(page) && read(page) === text) {
  console.log(`${proven.length} of ${checks.length} criteria of version ${version} are proven, as ${page} says`);
} else if (process.argv.includes("--check")) {
  console.error(`${page} is out of date. Write it with: make trace`);
  process.exitCode = 1;
} else {
  writeFileSync(page, text);
  console.log(`${proven.length} of ${checks.length} criteria of version ${version} are proven; wrote ${page}`);
}

function isProven({ tests, scenarios }: Criterion): boolean {
  return tests.size + scenarios.size > 0;
}

function readRequirements(file: string): Requirement[] {
  return read(`analysis/${file}`)
    .split(/^### /m)
    .slice(1)
    .map((section) => {
      const [heading = "", ...rest] = section.split("\n");
      const body = rest.join("\n");
      const [, id = "", title = ""] = /^(N?FR-\d\d)\. (.+)$/.exec(heading) ?? [];
      const [, since = ""] = /Версія: (\d+\.\d+)/.exec(body) ?? [];
      if (!id || !since) throw new Error(`${file}: "${heading}" has no id or no version`);
      const anchor = heading.toLowerCase().replace(/[^\p{L}\p{N}\p{M} _-]/gu, "").replaceAll(" ", "-");
      return {
        id,
        title,
        link: `${file}#${anchor}`,
        goals: ids(body, /BR-\d\d/g),
        sources: ids(body, /INT-\d+\.\d+/g),
        version: since,
        steps: [],
        operations: [],
        criteria: [...body.matchAll(/^- \*\*(AC-N?\d\d\.\d+)\*\* ([^]*?)(?=\n- |\n\n|$(?![^]))/gm)].map(([, criterion = "", words = ""]) => ({
          id: criterion,
          text: words.replace(/\s+/g, " ").replace(/\]\((?=[\w-]+\.md)/g, "](requirements/").trim(),
          tests: new Set<string>(),
          scenarios: new Set<string>(),
        })),
      };
    });
}

function find(id: string, place: string): Requirement | undefined {
  const requirement = requirements.find((each) => each.id === id);
  if (!requirement) problems.push(`${place} names ${id}, which is not a requirement`);
  return requirement;
}

/** Every step and every decision table says in its description which requirements it is there for. */
function readModels(): void {
  const parser = new XMLParser({ ignoreAttributes: false, attributeNamePrefix: "", removeNSPrefix: true });
  for (const file of ["analysis/processes/to-be.bpmn", ...globSync("analysis/processes/*.dmn").sort()]) {
    visit(parser.parse(read(file)), (element) => {
      const about = element.documentation ?? element.description;
      if (typeof about !== "string" || typeof element.name !== "string") return;
      for (const id of ids(about, /N?FR-\d\d/g)) find(id, `${file}: "${element.name}"`)?.steps.push(element.name);
    });
  }
}

function visit(node: unknown, act: (element: Record<string, unknown>) => void): void {
  if (Array.isArray(node)) for (const each of node) visit(each, act);
  else if (typeof node === "object" && node !== null) {
    act(node as Record<string, unknown>);
    for (const child of Object.values(node)) visit(child, act);
  }
}

function readContract(): void {
  type Operation = { operationId?: string; "x-requirements"?: string[] };
  const { paths } = parse(read("analysis/api/openapi.yaml")) as { paths: Record<string, Record<string, Operation>> };
  for (const operation of Object.values(paths).flatMap((path) => Object.values(path))) {
    if (!operation.operationId) continue;
    const reasons = operation["x-requirements"] ?? [];
    if (reasons.length === 0) problems.push(`no requirement asks for ${operation.operationId}`);
    for (const id of reasons) find(id, operation.operationId)?.operations.push(operation.operationId);
  }
}

function readTests(): void {
  const parser = new XMLParser({ ignoreAttributes: false, attributeNamePrefix: "", isArray: (name) => name === "testcase" });
  const reports = globSync("*/target/{surefire,failsafe}-reports/TEST-*.xml");
  if (reports.length === 0) problems.push("the tests have left no reports: make java");
  for (const report of reports) {
    const { testsuite } = parser.parse(read(report)) as { testsuite: { testcase?: Case[] } };
    for (const { name, classname, failure, error, skipped } of testsuite.testcase ?? []) {
      const test = classname.replace(/.*\./, "");
      const passed = failure === undefined && error === undefined && skipped === undefined;
      prove(name, `${test}: ${name}`, passed, (criterion) => criterion.tests.add(test));
    }
  }
}

function readScenarios(): void {
  type Result = { scenario: string; request: string; check: string; passed: boolean };
  if (!existsSync("reports/story.json")) {
    problems.push("the scenarios have left no report: make demo");
    return;
  }
  for (const { scenario, request, check, passed } of JSON.parse(read("reports/story.json")) as Result[]) {
    prove(check, `${request}: ${check}`, passed, (criterion) => criterion.scenarios.add(scenario.replace(/:.*/, "")));
  }
}

function prove(name: string, place: string, passed: boolean, remember: (criterion: Criterion) => void): void {
  if (!passed) problems.push(`did not pass: ${place}`);
  for (const id of ids(name, /AC-N?\d\d\.\d+/g)) {
    const criterion = criteria.get(id);
    if (!criterion) problems.push(`${place} names ${id}, which is not a criterion`);
    else if (passed) remember(criterion);
  }
}

function write(): string {
  const row = (...cells: string[]) => `| ${cells.join(" | ")} |`;
  const list = (items: Iterable<string>) => [...new Set(items)].join(", ") || "–";
  const code = (items: Iterable<string>) => list([...items].sort().map((item) => `\`${item}\``));
  const later = requirements.filter((each) => each.version > version);
  return [
    "# Простежуваність",
    "",
    "Цю сторінку пише `make trace` з вимог, схем, контракту та звітів про запуск тестів і сценаріїв Postman. `make check`",
    "не пройде, якщо критерій ніхто не довів, якщо тест посилається на критерій, якого немає, або якщо сторінка застаріла.",
    "",
    `**Версія ${version}: критеріїв приймання ${checks.length}, доведено запуском ${proven.length}.**`,
    "",
    "## Від мети до реалізації",
    "",
    row("Вимога", "Мета", "Хто сказав", "Крок процесу або таблиця", "Операція API", "Доведено"),
    "|---|---|---|---|---|---|",
    ...due.map((each) =>
      row(
        `[${each.id}](${each.link}) ${each.title}`,
        list(each.goals),
        list(each.sources),
        list(each.steps),
        code(each.operations),
        `${each.criteria.filter(isProven).length} з ${each.criteria.length}`,
      ),
    ),
    "",
    "## Чим доведено кожен критерій",
    "",
    row("Критерій", "Тести", "Сценарії Postman"),
    "|---|---|---|",
    ...checks.map(({ id, text: words, tests, scenarios }) => row(`**${id}** ${words}`, code(tests), list(scenarios))),
    "",
    "## Заплановано на пізніше",
    "",
    row("Вимога", "Мета", "Хто сказав", "Версія"),
    "|---|---|---|---|",
    ...later.map((each) => row(`[${each.id}](${each.link}) ${each.title}`, list(each.goals), list(each.sources), each.version)),
    "",
  ].join("\n");
}
