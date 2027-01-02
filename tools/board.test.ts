import assert from "node:assert/strict";
import { once } from "node:events";
import { createServer, type IncomingMessage } from "node:http";
import type { AddressInfo } from "node:net";
import { after, beforeEach, test } from "node:test";
import { abroad, documents, missing } from "./board.ts";
import { ClickUp, type Page, type Status, type Task } from "./clickup.ts";
import { readChanges } from "./project.ts";

/** As much of ClickUp as the board needs. It remembers what it was asked. */
const clickup = {
  statuses: [] as Status[],
  tasks: [] as (Task & { archived: boolean })[],
  documents: [] as { id: string; name: string }[],
  pages: [] as Page[],
  asked: [] as { method: string; path: string; body: Record<string, unknown> }[],
  refusals: 0,
};
type Body = Record<string, string>;

const server = createServer(async (request, response) => {
  const answer = (status: number, body: unknown, headers = {}) => response.writeHead(status, headers).end(JSON.stringify(body));
  const { pathname: path, searchParams: query } = new URL(request.url ?? "", "http://stand-in");
  const body = await bodyOf(request);
  clickup.asked.push({ method: request.method ?? "", path, body });
  if (request.headers.authorization !== "pk_1") return answer(401, { err: "Token invalid", ECODE: "OAUTH_025" });
  if (clickup.refusals-- > 0) return answer(429, { err: "Rate limit reached" }, { "X-RateLimit-Reset": Math.floor(Date.now() / 1000) });

  const status = clickup.statuses.find((each) => each.status === body.status);
  if (body.status && !status) return answer(400, { err: "Status not found", ECODE: "ITEM_114" });
  const id = path.split("/").at(-1);
  switch (`${request.method} ${path.replace(/(task|pages)\/\w+$/, "$1/id")}`) {
    case "GET /v2/list/2":
      return answer(200, { id: "2", statuses: clickup.statuses });
    case "GET /v2/list/2/task": {
      const tasks = clickup.tasks.filter(({ archived }) => String(archived) === query.get("archived"));
      return answer(200, { tasks: query.get("page") === "0" ? tasks : [] });
    }
    case "POST /v2/list/2/task": {
      const { name = "", markdown_content: description = "" } = body;
      clickup.tasks.push({ id: `t${clickup.tasks.length}`, name, description, status: status!, archived: false });
      return answer(200, clickup.tasks.at(-1));
    }
    case "PUT /v2/task/id": {
      const task = clickup.tasks.find((each) => each.id === id)!;
      task.name = body.name ?? task.name;
      task.description = body.markdown_content ?? task.description;
      task.status = status ?? task.status;
      return answer(200, task);
    }
    case "GET /v3/workspaces/1/docs":
      return answer(200, { docs: query.get("parent_id") === "2" ? clickup.documents : [] });
    case "POST /v3/workspaces/1/docs":
      clickup.documents.push({ id: "d1", name: body.name ?? "" });
      return answer(201, clickup.documents[0]);
    case "GET /v3/workspaces/1/docs/d1/pages":
      return answer(200, clickup.pages);
    case "POST /v3/workspaces/1/docs/d1/pages":
      clickup.pages.push({ id: `p${clickup.pages.length}`, name: body.name ?? "", sub_title: body.sub_title ?? null });
      return answer(201, clickup.pages.at(-1));
    case "PUT /v3/workspaces/1/docs/d1/pages/id":
      Object.assign(clickup.pages.find((each) => each.id === id)!, { name: body.name, sub_title: body.sub_title });
      return response.writeHead(200).end();
    default:
      return answer(404, { err: "Route not found" });
  }
});
await once(server.listen(0, "127.0.0.1"), "listening");
after(() => server.close());

async function bodyOf(request: IncomingMessage): Promise<Body> {
  let text = "";
  for await (const part of request) text += part;
  return text ? JSON.parse(text) : {};
}

const byKind: Status[] = [
  { status: "to do", type: "open" },
  { status: "in progress", type: "custom" },
  { status: "complete", type: "closed" },
];
const board = (token = "pk_1") => {
  const { port } = server.address() as AddressInfo;
  return new ClickUp("https://app.clickup.com/1/v/li/2", token, `http://127.0.0.1:${port}`);
};
const plan = async () => (await missing(board())).map(({ what }) => what);
const sent = () => clickup.asked.filter(({ method }) => method !== "GET");

