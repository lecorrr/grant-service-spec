// The few calls to ClickUp that the board needs. They are described at https://developer.clickup.com/reference
import { setTimeout as pause } from "node:timers/promises";

export type Status = { status: string; type: string };
export type Task = { id: string; name: string; description: string | null; status: Status };
export type Page = { id: string; name: string; sub_title?: string | null; pages?: Page[] | null };
export type TaskText = { name: string; status: string; markdown_content: string };
export type PageText = { name: string; sub_title: string; content: string };

export class ClickUp {
  readonly #workspace: string;
  readonly #list: string;
  readonly #token: string;
  readonly #api: string;

  constructor(list: string, token: string, api = "https://api.clickup.com/api") {
    const [, workspace, id] = /^https:\/\/app\.clickup\.com\/(\d+)\/(?:.*\/)?li\/(\d+)/.exec(list) ?? [];
    if (!workspace || !id) throw new Error(`"${list}" is not the link of a list. ClickUp gives it in the menu of the list: Copy link`);
    this.#workspace = workspace;
    this.#list = id;
    this.#token = token;
    this.#api = api;
  }

  async statuses(): Promise<Status[]> {
    return (await this.#read<{ statuses: Status[] }>(`/v2/list/${this.#list}`)).statuses;
  }

  /** Also the closed ones and those in the archive. */
  async tasks(): Promise<Task[]> {
    const all = new Map<string, Task>();
    for (const archived of [false, true]) {
      for (let page = 0; ; page++) {
        const query = `include_closed=true&archived=${archived}&page=${page}`;
        const { tasks } = await this.#read<{ tasks: Task[] }>(`/v2/list/${this.#list}/task?${query}`);
        if (tasks.length === 0) break;
        for (const task of tasks) all.set(task.id, task);
      }
    }
    return [...all.values()];
  }

  createTask(task: TaskText): Promise<string> {
    return this.#call("POST", `/v2/list/${this.#list}/task`, task);
  }

  updateTask(id: string, change: Partial<TaskText>): Promise<string> {
    return this.#call("PUT", `/v2/task/${id}`, change);
  }

  /** Looks among the documents of the list only. */
  async findDocument(name: string): Promise<string | undefined> {
    type Found = { docs: { id: string; name: string }[]; next_cursor?: string | null };
    let cursor = "";
    do {
      const { docs, next_cursor } = await this.#read<Found>(
        `/v3/workspaces/${this.#workspace}/docs?parent_type=LIST&parent_id=${this.#list}&limit=100${cursor}`,
      );
      const found = docs.find((each) => each.name === name);
      if (found) return found.id;
      cursor = next_cursor ? `&cursor=${encodeURIComponent(next_cursor)}` : "";
    } while (cursor);
    return undefined;
  }

  async createDocument(name: string): Promise<string> {
    const body = { name, parent: { id: this.#list, type: 6 }, create_page: false };
    const answer = await this.#call("POST", `/v3/workspaces/${this.#workspace}/docs`, body);
    return (JSON.parse(answer) as { id: string }).id;
  }

  /** Also those that somebody has moved under another page. */
  async pages(document: string): Promise<Page[]> {
    const flat = (pages: Page[]): Page[] => pages.flatMap((page) => [page, ...flat(page.pages ?? [])]);
    return flat(await this.#read<Page[]>(`/v3/workspaces/${this.#workspace}/docs/${document}/pages`));
  }

  createPage(document: string, page: PageText): Promise<string> {
    return this.#call("POST", `/v3/workspaces/${this.#workspace}/docs/${document}/pages`, { ...page, content_format: "text/md" });
  }

  updatePage(document: string, id: string, page: PageText): Promise<string> {
    const body = { ...page, content_format: "text/md", content_edit_mode: "replace" };
    return this.#call("PUT", `/v3/workspaces/${this.#workspace}/docs/${document}/pages/${id}`, body);
  }

  async #read<Answer>(path: string): Promise<Answer> {
    return JSON.parse(await this.#call("GET", path)) as Answer;
  }

  /** A token has 100 requests a minute on the free plan. Whoever has used them up is told when the next minute begins. */
  async #call(method: string, path: string, body?: object): Promise<string> {
    for (let attempt = 1; ; attempt++) {
      const response = await fetch(this.#api + path, {
        method,
        headers: { Authorization: this.#token, ...(body && { "Content-Type": "application/json" }) },
        ...(body && { body: JSON.stringify(body) }),
        signal: AbortSignal.timeout(30_000),
      });
      const answer = await response.text();
      if (response.ok) return answer;
      if (response.status !== 429 || attempt === 3) throw new Error(`${method} ${path}: ${response.status} ${answer}`);
      const seconds = Number(response.headers.get("X-RateLimit-Reset") ?? 0) - Date.now() / 1000;
      await pause(Math.min(Math.max(seconds, 0) + 1, 61) * 1000);
    }
  }
}
