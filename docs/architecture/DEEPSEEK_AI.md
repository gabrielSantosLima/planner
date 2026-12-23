# Planner — Remote AI Plan (DeepSeek on DeepInfra)

Design plan for using DeepSeek as the notification evaluation model, superseding
the earlier "local rules only / no cloud" MVP decision. The on-device SLM
spike remains rejected; this plan covers a remote DeepSeek extractor with
explicit user consent, offline retry queue and deterministic local fallback.

## 1. Decision summary (confirmed)

| Area | Decision |
| --- | --- |
| Provider | DeepInfra OpenAI-compatible API: `https://api.deepinfra.com/v1/openai/chat/completions` |
| Model | `deepseek-ai/DeepSeek-V4.1-Flash-1214` (tested in `docs/architecture/AI_SPIKE.md`: 100% on the 19-case subset; 94.1% category on all 68) |
| Role | DeepSeek is the **primary** extractor for candidate notifications; local deterministic rules are the fallback/cross-check |
| Data flow | NotificationListenerService → local filter → local dedup → rules pre-extraction → DeepSeek request → normalize → draft queue → user confirm/edit/discard |
| Consent | Asked during initial onboarding (explicit opt-in); if skipped/declined, AI stays off and rules are used; can be changed anytime in Settings |
| API key | **BYOK**: entered in Settings, stored encrypted on device with Android Keystore, never in repo/APK/backup/logs |
| Network | Add only `INTERNET` permission; no backend, no analytics, no crash reporting, no cleartext traffic |
| Failures/offline | When AI is active and a transient failure occurs (no network, timeout, 429/5xx, invalid response), the event is **queued for retry**; no rules draft is created while it waits. Rules fallback is used when AI is off/not consented/removed or after retry exhaustion |
| Human review | Mandatory draft queue; never auto-save a transaction |
| Retention | Raw notification text stays local and is deleted when the draft/pending item is resolved or after 30 days |
| Cost control | Local filtering + dedup before requests, `max_tokens` cap, bounded retry/backoff, local usage counters |

## 2. Goals and non-goals

**Goals**
- Use DeepSeek V4.1 Flash 1214 as the primary evaluator of financial
  notification candidates, suggesting kind, amount, date, description and
  category in pt-BR.
- Preserve Planner's local-first financial data: transactions/bills/settings
  remain in SQLite on the device, with no backend account or sync.
- Make cloud data sharing explicit, minimal and revocable.
- Work while the app is closed/backgrounded; queue failed remote evaluations
  and retry when connectivity returns.
- Keep extraction replaceable behind `TransactionExtractor`.

**Non-goals**
- Sending the entire notification stream or non-financial notifications.
- Auto-saving extracted transactions without user review.
- Cloud sync/backup of financial data.
- Storing a shared API key in the repository or compiled APK.
- In-app payments/billing for DeepInfra usage.

## 3. Data privacy and consent

- **Onboarding question.** On first run, the onboarding asks whether the user
  wants remote AI (`Usar IA remota DeepSeek para avaliar notificações?`) with
  clear text and a link to DeepInfra's data policy/privacy terms.
  - "Agora não — usar regras locais": `ai_enabled=0`, rules-only behavior;
    user can enable later in Settings.
  - "Ativar IA remota": shows consent/key setup (BYOK key field + test/save);
    only after explicit consent and a saved key does `ai_enabled=1` with
    `ai_consent_at` set. Without a key the toggle stays off.
  - If the user skips/does not finish, AI remains off; no notification text is
    sent anywhere.
- **What is sent:** only candidate notifications after local filter and dedup:
  app label/package, title, text and timestamp, plus the reference date. OTP,
  security, promo, limit, balance and scheduled notifications are rejected
  locally and never leave the device.
- **Consent copy:** explains that the text is sent to DeepInfra using the
  user's own API key, used only to extract the draft, and that AI can be
  disabled/removed at any time.
- **No secrets in logs:** never log API key, request headers, full notification
  body or provider response in release logs. Debug logging is redacted and
  disabled in release builds.
