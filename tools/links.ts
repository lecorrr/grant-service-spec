// Fails when a link between the documents leads nowhere: a file that is not there, or a heading that was renamed.
import { existsSync, globSync, readFileSync } from "node:fs";
import { dirname, normalize } from "node:path";

const pages = globSync("**/*.md", { exclude: ["**/node_modules/**", "**/target/**", "reports/**"] });

/** The anchors that GitHub makes from the headings of a page. */
function anchors(page: string): Set<string> {
  const found = new Set<string>();
  for (const [, heading = ""] of prose(page).matchAll(/^#+ (.+)$/gm)) {
    const words = heading.replace(/\[([^\]]*)\]\([^)]*\)/g, "$1").toLowerCase();
    found.add(words.replace(/[^\p{L}\p{N}\p{M} _-]/gu, "").replaceAll(" ", "-"));
  }
  return found;
}

/** What is inside of a code block is no link and no heading. */
function prose(page: string): string {
  return readFileSync(page, "utf8").replace(/^```[^]*?^```$/gm, "");
}

const broken: string[] = [];
let links = 0;
for (const page of pages) {
  for (const [, target = ""] of prose(page).matchAll(/\]\(([^)\s]+)\)/g)) {
    if (/^[a-z]+:/.test(target)) continue;
    links++;
    const [path = "", anchor] = target.split("#");
    const file = path ? normalize(`${dirname(page)}/${decodeURIComponent(path)}`) : page;
    if (!existsSync(file)) broken.push(`${page}: ${target} is not there`);
    else if (anchor && !anchors(file).has(decodeURIComponent(anchor))) broken.push(`${page}: ${target} has no such heading`);
  }
}
if (broken.length > 0) {
  console.error(broken.join("\n"));
  process.exitCode = 1;
} else {
  console.log(`${links} links in ${pages.length} documents lead somewhere`);
}