async function send(): Promise<void> {
  for (const step of await missing(board())) await step.send();
}

beforeEach(() => {
  Object.assign(clickup, { statuses: byKind, tasks: [], documents: [], pages: [], asked: [], refusals: 0 });
});

test("says what is missing and sends nothing", async () => {
  const steps = await plan();

  assert.equal(steps.length, readChanges().length + 1 + documents().length);
  assert.ok(steps.includes('CR-05: new, "complete"'));
  assert.ok(steps.includes("analysis/vision.md: new page"));
  assert.deepEqual(sent(), []);
});

test("sends everything once", async () => {
  await send();

  assert.deepEqual(clickup.tasks.map(({ name }) => name), readChanges().map(({ title }) => title));
  assert.equal(clickup.pages.length, documents().length);
  assert.deepEqual(await plan(), []);
});

test("sends only what has changed here", async () => {
  await send();
  const [first] = clickup.tasks;
  first!.description = first!.description!.replace(/\w+$/, "0000000000");
  first!.status = byKind[0]!;
  clickup.pages[3]!.sub_title = clickup.pages[3]!.sub_title!.replace(/\w+$/, "0000000000");
  clickup.asked = [];

  assert.deepEqual(await plan(), ["CR-01: new text", 'CR-01: "to do" becomes "complete"', `${documents()[3]}: new text`]);
  await send();
  assert.deepEqual(sent().map(({ body }) => Object.keys(body)), [
    ["name", "markdown_content"],
    ["status"],
    ["name", "sub_title", "content", "content_format", "content_edit_mode"],
  ]);
  assert.deepEqual(await plan(), []);
});

test("uses the statuses that are named like ours", async () => {
  clickup.statuses = [...byKind, { status: "відхилено", type: "custom" }];

  const steps = await plan();

  assert.ok(steps.includes('CR-05: new, "відхилено"'));
  assert.ok(steps.includes('CR-04: new, "complete"'));
});

test("finds what somebody has put into the archive or under another page", async () => {
  await send();
  clickup.tasks[1]!.archived = true;
  clickup.pages[0]!.pages = [clickup.pages.pop()!];

  assert.deepEqual(await plan(), []);
});

test("leaves the tasks of somebody else alone", async () => {
  clickup.tasks = [{ id: "t", name: "CR-01. Нова черга", description: "Не наше", status: byKind[0]!, archived: false }];

  await assert.rejects(plan(), /CR-01: the list has a task of this number that this tool has not written/);
});

test("waits when the minute is used up, and gives up on the third refusal", async () => {
  clickup.refusals = 1;
  assert.ok((await plan()).length > 0);

  clickup.refusals = 3;
  await assert.rejects(plan(), /GET \/v2\/list\/2: 429/);
});

test("says what ClickUp has against a request", async () => {
  await assert.rejects(missing(board("pk_2")), /GET \/v2\/list\/2: 401 .*Token invalid/);
  assert.throws(() => new ClickUp("https://app.clickup.com/1/home", "pk_1"), /is not the link of a list/);
});

test("turns a document into a text that can stand elsewhere", () => {
  const text = `# Назва

<!-- table -->
Абзац, який
продовжується [тут](../data.md#поля) і [нижче](#далі).

- Пункт, теж
  на два рядки
- ![Схема](uml/a.svg)

> Цитата на
> два рядки

| [а](https://example.com/) | б |
|---|---|

\`\`\`sql
select 1
from a;
\`\`\`
`;
  const home = "https://github.com/lecorrr/grant-service-spec/blob/main/analysis";

  const [note, ...rest] = abroad("analysis/changes/a.md", text).split("\n\n");

  assert.match(note ?? "", /^> Цей текст приходить із \[репозиторію\]/);
  assert.deepEqual(rest, [
    `Абзац, який продовжується [тут](${home}/data.md#${encodeURI("поля")}) і [нижче](${home}/changes/a.md#${encodeURI("далі")}).`,
    `- Пункт, теж на два рядки\n- [Схема](${home}/changes/uml/a.svg)`,
    "> Цитата на два рядки",
    "| [а](https://example.com/) | б |\n|---|---|",
    "```sql\nselect 1\nfrom a;\n```",
  ]);
});
