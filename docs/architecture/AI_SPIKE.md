# Planner — On-Device AI Spike (Milestone 3)

Status: complete. This spike evaluated whether Planner should bundle a compact
SLM for notification extraction in the MVP or use deterministic rules first.

## 1. Goal and questions

Original decision in `PLAN.md`: decide the AI packaging after architecture and
design system. The spike tests:

1. Can a compact quantized SLM extract a transaction draft from pt-BR bank
   notifications when constrained to JSON output?
2. Does it beat a deterministic rules baseline enough to justify its APK size,
   RAM and latency?
3. Can extraction run on-device (no cloud) inside a background-friendly budget?

## 2. Environment

- Emulator AVD: `planner_api35` (Pixel 6, Android 15 / API 35, x86_64, 4 GB RAM,
  4 vCPU, WHPX acceleration, headless, 4 GB RAM, 1080×2400).
- Runtime: `llama.cpp` `cc69a1f` (`llama-completion`), cross-compiled with
  Android NDK r27b (`27.1.12297006`), Android API 26, x86_64, CPU-only; binary
  stripped to 9.6 MB.
- Generation flags per case: `--jinja -cnv -st` (chat template, single turn),
  `-n 120 -c 1024 -t 4 --temp 0 --top-p 1 --seed 1`, JSON schema constrained
  (`-jf schema.json`), no warmup.
- Each case ran in a fresh `llama-completion` process on the emulator (cold
  model load + full system prompt each time). Wall time was measured from the
  host through `adb shell`; `load`, `prompt eval`, `eval` and `total` times came
  from llama.cpp performance logs.
- Peak RSS sampled from `/proc/<pid>/status` (`VmHWM`) while the process ran.

## 3. Candidates

| Candidate | File | Size | License | Notes |
| --- | --- | ---: | --- | --- |
| Rules baseline | `rules-baseline.mjs` | < 1 MB logic | project code | Regex/keywords for amount, kind, date, merchant and category |
| Gemma 3 270M IT (Q4_K_M) | `unsloth/gemma-3-270m-it-GGUF` | 253,115,424 bytes (241 MiB) | Gemma Terms of Use | Smallest multilingual candidate; fits "compact ~100–250 MB" budget |
| Qwen2.5 0.5B Instruct (Q4_K_M) | `Qwen/Qwen2.5-0.5B-Instruct-GGUF` | 491,400,032 bytes (469 MiB) | Apache-2.0 | Stronger instruction-following assumption; larger |

Both models ran fully offline on the emulator. No network calls were made by
the extraction pipeline.

## 4. Dataset

Synthetic pt-BR bank notification corpus: `tools/ai-spike/fixtures.json`.

- 68 fixtures total: 48 positives (expenses, income, PIX/transfers, bill
  payments, installments) and 20 negatives (OTP, promo, limit, closed bill,
  scheduled payment, pending payment, refused purchase, balance, cashback).
- Reference date fixed at `2026-12-23`; relative dates (`hoje`, `ontem`) and
  explicit `dd/mm` are included.
- Ground truth fields: `kind` (EXPENSE/INCOME/IGNORE), `amountCents`, `date`,
  `description`, `category` using the approved Planner category list.
- Model evaluation subset: 19 fixtures (13 positives, 6 negatives) covering
  card purchases, Pix sent/received, salary, extra income, bills and hard
  negatives (OTP, closed bill, scheduled Pix, refused purchase, pending payment).
- Rules baseline was evaluated on all 68 fixtures and on the same 19-case subset.
- All messages are synthetic; no real user notifications or secrets are stored.

## 5. Results — quality

### Rules baseline (68 fixtures)

| Metric | Value |
| --- | ---: |
| Valid JSON / valid output | 100% |
| Kind accuracy (EXPENSE/INCOME/IGNORE) | 100% |
| Amount accuracy | 100% |
| Date accuracy | 100% |
| Description accuracy | 94.1% (4 regex edge cases) |
| Category accuracy | 100% |
| IGNORE recall | 100% |
| Wrong amount on positives | 0% |

### Comparison on the same 19-case subset

| Approach | Kind | Amount | Date | Description | Category | IGNORE recall | Wrong amount (pos.) |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| Rules baseline | 100% | 100% | 100% | 78.9% | 100% | 100% | 0% |
| Gemma 3 270M Q4_K_M | 68.4% | 100% | 94.7% | 100% | 57.9% | 50% | 0% |
| Qwen2.5 0.5B Q4_K_M | 52.6% | 84.2% | 89.5% | 94.7% | 57.9% | 50% | 15.4% |

