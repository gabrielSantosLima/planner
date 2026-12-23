// Runs a GGUF model through llama-completion on the Android emulator for selected fixtures.
// Usage: node run-model-emulator.mjs --name gemma270m --model gemma-3-270m-it-Q4_K_M.gguf --out results-gemma270m.json [--all]
import fs from "node:fs";
import path from "node:path";
import { execFileSync, spawnSync } from "node:child_process";
import { fileURLToPath } from "node:url";
import { normalizePrediction, evaluateAll } from "./rules-baseline.mjs";

const root = path.dirname(fileURLToPath(import.meta.url));
const args = process.argv.slice(2);
function arg(name, fallback = null) {
  const i = args.indexOf(name);
  return i >= 0 && args[i + 1] ? args[i + 1] : fallback;
}
const name = arg("--name", "model");
const modelFile = arg("--model");
const outFile = arg("--out", `results-${name}.json`);
const all = args.includes("--all");
if (!modelFile) throw new Error("--model is required");

const SDK = path.join(process.env.LOCALAPPDATA, "Android", "Sdk");
const adb = path.join(SDK, "platform-tools", "adb.exe");
const env = { ...process.env, MSYS_NO_PATHCONV: "1" };

function adbRun(adbArgs, options = {}) {
  return execFileSync(adb, adbArgs, { encoding: "utf8", env, maxBuffer: 20 * 1024 * 1024, ...options });
}

const fixtures = JSON.parse(fs.readFileSync(path.join(root, "fixtures.json"), "utf8"));
const subsetIds = new Set([
  "case-001", "case-003", "case-005", "case-007", "case-018", "case-019",
  "case-020", "case-021", "case-029", "case-031", "case-032", "case-041",
  "case-043", "case-049", "case-050", "case-053", "case-057", "case-067",
  "case-068",
]);
const selected = all ? fixtures : fixtures.filter((item) => subsetIds.has(item.id));

const tempPromptsDir = path.join(root, `.tmp-prompts-${name}`);
fs.rmSync(tempPromptsDir, { recursive: true, force: true });
fs.mkdirSync(tempPromptsDir, { recursive: true });
for (const fixture of selected) {
  const prompt = `Data de referência: ${fixture.referenceDate}\nApp: ${fixture.app}\nTítulo: ${fixture.title}\nTexto: ${fixture.text}\n`;
  fs.writeFileSync(path.join(tempPromptsDir, `${fixture.id}.txt`), prompt);
}

const deviceDir = "/data/local/tmp/ai-spike";
adbRun(["shell", `mkdir -p ${deviceDir}/prompts`]);
adbRun(["push", path.join(root, "schema.json"), `${deviceDir}/schema.json`]);
adbRun(["push", path.join(root, "system-prompt.pt-BR.txt"), `${deviceDir}/system-prompt.pt-BR.txt`]);
adbRun(["push", `${tempPromptsDir}/.`, `${deviceDir}/prompts/`]);

function parseOutput(raw) {
  let text = String(raw ?? "").replace(/\[end of text\]/g, "").trim();
  const fence = text.match(/```(?:json)?\s*([\s\S]*?)```/i);
  if (fence) text = fence[1].trim();
  const start = text.indexOf("{");
  const end = text.lastIndexOf("}");
  if (start >= 0 && end > start) text = text.slice(start, end + 1);
  try {
    return { json: JSON.parse(text), text };
  } catch {
    return { json: null, text };
  }
}

function parsePerf(stderr) {
  const lines = String(stderr ?? "").split(/\r?\n/);
  const lineValue = (needle, pattern) => {
    const line = lines.find((l) => l.includes(needle));
    if (!line) return null;
    const match = line.match(pattern);
    return match ? Number(match[1]) : null;
  };
  const promptLine = lines.find((l) => l.includes("prompt eval time"));
  const evalLine = lines.find((l) => /(?<!prompt )eval time\s*=/.test(l));
  const loadLine = lines.find((l) => l.includes("load time"));
  const totalLine = lines.find((l) => l.includes("total time"));
  const numberFrom = (line, pattern) => {
    if (!line) return null;
    const match = line.match(pattern);
    return match ? Number(match[1]) : null;
  };
  return {
    loadMs: numberFrom(loadLine, /load time\s*=\s*([\d.]+)\s*ms/),
    promptEvalMs: numberFrom(promptLine, /prompt eval time\s*=\s*([\d.]+)\s*ms/),
    promptTokens: numberFrom(promptLine, /\/\s*(\d+)\s*tokens/),
    evalMs: numberFrom(evalLine, /eval time\s*=\s*([\d.]+)\s*ms/),
    evalTokens: numberFrom(evalLine, /\/\s*(\d+)\s*runs/),
    totalMs: numberFrom(totalLine, /total time\s*=\s*([\d.]+)\s*ms/),
  };
}

const predictions = {};
const rows = [];
for (const fixture of selected) {
  const shellCmd =
    `cd ${deviceDir} && ./llama-completion -m models/${modelFile} --jinja -cnv -st ` +
    `-sysf system-prompt.pt-BR.txt -f prompts/${fixture.id}.txt -jf schema.json ` +
    `-n 120 -c 1024 -t 4 --temp 0 --top-p 1 --seed 1 --no-display-prompt --simple-io --no-warmup`;
  const start = Date.now();
  let stdout = "";
  let stderr = "";
  try {
    const result = spawnSync(adb, ["shell", shellCmd], {
      encoding: "utf8",
      env,
      maxBuffer: 20 * 1024 * 1024,
    });
    stdout = result.stdout ?? "";
    stderr = result.stderr ?? "";
  } catch (error) {
    stdout = error.stdout?.toString() ?? "";
    stderr = error.stderr?.toString() ?? String(error);
  }
  const elapsedMs = Date.now() - start;
  const parsed = parseOutput(stdout);
  const perf = parsePerf(stderr);
  const normalized = normalizePrediction(parsed.json);
  predictions[fixture.id] = parsed.json ?? null;
  rows.push({
    id: fixture.id,
    expected: fixture.expected,
    raw: parsed.text,
    json: parsed.json,
    parsed: normalized,
    elapsedMs,
    perf,
  });
  const ok = normalized
    ? `${normalized.kind} ${normalized.amountCents ?? "-"} ${normalized.category ?? "-"}`
    : `INVALID (${parsed.text.slice(0, 60)})`;
  console.log(
    `${fixture.id}: ${String(elapsedMs).padStart(6)}ms  load=${perf.loadMs ?? "?"} prompt=${perf.promptEvalMs ?? "?"} eval=${perf.evalMs ?? "?"}  -> ${ok}`,
  );
}

const evaluation = evaluateAll(selected, predictions);
const summaryPct = Object.fromEntries(
  Object.entries(evaluation.summary).map(([key, value]) =>
    typeof value === "number" && key.endsWith("Rate") || key.endsWith("Accuracy") || key.endsWith("Recall") || key.endsWith("Positives")
      ? [key, Number((value * 100).toFixed(1))]
      : [key, value],
  ),
);
const output = {
  model: modelFile,
  name,
  cases: selected.length,
  summary: evaluation.summary,
  summaryPct,
  rows: rows.map((row, index) => ({ ...row, metrics: evaluation.rows[index] })),
};
fs.writeFileSync(path.join(root, outFile), JSON.stringify(output, null, 2) + "\n");
console.log("\nSummary:", JSON.stringify(summaryPct, null, 2));
console.log("Wrote", path.join(root, outFile));
fs.rmSync(tempPromptsDir, { recursive: true, force: true });
