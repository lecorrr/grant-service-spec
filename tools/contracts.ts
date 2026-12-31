// Checks the contracts: every document against the rules of its format, and every JSON example against the contract that
// names it. An example that no contract names is a mistake as well: nobody would notice when it stops being true.
import { globSync, readFileSync } from "node:fs";
import { dirname, normalize } from "node:path";
import { openapiV3 } from "@apidevtools/openapi-schemas";
import asyncapi from "@asyncapi/specs";
import { Ajv, type AnySchema } from "ajv";
import { default as Draft04 } from "ajv-draft-04";
import { default as addFormats } from "ajv-formats";
import { parse } from "yaml";

type Named = Record<string, any>;
/** A file, and the place in the contract with the schema that it follows. */
type Example = { file: string; schema: string };

const contracts = globSync("analysis/**/*{openapi,asyncapi}.yaml").sort();
const named = new Set<string>();
const problems: string[] = [];

for (const file of contracts) {
  const contract = parse(readFileSync(file, "utf8")) as Named;
  const rules = "openapi" in contract ? openapiV3 : asyncapi.schemas["3.1.0"];
  check(contract, rules, file);
  for (const example of "openapi" in contract ? examplesOfAnswers(contract) : examplesOfMessages(contract)) {
    const path = normalize(`${dirname(file)}/${example.file}`);
    named.add(path);
    check(JSON.parse(readFileSync(path, "utf8")), { $ref: `contract#${example.schema}` }, path, contract);
  }
}
for (const file of globSync("analysis/**/examples/*.json")) if (!named.has(file)) problems.push(`no contract names ${file}`);

if (problems.length > 0) {
  console.error(problems.join("\n"));
  process.exitCode = 1;
} else {
  console.log(`${contracts.length} contracts keep the rules of their format, and ${named.size} examples keep the contract`);
}

function check(value: unknown, schema: AnySchema, place: string, contract?: Named): void {
  // Both formats add words of their own to JSON Schema, and OpenAPI 3.0 is described in an old version of it.
  const options = { strict: false, allErrors: true, meta: false, validateSchema: false };
  const validator = schema === openapiV3 ? new Draft04.default(options) : new Ajv(options);
  addFormats.default(validator);
  if (contract) validator.addSchema(contract, "contract");
  try {
    const keeps = validator.compile(schema);
    if (keeps(value)) return;
    for (const { instancePath, message } of keeps.errors ?? []) problems.push(`${place}: ${instancePath || "/"} ${message}`);
  } catch (error) {
    // A reference that leads nowhere.
    problems.push(`${place}: ${(error as Error).message}`);
  }
}

function examplesOfAnswers({ paths }: Named): Example[] {
  const pointer = (...steps: string[]) => steps.map((step) => `/${step.replaceAll("~", "~0").replaceAll("/", "~1")}`).join("");
  const found: Example[] = [];
  for (const [path, operations] of Object.entries(paths as Named))
    for (const [method, { responses }] of Object.entries(operations as Named))
      for (const [status, { content }] of Object.entries((responses ?? {}) as Named))
        for (const [type, { examples }] of Object.entries((content ?? {}) as Named))
          for (const { externalValue } of Object.values((examples ?? {}) as Named))
            if (externalValue)
              found.push({ file: externalValue, schema: pointer("paths", path, method, "responses", status, "content", type, "schema") });
  return found;
}

/** AsyncAPI can only quote an example and not name its file, therefore the field of our own. */
function examplesOfMessages({ components }: Named): Example[] {
  return Object.entries(components.messages as Named).flatMap(([name, message]) =>
    (message["x-example-files"] as string[]).map((file) => ({ file, schema: `/components/messages/${name}/payload` })),
  );
}
