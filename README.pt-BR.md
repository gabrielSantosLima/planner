<div align="center">

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="assets/logo-dark.svg">
  <img src="assets/logo.svg" alt="Planner" width="120" />
</picture>

# Planner

Um aplicativo Android para controle e planejamento de gastos.

[![Release](https://img.shields.io/github/v/release/gabrielSantosLima/planner?label=release)](https://github.com/gabrielSantosLima/planner/releases)
[![Licença: MIT](https://img.shields.io/badge/license-MIT-blue.svg)](LICENSE)

[English](README.md) | [Português (Brasil)](README.pt-BR.md)

</div>

Planner é um aplicativo Android para controle e planejamento de gastos. Todos os dados financeiros ficam em um banco SQLite/Room local; o texto de notificações é avaliado pelo modelo remoto DeepSeek somente após consentimento explícito.

## Principais recursos

- Cadastro manual de gastos e rendas com categorias editáveis, formatação BRL e interface pt-BR e inglês.
- Contas a pagar com vencimento, status, recorrência (semanal, mensal, anual) e parcelamento.
- Cálculo de saldo: saldo inicial opcional + rendas recebidas − gastos pagos.
- Dashboard: saldo atual, gastos × rendas do mês, categorias, próximas contas (30 dias), atrasadas e atividade recente.
- Simulador de compras: saldo atual menos contas pendentes dos próximos 30 dias, à vista ou parcelado, sem renda futura.
- Lembretes locais configuráveis (1 dia antes, no vencimento, atrasadas) e bloqueio biométrico/PIN.
- Backup e restauração de arquivo SQLite simples via seletor de arquivos do Android.
- Captura de notificações com `NotificationListenerService`, filtro/dedup locais e fila de revisão obrigatória.
- DeepSeek V4.1 Flash 1214 (DeepInfra) como extrator principal quando ativado, com chave BYOK criptografada pelo Android Keystore, consentimento explícito no onboarding, fila de retry em background e fallback por regras locais.

## Requisitos

- Android 8.0 (API 26) ou superior.
- JDK 17 ou superior e Android SDK Platform 36 (`compileSdk = 36`).
- Android Studio ou o Gradle wrapper (`./gradlew`).

## Começando

```bash
./gradlew :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

No primeiro uso o onboarding pergunta se deseja ativar a IA remota. Se pular, tudo funciona localmente com regras determinísticas; a IA pode ser ativada depois em Perfil → IA nas notificações.

## Notificações com IA

- A IA fica desligada a menos que seja ativada no onboarding ou nas configurações; o consentimento é explícito.
- A chave é BYOK: informada em Perfil → IA nas notificações e armazenada criptografada no Android Keystore. Nunca é versionada, incluída em backup ou registrada em logs.
- Apenas notificações candidatas aprovadas pelo filtro/dedup local são enviadas à DeepInfra (`deepseek-ai/DeepSeek-V4.1-Flash-1214`). OTP, promoção e mensagens não financeiras são filtradas localmente.
- Falhas transitórias (sem rede, timeout, 429/5xx, resposta inválida) ficam em `notification_pending` e são reprocessadas via WorkManager/backoff; chave inválida pausa a fila até ser corrigida.
- Toda extração continua sendo um rascunho até o usuário confirmar, editar ou descartar.

## Desenvolvimento

```bash
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleDebug
```

O harness do spike de IA do Marco 3 e as fixtures sintéticas estão em `tools/ai-spike/`. Documentos de arquitetura e design estão em `docs/architecture/` e `docs/design/`.

## Lançamentos

Os lançamentos são feitos pela GitHub Action `Release` (`workflow_dispatch`). A
versão vem da última tag git `vX.Y.Z`, e o primeiro lançamento é `v0.1.0`.

```bash
gh workflow run release.yml -f bump=minor -f summary="Initial release"
```

As notas de versão são geradas a partir dos Conventional Commits desde a tag
anterior usando `docs/RELEASE_TEMPLATE.md`.

## Licença

Este projeto está licenciado sob a licença MIT. Veja o arquivo [LICENSE](LICENSE)
para detalhes.
