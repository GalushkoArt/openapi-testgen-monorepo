---
description: Integration module bridging pattern-value into core with the pattern value provider, InvalidPatternSchemaValidationRule, and patternGeneration settings extractor.
---

# Module: `pattern-support`

`pattern-support` wires [`pattern-value`](pattern-value.md) into `core`. `distribution-bundle` enables it by default for CLI and Gradle builds; wire it manually only when embedding `core` directly.

It depends on `core` and `pattern-value`, and is wired by `distribution-bundle`.

## Contributions

| Component | Role |
|---|---|
| `PatternSupportModule` | `TestGenerationModule` (`id = "pattern-support"`) sharing one `PatternValueGenerator` between the `pattern` `SchemaValueProvider` and `InvalidPatternSchemaValidationRule`. |
| `InvalidPatternSchemaValidationRule` | Emits `Invalid Pattern` negative cases for patterned string schemas; skips with a log when no transport-safe witness exists. |
| `PatternModuleSettingsExtractor` | Extracts `testGenerationSettings.patternGeneration` into `PatternGenerationOptions`; rejects non-map values with `ConfigurationException`. |

## Installation and manual embedding

```kotlin
dependencies {
    implementation("art.galushko.openapi.testgen:pattern-support:<version>")
}
```

```kotlin
import art.galushko.openapi.testgen.config.TestGenerationEngine
import art.galushko.openapi.testgen.config.TestGeneratorExecutionOptionsFactory
import art.galushko.openapi.testgen.config.TestGeneratorOverrides
import art.galushko.openapi.testgen.pattern.support.PatternModuleSettingsExtractor
import art.galushko.openapi.testgen.pattern.support.PatternSupportModule
import art.galushko.openapi.testgen.pattern.value.PatternGenerationOptions
import java.nio.file.Path

val options = TestGeneratorExecutionOptionsFactory.fromConfig(
    config = null,
    overrides = TestGeneratorOverrides(
        specFile = "openapi.yaml",
        outputDir = Path.of("build/generated"),
        generatorId = "test-suite-writer",
        testGenerationSettings = mapOf(
            "exampleValues" to mapOf(
                "providers" to listOf(
                    "enum", "const", "uuid", "email", "date", "date-time",
                    "pattern", "plain-string", "number", "boolean",
                ),
            ),
            "patternGeneration" to mapOf("defaultMinLength" to 10),
        ),
    ),
    moduleExtractors = listOf(PatternModuleSettingsExtractor),
)

val patternOptions = options.moduleSettings
    .get<PatternGenerationOptions>(PatternModuleSettingsExtractor.SETTINGS_KEY)
    ?: PatternGenerationOptions()

val report = TestGenerationEngine.generateReport(
    options,
    modules = listOf(PatternSupportModule(patternOptions)),
)
```

## Testing and API reference

```bash
./gradlew :pattern-support:check
```

- Dokka API reference: [`docs/api/pattern-support/index.html`](../api/pattern-support/index.html)

## Related docs

- [Rules catalog](../reference/catalogs/rules-catalog.md#pattern-module-rules)
- [Distribution settings](../reference/distribution-settings.md#testgenerationsettingspatterngeneration)