Both models returned valid JSON 100% of the time thanks to JSON-schema
constraint, but semantic accuracy was low. Rules description misses were four
simple pattern gaps (installment “em 2x de”, “Renda extra recebida”, and
“Pagamento de conta/boleto realizado:”), not capability limits.

### Observed failure modes

- **Gemma 3 270M**: defaulted most categories to `Alimentação`; classified
  income/salary/refunds as `EXPENSE`; missed negatives (fatura fechada, Pix
  agendado, pagamento pendente); got date “ontem” wrong once. Amount extraction
  and description were accurate once parsed.
- **Qwen2.5 0.5B**: frequent EXPENSE/INCOME inversion (Pix sent as INCOME, bill
  payment as INCOME), installment total interpreted as double (2x 250 → 500),
  date “ontem” wrong, category mostly `Alimentação`/`Outros`, missed the same
  hard negatives, and 15.4% wrong amount on positives (includes mixed
  decimal/thousand formats like `3500.00`).
- Both models are far below the suggested thresholds (kind ≥ 95%, amount ≥ 95%,
  date ≥ 90%, category ≥ 80%, wrong amount < 1%, high IGNORE recall) in
  zero-shot mode with the compact prompts tested.

### Remote comparison — DeepSeek V4.1 Flash 1214 (DeepInfra)

After the on-device tests, the same prompt/schema was also run against the remote
model `deepseek-ai/DeepSeek-V4.1-Flash-1214` on DeepInfra (OpenAI-compatible API,
temperature 0, JSON response format) for comparison. No key is stored in the
repository.

- **19-case subset:** 100% on kind, amount, date, description, category and
  IGNORE recall; 0% wrong amount; 100% valid JSON.
- **All 68 fixtures:** 100% kind/amount/date/description/IGNORE; category 94.1%
  (4 arguable category disagreements: Livraria Cultura as Compras vs Educação,
  Rendimento as Renda extra vs Outros, and two Internet bill payments as
  Serviços e assinaturas vs Moradia).
- **Latency (API round trip via host):** median 0.70 s, p95 1.15 s on the
  subset; full 68 median 0.69 s, p95 1.15 s (min 0.53 s, max 1.50 s).
- **Usage/cost sample:** ~581 prompt + 34 completion tokens per case; DeepInfra
  reported ~$0.000018 per case in that run.
- **Trade-off:** requires internet, a third-party API key and sending the
  notification text to a cloud provider, which conflicts with Planner's
  local-first/no-`INTERNET`/no-cloud-AI MVP decision. It is therefore **not
  adopted for the MVP**, but it establishes the accuracy ceiling and a possible
  future user-consented fallback only if the privacy policy changes.

Artifacts: `results-deepinfra-v41flash-1214.json` (19-case subset),
`results-deepinfra-v41flash-1214-all.json` (68 cases) and
`run-model-deepinfra.mjs`.

## 6. Results — latency, memory and size

### Latency (19-case subset; fresh process per case)

| Model | Cold wall median | Cold wall p95 | Load median | Prompt eval median | Eval median | Prompt+eval median* | Prompt+eval p95* |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| Gemma 3 270M Q4_K_M | 4.73 s | 5.09 s | 3.39 s | 3.35 s | 0.73 s | 4.11 s | 4.37 s |
| Qwen2.5 0.5B Q4_K_M | 14.60 s | 15.12 s | 12.61 s | 12.59 s | 1.51 s | 14.12 s | 14.59 s |

\* Prompt+eval = llama.cpp `prompt eval time` + `eval time` from logs. This
includes re-processing the full system prompt on every fresh invocation.
Keeping the model loaded and caching the system prompt in a real app would
remove model load and most prompt processing per notification, but this warm
path was not measured in this spike and must not be assumed as validated.

### Memory and packaging

| Model | Peak RSS on emulator | Model file | Model + runtime estimate |
| --- | ---: | ---: | ---: |
| Gemma 3 270M Q4_K_M | ~362 MiB (370,956 KB) | 241 MiB | + runtime/engine/UI; APK/asset budget grows by >240 MB |
| Qwen2.5 0.5B Q4_K_M | ~565 MiB (578,568 KB) | 469 MiB | + runtime/engine/UI; exceeds compact ~250 MB budget |

