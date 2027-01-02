// What the documents say about one another by their numbers, for the tools that follow one from the other.
import { globSync, readFileSync } from "node:fs";
import { basename } from "node:path";
import { XMLParser } from "fast-xml-parser";
import { parse } from "yaml";

export type Requirement = {
  id: string;
  title: string;
  /** From the folder "analysis". */
  link: string;
  /** Everything but the criteria. */
  text: string;
  goals: string[];
  sources: string[];
  version: string;
  criteria: { id: string; text: string }[];
};
/** A step of the process, a decision table or an operation of the API, with the numbers that it is there for. */
export type Part = { name: string; place: string; reasons: string[] };
/** A request for a change. */
export type Change = { id: string; title: string; file: string; who: string; state: string; version: string; text: string };

export const read = (file: string) => readFileSync(file, "utf8");
export const ids = (text: string, pattern: RegExp) => [...new Set(text.match(pattern) ?? [])];

export function readRequirements(): Requirement[] {
  return ["requirements/functional.md", "requirements/non-functional.md"].flatMap((file) =>
    read(`analysis/${file}`)
      .split(/^### /m)
      .slice(1)
      .map((section) => {
        const [heading = "", ...rest] = section.split("\n");
        const body = rest.join("\n");
        const [, id = "", title = ""] = /^(N?FR-\d\d)\. (.+)$/.exec(heading) ?? [];
        const [, version = ""] = /Версія:\s(\d+\.\d+)/.exec(body) ?? [];
        if (!id || !version) throw new Error(`${file}: "${heading}" has no id or no version`);
        const criteria = [...body.matchAll(/^- \*\*(AC-N?\d\d\.\d+)\*\* ([^]*?)(?=\n- |\n\n|$(?![^]))/gm)];
        return {
          id,
          title,
          link: `${file}#${anchor(heading)}`,
          text: body.replace(/^- \*\*AC-[^]*?(?=\n\n|$(?![^]))/gm, ""),
          goals: ids(body, /BR-\d\d/g),
          sources: ids(body, /INT-\d+\.\d+/g),
          version,
          criteria: criteria.map(([, criterion = "", words = ""]) => ({ id: criterion, text: words.replace(/\s+/g, " ").trim() })),
        };
      }),
  );
}

export function readChanges(): Change[] {
  const states = ["оцінюємо", "прийнято", "зроблено", "відкладено", "відхилено"];
  return globSync("analysis/changes/CR-*.md").sort().map((file) => {
    const text = read(file);
    const find = (pattern: RegExp, what: string): string => {
      const [, found] = pattern.exec(text) ?? [];
      if (!found) throw new Error(`${file} does not say: ${what}`);
      return found;
    };
    const field = (name: string) => find(new RegExp(`^\\| ${name} \\| (.+) \\|$`, "m"), name);
    if (!states.includes(field("Стан"))) throw new Error(`${file}: there is no state "${field("Стан")}"`);
    return {
      id: basename(file).slice(0, 5),
      title: find(/^# (.+)$/m, "title"),
      file,
      who: field("Хто просить"),
      state: field("Стан"),
      version: field("Версія"),
      text,
    };
  });
}

/** The anchor that GitHub gives to a heading. */
export function anchor(heading: string): string {
  return heading.toLowerCase().replace(/[^\p{L}\p{N}\p{M} _-]/gu, "").replaceAll(" ", "-");
}

/** Every step and every decision table says in its description what it is there for. */
export function readModels(): Part[] {
  const parser = new XMLParser({ ignoreAttributes: false, attributeNamePrefix: "", removeNSPrefix: true });
  const found: Part[] = [];
  for (const file of ["analysis/processes/to-be.bpmn", ...globSync("analysis/processes/*.dmn").sort()]) {
    visit(parser.parse(read(file)), ({ name, documentation, description }) => {
      const about = documentation ?? description;
      if (typeof about !== "string" || typeof name !== "string") return;
      found.push({ name, place: `${file}: "${name}"`, reasons: ids(about, /N?FR-\d\d|RULE-\d\d/g) });
    });
  }
  return found;
}

function visit(node: unknown, act: (element: Record<string, unknown>) => void): void {
  if (Array.isArray(node)) for (const each of node) visit(each, act);
  else if (typeof node === "object" && node !== null) {
    act(node as Record<string, unknown>);
    for (const child of Object.values(node)) visit(child, act);
  }
}

export function readOperations(): Part[] {
  type Operation = { operationId?: string; "x-requirements"?: string[] };
  const { paths } = parse(read("analysis/api/v2.openapi.yaml")) as { paths: Record<string, Record<string, Operation>> };
  return Object.values(paths)
    .flatMap((path) => Object.values(path))
    .flatMap(({ operationId, "x-requirements": reasons = [] }) =>
      operationId ? [{ name: operationId, place: operationId, reasons }] : [],
    );
}
