# Planner — Architecture

Milestone 2 deliverable. This document defines the architecture for the Planner
Android MVP before application code is written. It builds on the locked decisions
in `PLAN.md` and the approved design system in `docs/design/DESIGN_SYSTEM.md`.

## 1. Overview

Planner is a local-first Android app (Kotlin + Jetpack Compose) that stores all
financial data in SQLite via Room, runs without a backend, and works while
closed/backgrounded. Notification candidates are evaluated by the remote
DeepSeek `deepseek-ai/DeepSeek-V4.1-Flash-1214` model via DeepInfra with explicit
user consent (BYOK key encrypted on device), with deterministic local rules as
fallback. The MVP adds only the `INTERNET` permission for that provider; there
is no backend account/sync, analytics or crash SDK. See
`docs/architecture/DEEPSEEK_AI.md` for the remote AI design.

```mermaid
flowchart TB
  subgraph UI["UI / Presentation (Jetpack Compose)"]
    Screens["Screens + ViewModels (UDF)"]
    Nav["Navigation Compose"]
    DS["Design System (V2 tokens/components)"]
    Screens --> Nav
    Screens --> DS
  end

  subgraph DOMAIN["Domain (pure Kotlin)"]
    UC["Use cases"]
    Calc["Pure calculators (balance, simulator, recurrence, installments)"]
    RepoInt["Repository interfaces"]
    ExtractInt["TransactionExtractor interface (DeepSeek remote + rules fallback)"]
  end

  subgraph DATA["Data"]
    RepoImpl["Repository implementations"]
    DAO["Room DAOs"]
    DB["SQLite via Room"]
    Backup["SQLite backup / restore (SAF)"]
    Settings["App settings (Room single row)"]
  end

  subgraph PLATFORM["Android platform / background"]
    NLS["NotificationListenerService"]
    WM["WorkManager workers"]
    Boot["BootReceiver"]
    Reminder["Local notifications (bill reminders)"]
    Bio["BiometricPrompt (device biometric/PIN)"]
    SAF["Storage Access Framework"]
    KeyStore["SecretStore (Android Keystore, BYOK key)"]
  end

  DeepInfra["DeepInfra API (DeepSeek V4.1 Flash 1214)"]

  NLS --> WM
  WM --> ExtractInt
  ExtractInt --> DeepInfra
  ExtractInt --> KeyStore
  WM --> RepoInt
  Boot --> WM
  Reminder --> WM
  Screens --> UC
  UC --> RepoInt
  UC --> Calc
  UC --> ExtractInt
  RepoInt --> RepoImpl
  RepoImpl --> DAO
  DAO --> DB
  RepoImpl --> Settings
  Backup --> DB
  SAF --> Backup
```

## 2. Architecture decisions (ADRs)

| ID | Decision | Rationale |
| --- | --- | --- |
| ADR-001 | Single Gradle module `:app`, organized by feature and core packages, with seams to extract modules later | Fastest MVP path without losing boundaries; multi-module adds build overhead now |
| ADR-002 | Kotlin + Jetpack Compose + Material 3, custom Planner theme tokens (no dynamic Material You colors) | Brand violet is fixed; design system V2 is token-driven |
| ADR-003 | UDF with ViewModel + immutable `UiState` (`StateFlow`), one-off events via `Channel`/`SharedFlow`; Kotlin coroutines + Flow | Standard, testable Android architecture; Compose-friendly |
| ADR-004 | Navigation Compose with type-safe routes; bottom navigation with 5 tabs | Matches design system navigation and MVP screens |
| ADR-005 | Hilt for DI, including `@HiltWorker` for WorkManager and `@AndroidEntryPoint` for the notification listener | Standard Android DI; works with background components |
| ADR-006 | Room + SQLite, money stored as `Long` cents, dates as epoch day (`LocalDate`), timestamps as epoch millis | Exact arithmetic, timezone-safe day math, easy migrations/backup |
| ADR-007 | `bill_series` + materialized `bills`; marking a recurring bill paid creates the next occurrence; installment plans create all N pending bills upfront | Simple queries for dashboard/simulator; supports editing/deleting occurrences; preserves month-end anchors |
| ADR-008 | Balance = `initialBalance + sum(income transactions) - sum(expense transactions)`; paid bills/installments create linked transactions; unpaid bills never affect balance | Matches approved formula and keeps realized vs planned money separate |
| ADR-009 | Notification pipeline runs in `NotificationListenerService` → WorkManager worker → extractor → draft queue; no foreground service by default | Works with app closed/backgrounded; Android-friendly; add foreground service only if the AI spike requires it |
| ADR-010 | `TransactionExtractor` interface with remote DeepSeek V4.1 Flash 1214 (DeepInfra) as primary for candidate notifications and deterministic local rules as fallback; on-device SLMs rejected by spike; explicit user consent required | Spike showed remote model exceeds compact SLM accuracy; interface keeps extraction swappable |
| ADR-011 | Manual SQLite backup via SAF (`CreateDocument`/`OpenDocument`), plain unencrypted file with explicit warning | Approved backup decision; no backend/cloud |
| ADR-012 | App lock via `BiometricPrompt` with `BIOMETRIC_STRONG or DEVICE_CREDENTIAL`; no custom PIN stored | Uses device biometric/PIN; no extra secret storage |
| ADR-013 | Bill reminders via WorkManager daily scan + local notification channel + `reminder_log` dedupe; reschedule on boot | Configurable reminders without exact-alarm permission; works in background |
| ADR-014 | `INTERNET` permission only for DeepInfra API; no backend account/sync, no analytics, no crash SDK; BYOK key encrypted with Android Keystore; initial onboarding asks consent (AI stays off unless opted in); transient failures queue for retry; backup excludes key and resets consent/pending | Keeps financial data local while allowing the chosen remote evaluator with explicit consent |
| ADR-015 | Locales `pt-BR` (default product) + English; currency always BRL | Approved locale/currency decision |