Note: emulator is x86_64 CPU with WHPX; real ARM devices/NPU/GPU may differ in
latency and memory. The emulator is valid for functional/runtime validation and
as a rough CPU-only reference, not as a final hardware benchmark.

## 7. Decision and recommendation

> **Update after the spike:** the product decision changed to use the remote
> DeepSeek V4.1 Flash 1214 extractor with explicit consent, BYOK key encrypted
> on device, rules fallback and mandatory draft review. See
> [`DEEPSEEK_AI.md`](DEEPSEEK_AI.md). On-device Gemma/Qwen SLMs remain rejected;
> the recommendation below records the spike's on-device finding. The remote
> model is still not bundled and no on-device SLM is shipped.

**Do not bundle Gemma 3 270M or Qwen2.5 0.5B zero-shot for the MVP.** They are
too inaccurate on kind/category/IGNORE and add 240–470 MB of model plus
significant RAM/latency, while a deterministic rules baseline on the same
synthetic pt-BR corpus was near-perfect and free.

Adopted MVP storage/execution decision (updated after the remote test):

1. **Remote DeepSeek V4.1 Flash 1214** via DeepInfra as the primary extractor
   for candidate notifications, with explicit consent, BYOK key encrypted in
   Android Keystore, local filter/dedup before network, and mandatory draft
   review; detailed design in [`DEEPSEEK_AI.md`](DEEPSEEK_AI.md).
2. **Deterministic rules fallback** for AI off/missing key/offline/errors and
   as local pre-extraction/cross-check.
3. Keep the **`TransactionExtractor` abstraction** from `ARCHITECTURE.md` so
   the remote extractor can be swapped or paired with a future lightweight
   classical/fine-tuned model without changing feature code.
4. Keep the **draft review queue** mandatory: every extraction is confirmed,
   edited or discarded by the user; never auto-save.
5. Do not bundle on-device Gemma/Qwen SLMs (rejected above). Revisit only with
   a fine-tuned/classical model that meets the accuracy thresholds and fits the
   compact size/RAM/latency budget.
6. The remote test (100% on the 19-case subset, 94.1% category on 68, median
   0.70 s / p95 1.15 s, ~$0.000018/case) justifies this choice; it sends only
   candidate notification text to DeepInfra after user opt-in and never stores
   the API key in the repository, APK, logs or SQLite backup.

This supersedes the earlier tentative "bundle a compact SLM" preference; the
spike showed zero-shot compact SLMs are not accurate enough yet.

## 8. Limitations

- Synthetic corpus is pattern-friendly; a real inbox includes typos, promo
  phrasing, multi-line notifications, bank-specific wording and varying
  currencies/formats. Rules may drop below 100% on real data.
- Only one prompt/few-shot setup per model, temperature 0, JSON schema
  constrained; no fine-tuning, grammar tweaks or model larger than 0.5B tested.
- Fresh process per case inflates latency; warm cached behavior in an Android
  service still needs validation once an extractor is integrated.
- Emulator x86_64/WHPX is not a physical ARM/NPU device; thermal, battery and
  OEM memory behavior are not measured.
- Automatic installment detection (“3/12”) was not part of this spike.

## 9. Artifacts and reproduction

Checked-in artifacts under `tools/ai-spike/`:

- `fixtures.json` — 68 synthetic pt-BR notification fixtures with ground truth
- `system-prompt.pt-BR.txt`, `schema.json` — model prompt and JSON schema
- `rules-baseline.mjs`, `run-baseline.mjs` — rules extractor + baseline runner
- `run-model-emulator.mjs` — runs a GGUF model on the emulator via `adb`
- `compare-results.mjs`, `recompute-results.mjs` — metrics/table generation
- `results-rules.json`, `results-gemma270m.json`, `results-qwen05b.json`,
  `results-deepinfra-v41flash-1214.json`,
  `results-deepinfra-v41flash-1214-all.json`, `comparison.json` — raw per-case
  results and summaries

Models and the cross-compiled llama.cpp binary were kept outside the repository
(temp directory and emulator `/data/local/tmp/ai-spike`) and are not committed.

Reproduce (with emulator running):

```bash
cd tools/ai-spike
node run-baseline.mjs
node run-model-emulator.mjs --name gemma270m --model gemma-3-270m-it-Q4_K_M.gguf --out results-gemma270m.json
node run-model-emulator.mjs --name qwen05b --model qwen2.5-0.5b-instruct-q4_k_m.gguf --out results-qwen05b.json
node compare-results.mjs
```
