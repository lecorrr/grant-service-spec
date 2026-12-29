// Fails when a package that the tools install has a known serious hole. A hole that cannot be closed yet is listed
// here with the reason and a date after which the check fails again.
import { spawnSync } from "node:child_process";

const exceptions: Record<string, { until: string; reason: string }> = {
  "@faker-js/faker": {
    until: "2027-03-31",
    reason: "Newman 6 needs release 5. The hole needs a hostile template, and the collection is ours and uses none.",
  },
};

type Finding = { severity: string; via: (string | { title: string; url: string })[] };
const result = spawnSync("npm", ["audit", "--json"], { cwd: "tools", encoding: "utf8" });
const report: { vulnerabilities?: Record<string, Finding> } = JSON.parse(result.stdout);
if (!report.vulnerabilities) throw new Error(`npm audit gave no answer: ${result.stdout}${result.stderr}`);

const today = new Date().toISOString().slice(0, 10);
const open = Object.entries(report.vulnerabilities)
  .filter(([, finding]) => finding.severity === "high" || finding.severity === "critical")
  // A package that is only listed because of another one has nothing but names here.
  .map(([name, finding]) => ({ name, holes: finding.via.filter((via) => typeof via === "object") }))
  .filter(({ name, holes }) => holes.length > 0 && today > (exceptions[name]?.until ?? ""));

for (const { name, holes } of open) for (const hole of holes) console.error(`${name}: ${hole.title} ${hole.url}`);
if (open.length > 0) process.exit(1);
console.log("no known serious holes in the tools' packages");
