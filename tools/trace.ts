// Follows every requirement from its goal to the runs that proved it, and writes analysis/traceability.md. With --check
// it only says whether the page is still true. The tests and the scenarios have to run first: this reads their reports.
import { existsSync, globSync, writeFileSync } from "node:fs";
import { XMLParser } from "fast-xml-parser";
import project from "./package.json" with { type: "json" };
import { ids, type Part, read, readModels, readOperations, readRequirements } from "./project.ts";

type Criterion = { id: string; text: string; tests: Set<string>; scenarios: Set<string> };
type Case = { name: string; classname: string; failure?: unknown; error?: unknown; skipped?: unknown };

const page = "analysis/traceability.md";
const version = project.version.split(".").slice(0, 2).join(".");
const problems: string[] = [];

const goals = new Set(ids(read("analysis/vision.md"), /(?<=^### )BR-\d\d/gm));
const statements = new Set(globSync("analysis/interviews/*.md").flatMap((file) => ids(read(file), /(?<=^\| )INT-\d+\.\d+/gm)));
const requirements = readRequirements().map((each) => ({
  ...each,
  steps: [] as string[],
  operations: [] as string[],
  criteria: each.criteria.map((criterion): Criterion => ({ ...criterion, tests: new Set(), scenarios: new Set() })),
}));
const criteria = new Map(requirements.flatMap((each) => each.criteria.map((criterion) => [criterion.id, criterion])));

for (const { id, goals: aims, sources, criteria: checks } of requirements) {
  if (aims.length === 0) problems.push(`${id} serves no goal`);
  if (checks.length === 0) problems.push(`${id} has no criterion`);
  for (const goal of aims) if (!goals.has(goal)) problems.push(`${id} names ${goal}, which is not in vision.md`);
  for (const source of sources) if (!statements.has(source)) problems.push(`${id} names ${source}, which nobody said`);
}
for (const goal of goals) if (!requirements.some((each) => each.goals.includes(goal))) problems.push(`nothing serves ${goal}`);

for (const step of readModels()) askedBy(step).forEach((each) => each.steps.push(step.name));
for (const operation of readOperations()) {
  if (operation.reasons.length === 0) problems.push(`no requirement asks for ${operation.name}`);
  askedBy(operation).forEach((each) => each.operations.push(operation.name));
}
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

function askedBy({ place, reasons }: Part) {
  return reasons
    .filter((id) => !id.startsWith("RULE"))
    .flatMap((id) => {
      const requirement = requirements.find((each) => each.id === id);
      if (!requirement) problems.push(`${place} names ${id}, which is not a requirement`);
      return requirement ?? [];
    });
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
  // The requirements link to their neighbours, and this page lies one folder above them.
  const fromHere = (words: string) => words.replace(/\]\((?=[\w-]+\.md)/g, "](requirements/");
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
    ...checks.map(({ id, text: words, tests, scenarios }) => row(`**${id}** ${fromHere(words)}`, code(tests), list(scenarios))),
    "",
    "## Заплановано на пізніше",
    "",
    row("Вимога", "Мета", "Хто сказав", "Версія"),
    "|---|---|---|---|",
    ...later.map((each) => row(`[${each.id}](${each.link}) ${each.title}`, list(each.goals), list(each.sources), each.version)),
    "",
  ].join("\n");
}
