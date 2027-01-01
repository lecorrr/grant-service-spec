// Before a change: what rests on the thing that somebody wants to change.
//   node tools/impact.ts RULE-05
// After it: how well the request had foreseen it. The files that its commits changed come from git.
//   git log --format= --name-only --grep '^Change: CR-03$' | node tools/impact.ts CR-03
import { existsSync, globSync, readFileSync } from "node:fs";
import { basename } from "node:path";
import { ids, read, readModels, readOperations, readRequirements } from "./project.ts";

/** Whatever has a name and names numbers. */
type Thing = { kind: string; name: string; id?: string; names: string[] };

const number = /\b(?:BR-\d\d|N?FR-\d\d|AC-N?\d\d\.\d+|RULE-\d\d|UC-\d\d|Q-\d\d|INT-\d+\.\d+|CR-\d\d)\b/g;
const [id = ""] = process.argv.slice(2);

if (/^CR-\d\d$/.test(id)) compare(id);
else if (ids(id, number)[0] === id) follow(id);
else {
  console.error("Which number? For example: make impact OF=RULE-05");
  process.exitCode = 1;
}

/** A requirement leads on to its criteria, and both to what was built and checked for them. */
function follow(start: string): void {
  const things = collect();
  const found = new Set<Thing>();
  const numbers = [start];
  for (const each of numbers) {
    for (const thing of things) {
      if (found.has(thing) || thing.id === start || !thing.names.includes(each)) continue;
      found.add(thing);
      if (thing.id && ["requirements", "criteria"].includes(thing.kind)) numbers.push(thing.id);
    }
  }
  console.log(`${start}\n`);
  for (const kind of new Set(things.map((thing) => thing.kind))) {
    const names = things.filter((thing) => thing.kind === kind && found.has(thing)).map((thing) => thing.name);
    if (names.length > 0) console.log(`${kind.padEnd(14)}${[...new Set(names)].join(", ")}`);
  }
  if (found.size === 0) console.log("Nothing names it.");
}

function collect(): Thing[] {
  const requirements = readRequirements();
  const sections = (kind: string, file: string, mark: string) =>
    read(file)
      .split(new RegExp(`^${mark} (?=[A-Z]+-\\d\\d\\. )`, "m"))
      .slice(1)
      .map((text) => numbered(kind, text.slice(0, text.indexOf(".")), text));
  const numbered = (kind: string, own: string, text: string): Thing => ({ kind, id: own, name: own, names: ids(text, number) });
  return [
    ...sections("goals", "analysis/vision.md", "###"),
    ...requirements.map(({ id: own, title, text }) => ({ ...numbered("requirements", own, text), name: `${own} ${title}` })),
    ...requirements.flatMap(({ id: owner, criteria }) =>
      criteria.map(({ id: own, text }) => numbered("criteria", own, `${owner} ${text}`)),
    ),
    ...sections("rules", "analysis/requirements/rules.md", "###"),
    ...sections("use cases", "analysis/use-cases.md", "##"),
    ...[...read("analysis/questions.md").matchAll(/^\| (Q-\d\d) \|.*$/gm)].map(([row, own = ""]) => numbered("questions", own, row)),
    ...requests().map((file) => numbered("changes", ids(file, number)[0] ?? "", read(file))),
    ...readModels().map(({ name, reasons }) => ({ kind: "process", name: `«${name}»`, names: reasons })),
    ...readOperations().map(({ name, reasons }) => ({ kind: "operations", name, names: reasons })),
    ...globSync("*/src/test/java/**/*.java").map((file) => ({
      kind: "tests",
      name: basename(file, ".java"),
      names: ids(read(file), number),
    })),
    ...(JSON.parse(read("postman/grants.postman_collection.json")) as { item: { name: string }[] }).item.map((folder) => ({
      kind: "scenarios",
      name: folder.name.replace(/:.*/, ""),
      names: ids(JSON.stringify(folder), number),
    })),
  ];
}

function requests(): string[] {
  return globSync("analysis/changes/CR-*.md").sort();
}

function compare(request: string): void {
  const file = requests().find((each) => each.includes(`/${request}-`));
  if (!file) {
    console.error(`There is no ${request} in analysis/changes`);
    process.exitCode = 1;
    return;
  }
  const places = foreseen(read(file));
  // What the tools write themselves, and the record of the changes, nobody has to foresee.
  const written = /\.svg$|^analysis\/(traceability\.md|changes\/)|^CHANGELOG\.md$/;
  const changed = [...new Set(readFileSync(0, "utf8").split("\n"))].filter((each) => each && !written.test(each)).sort();
  const covers = (place: string, each: string) => (place.endsWith("/") ? each.startsWith(place) : each === place);
  const surprises = changed.filter((each) => !places.some((place) => covers(place, each)));
  const untouched = places.filter((place) => !changed.some((each) => covers(place, each)));
  if (changed.length === 0) console.log(`${request}: no commit has named it yet. Foreseen places: ${places.length}`);
  else {
    console.log(`${request}: ${places.length - untouched.length} of ${places.length} foreseen places have changed`);
    console.log(`${changed.length - surprises.length} of ${changed.length} changed files had been foreseen`);
  }
  const tell = (title: string, list: string[]) => list.length > 0 && console.log(`\n${title}\n${list.map((each) => `  ${each}`).join("\n")}`);
  if (changed.length > 0) tell("Foreseen, but untouched:", untouched);
  tell("Changed, but not foreseen:", surprises);
  tell("Foreseen, but not there:", places.filter((place) => !existsSync(place)));
}

/** The first column of the table about the impact. The beginning of the path to the code is left out there. */
function foreseen(text: string): string[] {
  const [, impact = ""] = /^## Вплив\n([^]*?)(?=^## )/m.exec(text) ?? [];
  const beginnings = ["", "service/src/main/java/lab/grants/", "service/src/test/java/lab/grants/"];
  return [...impact.matchAll(/^\| (`.+?`) \| /gm)]
    .flatMap(([, cell = ""]) => [...cell.matchAll(/`([^`]+)`/g)].map(([, place = ""]) => place))
    .map((place) => beginnings.map((each) => each + place).find((each) => existsSync(each)) ?? place);
}
