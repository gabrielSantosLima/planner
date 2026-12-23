import fs from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";
import { extractRules, evaluateAll } from "./rules-baseline.mjs";

const root = path.dirname(fileURLToPath(import.meta.url));
const fixtures = JSON.parse(fs.readFileSync(path.join(root, "fixtures.json"), "utf8"));
const gemma = JSON.parse(fs.readFileSync(path.join(root, "results-gemma270m.json"), "utf8"));
const qwen = JSON.parse(fs.readFileSync(path.join(root, "results-qwen05b.json"), "utf8"));
const remotePath = path.join(root, "results-deepinfra-v41flash-1214.json");
const remote = fs.existsSync(remotePath) ? JSON.parse(fs.readFileSync(remotePath, "utf8")) : null;
const subsetIds = new Set(gemma.rows.map((row) => row.id));
const subset = fixtures.filter((fixture) => subsetIds.has(fixture.id));
const qwenIds = new Set(qwen.rows.map((row) => row.id));
for (const id of subsetIds) {
  if (!qwenIds.has(id)) throw new Error(`qwen missing ${id}`);
}

const rulesPredictions = Object.fromEntries(subset.map((f) => [f.id, extractRules(f)]));
const rulesEval = evaluateAll(subset, rulesPredictions);

function pct(value) {
  return value == null ? null : Number((value * 100).toFixed(1));
}
function percentile(values, p) {
  const sorted = [...values].filter((v) => typeof v === "number").sort((a, b) => a - b);
  if (!sorted.length) return null;
  const index = Math.min(sorted.length - 1, Math.ceil((p / 100) * sorted.length) - 1);
  return sorted[Math.max(0, index)];
}
function median(values) {
  const sorted = [...values].filter((v) => typeof v === "number").sort((a, b) => a - b);
  if (!sorted.length) return null;
  const mid = Math.floor(sorted.length / 2);
  return sorted.length % 2 ? sorted[mid] : (sorted[mid - 1] + sorted[mid]) / 2;
}

function modelStats(result) {
  const rows = result.rows;
  const elapsed = rows.map((r) => r.elapsedMs);
  const hasPerf = rows.every((r) => r.perf);
  const load = hasPerf ? rows.map((r) => r.perf.loadMs) : [];
  const prompt = hasPerf ? rows.map((r) => r.perf.promptEvalMs) : [];
  const evalMs = hasPerf ? rows.map((r) => r.perf.evalMs) : [];
  const inference = hasPerf ? rows.map((r) => (r.perf.promptEvalMs ?? 0) + (r.perf.evalMs ?? 0)) : [];
  return {
    model: result.model,
    name: result.name,
    cases: result.cases,
    metrics: result.summaryPct,
    latency: {
      elapsedMs: { median: median(elapsed), p95: percentile(elapsed, 95) },
      loadMs: { median: median(load), p95: percentile(load, 95) },
      promptEvalMs: { median: median(prompt), p95: percentile(prompt, 95) },
      evalMs: { median: median(evalMs), p95: percentile(evalMs, 95) },
      inferenceMs: { median: median(inference), p95: percentile(inference, 95) },
    },
  };
}

const rulesMetrics = {
  validJsonRate: pct(rulesEval.summary.validJsonRate),
  kindAccuracy: pct(rulesEval.summary.kindAccuracy),
  amountAccuracy: pct(rulesEval.summary.amountAccuracy),
  dateAccuracy: pct(rulesEval.summary.dateAccuracy),
  descriptionAccuracy: pct(rulesEval.summary.descriptionAccuracy),
  categoryAccuracy: pct(rulesEval.summary.categoryAccuracy),
  ignoreRecall: pct(rulesEval.summary.ignoreRecall),
  ignoreFalsePositiveOnPositives: pct(rulesEval.summary.ignoreFalsePositiveOnPositives),
  wrongAmountOnPositives: pct(rulesEval.summary.wrongAmountOnPositives),
};

const remoteIds = remote ? new Set(remote.rows.map((row) => row.id)) : null;
const remoteOnSubset =
  remote && remoteIds && [...subsetIds].every((id) => remoteIds.has(id));
const comparison = {
  subset: subset.length,
  rules: { name: "rules", cases: subset.length, metrics: rulesMetrics, latency: null },
  models: [
    modelStats(gemma),
    modelStats(qwen),
    ...(remoteOnSubset ? [modelStats(remote)] : []),
  ],
};
fs.writeFileSync(path.join(root, "comparison.json"), JSON.stringify(comparison, null, 2) + "\n");

console.log(`Subset: ${subset.length} cases (${subset.filter((f) => f.expected.kind !== "IGNORE").length} positives, ${subset.filter((f) => f.expected.kind === "IGNORE").length} negatives)\n`);
const header = "| Approach | Kind | Amount | Date | Description | Category | IGNORE recall | Wrong amount (pos.) | Cold wall median | Cold wall p95 | Inference median* | Inference p95* |";
console.log(header);
console.log("| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |");
const row = (name, m, l) =>
  `| ${name} | ${m.kindAccuracy}% | ${m.amountAccuracy}% | ${m.dateAccuracy}% | ${m.descriptionAccuracy}% | ${m.categoryAccuracy}% | ${m.ignoreRecall}% | ${m.wrongAmountOnPositives}% | ${l ? `${l.elapsedMs.median} ms` : "—"} | ${l ? `${l.elapsedMs.p95} ms` : "—"} | ${l && l.inferenceMs.median != null ? `${l.inferenceMs.median} ms` : "—"} | ${l && l.inferenceMs.p95 != null ? `${l.inferenceMs.p95} ms` : "—"} |`;
console.log(row("Rules baseline", rulesMetrics, null));
for (const m of comparison.models) {
  const latency = m.latency?.loadMs?.median == null
    ? { elapsedMs: m.latency.elapsedMs, inferenceMs: { median: null, p95: null } }
    : m.latency;
  console.log(row(m.name, m.metrics, latency));
}
console.log("\n* Inference = prompt eval + eval time from llama.cpp logs (fresh process; system prompt not cached).");
