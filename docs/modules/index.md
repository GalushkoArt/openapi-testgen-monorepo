---
description: Module catalog for the OpenAPI Test Generator Gradle composite build, covering dependency direction and responsibilities for all nine modules.
---

# Modules overview

OpenAPI Test Generator is a Gradle composite build of nine Kotlin modules. Dependencies flow inward from `cli` and `plugin` through `distribution-bundle`, feature modules, `core`, value modules (`example-value`, `pattern-value`), down to `model`. See [Architecture](../concepts/architecture.md) for the dependency graph.

## `model`

Defines shared immutable data and error types (`TestCase`, `TestSuite`, `Outcome`, `GenerationReport`, `GenerationError`) with no project dependencies. See [Model reference](../reference/model.md).

## `example-value`

Generates schema-derived example values, normalizes parsed OpenAPI examples (`ExampleValueNormalizer`), extracts response examples (`ResponseExampleExtractor`), merges composed schemas (`SchemaMerger`), and owns the `SchemaValueProvider` SPI. Depends on `model`. See [Example-value module](example-value.md).

## `core`

Implements OpenAPI/Swagger parsing, provider and rule orchestration (`TestGenerationEngine`), budget enforcement, and the built-in `test-suite-writer` generator. Depends on `model` and `example-value`. See [Core module](core.md).

## `pattern-value`

Adapts the [deregex](https://github.com/GalushkoArt/deregex) library to OpenAPI string `pattern` schemas and implements `SchemaValueProvider` without depending on `core`. Depends on `example-value`. See [Pattern-value module](pattern-value.md).

## `pattern-support`

Bridges `pattern-value` into `core`. Contributes the `pattern` value provider, `InvalidPatternSchemaValidationRule`, and `PatternModuleSettingsExtractor` (`patternGeneration`). Enabled by default in `distribution-bundle`. See [Pattern-support module](pattern-support.md).

## `generator-template`

Contributes the Mustache-based `template` generator and built-in `restassured-java` and `restassured-kotlin` template sets. Enabled by default in `distribution-bundle`. See [Generator-template module](generator-template.md).

## `distribution-bundle`

Bundles `core`, `generator-template`, and `pattern-support`, and provides `TestGenerationRunner` and `DistributionDefaults` for the CLI, Gradle plugin, and JVM embedders. See [Distribution-bundle module](distribution-bundle.md).

## `plugin`

Gradle plugin (`art.galushko.openapi-test-generator`) that provides `openApiTestGenerator { ... }`, registers `generateOpenApiTests`, and wires output into test source sets and resources. See [Gradle plugin reference](../reference/gradle-plugin.md).

## `cli`

Picocli command-line entry point (`openapi-testgen`) shipped via npm, JVM ZIP distributions, and GraalVM native binaries. See [CLI reference](../reference/cli.md).