## 3. Package structure (single `:app` module)

```text
com.planner.app
├── PlannerApp.kt                    # Application, Hilt, WorkManager Configuration.Provider
├── MainActivity.kt                  # Single activity, edge-to-edge, app lock host
├── app/
│   ├── navigation/                  # Routes, NavHost, bottom bar wiring
│   ├── theme/                       # Planner design-system tokens -> Material 3
│   └── di/                          # Hilt modules (DB, DAOs, repos, dispatchers, clock)
├── core/
│   ├── model/                       # Domain models, enums, value types
│   ├── database/
│   │   ├── PlannerDatabase.kt
│   │   ├── entity/                  # Room entities
│   │   ├── dao/                     # Room DAOs
│   │   ├── converter/               # Enum/date converters if needed
│   │   ├── migration/               # Explicit migrations + tests
│   │   └── seed/                    # Default categories + settings row
│   ├── data/                        # Repository implementations + mappers
│   ├── backup/                      # SQLite export/import via SAF
│   ├── notifications/
│   │   ├── PlannerNotificationListenerService.kt
│   │   ├── NotificationFilter.kt
│   │   ├── NotificationDedup.kt
│   │   ├── TransactionExtractor.kt  # interface + rules implementation
│   │   ├── NotificationProcessingWorker.kt
│   │   └── DraftCleanupWorker.kt
│   ├── ai/                          # DeepSeek remote client + extractor chain
│   │   ├── DeepSeekClient.kt
│   │   ├── DeepSeekTransactionExtractor.kt
│   │   ├── PromptBuilder.kt
│   │   ├── ExtractionResultNormalizer.kt
│   │   ├── ExtractorChain.kt        # DeepSeek primary + rules fallback
│   │   └── AiQueueWorker.kt         # retries notification_pending with network/backoff
│   ├── network/                     # Shared OkHttp client + NetworkMonitor
│   ├── reminders/
│   │   ├── BillReminderScheduler.kt
│   │   ├── BillReminderWorker.kt
│   │   └── BootCompletedReceiver.kt
│   ├── security/                    # AppLockManager (BiometricPrompt) + SecretStore (Keystore)
│   └── util/                        # MoneyFormatter, DateProvider, Clock
├── domain/
│   ├── repository/                  # Repository interfaces
│   └── usecase/                     # Use cases (dashboard, bills, simulator, drafts, backup)
├── feature/
│   ├── dashboard/
│   ├── transactions/
│   ├── bills/
│   ├── planning/                    # Purchase simulator
│   ├── notifications/               # Permission onboarding + draft review queue
│   └── settings/                    # Categories, backup/restore, security, reminders, theme
└── ui/                              # Shared Compose components built from design tokens
```

Boundaries: `feature` depends on `domain` and `core.model`/design tokens;
`domain` is pure Kotlin with no Android framework dependencies; `core.data` and
platform packages depend on Room/WorkManager/Android APIs; UI never touches
Room entities or DAOs directly.

## 4. Navigation and screens

Bottom navigation (5 tabs):

| Tab | Route | Content |
| --- | --- | --- |
| Início | `dashboard` | Balance card, month summary, category chart, upcoming bills (7/30 days), overdue alert, recent activity, draft-review badge |
| Extratos | `transactions` | Filterable transaction list (month, type, category), search, edit/delete |
| Contas | `bills` | Pending/paid/overdue bills, recurring and installment groups, mark paid/unpaid |
| Planejar | `planning` | Purchase simulator "posso comprar?" |
| Perfil | `settings` | Theme, app lock, reminders, categories, backup/restore, notification onboarding, draft queue link |

Detail/form routes: `transaction/edit?id={id?}`,
`bill/edit?id={id?}&seriesId={seriesId?}`, `notification_queue`,
`notification_onboarding`, `categories`, `backup_restore`, `security`.
Quick-add bottom sheet from Dashboard/Extratos: Gasto, Renda, Conta, Simular.

