---
description: Bundles core, generator-template, and pattern-support and provides TestGenerationRunner for CLI, Gradle plugin, and JVM embedding.
---

# Module: `distribution-bundle`

`distribution-bundle` bundles `core`, `generator-template`, and `pattern-support` with shared defaults (`DistributionDefaults`) and provides `TestGenerationRunner` for the CLI, Gradle plugin, and JVM embedders.

## Installation

Add `distribution-bundle` plus `slf4j-api` (required to pass a `Logger` to `Slf4jReporter`):

```kotlin
dependencies {
    implementation("art.galushko.openapi.testgen:distribution-bundle:<version>")
    implementation("org.slf4j:slf4j-api:2.0.20")
}
```

## TestGenerationRunner

`TestGenerationRunner` merges config and overrides, extracts module settings (`PatternModuleSettingsExtractor`), wires modules (`TemplateGeneratorModule`, `PatternSupportModule`), inserts the `pattern` example-value provider before `plain-string`, builds `GenerationReport`, and writes artifacts on success or when `alwaysWriteTests` is `true`. When the report contains errors, it returns `TestGenerationResult.Failure` (`testsWritten` is `true` only when `alwaysWriteTests` is `true` and at least one operation produced test cases).

Use `TestGenerationRunner.withDefaults(reporter)` for standard CLI/Gradle behavior. `TestGenerationRunner.builder()` starts with **no** modules or extractors (only `DistributionDefaults.settings()`), so pass `DistributionDefaults.extractors()` and `DistributionDefaults.modules(patternOptions)` inside `moduleFactory` when keeping built-in `template` and `pattern-support` alongside custom modules:

```kotlin
val runner = TestGenerationRunner.builder()
    .reporter(Slf4jReporter(LoggerFactory.getLogger("openapi-testgen")))
    .moduleExtractors(DistributionDefaults.extractors())
    .moduleFactory { options ->
        val patternOptions = options.moduleSettings
            .get<PatternGenerationOptions>(PatternModuleSettingsExtractor.SETTINGS_KEY)
            ?: PatternGenerationOptions()
        DistributionDefaults.modules(patternOptions) + MyModule(myProvider)
    }
    .build()
```

### Programmatic invocation (Kotlin)

```kotlin
import art.galushko.openapi.testgen.config.TestGeneratorOverrides
import art.galushko.openapi.testgen.distribution.Slf4jReporter
import art.galushko.openapi.testgen.distribution.TestGenerationResult
import art.galushko.openapi.testgen.distribution.TestGenerationRunner
import org.slf4j.LoggerFactory
import java.nio.file.Path

fun main() {
    val runner = TestGenerationRunner.withDefaults(
        reporter = Slf4jReporter(LoggerFactory.getLogger("openapi-testgen")),
    )
    val overrides = TestGeneratorOverrides(
        specFile = "openapi.yaml",
        outputDir = Path.of("build/generated"),
        generatorId = "test-suite-writer",
        generatorOptions = mapOf(
            "format" to "json",
            "outputFileName" to "test-suites.json",
        ),
    )
    when (val result = runner.execute(config = null, overrides = overrides)) {
        is TestGenerationResult.Success -> println("Generated suites successfully.")
        is TestGenerationResult.Failure -> error("Generation failed (testsWritten=${result.testsWritten}): ${result.message}")
    }
}
```

`TestGenerationReporter` adapts report output to the host environment (`Slf4jReporter` for CLI, Gradle logger adapter for the plugin).

## API reference

- Dokka API reference: [`docs/api/distribution-bundle/index.html`](../api/distribution-bundle/index.html)

## Related docs

- [Distribution settings](../reference/distribution-settings.md)
- [Extending the generator](../how-to/extending.md#custom-modules)
- [Core module](core.md)
