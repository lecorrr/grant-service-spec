// Prints into the documents what is kept elsewhere: the decision tables that the engine runs into rules.md, and the heads
// of the requests for a change into their register. With --check it only says whether both are still the same.
import { readFileSync, writeFileSync } from "node:fs";
import { basename } from "node:path";
import { XMLParser } from "fast-xml-parser";
import { readChanges } from "./project.ts";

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
  const rows = readChanges().map(({ title, file, who, state, version }) => [`[${title}](${basename(file)})`, who, state, version]);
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