```mermaid
flowchart LR
  Dashboard["Início"] --> TxEdit["Novo/editar gasto ou renda"]
  Dashboard --> BillsTab["Contas"]
  Dashboard --> Queue["Fila de rascunhos"]
  Dashboard --> Planning["Planejar / Simulador"]
  Transactions["Extratos"] --> TxEdit
  BillsTab --> BillEdit["Nova/editar conta"]
  Settings["Perfil"] --> Categories["Categorias"]
  Settings --> Backup["Backup / Restauração"]
  Settings --> Security["Bloqueio biométrico/PIN"]
  Settings --> Reminders["Lembretes"]
  Settings --> Onboarding["Permissão de notificações"]
```

Screen state: each screen has one ViewModel exposing `StateFlow<UiState>`
(loading/data/empty/error + form state). Forms keep IDs in `SavedStateHandle`;
one-off events use a `Channel`. Lists observe Room `Flow`s; aggregates use SQL
queries, not full-table loads in memory.

## 5. Database schema (Room, version 1)

All money is `amountCents: Long` (> 0 invariant enforced in domain/use cases).
Calendar dates are `epochDay` (`LocalDate.toEpochDay()`); audit timestamps are
epoch millis (`System.currentTimeMillis()`). Enums stored as TEXT.

```mermaid
erDiagram
  CATEGORIES ||--o{ TRANSACTIONS : "category_id (SET NULL)"
  CATEGORIES ||--o{ BILLS : "category_id (SET NULL)"
  CATEGORIES ||--o{ BILL_SERIES : "category_id (SET NULL)"
  CATEGORIES ||--o{ NOTIFICATION_DRAFTS : "suggested_category_id (SET NULL)"
  BILL_SERIES ||--o{ BILLS : "series_id (SET NULL)"
  BILLS ||--o{ TRANSACTIONS : "bill_id (SET NULL)"
  TRANSACTIONS ||--o| NOTIFICATION_DRAFTS : "result_transaction_id"

  CATEGORIES {
    INTEGER id PK
    TEXT name
    TEXT type "EXPENSE|INCOME"
    TEXT icon_key
    INTEGER color_argb
    INTEGER sort_order
    INTEGER is_default
    INTEGER is_archived
    INTEGER created_at
    INTEGER updated_at
  }

  BILL_SERIES {
    TEXT id PK "UUID"
    TEXT kind "RECURRING|INSTALLMENT"
    TEXT description
    INTEGER amount_cents "per occurrence or total"
    INTEGER installment_count "nullable"
    TEXT frequency "NONE|WEEKLY|MONTHLY|YEARLY"
    INTEGER interval "default 1"
    INTEGER anchor_date "epochDay first due date"
    INTEGER end_date "epochDay nullable"
    INTEGER category_id FK "nullable"
    INTEGER created_at
    INTEGER updated_at
  }

  BILLS {
    INTEGER id PK
    TEXT description
    INTEGER amount_cents
    INTEGER due_date "epochDay"
    INTEGER category_id FK "nullable"
    TEXT status "PENDING|PAID"
    TEXT series_id FK "nullable"
    INTEGER installment_index "1..N nullable"
    INTEGER paid_at "epochMillis nullable"
    INTEGER created_at
    INTEGER updated_at
  }

  TRANSACTIONS {
    INTEGER id PK
    TEXT type "EXPENSE|INCOME"
    INTEGER amount_cents
    INTEGER date "epochDay"
    TEXT description
    INTEGER category_id FK "nullable"
    TEXT source "MANUAL|BILL|NOTIFICATION"
    INTEGER bill_id FK "nullable"
    INTEGER created_at
    INTEGER updated_at
  }

  NOTIFICATION_DRAFTS {
    INTEGER id PK
    TEXT package_name
    TEXT app_label "nullable"
    TEXT notification_key "nullable"
    TEXT title "nullable"
    TEXT body_text
    INTEGER posted_at "epochMillis"
    INTEGER captured_at "epochMillis"
    TEXT status "PENDING|CONFIRMED|DISCARDED"
    TEXT type "EXPENSE|INCOME nullable"
    INTEGER amount_cents "nullable"
    INTEGER date "epochDay nullable"
    TEXT description "nullable"
    INTEGER suggested_category_id FK "nullable"
    REAL confidence "nullable"
    TEXT extractor_version "nullable"
    TEXT dedup_hash
    INTEGER result_transaction_id FK "nullable"
    INTEGER created_at
  }

  NOTIFICATION_DEDUP {
    TEXT hash PK
    TEXT package_name
    INTEGER first_seen_at
    INTEGER last_seen_at
  }

  REMINDER_LOG {
    INTEGER bill_id PK,FK
    TEXT kind PK "DAY_BEFORE|DUE_DAY|OVERDUE"
    INTEGER sent_on PK "epochDay"
  }

  APP_SETTINGS {
    INTEGER id PK "always 1"
    INTEGER initial_balance_cents
    TEXT theme_mode "SYSTEM|LIGHT|DARK"
    INTEGER app_lock_enabled
    INTEGER remind_day_before
    INTEGER remind_due_day
    INTEGER remind_overdue
    INTEGER updated_at
  }
```

Indexes:

