// Prints the decision tables that the engine runs into rules.md, between the marks "table" and "/table". With --check it
// only says whether they are still the same.
import { readFileSync, writeFileSync } from "node:fs";
import { XMLParser } from "fast-xml-parser";

type Cell = { text: string };
type Rule = { description: string; inputEntry: Cell[]; outputEntry: Cell[] };
type Table = { hitPolicy: string; input: { label: string }[]; output: { label: string }[]; rule: Rule[] };
type Decision = { name: string; decisionTable: Table };

const page = "analysis/requirements/rules.md";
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

const before = readFileSync(page, "utf8");
const after = before.replace(
  /(<!-- table: (\S+) -->\n)[^]*?(<!-- \/table -->)/g,
  (_, start: string, file: string, end: string) => `${start}\n${print(file)}\n\n${end}`,
);
if (after === before) {
  console.log("the decision tables in rules.md are those of the engine");
} else if (process.argv.includes("--check")) {
  console.error(`${page} shows other decision tables than the engine runs. Print them with: make tables`);
  process.exitCode = 1;
} else {
  writeFileSync(page, after);
  console.log(`printed the decision tables into ${page}`);
}
