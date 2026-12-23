import fs from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";
import { extractRules, evaluateAll } from "./rules-baseline.mjs";

const root = path.dirname(fileURLToPath(import.meta.url));
const fixtures = JSON.parse(fs.readFileSync(path.join(root, "fixtures.json"), "utf8"));
const predictions = {};
for (const fixture of fixtures) {
  predictions[fixture.id] = extractRules(fixture);
}
const { summary, rows } = evaluateAll(fixtures, predictions);
const pct = (value) => `${(value * 100).toFixed(1)}%`;
console.log("Rules baseline:", fixtures.length, "fixtures");
console.log(
  JSON.stringify(
    {
      validJsonRate: Number((summary.validJsonRate * 100).toFixed(1)),
      kindAccuracy: Number((summary.kindAccuracy * 100).toFixed(1)),
      amountAccuracy: Number((summary.amountAccuracy * 100).toFixed(1)),
      dateAccuracy: Number((summary.dateAccuracy * 100).toFixed(1)),
      descriptionAccuracy: Number((summary.descriptionAccuracy * 100).toFixed(1)),
      categoryAccuracy: Number((summary.categoryAccuracy * 100).toFixed(1)),
      ignoreRecall: Number((summary.ignoreRecall * 100).toFixed(1)),
      ignoreFalsePositiveOnPositives: Number((summary.ignoreFalsePositiveOnPositives * 100).toFixed(1)),
      wrongAmountOnPositives: Number((summary.wrongAmountOnPositives * 100).toFixed(1)),
    },
    null,
    2,
  ),
);
const failures = rows.filter((row) => !row.kind || !row.amount || !row.date || !row.description || !row.category);
console.log("Failures:", failures.length);
for (const row of failures) {
  const fixture = fixtures.find((item) => item.id === row.id);
  console.log(
    `${row.id}: expected=${JSON.stringify(fixture.expected)} predicted=${JSON.stringify(predictions[row.id])}`,
  );
}
const outPath = path.join(root, "results-rules.json");
fs.writeFileSync(outPath, JSON.stringify({ summary, rows, predictions }, null, 2) + "\n");
console.log("Wrote", outPath);
console.log("Summary percentages:", {
  kind: pct(summary.kindAccuracy),
  amount: pct(summary.amountAccuracy),
  date: pct(summary.dateAccuracy),
  description: pct(summary.descriptionAccuracy),
  category: pct(summary.categoryAccuracy),
});