- `transactions(date)`, `transactions(category_id)`, `transactions(type)`,
  `transactions(bill_id)`
- `bills(due_date, status)`, `bills(series_id)`, `bills(category_id)`
- `notification_drafts(status, captured_at)`, `notification_drafts(dedup_hash)`
- `notification_dedup(last_seen_at)`
- `categories(type, sort_order)`, unique `(type, name)`
- `bill_series(kind)`

Constraints and rules:

- Foreign keys enabled in Room; deleting a category archives it instead of
  hard-deleting when referenced (DAO checks references). `SET NULL` protects
  historical rows if a delete is forced.
- `app_settings` is a singleton row (`id = 1`), seeded at database creation:
  `initial_balance_cents = 0`, `theme_mode = SYSTEM`, reminders enabled,
  app lock disabled.
- Default categories are seeded in the same creation transaction using the
  approved list from `DESIGN_SYSTEM.md` (13 expense + 3 income, `is_default = 1`).
- Categories are editable/archivable/reorderable; `is_default` only identifies
  seeded items. Archive is used when a category has references; otherwise delete
  is allowed.
- `bill_series.frequency` is `NONE` only for a one-off bill that does not need a
  series (a one-off bill can have `series_id = NULL`); recurring series use
  `WEEKLY`, `MONTHLY`, or `YEARLY`; installment series use `MONTHLY`,
  `interval = 1`, `installment_count = N`.
- Schema is exported to `schemas/` (`exportSchema = true`); migrations are
  written explicitly and tested. `fallbackToDestructiveMigration` is never used
  in release builds.

### Schema additions for remote AI (Room v2)

- `notification_drafts`: add `extractor_provider` (`DEEPSEEK` | `RULES`,
  default `RULES`), `fallback_reason` (nullable), optional token/cost columns;
  keep `extractor_version` for model/prompt/rules version.
- `notification_pending`: queued candidate notifications awaiting remote AI
  (`id`, payload fields `package_name`/`app_label`/`notification_key`/`title`/
  `body_text`/`posted_at`/`captured_at`, `dedup_hash`, `state` `WAITING` |
  `PAUSED_KEY_INVALID`, `attempts`, `next_retry_at`, `last_error`,
  `created_at`/`updated_at`; index `(state, next_retry_at)` and `dedup_hash`).
- `app_settings`: add `ai_enabled` (default 0), `ai_consent_at` (nullable),
  `ai_onboarding_answered` (default 0), `ai_model` (default
  `deepseek-ai/DeepSeek-V4.1-Flash-1214`), `ai_requests_count`, `ai_last_error`
  (short code only).
- API key is **not** stored in Room or backup; see `SecretStore` in
  `DEEPSEEK_AI.md`. Migration 1→2 adds the columns/tables/defaults with tests.

## 6. Money, dates and locale rules

- **Money:** `Long` cents everywhere; never `Double`/`Float`. Formatting uses
  `NumberFormat.getCurrencyInstance(Locale("pt", "BR"))` with non-breaking
  space normalized, as BRL (`R$ 1.234,56`) in both UI locales; inputs parse
  pt-BR and en decimal separators carefully, store cents.
- **Dates:** `java.time.LocalDate` (available on minSdk 26) for calendar days;
  epoch day persisted. `YearMonth` defines month boundaries in the device time
  zone. `Clock`/`TimeProvider` is injected; tests use a fixed clock.
- **Date-aware flows:** a `TimeProvider.observeToday()` ticker emits at local
  midnight (and on date/timezone changes) so dashboard "this month"/upcoming and
  simulator recompute without DB writes.
- **Locales:** resources in `values/` (English) and `values-pt-rBR/` (Portuguese
  default for Brazil); follow system locale. Dates locale-aware; BRL always.
- **Titles/tabular figures:** all money text uses the design-system `balance`,
  `amount`, `row` styles with `fontFeatureSettings = "tnum"`.

## 7. Balance, dashboard and simulator

### Balance

```text
balanceCents = appSettings.initialBalanceCents
             + sum(transactions.amountCents where type = INCOME)
             - sum(transactions.amountCents where type = EXPENSE)
```

Paid bills/installments insert an `EXPENSE` transaction linked via `bill_id`.
Unpaid bills never change balance.

### Dashboard

`GetDashboardUseCase` combines:

- current balance flow;
- current-month expense/income totals (`date` between first/last epoch day of the
  current `YearMonth`);
- current-month category totals (top N + "Outros" remainder);
- upcoming pending bills due within 7 and 30 days (includes overdue separately);
- overdue pending bills list/count;
- recent transactions (latest 5–10);
- pending notification draft count (badge).

Upcoming query: `status = PENDING AND due_date <= today + days`; overdue:
`status = PENDING AND due_date < today`.

### Purchase simulator

Pure calculator + query:

```text
upcomingBills30 = sum(bills.amountCents
  where status = PENDING and due_date <= today + 30 days)  // includes overdue
available = balanceCents - upcomingBills30
```

