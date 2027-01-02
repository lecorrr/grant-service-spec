// Shows the people of the agency what is in this repository at the place where they work: every request for a change as a
// task of a list in ClickUp, and the documents as pages of one document beside them. It goes one way only. Comments,
// dates and who takes care of something are theirs, and this tool neither reads nor changes them.
//   CLICKUP_LIST=https://app.clickup.com/1/v/li/2 CLICKUP_TOKEN=pk_... node tools/board.ts          says what is missing
//   ... node tools/board.ts --send                                                                  sends it
import { createHash } from "node:crypto";
import { ClickUp, type PageText, type Status, type TaskText } from "./clickup.ts";
import { read, readChanges } from "./project.ts";

/** Something that ClickUp does not show yet. */
export type Step = { what: string; send: () => Promise<unknown> };

const home = "https://github.com/lecorrr/grant-service-spec/blob/main/";
const library = "Дім із запасом: аналітика";

export async function missing(clickup: ClickUp): Promise<Step[]> {
  return [...(await missingTasks(clickup)), ...(await missingPages(clickup))];
}

async function missingTasks(clickup: ClickUp): Promise<Step[]> {
  const statuses = await clickup.statuses();
  const tasks = await clickup.tasks();
  return readChanges().flatMap(({ id, title, file, state, text }): Step[] => {
    const status = statusFor(state, statuses);
    const content = abroad(file, text);
    const print = fingerprint(title, content);
    const wanted: TaskText = { name: title, status, markdown_content: `${content}\n\nВідбиток тексту: ${print}` };

    const [task, another] = tasks.filter(({ name }) => name.startsWith(`${id}.`));
    if (!task) return [{ what: `${id}: new, "${status}"`, send: () => clickup.createTask(wanted) }];
    const [, before] = /Відбиток тексту: (\w+)/.exec(task.description ?? "") ?? [];
    // Another project may have a CR-01, too, and its text would be lost.
    if (another || !before) throw new Error(`${id}: the list has a task of this number that this tool has not written`);

    const steps: Step[] = [];
    if (before !== print) {
      const { name, markdown_content } = wanted;
      steps.push({ what: `${id}: new text`, send: () => clickup.updateTask(task.id, { name, markdown_content }) });
    }
    if (task.status.status !== status) {
      const what = `${id}: "${task.status.status}" becomes "${status}"`;
      steps.push({ what, send: () => clickup.updateTask(task.id, { status }) });
    }
    return steps;
  });
}

async function missingPages(clickup: ClickUp): Promise<Step[]> {
  let document = await clickup.findDocument(library);
  const pages = document ? await clickup.pages(document) : [];
  const steps: Step[] = [];
  if (!document) {
    steps.push({ what: `«${library}»: new document`, send: async () => (document = await clickup.createDocument(library)) });
  }
  for (const file of documents()) {
    const [, name = ""] = /^# (.+)$/m.exec(read(file)) ?? [];
    const content = abroad(file, read(file));
    const wanted: PageText = { name, sub_title: `${file}, відбиток тексту: ${fingerprint(name, content)}`, content };
    const page = pages.find((each) => each.sub_title?.startsWith(`${file},`));
    if (!page) steps.push({ what: `${file}: new page`, send: () => clickup.createPage(document ?? "", wanted) });
    else if (page.sub_title !== wanted.sub_title) {
      steps.push({ what: `${file}: new text`, send: () => clickup.updatePage(document ?? "", page.id, wanted) });
    }
  }
  return steps;
}

/** All that the index of the analysis leads to, in its order. */
export function documents(): string[] {
  const rows = read("analysis/README.md").match(/^\|.*\|$/gm) ?? [];
  const links = rows.flatMap((row) => [...row.matchAll(/\]\(([^)#]+\.md)\)/g)].map(([, link]) => `analysis/${link}`));
  return [...new Set(links)];
}

/** The status with the name of the state, if somebody has made one. Otherwise the first of the kind that fits best. */
function statusFor(state: string, statuses: Status[]): string {
  const kinds: Record<string, string[]> = {
    оцінюємо: ["open"],
    прийнято: ["custom", "open"],
    зроблено: ["done", "closed"],
    відкладено: ["open"],
    відхилено: ["closed", "done"],
  };
  const same = statuses.filter(({ status }) => status.toLowerCase() === state);
  const alike = (kinds[state] ?? []).flatMap((kind) => statuses.filter(({ type }) => type === kind));
  const [found] = [...same, ...alike];
  if (!found) throw new Error(`The list has no status for "${state}"`);
  return found.status;
}

/** ClickUp changes the Markdown that it gets, so what was sent is not compared with what comes back. */
function fingerprint(...texts: string[]): string {
  return createHash("sha256").update(texts.join("\n")).digest("hex").slice(0, 10);
}

/** The text as it goes to ClickUp: without its heading, which is the name there, and with links that lead back here. */
export function abroad(file: string, text: string): string {
  const source = new URL(file, home);
  const body = text
    .replace(/^# .+\n+/, "")
    .split(/(^```[^]*?^```$)/m)
    .map((part) => (part.startsWith("```") ? part : unwrap(part.replace(/^<!--.*-->\n+/gm, "")).replace(/!?(\[[^\]]*\]\()([^)\s]+)/g, link)))
    .join("")
    .trim();
  // A picture becomes a link, too: whether ClickUp shows an SVG from another place, nobody has tried.
  function link(_: string, label: string, target: string): string {
    return label + new URL(target, source).href;
  }
  return `> Цей текст приходить із [репозиторію](${source.href}), тому правки в ньому зникнуть. Питання й заперечення пишіть у коментарях.\n\n${body}`;
}

/** One line for a paragraph or a point of a list. In these files they are broken at 120 characters, and ClickUp keeps that. */
function unwrap(text: string): string {
  const alone = /^\s*$|^#|^\||^>\s*$/;
  const lines: string[] = [];
  for (const line of text.split("\n")) {
    const before = lines.at(-1) ?? "";
    const begins = /^\s*([-*]|\d+\.) /.test(line) || line.startsWith(">") !== before.startsWith(">");
    if (begins || alone.test(line) || alone.test(before)) lines.push(line);
    else lines[lines.length - 1] = `${before} ${line.replace(/^[>\s]+/, "")}`;
  }
  return lines.join("\n");
}

if (import.meta.filename === process.argv[1]) {
  const { CLICKUP_LIST: list = "", CLICKUP_TOKEN: token = "" } = process.env;
  try {
    if (!list || !token) throw new Error("CLICKUP_LIST and CLICKUP_TOKEN belong into the file .clickup, see analysis/changes/README.md");
    const steps = await missing(new ClickUp(list, token));
    const send = process.argv.includes("--send");
    for (const step of steps) {
      console.log(step.what);
      if (send) await step.send();
    }
    if (steps.length === 0) console.log("ClickUp shows what is in this repository");
    else console.log(send ? `\nSent: ${steps.length}` : `\nNot there yet: ${steps.length}. To send it: make board SEND=yes`);
  } catch (error) {
    const { message, cause } = error as Error;
    console.error(cause instanceof Error ? `${message}: ${cause.message}` : message);
    process.exitCode = 1;
  }
}
