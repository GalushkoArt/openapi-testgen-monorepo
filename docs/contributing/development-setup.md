---
description: Contributor setup guide covering convention plugins, build and test commands, native image metadata regeneration, code style, and testing conventions.
---

# Development setup

This repository is a Gradle composite build with nine product modules plus `build-logic` and `samples`. See [Modules overview](../modules/index.md) and [Architecture](../concepts/architecture.md) for module roles and dependencies.

## Convention plugins

`build-logic` defines precompiled script plugins shared by all modules:

| Plugin | Scope |
|---|---|
| `testgen.kotlin-base` | Java 21 toolchain, Kotlin compiler options, Dokka |
| `testgen.quality` | Detekt (`build-logic/config/detekt.yml`), Kover, binary compatibility, dependency analysis |
| `testgen.library` | `testgen.kotlin-base`, `testgen.quality`, Maven Central publishing |
| `testgen.library-with-allure` | `testgen.library` plus Allure test reporting |

Shared settings files live at `gradle/settings-base.gradle.kts` and `gradle/settings-conventions.gradle.kts`.

## Build and test commands

```bash
./gradlew check               # Aggregates every included build's check plus samples
./gradlew :core:test          # Single module tests
./gradlew :core:detekt        # Kotlin lint for a module
./gradlew :core:apiCheck      # Binary compatibility verification for a module
./gradlew docsBuild           # Strict MkDocs build (includes Dokka and changelog sync)

# CLI distributions
./gradlew :cli:installDist
./gradlew :cli:shadowJar
./gradlew :cli:nativeCompile  # Requires GraalVM 21
```

When generator output legitimately changes, regenerate golden fixtures with `UPDATE_SNAPSHOTS=true ./gradlew :core:test :cli:test` and inspect the diff.

## Native image considerations

GraalVM reflection and resource metadata live under `cli/src/main/resources/META-INF/native-image/`. Rules, providers, and modules are wired explicitly without reflection for discovery; reflection metadata covers Mustache contexts, Jackson, and swagger-parser models.

After changing reflected dependencies or models, regenerate metadata against the CLI fixture suite (`openapi-30.yaml`, `openapi-31.yaml`, `swagger-20.yaml`):

```bash
./gradlew :cli:regenerateNativeImageConfig
./gradlew :cli:testDistributions
```

## Code style and testing

- Detekt enforces Kotlin style (4-space indent, max line length 160). Avoid `!!`, prefer immutable `data class` values, fail fast with `require`/`check`, and use SLF4J parameterized logging.
- Tests use JUnit 6, AssertJ, and Allure with deterministic, isolated fixtures (no network I/O). Assert exact strings and full collection contents, and sort collections deterministically.
- Update public API dumps via `./gradlew :<module>:apiDump` when binary API changes are intentional.

## Related docs

- [Documentation guide](documentation-guide.md)
- [Publishing artifacts](publishing.md)
- [Core SPI](../reference/spi.md)