Inputs: `priceCents`, `installments` (1 = cash, or N monthly installments).
- Cash: simulated obligation within 30 days = `priceCents`; `after = available - priceCents`.
- Installments (N > 1): split `priceCents` into N monthly amounts (remainder
  cents to the first installments); first installment is due on purchase day, so
  simulated obligation within 30 days = `firstInstallment`; `after = available - firstInstallment`;
  also return `totalCommitment = priceCents` and monthly schedule summary.
- `fits = after >= 0`; UI shows available, impact, after-purchase value, and a
  warning when `after` is negative or below a small threshold.
- No future income is used. Simulator never writes transactions/bills (read-only
  planning tool).

## 8. Bills, recurrence and installments

### One-off bill

Insert one `bills` row with `series_id = NULL`, `status = PENDING`. Marking paid:
create linked `EXPENSE` transaction (`source = BILL`, `bill_id = bill.id`) with
`date = paidDate` (default today), set `status = PAID`, `paid_at = now`.
Unmarking paid: delete the linked transaction (or ask if edited) and set back to
`PENDING`, clear `paid_at`.

### Recurring bill series

Create `bill_series` (`kind = RECURRING`, `frequency`, `interval`,
`anchor_date`, optional `end_date`, `amount_cents` per occurrence, category) plus
the first `PENDING` bill at `anchor_date`.

Next due date calculation (pure function `RecurrenceCalculator.nextDate(anchor,
frequency, interval, occurrenceIndex)`):
- `WEEKLY`: `anchor + 7 * interval * index`.
- `MONTHLY`: add `interval * index` months using the anchor day-of-month clamped
  to target month length (Jan 31 → Feb 28 → Mar 31), preserving the anchor so
  month-end does not drift.
- `YEARLY`: add `interval * index` years preserving month/day, clamping Feb 29
  to Feb 28 in non-leap years.
- Stop if computed date > `end_date` (when set).

When a recurring bill is marked paid, insert the paid transaction, then in the
same DB transaction create the next occurrence (same series, next index/due
date) if within `end_date`. Editing/deleting a pending occurrence offers "this
occurrence" vs "this and future" (update/delete pending bills of the series and
update series fields accordingly); paid history is never rewritten.

### Installment plan

Input: total `amountCents`, `count` (2..36), `firstDueDate` (anchor), description,
category. Create `bill_series` (`kind = INSTALLMENT`, `frequency = MONTHLY`,
`interval = 1`, `anchor_date = firstDueDate`, `installment_count = N`,
`amount_cents = total`) and insert all N `PENDING` bills with due dates
`anchor + i months` (clamped) and amounts: `base = total / N`,
`remainder = total % N`; first `remainder` installments get `base + 1` cent and
the rest `base` (sum equals total). Each bill keeps `installment_index = 1..N`.
UI displays `(i/N)` derived from series/bill. Paying each installment uses the
same paid-transaction flow; editing a pending installment allows amount/date/
category/description changes for that occurrence; deleting a series deletes
pending bills and keeps paid transactions.

Atomicity: `BillRepository.markPaid`, `createRecurringSeries`,
`createInstallmentPlan`, and series edits run inside Room `@Transaction`.

## 9. Notification capture and DeepSeek extraction

> Detailed design, API contract, privacy/consent, key storage, error matrix and
> rollout are in `docs/architecture/DEEPSEEK_AI.md`. This section is the
> architecture summary.

### Permission and background

- `PlannerNotificationListenerService` extends `NotificationListenerService`,
  declared in manifest with `android.permission.BIND_NOTIFICATION_LISTENER_SERVICE`.
- User grants access manually in system settings; onboarding screen explains the
  benefit and has a button to `Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS`.
  Check enabled listeners with `NotificationManagerCompat.getEnabledListenerPackages`.
- Works with the app closed; no persistent foreground service by default.
- `INTERNET` permission is added only for the DeepInfra endpoint; cleartext
  traffic disabled. Initial onboarding asks whether to enable remote AI; AI
  stays off unless the user explicitly opts in (consent + BYOK key).

### Pipeline

```mermaid
sequenceDiagram
  participant BankApp as Bank app
  participant NLS as NotificationListenerService
  participant WM as WorkManager worker
  participant Filter as Local filter + dedup
  participant Rules as RulesExtractor (fallback)
  participant Key as SecretStore (Keystore)
  participant DS as DeepSeekClient
  participant API as DeepInfra API
  participant DB as Room
  participant Queue as AiQueueWorker
  participant User as User (draft queue)

  BankApp->>NLS: onNotificationPosted(sbn)
  NLS->>WM: enqueue unique work with raw event payload
  WM->>Filter: isCandidate + hash dedup?
  Filter-->>WM: reject non-financial/duplicate
  WM->>Rules: local pre-extraction
  alt ai_enabled + consented + key present
    WM->>Key: decrypt BYOK key in memory
    WM->>DS: extract(input, key, referenceDate)
    DS->>API: POST chat/completions (DeepSeek V4.1 Flash 1214)
    API-->>DS: JSON result or error/timeout
    alt valid response
      DS-->>WM: ExtractionResult (provider=DEEPSEEK)
      WM->>DB: insert NotificationDraft (PENDING)
    else transient failure/no network/429/5xx/invalid JSON
      WM->>DB: insert NotificationPendingEvent + schedule AiQueueWorker
    else 401/403 invalid key
      WM->>DB: pause pending queue (PAUSED_KEY_INVALID)
    end
  else AI off/not consented/no key
    WM->>Rules: use rules (provider=RULES)
    WM->>DB: insert NotificationDraft (PENDING)
  end
  Queue->>DS: retry pending when network returns
  Queue->>DB: success -> DEEPSEEK draft; exhaustion -> RULES draft
  User->>DB: review queue -> confirm/edit/discard
```

