// Draws every BPMN file that has changed as an SVG and signs all pictures, those of PlantUML too, with the hash of what they were drawn
// from. With --check it only looks for pictures that are older than their source, and needs no browser for that.
import { createHash } from "node:crypto";
import { existsSync, globSync, readFileSync, writeFileSync } from "node:fs";
import { createRequire } from "node:module";
import { basename } from "node:path";
import { chromium } from "playwright-core";

const processes = globSync("analysis/processes/*.bpmn").sort();
const diagrams = globSync("analysis/uml/*.puml").sort();
const style = readFileSync("analysis/uml/style.iuml", "utf8");

const picture = (source: string) => source.replace(/\.\w+$/, ".svg");

function signature(source: string): string {
  const content = readFileSync(source, "utf8") + (source.endsWith(".puml") ? style : "");
  return `<!-- ${basename(source)} sha256:${createHash("sha256").update(content).digest("hex")} -->\n`;
}

const isFresh = (source: string) => existsSync(picture(source)) && readFileSync(picture(source), "utf8").includes(signature(source));

function save(svg: string, source: string): void {
  const unsigned = svg.replace(/<!--.*?-->\n?/s, "");
  writeFileSync(picture(source), unsigned.replace("<svg ", `${signature(source)}<svg `).trimEnd() + "\n");
}

if (process.argv.includes("--check")) {
  const stale = [...processes, ...diagrams].filter((source) => !isFresh(source));
  if (stale.length > 0) {
    console.error(`older than their source: ${stale.map(picture).join(", ")}. Draw them with: make pictures`);
    process.exit(1);
  }
  console.log(`${processes.length + diagrams.length} pictures show what their sources say`);
} else {
  // In a container it has no rights for a sandbox of its own, and it opens nothing but our files.
  const browser = await chromium.launch({ args: ["--no-sandbox"] });
  const page = await browser.newPage();
  await page.setContent('<div id="canvas" style="width: 2400px; height: 1400px"></div>');
  await page.addScriptTag({ path: createRequire(import.meta.url).resolve("bpmn-js/dist/bpmn-viewer.production.min.js") });
  // The library gives its arrows random names, so a picture drawn again is another file with nothing new in it.
  const stale = processes.filter((source) => !isFresh(source));
  for (const source of stale) {
    const svg = await page.evaluate(async (xml) => {
      const { BpmnJS } = window as unknown as { BpmnJS: new (options: object) => any };
      const drawing = new BpmnJS({ container: "#canvas" });
      const { warnings } = await drawing.importXML(xml);
      if (warnings.length > 0) throw new Error(warnings.map(String).join("\n"));
      const result = await drawing.saveSVG();
      drawing.destroy();
      return result.svg as string;
    }, readFileSync(source, "utf8"));
    save(svg.replace("<svg ", '<svg style="background: white" '), source);
  }
  await browser.close();
  for (const source of diagrams) save(readFileSync(picture(source), "utf8"), source);
  console.log(`drew ${stale.length} processes, signed ${diagrams.length} diagrams`);
}