- **Key handling:** BYOK key stored via `SecretStore` using Android Keystore
  AES-256-GCM; ciphertext in private app storage, excluded from Room backup and
  Android auto-backup (`allowBackup=false` or explicit data-extraction rules).
  Removing the key wipes the ciphertext and disables AI.
- **Backup/restore:** SQLite backup includes drafts/settings/pending events but
  **not** the API key. Restoring a backup resets `ai_enabled=0`, clears
  `ai_consent_at`, clears pending AI events and requires consent + key entry
  again, so restored data never silently starts sending notifications.
- **Retention:** notification raw text lives only in local Room
  (`notification_pending` or `notification_drafts`); delete raw text when the
  draft is confirmed/discarded or pending event is resolved; prune unresolved
  rows older than 30 days. DeepInfra-side retention follows the provider's
  policy accepted during consent.
- **Status visibility:** Settings shows AI status ("DeepSeek ativa", "Regras
  locais — IA desligada", "Chave inválida — X aguardando", "Sem conexão — X
  aguardando"), pending queue count and local usage counters.

## 4. API contract

### Endpoint

`POST https://api.deepinfra.com/v1/openai/chat/completions`

Headers:
- `Authorization: Bearer <user_api_key>` (never logged/persisted in requests)
- `Content-Type: application/json`

Request body:

```json
{
  "model": "deepseek-ai/DeepSeek-V4.1-Flash-1214",
  "messages": [
    { "role": "system", "content": "<versioned pt-BR extraction prompt>" },
    { "role": "user", "content": "Data de referência: 2026-12-23\nApp: Nubank\nTítulo: ...\nTexto: ...\n..." }
  ],
  "temperature": 0,
  "max_tokens": 200,
  "response_format": { "type": "json_object" }
}
```

Expected assistant content (validated strictly; unknown keys rejected):

```json
{
  "kind": "EXPENSE | INCOME | IGNORE",
  "amount": "76,40 | null",
  "date": "YYYY-MM-DD | null",
  "description": "string | null",
  "category": "approved category name | null"
}
```

- System prompt: versioned pt-BR prompt/schema validated in `tools/ai-spike/`
  (`system-prompt.pt-BR.txt`, `schema.json`), stored as asset/code constant with
  `promptVersion` (e.g., `deepseek-ptbr-v1`).
- Reference date: local device date (injected `TimeProvider`), sent in the user
  message so "hoje/ontem" resolves consistently.
- Normalization: parse `amount` to `Long` cents (pt-BR comma, dot decimals,
  thousands); validate `date` ISO; map category names with accent/case
  normalization to the approved list; unknown category → `Outros`;
  `description` trimmed/limited; `kind=IGNORE` clears other fields.
- Validation failures are treated as transient extraction failures (queue
  retry as below), never creating a malformed draft.

### Client behavior

- Implement `DeepSeekClient` in `core/ai/` using OkHttp + kotlinx.serialization.
- Timeouts: connect 5 s, read 12 s, call 15 s; no streaming.
- Retries inside one attempt: maximum 2 immediate retries with exponential
  backoff + jitter for network errors, 408, 429 (respect `Retry-After`) and 5xx.
  Do **not** retry 400/401/403 — 401/403 pauses the queue and marks key invalid.
- Concurrency: one request per candidate notification; pending queue processed
  serially/small cap to control cost and rate spikes.
- Dedup: hash lookup before network; insert/update dedup row and pending row
  before request so WorkManager retries do not resend duplicate notifications.

### Cost and latency expectations (from spike)

- 19-case subset: 100% accuracy, median 0.70 s / p95 1.15 s per request via
  DeepInfra; all 68 cases: 94.1% category, 100% other fields.
- Usage sample: ~581 prompt + 34 completion tokens per case; ~$0.000018/case at
  observed pricing (pricing/quotas subject to DeepInfra changes).
- Local request/token/cost counters stored in Settings; local rate cap and
  bounded retries/backoff prevent runaway loops.

## 5. Notification pipeline (updated)

```mermaid
sequenceDiagram
  participant Bank as Bank app
  participant NLS as NotificationListenerService
  participant WM as NotificationProcessingWorker
  participant Filter as LocalFilter + Dedup
  participant Rules as RulesExtractor (fallback/cross-check)
  participant Key as SecretStore (Keystore)
  participant DS as DeepSeekClient
  participant API as DeepInfra API
  participant DB as Room
  participant Queue as AiQueueWorker (network retry)
  participant User as Draft review queue

  Bank->>NLS: onNotificationPosted(sbn)
  NLS->>WM: enqueue unique work (raw event)
  WM->>Filter: candidate? + hash dedup
  Filter-->>WM: reject non-financial / duplicate
  WM->>Rules: local pre-extraction (fallback/diagnostics)
  alt AI enabled + consented + key present
    WM->>Key: decrypt BYOK key (in memory only)
    WM->>DS: extract(input, key, referenceDate)
    DS->>API: POST chat/completions (model V4.1 Flash 1214)
    alt valid DeepSeek result
      API-->>DS: JSON result
      DS-->>WM: ExtractionResult (provider=DEEPSEEK)
      WM->>DB: insert NotificationDraft(PENDING, provider=DEEPSEEK)
    else transient failure / no network / timeout / 429/5xx / invalid JSON
      DS-->>WM: failure
      WM->>DB: insert NotificationPendingEvent(attempts=0, next_retry_at, last_error)
      WM->>Queue: schedule retry when network available (WorkManager)
    else 401/403 invalid key
      DS-->>WM: auth failure
      WM->>DB: pause pending queue + ai_last_error=KEY_INVALID
    end
  else AI disabled / not consented / no key
    WM->>Rules: use rules result (provider=RULES)
    WM->>DB: insert NotificationDraft(PENDING, provider=RULES)
  end
  Queue->>DS: retry pending events when network returns
  Queue->>DB: on success -> draft DEEPSEEK; on exhaustion -> rules draft
  User->>DB: review queue -> confirm/edit/discard
```

Rules:

1. **Listener** behavior unchanged: ignore own/ongoing/group-summary; enqueue
   WorkManager work; no network in the listener callback.
2. **Local filter and dedup** run before any network call. Reject clear OTP,
   promo, limit, fatura, boleto gerado/vencimento, agendamento, cupom, saldo,
   cashback acumulado, recusa, pendência; require financial keyword/amount
   candidate. Filter version recorded; dedup reserved before request.
3. **Rules pre-extraction** always runs locally for candidates. It provides:
   - immediate fallback when AI is intentionally off/not consented;
   - a safety fallback after queue retry exhaustion or when user removes key;
   - local cross-check/diagnostic metric (rules vs DeepSeek) without blocking.
4. **DeepSeek primary** when `ai_enabled && ai_consent_at != null && key present`:
   - request built from versioned prompt + schema + reference date;
   - valid result → draft with `provider=DEEPSEEK` (or ignore if `kind=IGNORE`);
   - `kind=IGNORE` creates no draft; dedup row retained; local mismatch metric
     if rules had a candidate.
5. **Queue on failure (confirmed decision):**
   - AI is enabled, but notification cannot be evaluated due to no network,
     timeout, 429/5xx, invalid response or other transient error → persist the
     raw event in `notification_pending` and schedule `AiQueueWorker` with
     network constraint/backoff. **No rules draft is created while waiting.**
   - Retry schedule is exponential with jitter, e.g., 30 s, 2 min, 10 min,
     1 h, 6 h (max 5 retries); each attempt re-checks AI/key/consent and dedup.
   - On retry success → create DeepSeek draft / ignore as above; delete pending
     row. On max-attempt exhaustion → safety rules fallback creates a draft
     tagged `provider=RULES`, `fallback_reason=AI_RETRY_EXHAUSTED` (or ignore if
     rules found nothing) and deletes the pending row so the notification does
     not stay stuck forever.
   - **401/403 invalid key** pauses the queue (`state=PAUSED_KEY_INVALID`,
     `ai_last_error=KEY_INVALID`), no automatic retries; Settings prompts the
     user to fix/replace the key. Fixing the key resumes the queue. Disabling
     AI or removing the key drains pending events through local rules
     (`fallback_reason=AI_DISABLED/KEY_REMOVED`), so no data is sent and nothing
     is lost.
   - Pending events are shown as count/status in Settings and the notification
     queue header; user can trigger retry now or discard pending items.
6. **Draft queue**: shows provider badge ("DeepSeek" / "Regras — fallback"),
   suggested category, amount/date/description; user confirms, edits or
   discards. Never auto-save. Confirmation creates the local transaction and
   marks draft `CONFIRMED` atomically; discard marks `DISCARDED` and clears raw
   body text.
7. **Background execution:** `NotificationProcessingWorker` and `AiQueueWorker`
   are `CoroutineWorker`s on `Dispatchers.IO`, using WorkManager network
   constraint/backoff for pending events; no foreground service by default.
   Existing boot receiver/reminder jobs remain unchanged.
8. **User disable/rollback:** toggling AI off or removing the key immediately
   stops network use; queued events are drained with local rules (or discarded
   per user action); no app update needed.

## 6. Data model changes (Room v2 migration)

Add to `notification_drafts`:

- `extractor_provider TEXT NOT NULL DEFAULT 'RULES'` — `DEEPSEEK` | `RULES`
- `fallback_reason TEXT NULL` — e.g., `AI_DISABLED`, `AI_NOT_CONSENTED`,
  `KEY_REMOVED`, `AI_RETRY_EXHAUSTED`
- `prompt_version TEXT NULL` / keep `extractor_version TEXT` (e.g.,
  `deepseek-v4.1-flash-1214` / `rules-v1`)
- `request_tokens INTEGER NULL`, `response_tokens INTEGER NULL`,
  `estimated_cost_usd REAL NULL` (optional, for transparency/debug)

Add `notification_pending` (queued remote events):

- `id INTEGER PK autoincrement`
- `package_name TEXT NOT NULL`, `app_label TEXT NULL`, `notification_key TEXT NULL`
- `title TEXT NULL`, `body_text TEXT NOT NULL`
- `posted_at INTEGER NOT NULL`, `captured_at INTEGER NOT NULL`
- `dedup_hash TEXT NOT NULL`
- `state TEXT NOT NULL DEFAULT 'WAITING'` — `WAITING` | `PAUSED_KEY_INVALID`
- `attempts INTEGER NOT NULL DEFAULT 0`, `next_retry_at INTEGER NULL`
- `last_error TEXT NULL` (short code only; never body/key)
- `created_at INTEGER NOT NULL`, `updated_at INTEGER NOT NULL`
- Indexes: `(state, next_retry_at)`, `dedup_hash`.

Add to `app_settings`:

- `ai_enabled INTEGER NOT NULL DEFAULT 0`
- `ai_consent_at INTEGER NULL` (set by explicit onboarding/Settings opt-in)
- `ai_onboarding_answered INTEGER NOT NULL DEFAULT 0`
- `ai_model TEXT NOT NULL DEFAULT 'deepseek-ai/DeepSeek-V4.1-Flash-1214'`
- `ai_requests_count INTEGER NOT NULL DEFAULT 0`
- `ai_last_error TEXT NULL` (short status code only)

Not in Room: API key (encrypted `SecretStore` only). Backup/restore rules:
exclude key; after restore force `ai_enabled=0`, clear `ai_consent_at` and
pending events, reset counters, require re-consent/key. Existing
`notification_dedup` and `reminder_log` stay unchanged. Migration 1→2 adds
columns/tables with defaults; write migration tests.

## 7. Package and architecture updates

Add under `core/`:

- `ai/DeepSeekClient.kt` — HTTP client, DTOs, timeouts/retries, usage mapping.
- `ai/DeepSeekTransactionExtractor.kt` — implements `TransactionExtractor`.
- `ai/PromptBuilder.kt` — versioned pt-BR system/user prompt builder.
- `ai/ExtractionResultNormalizer.kt` — JSON/amount/date/category normalization.
- `ai/ExtractorChain.kt` — DeepSeek primary + rules fallback/selection.
- `ai/AiQueueWorker.kt` — retries `notification_pending` with network/backoff.
- `security/SecretStore.kt` — Android Keystore AES-GCM encrypt/decrypt/delete
  API key; no plaintext persistence.
- `network/` — `NetworkMonitor` and shared OkHttp client.
- `notifications/NotificationPendingDao.kt` / Room entity.

Updates to existing components:

- `TransactionExtractor` stays the domain boundary.
- `NotificationProcessingWorker` runs filter/dedup/rules pre-check and either
  DeepSeek call, rules-only path, or pending queue insert; no direct UI/network
  code inside UI.
- `SettingsRepository`/settings screen adds AI consent, BYOK key
  entry/test/remove, model read-only, status, pending count and usage counters.
- Manual backup/restore excludes key and resets AI consent/pending events.
- Manifest adds `INTERNET` (and `ACCESS_NETWORK_STATE` if needed) with
  `usesCleartextTraffic="false"`; no other network/analytics permissions.

## 8. Settings/UI plan

**Initial onboarding (first run / after restore):**

- Ask "Usar IA remota DeepSeek para avaliar notificações?" with privacy
  explanation and link to provider policy; options:
  - "Agora não — usar regras locais" → AI off; no key requested; can enable in
    Settings later.
  - "Ativar IA remota" → consent confirmation + BYOK key field/test/save; only
    then `ai_enabled=1` and `ai_consent_at` set.
- Mark `ai_onboarding_answered=1`; if user skips, AI remains off.

**Settings → "IA nas notificações":**

- Master toggle reflecting `ai_enabled`; turning on shows consent/key setup if
  missing; turning off drains pending events via local rules (with progress).
- API key field (password-style paste; stored value never shown), "Salvar",
  "Testar chave" (minimal request), "Remover chave".
- Status row: DeepSeek ativa / desligada / chave inválida / sem conexão —
  aguardando / X notificações aguardando IA; last error code only.
- Pending queue: count, "Tentar agora", "Processar com regras", "Descartar
  pendentes".
- Model read-only: `DeepSeek V4.1 Flash 1214 (DeepInfra)`.
- Usage: requests count; optional estimated cost from API usage (labeled
  estimate).
- Explanation: only candidate notifications are sent; OTP/promo filtered
  locally; drafts require confirmation.

**Draft queue UI:** provider chip "DeepSeek" or "Regras — fallback" plus fields;
fallback drafts remain editable/confirmable. Pending AI events do not appear as
confirmable drafts; they show as a pending count/status until evaluated.

## 9. Error handling matrix

| Condition | Behavior |
| --- | --- |
| AI off / not consented / no key | Skip network; local rules immediately; provider `RULES`; no pending queue |
| AI active, no network / timeout | Queue event in `notification_pending`; `AiQueueWorker` retries when network available; no draft yet |
| HTTP 429 / 5xx | Bounded in-request retries (`Retry-After`/backoff); if still failing → queue pending + backoff |
| Invalid JSON/schema/fields | Treat as transient failure → queue pending; retries; after max attempts rules fallback draft (`AI_RETRY_EXHAUSTED`) |
| HTTP 401/403 | Pause queue (`PAUSED_KEY_INVALID`), mark key invalid in Settings, no automatic retries; fixing key resumes; disabling AI drains via rules |
| Valid `IGNORE` | No draft created; dedup row retained; optional local mismatch metric |
| Duplicate notification | Dropped before network; no request |
| Key removed while enabled | AI disabled; clear ciphertext; pending events drained by rules (`KEY_REMOVED`) |
| Retry max exhausted | Rules fallback draft (`AI_RETRY_EXHAUSTED`) or ignore if rules find nothing; delete pending row |

No silent failure: statuses/errors are surfaced in Settings and queue views.

## 10. Testing and regression plan

- **Fixtures/regression:** reuse 68 synthetic pt-BR fixtures in
  `tools/ai-spike/fixtures.json`; acceptance targets: kind ≥95%, amount ≥95%,
  date ≥90%, category ≥80%, wrong amount <1%, IGNORE recall high.
  Reference spike results for `deepseek-ai/DeepSeek-V4.1-Flash-1214`: 100% on
  19-case subset; 68-case run 94.1% category and 100% other fields.
- **Mock HTTP server tests:** request body/model/headers (redact key), response
  parsing, schema validation, timeout/retry/429/401 handling, no retries on
  401; verify no key/body in logs.
- **Live API smoke test (optional, not in CI):** script reads
  `DEEPINFRA_API_KEY` from environment only; never commit key or recorded raw
  user notifications.
- **ExtractorChain tests:** AI disabled/not consented, missing key, valid
  IGNORE, rules mismatch, transient failure queues pending, max retry exhaustion
  falls back to rules, 401 pauses queue.
- **Pending queue tests:** persistence across process death, WorkManager network
  retry/backoff, retry success → DeepSeek draft, disable/remove key → rules
  drain, discard pending, 30-day cleanup, dedup prevents duplicate requests.
- **Room migration tests:** 1→2 columns/tables/defaults; backup/restore resets AI
  consent/pending and excludes key.
- **SecretStore tests:** encryption/decryption roundtrip, deletion, no plaintext
  in storage/backup; instrumented test.
- **UI tests:** onboarding question (skip/decline/enable with key), consent,
  toggle off/on, key save/remove/status, pending queue actions, draft provider
  badge, confirm/edit/discard with fallback drafts.
- **Background tests:** app closed/device reboot; queued notification evaluated
  when network returns; no foreground service.

## 11. Rollout and milestones

Map to Milestone 5 (MVP phase 2 — notifications):

1. **M5a — Remote client foundation:** `SecretStore`, `DeepSeekClient`,
   `PromptBuilder`, normalizer, onboarding AI question + Settings AI section
   (toggle/consent/key/status), Room migration v2 (`notification_pending`,
   settings/drafts columns), manifest `INTERNET` + mock-server tests.
2. **M5b — Extractor chain + drafts + retry queue:** wire DeepSeek primary +
   rules fallback + `AiQueueWorker`; provider/fallback fields; pending queue
   UI/status/actions; draft queue badges; error matrix; regression fixtures.
3. **M5c — Validation:** emulator/device background tests (app closed), synthetic
   notifications via adb, offline queue/retry when network returns, 401/key
   removal/disable drains via rules, privacy checks (no key/body in logs/backup),
   cost/latency acceptance.

Rollback is safe: turning off `ai_enabled` (or removing the key) reverts the app
to rules-only without an app update; on-device SLM artifacts are not bundled.

## 12. Confirmed decisions

- **BYOK** in Settings: the user enters their own DeepInfra API key; no key is
  baked into the APK or committed. (A key pasted into chat should be
  rotated/revoked after testing.)
- **DeepSeek primary + rules fallback:** candidate notifications after local
  filter/dedup are evaluated by DeepSeek when AI is enabled; local rules serve
  as fallback/cross-check and for AI disabled/not consented.
- **Queue on failure:** no network, timeout, 429/5xx or invalid response queues
  the event for background retry when connectivity returns; no rules draft is
  created while waiting; max attempt exhaustion falls back to rules as safety.
  Invalid key pauses the queue until fixed; disabling AI drains pending events
  through local rules.
- **Onboarding asks:** initial onboarding asks whether to enable remote AI
  (explicit opt-in); if skipped/declined AI stays off; can be enabled later in
  Settings; restore requires re-consent and key re-entry.
