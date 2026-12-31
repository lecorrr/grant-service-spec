// Plays the Postman collection against the stand, tells what happened, and leaves the results for tools/trace.ts.
import { mkdirSync, writeFileSync } from "node:fs";
import { createRequire } from "node:module";

type Item = { id: string; name: string };
type Failure = { name: string; message: string };
interface Run {
  on(event: "request", listener: (error: Error | null, args: { item: Item; response?: { code: number; text(): string } }) => void): Run;
  on(event: "assertion", listener: (error: Failure | null, args: { item: Item; assertion: string }) => void): Run;
  on(event: "exception", listener: (error: null, args: { cursor: { position: number }; error: Failure }) => void): Run;
}
type Folder = { name: string; item: { name: string }[] };

const newman: { run(options: object, done: (error: Error | null) => void): Run } = createRequire(import.meta.url)("newman");
const collection: { item: Folder[] } = createRequire(import.meta.url)("../postman/grants.postman_collection.json");
const scenarios = new Map(collection.item.flatMap((folder) => folder.item.map((item) => [item.name, folder.name])));

const results: { scenario: string; request: string; check: string; passed: boolean }[] = [];
const problems: string[] = [];
const requests = new Set<string>();
let current = "";
let answer = "";
const started = Date.now();

newman
  .run(
    {
      collection,
      environment: "postman/stand.postman_environment.json",
      envVar: [
        { key: "service", value: process.env.SERVICE_URL ?? "http://127.0.0.1:8420" },
        { key: "registers", value: process.env.REGISTERS_URL ?? "http://127.0.0.1:8421" },
        { key: "mail", value: process.env.MAIL_URL ?? "http://127.0.0.1:8422" },
      ],
      timeoutRequest: 20_000,
    },
    finish,
  )
  .on("request", (error, { item, response }) => {
    requests.add(item.name);
    answer = response ? `${response.code} ${response.text()}` : "";
    if (error) problems.push(`${item.name}: ${error.message}`);
  })
  .on("assertion", (error, { item, assertion }) => {
    const scenario = scenarios.get(item.name) ?? "";
    results.push({ scenario, request: item.name, check: assertion, passed: !error });
    if (!error && !assertion.startsWith("AC-")) return;
    if (scenario !== current) console.log(`\n${scenario}`);
    current = scenario;
    console.log(error ? `  ✗ ${item.name}: ${assertion}\n      ${error.message}\n      ${answer}` : `  ✓ ${assertion}`);
  })
  // A script that breaks off before its first check would otherwise pass unnoticed.
  .on("exception", (_, { cursor, error }) =>
    problems.push(`${[...scenarios.keys()][cursor.position]}: ${error.name}: ${error.message}`),
  );

function finish(error: Error | null): void {
  if (error) throw error;
  mkdirSync("reports", { recursive: true });
  writeFileSync("reports/story.json", JSON.stringify(results, null, 2) + "\n");
  const forgotten = [...scenarios.keys()].filter((name) => !requests.has(name));
  if (forgotten.length > 0) problems.push(`не дійшла черга: ${forgotten.join(", ")}`);
  const failed = results.filter((result) => !result.passed).length;
  const seconds = Math.round((Date.now() - started) / 1000);
  console.log(`\nСценаріїв: ${collection.item.length}, запитів: ${requests.size}, перевірок: ${results.length}, з них не пройшли: ${failed}. ${seconds} с.`);
  problems.forEach((problem) => console.error(problem));
  if (failed > 0 || problems.length > 0) process.exitCode = 1;
}
