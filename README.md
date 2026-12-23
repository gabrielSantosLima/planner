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

Planner is an Android application for controlling and planning expenses.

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