Steps and rules:

1. **Listener:** ignore own package, ongoing/foreground-service notifications,
   group summaries with no body; read `EXTRA_TITLE`, `EXTRA_TEXT`,
   `EXTRA_BIG_TEXT`, `EXTRA_TEXT_LINES`, `EXTRA_SUB_TEXT`; capture `packageName`,
   `appLabel`, `postedTime`, `notificationKey`, raw text. Enqueue
   `OneTimeWorkRequest` with unique name per notification key/posted time.
   Listener does no heavy parsing, network or DB work.
2. **Local filter + dedup:** same candidate filter and SHA-256 dedup as before,
   executed **before** any network call; OTP/security/promo/limit/balance/agenda
   notifications never leave the device. Dedup row is reserved before the API
   request so WorkManager retries do not resend duplicates.
3. **DeepSeek extraction (primary when enabled/consented/key present):**
   `DeepSeekClient` calls DeepInfra with model
   `deepseek-ai/DeepSeek-V4.1-Flash-1214`, temperature 0, max 200 tokens,
   `response_format=json_object`, versioned pt-BR system prompt + reference date;
   response is validated/normalized to `ExtractionResult` with
   `provider=DEEPSEEK`, model/prompt version, token usage.
4. **Queue on failure + rules fallback:** deterministic rules always run
   locally as pre-extraction/cross-check and as the extraction path when AI is
   off/not consented/no key. When AI is active and a transient failure occurs
   (no network, timeout 15 s, 429/5xx after immediate retries, invalid
   response), persist the event in `notification_pending` and let
   `AiQueueWorker` retry with network constraint/backoff (30 s, 2 min, 10 min,
   55 min, 6 h; max 5 retries) — no rules draft is created while waiting.
   401/403 pauses the queue (`PAUSED_KEY_INVALID`) until the key is fixed;
   disabling AI/removing the key drains pending events via rules. After max
   retries, rules fallback creates a draft tagged `provider=RULES`,
   `fallback_reason=AI_RETRY_EXHAUSTED` (or ignores if rules find nothing).
5. **Draft creation:** create a draft only when `amountCents > 0` and `kind` is
   known and not `IGNORE`. Insert `notification_drafts` with `status=PENDING`,
   suggested fields, category ID resolved by name, `extractor_provider`,
   `extractor_version`, `fallback_reason` and local raw text.
6. **Review queue:** screen lists pending drafts newest first with provider badge
   ("DeepSeek" or "Regras — fallback"); user can confirm (creates `Transaction`
   source `NOTIFICATION`, sets `result_transaction_id`, status `CONFIRMED`), edit
   fields before confirming, or discard (status `DISCARDED`). Never auto-save.
7. **Retention/privacy:** raw notification text stays local; delete it on
   confirm/discard and prune pending drafts older than 30 days via
   `DraftCleanupWorker`. Never log key or notification bodies. API key lives
   only in encrypted `SecretStore` (Android Keystore AES-GCM), excluded from
   SQLite backup/auto-backup; restoring a backup resets `ai_enabled=0`, clears
   `notification_pending`, and requires consent + key re-entry.
8. **Onboarding/key/error UX:** initial onboarding asks whether to enable
   remote AI (off unless opted in; if enabling, consent + BYOK key setup).
   Settings has AI toggle/consent, BYOK key field (test/save/remove), status
   (active/off/invalid key/waiting), pending queue actions and local usage
   counters. 401/403 pauses queue and marks key invalid; AI can be disabled
   anytime, draining pending events via rules without app update.
9. **Foreground service:** not used; WorkManager handles background work.

Draft confirmation atomicity: validate fields, insert transaction, update draft
inside one Room transaction. Double-confirm is guarded by status check
(`PENDING` only).

## 10. Bill reminders (background)

- Unique periodic WorkManager work `bill-reminders-scan` (24h interval, flex)
  scheduled at install/start/after boot; `BootCompletedReceiver` handles
  `BOOT_COMPLETED`, `MY_PACKAGE_REPLACED`, `TIMEZONE_CHANGED` to reschedule.
