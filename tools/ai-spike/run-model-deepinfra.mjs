// Runs fixtures against a DeepInfra OpenAI-compatible chat model (remote spike baseline).
// Usage: DEEPINFRA_API_KEY=... node run-model-deepinfra.mjs --model deepseek-ai/DeepSeek-V4.1-Flash-1214 --out results-deepinfra.json [--all]
import fs from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";
import { normalizePrediction, evaluateAll } from "./rules-baseline.mjs";

const root = path.dirname(fileURLToPath(import.meta.url));
const args = process.argv.slice(2);
function arg(name, fallback = null) {
  const i = args.indexOf(name);
  return i >= 0 && args[i + 1] ? args[i + 1] : fallback;
}
const apiKey = process.env.DEEPINFRA_API_KEY;
if (!apiKey) throw new Error("DEEPINFRA_API_KEY env var is required");
const model = arg("--model", "deepseek-ai/DeepSeek-V4.1-Flash-1214");
const name = arg("--name", "deepinfra-deepseek");
const outFile = arg("--out", `results-${name}.json`);
const all = args.includes("--all");
const endpoint = "https://api.deepinfra.com/v1/openai/chat/completions";
const schema = JSON.parse(fs.readFileSync(path.join(root, "schema.json"), "utf8"));
const systemPrompt = fs.readFileSync(path.join(root, "system-prompt.pt-BR.txt"), "utf8");
const fixtures = JSON.parse(fs.readFileSync(path.join(root, "fixtures.json"), "utf8"));
const subsetIds = new Set([
  "case-001", "case-003", "case-005", "case-007", "case-018", "case-019",
  "case-020", "case-021", "case-029", "case-031", "case-032", "case-041",
  "case-043", "case-049", "case-050", "case-053", "case-057", "case-067",
  "case-068",
]);
const selected = all ? fixtures : fixtures.filter((item) => subsetIds.has(item.id));

function parseOutput(raw) {
  let text = String(raw ?? "").trim();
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

async function callModel(messages) {
  let lastError = null;
  for (let attempt = 1; attempt <= 4; attempt += 1) {
    const start = Date.now();
    try {
      const response = await fetch(endpoint, {
        method: "POST",
        headers: {
          Authorization: `Bearer ${apiKey}`,
          "Content-Type": "application/json",
        },
        body: JSON.stringify({
          model,
          messages,
          temperature: 0,
          max_tokens: 200,
          response_format: { type: "json_object" },
        }),
      });
      const elapsedMs = Date.now() - start;
      const bodyText = await response.text();
      if (!response.ok) {
        lastError = new Error(`HTTP ${response.status}: ${bodyText.slice(0, 300)}`);
        await new Promise((resolve) => setTimeout(resolve, 1000 * attempt));
        continue;
      }
      const body = JSON.parse(bodyText);
      const content = body.choices?.[0]?.message?.content ?? "";
      return { content, elapsedMs, usage: body.usage ?? null, httpStatus: response.status };
    } catch (error) {
      lastError = error;
      await new Promise((resolve) => setTimeout(resolve, 1000 * attempt));
    }
  }
  throw lastError ?? new Error("request failed");
}

const predictions = {};
const rows = [];
for (const fixture of selected) {
  const userPrompt = `Data de referência: ${fixture.referenceDate}\nApp: ${fixture.app}\nTítulo: ${fixture.title}\nTexto: ${fixture.text}\nResponda somente com o JSON conforme o schema: ${JSON.stringify(schema)}`;
  const result = await callModel([
    { role: "system", content: systemPrompt },
    { role: "user", content: userPrompt },
  ]);
  const parsed = parseOutput(result.content);
  const normalized = normalizePrediction(parsed.json);
  predictions[fixture.id] = parsed.json ?? null;
  rows.push({
    id: fixture.id,
    expected: fixture.expected,
    raw: parsed.text,
    json: parsed.json,
    parsed: normalized,
    elapsedMs: result.elapsedMs,
    usage: result.usage,
  });
  const ok = normalized
    ? `${normalized.kind} ${normalized.amountCents ?? "-"} ${normalized.category ?? "-"}`
    : `INVALID (${parsed.text.slice(0, 80)})`;
  console.log(`${fixture.id}: ${String(result.elapsedMs).padStart(5)}ms -> ${ok}`);
}

const selectedForEval = fixtures.filter((fixture) => rows.some((row) => row.id === fixture.id));
const evaluation = evaluateAll(selectedForEval, predictions);
const summaryPct = Object.fromEntries(
  Object.entries(evaluation.summary).map(([key, value]) =>
    typeof value === "number" &&
    (key.endsWith("Rate") || key.endsWith("Accuracy") || key.endsWith("Recall") || key.endsWith("Positives"))
      ? [key, Number((value * 100).toFixed(1))]
      : [key, value],
  ),
);
const output = {
  model,
  name,
  endpoint,
  cases: rows.length,
  summary: evaluation.summary,
  summaryPct,
  rows: rows.map((row) => ({ ...row, metrics: evaluation.rows.find((item) => item.id === row.id) })),
};
fs.writeFileSync(path.join(root, outFile), JSON.stringify(output, null, 2) + "\n");
console.log("\nSummary:", JSON.stringify(summaryPct, null, 2));
console.log("Wrote", path.join(root, outFile));
