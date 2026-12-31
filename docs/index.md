---
description: Entry point for OpenAPI Test Generator documentation covering quick starts, task guides, concepts, references, modules, samples, and contributor guides.
---

# OpenAPI Test Generator

![openapi-testgen wordmark](assets/wordmark.svg#only-light){ width="360" }
![openapi-testgen wordmark](assets/wordmark-dark.svg#only-dark){ width="360" }

OpenAPI Test Generator creates deterministic negative (4xx) and optional baseline positive (2xx) tests from OpenAPI 3.0, OpenAPI 3.1, and Swagger 2.0 specs. It ships as a CLI, a Gradle plugin, and Kotlin/JVM libraries.

Generated tests check API contract enforcement: parameter validation, request-body constraints, and security requirements. They do not test business logic.

## Start here

| Goal | Page |
|---|---|
| Run your first generation | [Quick start](getting-started/index.md) |
| Install the CLI or Gradle plugin | [Installation](getting-started/installation.md) |
| Configure filters, credentials, and generators | [Configuration](how-to/configuration.md), [Generators](how-to/generators.md) |
| Inspect negative and positive test coverage | [Negative testing](how-to/negative-testing.md), [Positive testing](how-to/positive-testing.md) |
| Look up exact error messages | [Troubleshooting](how-to/troubleshooting.md) |
| Check keys, defaults, flags, and SPI contracts | [Distribution settings](reference/distribution-settings.md), [CLI](reference/cli.md), [Gradle plugin](reference/gradle-plugin.md), [SPI](reference/spi.md) |
| Check OpenAPI and Swagger support | [Supported specifications](reference/supported-specifications.md) |
| Run working Spring Boot examples | [Samples overview](samples/index.md) |
| Embed modules or contribute | [Modules overview](modules/index.md), [Development setup](contributing/development-setup.md) |
| Read release history | [Changelog](changelog/CHANGELOG.md) |