- Worker runs at local morning target (default 09:00, flexible):
  1. Read settings (`remind_day_before`, `remind_due_day`, `remind_overdue`).
  2. Query pending bills: due tomorrow (if enabled), due today (if enabled),
     overdue `< today` (if enabled).
  3. Deduplicate with `reminder_log` primary key
     `(bill_id, kind, sent_on)`; insert after posting.
  4. Post local notification on channel `bill_reminders` with bill title, due
     date and amount; tap opens Contas tab/bill detail.
- Android 13+ requests `POST_NOTIFICATIONS` when enabling reminders; if denied,
  reminders show instructions and dashboard still shows overdue/upcoming.
- No exact alarm permission required.

## 11. App lock (biometric/PIN)

- Setting `app_lock_enabled` in `app_settings`; no secrets stored in app.
- `MainActivity` hosts a lock overlay on cold start and when returning from
  background after timeout (lock immediately when app goes to background or
  configurable short grace; MVP: lock on cold start and on resume if app was
  backgrounded for more than 30 seconds).
- `BiometricPrompt` with `BIOMETRIC_STRONG or DEVICE_CREDENTIAL`; system biometric
  or device PIN/pattern/password; if unavailable/unenrolled, show explanation
  and allow disabling lock via device credential.
- No custom PIN, no biometric data stored; lock overlay is not shown over
  system permission dialogs.

## 12. Backup and restore (SQLite via SAF)

- **Export:** Settings → Backup → `CreateDocument("application/x-sqlite3")`
  suggested name `planner-backup-yyyyMMdd-HHmm.sqlite`. Acquire database write
  mutex, run `PRAGMA wal_checkpoint(TRUNCATE)` to fold WAL into `planner.db`,
  copy the database file to app cache temp, stream to SAF URI, delete temp.
- **Import:** `OpenDocument` → copy to cache temp → validate:
  - SQLite header (`SQLite format 3\0`);
  - `PRAGMA integrity_check` returns `ok`;
  - `PRAGMA user_version` ≤ current Room schema version (older is migrated on
    open; newer is rejected);
  - expected core tables exist (`categories`, `transactions`, `bills`,
    `bill_series`, `notification_drafts`, `app_settings`).
  Then ask explicit confirmation ("substituir todos os dados atuais?"), close
  Room, keep a safety copy of current DB, replace `planner.db` (delete `-wal`
  and `-shm`), reopen Room (run migrations if older); if opening fails, restore
  safety copy and show error. Recommend/perform app restart after restore and
  reschedule reminders.
- Plain file is not encrypted: UI shows a clear warning before export/import.
- The DeepInfra API key is never included in the backup. Restoring a backup
  resets `ai_enabled=0`, `ai_consent_at=null` and clears
  `notification_pending`; the user must re-enter the key and accept the remote
  AI consent again.
- Backups include all financial data, categories, bills, drafts, settings and
  reminder logs; no cloud/upload.

## 13. Repositories and use cases

Repository interfaces (implemented in `core.data`):

| Repository | Responsibilities |
| --- | --- |
| `CategoryRepository` | observe categories by type, create/rename/recolor/reorder/archive/delete rules, seed defaults |
| `TransactionRepository` | observe/filter transactions, insert/update/delete, monthly sums, category totals, balance sums |
| `BillRepository` | observe bills/upcoming/overdue, create one-off/recurring/installments, mark paid/unpaid, series edits, sums for simulator |
| `SettingsRepository` | observe/update singleton settings (balance, theme, lock, reminders) |
| `NotificationDraftRepository` | observe pending drafts/count, insert, update fields, confirm/discard atomically |
| `BackupRepository` | export/import SQLite via SAF with validation |

Key use cases:

- `ObserveBalanceUseCase`, `GetDashboardUseCase`
- `AddTransactionUseCase`, `EditTransactionUseCase`, `DeleteTransactionUseCase`
- `CreateBillUseCase`, `CreateRecurringBillUseCase`, `CreateInstallmentPlanUseCase`,
  `MarkBillPaidUseCase`, `UnmarkBillPaidUseCase`, `EditBillUseCase`,
  `DeleteBillUseCase`
- `SimulatePurchaseUseCase` (pure calculator)
- `ProcessNotificationUseCase` (filter → dedup → extract → draft)
- `ConfirmNotificationDraftUseCase`, `DiscardNotificationDraftUseCase`
- `UpdateSettingsUseCase`
- `ExportBackupUseCase`, `ImportBackupUseCase`
- `ScheduleRemindersUseCase`, `EvaluateBillRemindersUseCase`

Validation lives in domain/use cases (amount > 0, non-blank description, valid
installment count 2..36, category type matches transaction/bill type, date
valid); failures are returned as typed errors mapped to localized UI messages.

## 14. Background execution model

