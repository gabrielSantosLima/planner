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

Planner é um aplicativo Android para controle e planejamento de gastos.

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
