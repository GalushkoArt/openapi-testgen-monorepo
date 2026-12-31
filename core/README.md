# Core module

Deterministic OpenAPI and Swagger test generation engine. Parses specs, orchestrates providers and rules, enforces budgets, and ships the built-in `test-suite-writer` generator.

Most JVM embedders should depend on `distribution-bundle` instead; depend on `core` directly when wiring custom modules via `TestGenerationEngine`.

## Installation

```kotlin
dependencies {
    implementation("art.galushko.openapi.testgen:core:<version>")
}
```

```kotlin
val options = TestGeneratorExecutionOptionsFactory.fromConfig(config = null, overrides = overrides)
val report = TestGenerationEngine.generateReport(options, modules = emptyList())
TestGenerationEngine.createArtifactGenerator(options, modules = emptyList())
    .generateTests(report.successfulSuites)
```

## Documentation

- [Core module](https://docs.galushko.art/openapi-test-generator/modules/core/)
- [Architecture](https://docs.galushko.art/openapi-test-generator/concepts/architecture/)
- [Rules catalog](https://docs.galushko.art/openapi-test-generator/reference/catalogs/rules-catalog/)
- [Providers catalog](https://docs.galushko.art/openapi-test-generator/reference/catalogs/providers-catalog/)
- [Core SPI](https://docs.galushko.art/openapi-test-generator/reference/spi/)
- [API reference (Dokka)](https://docs.galushko.art/openapi-test-generator/api/core/index.html)

## Development

```bash
./gradlew :core:check
./gradlew :core:test --tests "ValidCaseBuilderTest"
```