| Work | Component | Trigger | Notes |
| --- | --- | --- | --- |
| Notification capture | `NotificationListenerService` | System notification posted | Enqueues WorkManager work; no heavy work, no UI |
| Notification extraction/draft | `NotificationProcessingWorker` (`CoroutineWorker`, Hilt) | One-time work from listener | DeepSeek remote when enabled/consented; transient failures queue in `notification_pending`; rules path when AI off/not consented; no foreground service |
| Pending AI retry | `AiQueueWorker` (`CoroutineWorker`, Hilt) | WorkManager with network constraint/backoff | Retries `notification_pending`; success → DeepSeek draft; 401 pauses; exhaustion → rules fallback; disabling AI drains via rules |
| Draft/pending/dedup cleanup | `DraftCleanupWorker` | Daily periodic | Prunes drafts/pending > 30 days and dedup rows > 7 days |
| Bill reminders | `BillReminderWorker` | Daily periodic + boot reschedule | Uses `reminder_log`; posts local notifications |
| Boot/timezone reschedule | `BootCompletedReceiver` | `BOOT_COMPLETED`, `MY_PACKAGE_REPLACED`, `TIMEZONE_CHANGED` | Ensures periodic works/channels exist |
| Backup/restore | Foreground UI + suspending repo | User action | Uses SAF; no background export in MVP |

Doze/OEM limitations: WorkManager handles deferrable work; listener is
system-bound; UI explains battery optimization if notifications/reminders are
missed; manual entry is always available as fallback. If long-running model
inference is needed, only then add a foreground service with a visible ongoing
notification.

## 15. Testing strategy

- **Unit tests (JVM):** pure calculators — balance, month boundaries, category
  aggregation, recurrence (weekly/monthly/yearly, month-end clamp, leap year,
  end date), installment split (remainder cents, sum equals total), simulator
  (cash, installments, overdue/upcoming window, negative result), money
  formatting/parsing, notification filter, dedup hash, extractor rules, draft
  validation, settings defaults. Fixed `Clock` + fixture data.
- **Database tests (instrumented/in-memory Room):** DAO queries, transactions
  atomicity (mark paid + next recurrence, installment creation, draft confirm),
  foreign keys/SET NULL, category archive rules, migrations with
  `MigrationTestHelper`, backup validation/roundtrip (copy file + integrity
  check).
- **WorkManager tests:** `work-testing` for notification worker, reminder worker
  dedupe with `reminder_log`, retry/backoff, boot rescheduling.
- **Compose UI tests:** dashboard states, transaction/bill form validation,
  simulator result, draft confirm/edit/discard, lock overlay, backup warning.
- **Notification fixtures:** pt-BR bank message samples for the Milestone 3
  spike and extractor regression suite; never commit real sensitive user data.
- **Remote AI tests:** mock HTTP server tests for DeepSeek request/response,
  schema validation, timeout/retry/429/401 handling, no key/body in logs; live
  API smoke tests are opt-in via `DEEPINFRA_API_KEY` env only (never committed);
  pending-queue persistence/retry/backoff/exhaustion/drain tests; onboarding
  consent test; Room migration tests; SecretStore encryption/deletion tests;
  backup excludes key and resets consent/pending.

## 16. Dependencies (planned, versions in Gradle version catalog)

Kotlin, Jetpack Compose BOM, Material 3, Navigation Compose, Lifecycle
ViewModel/Compose, Hilt + Hilt Work + Hilt Navigation Compose, Room + KSP,
WorkManager, Kotlin Coroutines, kotlinx.serialization, OkHttp (DeepInfra client),
AndroidX Biometric, Activity Compose, SplashScreen, Core KTX. Testing: JUnit,
Kotlin test, Turbine/Truth or equivalent, Room testing, WorkManager testing,
Compose UI test, Hilt testing, `MigrationTestHelper`, MockWebServer.
No analytics/crash/backend SDK dependencies; network dependency is only the
DeepInfra HTTPS client.

## 17. Risks and open items

- **Remote AI privacy/network:** notification candidate text is sent to
  DeepInfra only after explicit opt-in (asked in initial onboarding) with BYOK
  key. After the first run, AI choose rules process candidates locally; when AI
  is active, transient failures queue for retry and rules fallback catches
  exhaustion/key removal. See `DEEPSEEK_AI.md`. Compact zero-shot SLMs remain
  rejected by the spike.
- **API key leakage:** BYOK key stored only in Android Keystore-backed encrypted
  storage, never in Room/backup/logs/repo; 401 marks key invalid; key rotation
  guidance in Settings.
- **Notification listener policy:** explain core feature, degrade gracefully,
  never auto-save; document Play Store disclosure if published.
- **OEM battery savers:** reminders/extraction may be delayed; provide guidance
  screen and manual fallback.
- **Unencrypted SQLite backup:** explicit warning; no cloud.
- **Restore requires reseeding/reopening:** reopen DB and reschedule works; handle
  failure with safety copy.
- **Month-end recurrence drift:** solved by anchor-date calculation + tests.
- **No backend:** backup file is the only recovery path; data loss if lost.

## 18. Milestone 2 exit criteria

- Architecture document approved (this file).
- Database schema, background model, notification/AI boundary, backup rules and
  testing strategy agreed before coding starts.
- Milestone 3 spike complete (`docs/architecture/AI_SPIKE.md`). Remote
  DeepSeek extraction design added in `DEEPSEEK_AI.md`; next step is
  implementation starting with the MVP manual/dashboard phase (Milestone 4).
