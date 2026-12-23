import fs from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";
import { evaluateAll } from "./rules-baseline.mjs";

const root = path.dirname(fileURLToPath(import.meta.url));
const fixtures = JSON.parse(fs.readFileSync(path.join(root, "fixtures.json"), "utf8"));
for (const file of process.argv.slice(2)) {
  const fullPath = path.join(root, file);
  const data = JSON.parse(fs.readFileSync(fullPath, "utf8"));
  const predictions = Object.fromEntries(data.rows.map((row) => [row.id, row.json]));
  const selected = fixtures.filter((fixture) => rowIds(data).has(fixture.id));
  const evaluation = evaluateAll(selected, predictions);
  data.summary = evaluation.summary;
  data.summaryPct = Object.fromEntries(
    Object.entries(evaluation.summary).map(([key, value]) =>
      typeof value === "number" &&
      (key.endsWith("Rate") || key.endsWith("Accuracy") || key.endsWith("Recall") || key.endsWith("Positives"))
        ? [key, Number((value * 100).toFixed(1))]
        : [key, value],
    ),
  );
  data.rows = data.rows.map((row, index) => ({
    ...row,
    parsed: undefined,
    metrics: evaluation.rows.find((item) => item.id === row.id),
  }));
  fs.writeFileSync(fullPath, JSON.stringify(data, null, 2) + "\n");
  console.log(file, JSON.stringify(data.summaryPct));
}

function rowIds(data) {
  return new Set(data.rows.map((row) => row.id));
}
