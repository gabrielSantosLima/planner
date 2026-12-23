<div align="center">

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="assets/logo-dark.svg">
  <img src="assets/logo.svg" alt="Planner" width="120" />
</picture>

# Planner

An Android app for expense control and planning.

[![Release](https://img.shields.io/github/v/release/gabrielSantosLima/planner?label=release)](https://github.com/gabrielSantosLima/planner/releases)
[![License: MIT](https://img.shields.io/badge/license-MIT-blue.svg)](LICENSE)

[English](README.md) | [Português (Brasil)](README.pt-BR.md)

</div>

Planner is an Android application for controlling and planning expenses. All financial data stays in a local SQLite/Room database; notification text is evaluated by the remote DeepSeek model only after explicit opt-in.

## Key features

- Manual CRUD for expenses and income with editable categories, BRL formatting, pt-BR and English UI.
- Payable bills with due dates, status, recurrence (weekly, monthly, yearly) and installment plans.
- Balance calculation: optional initial balance + received income − paid expenses.
- Dashboard: current balance, monthly expenses vs income, category breakdown, upcoming bills (30 days), overdue alert and recent activity.
- Purchase simulator: current balance minus pending bills due in the next 30 days, cash or installments, no future income.
- Configurable local bill reminders (1 day before, due day, overdue) and biometric/PIN app lock.
- Plain SQLite backup export/import via the Android file picker.
- Notification capture through `NotificationListenerService` with local filter/dedup and mandatory draft review queue.
- DeepSeek V4.1 Flash 1214 (DeepInfra) as primary notification extractor when enabled, with BYOK key stored encrypted by Android Keystore, explicit onboarding consent, background retry queue, and deterministic local rules fallback.

## Requirements

- Android 8.0 (API 26) or newer.
- JDK 17 or newer and Android SDK Platform 36 (`compileSdk = 36`).
- Android Studio or the Gradle wrapper (`./gradlew`).

## Getting started

```bash
./gradlew :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

On first launch the onboarding asks whether to enable remote AI. If you skip, everything works locally with deterministic rules; you can enable AI later in Profile → AI notifications.

## AI notifications

- AI is off unless enabled in onboarding or settings; consent is explicit.
- The API key is BYOK: entered in Profile → AI notifications and stored encrypted with Android Keystore. It is never committed, backed up or logged.
- Only candidate notifications that pass the local filter/dedup are sent to DeepInfra (`deepseek-ai/DeepSeek-V4.1-Flash-1214`). OTP, promo and non-financial messages are filtered locally.
- Transient failures (no network, timeout, 429/5xx, invalid response) are queued in `notification_pending` and retried with WorkManager/backoff; invalid keys pause the queue until fixed.
- Every extraction remains a draft until the user confirms, edits or discards it.

## Development

```bash
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleDebug
```

The Milestone 3 AI spike harness and synthetic fixtures are in `tools/ai-spike/`. Architecture and design documents are under `docs/architecture/` and `docs/design/`.

## Releasing

Releases are cut through the `Release` GitHub Action (`workflow_dispatch`). The
version comes from the latest `vX.Y.Z` git tag, and the first release is
`v0.1.0`.

```bash
gh workflow run release.yml -f bump=minor -f summary="Initial release"
```

Release notes are generated from Conventional Commits since the previous tag
using `docs/RELEASE_TEMPLATE.md`.

## License

This project is licensed under the MIT License. See the [LICENSE](LICENSE) file
for details.
