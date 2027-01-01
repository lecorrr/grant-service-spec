// Prints into the documents what is kept elsewhere: the decision tables that the engine runs into rules.md, and the heads
// of the requests for a change into their register. With --check it only says whether both are still the same.
import { globSync, readFileSync, writeFileSync } from "node:fs";
import { basename } from "node:path";
import { XMLParser } from "fast-xml-parser";

type Cell = { text: string };
type Rule = { description: string; inputEntry: Cell[]; outputEntry: Cell[] };
type Table = { hitPolicy: string; input: { label: string }[]; output: { label: string }[]; rule: Rule[] };
type Decision = { name: string; decisionTable: Table };

const lists = new Set(["decision", "input", "output", "rule", "inputEntry", "outputEntry"]);
const parser = new XMLParser({
  ignoreAttributes: false,
  attributeNamePrefix: "",
  parseTagValue: false,
  isArray: (name) => lists.has(name),
});
const policies: Record<string, string> = {
  COLLECT: "Спрацьовують усі рядки, що підходять.",
  UNIQUE: "Підходить рівно один рядок.",
};

function print(file: string): string {
  const model = parser.parse(readFileSync(`analysis/processes/${file}`, "utf8")) as { definitions: { decision: Decision[] } };
  return model.definitions.decision
    .map(({ name, decisionTable: { hitPolicy, input, output, rule } }) => {
      const policy = policies[hitPolicy];
      if (!policy) throw new Error(`${file}: no words for the hit policy ${hitPolicy}`);
      const head = [...input, ...output].map(({ label }) => label);
      const rows = rule.map((each) => [
        ...[...each.inputEntry, ...each.outputEntry].map(({ text }) => (text ? `\`${text}\`` : "будь-що")),
        each.description,
      ]);
      return [
        `**${name}.** ${policy}`,
        "",
        `| ${[...head, "Пояснення"].join(" | ")} |`,
        `|${"---|".repeat(head.length + 1)}`,
        ...rows.map((row) => `| ${row.join(" | ")} |`),
      ].join("\n");
    })
    .join("\n\n");
}

function requests(): string {
  const states = ["оцінюємо", "прийнято", "зроблено", "відкладено", "відхилено"];
  const rows = globSync("analysis/changes/CR-*.md").sort().map((file) => {
    const text = readFileSync(file, "utf8");
    const find = (pattern: RegExp, what: string): string => {
      const [, found] = pattern.exec(text) ?? [];
      if (!found) throw new Error(`${file} does not say: ${what}`);
      return found;
    };
    const field = (name: string) => find(new RegExp(`^\\| ${name} \\| (.+) \\|$`, "m"), name);
    if (!states.includes(field("Стан"))) throw new Error(`${file}: there is no state "${field("Стан")}"`);
    return [`[${find(/^# (.+)$/m, "title")}](${basename(file)})`, field("Хто просить"), field("Стан"), field("Версія")];
  });
  return [["Запит", "Хто просить", "Стан", "Версія"], ["---", "---", "---", "---"], ...rows].map((row) => `| ${row.join(" | ")} |`).join("\n");
}

const pages = {
  "analysis/requirements/rules.md": (text: string) =>
    text.replace(
      /(<!-- table: (\S+) -->\n)[^]*?(<!-- \/table -->)/g,
      (_, start: string, file: string, end: string) => `${start}\n${print(file)}\n\n${end}`,
    ),
  "analysis/changes/README.md": (text: string) =>
    text.replace(/(<!-- changes -->\n)[^]*?(<!-- \/changes -->)/, (_, start: string, end: string) => `${start}\n${requests()}\n\n${end}`),
};

for (const [page, print] of Object.entries(pages)) {
  const before = readFileSync(page, "utf8");
  const after = print(before);
  if (after === before) {
    console.log(`the tables in ${page} are up to date`);
  } else if (process.argv.includes("--check")) {
    console.error(`${page} shows tables that are out of date. Print them with: make tables`);
    process.exitCode = 1;
  } else {
    writeFileSync(page, after);
    console.log(`printed the tables into ${page}`);
  }
}
