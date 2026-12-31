---
description: Extend OpenAPI Test Generator with custom validation rules, artifact generators, modules, and providers using deterministic, reflection-free wiring.
---

# Extending the generator

Extend the engine through four SPI mechanisms:

- Validation rules produce invalid schema values (`SimpleSchemaValidationRule`) or negative auth cases (`AuthValidationRule`).
- Artifact generators emit custom output formats (`ArtifactGeneratorFactory`, `ArtifactGenerator`).
- Modules bundle rules, generators, and value providers without reflection (`TestGenerationModule`).
- Providers orchestrate new negative case categories (`TestCaseProvider<T>`, contributor workflow).

Custom rules, generators, and modules require programmatic embedding via `TestGenerationRunner.builder()` or `TestGenerationEngine`. The stock CLI and Gradle plugin load only `DistributionDefaults.modules(...)`.

## Custom validation rules

Create a `SimpleSchemaValidationRule` when your API uses custom `x-*` extensions or constraints outside the [built-in rules](../reference/catalogs/rules-catalog.md). Create an `AuthValidationRule` when a negative security scenario spans multiple request fields or sets 401/403 status codes.

### Example: suffix validation rule

```kotlin
package com.example.rules

import art.galushko.openapi.testgen.generation.TestGenerationContext
import art.galushko.openapi.testgen.spi.RuleValue
import art.galushko.openapi.testgen.spi.SimpleSchemaValidationRule
import io.swagger.v3.oas.models.media.Schema
import io.swagger.v3.oas.models.media.StringSchema

class SuffixValidationRule : SimpleSchemaValidationRule {

    override fun getRuleName(): String = "Invalid Suffix"

    override fun apply(schema: Schema<*>, context: TestGenerationContext): Sequence<RuleValue> {
        if (!isStringSchema(schema)) return emptySequence()
        val requiredSuffix = schema.extensions?.get("x-suffix") as? String ?: return emptySequence()

        val baseValue = "invalid_value"
        val invalidValue = if (baseValue.endsWith(requiredSuffix)) "${baseValue}_x" else baseValue
        return listOf(RuleValue(getRuleName(), invalidValue)).asSequence()
    }

    private fun isStringSchema(schema: Schema<*>): Boolean =
        schema is StringSchema || schema.types?.contains("string") == true || schema.type == "string"
}
```

Unit test pattern for in-repo contributors (`createTestContext` and `createBasicTestCase` live in `core/src/test`; `DefaultTestGenerationContext` is `internal`). In external projects, mock or implement the public `TestGenerationContext` interface, or test the rule end to end through `TestGenerationRunner.builder()` (see [Distribution-bundle module](../modules/distribution-bundle.md#testgenerationrunner) for combining custom modules with `DistributionDefaults`):

```kotlin
package com.example.rules

import art.galushko.openapi.testgen.generation.createBasicTestCase
import art.galushko.openapi.testgen.generation.createTestContext
import io.swagger.v3.oas.models.OpenAPI
import io.swagger.v3.oas.models.Operation
import io.swagger.v3.oas.models.media.IntegerSchema
import io.swagger.v3.oas.models.media.StringSchema
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

class SuffixValidationRuleTest {
    private val rule = SuffixValidationRule()

    @Test
    @DisplayName("should generate invalid value for string schema with x-suffix")
    fun shouldApplyToStringSchemaWithSuffix() {
        val schema = StringSchema().apply { extensions = mapOf("x-suffix" to ".json") }
        val context = createTestContext(createBasicTestCase(), Operation(), OpenAPI())

        val result = rule.apply(schema, context).toList()

        assertThat(result).hasSize(1)
        assertThat(result.first().buildDescription()).isEqualTo("Invalid Suffix")
        assertThat(result.first().value as String).doesNotEndWith(".json")
    }

    @Test
    @DisplayName("should skip non-string schemas")
    fun shouldNotApplyToNonStringSchema() {
        val schema = IntegerSchema().apply { extensions = mapOf("x-suffix" to ".json") }
        assertThat(rule.apply(schema, createTestContext()).toList()).isEmpty()
    }
}
```

### Debugging custom rules

Run with `--log-level DEBUG` and inspect generated suites by rule FQCN:

```bash
jq '.[] | .testCases[] | select(.rule == "com.example.rules.SuffixValidationRule")' \
  generated/test-suites.json

jq '[.[] | .testCases[].rule] | group_by(.) | map({rule: .[0], count: length})' \
  generated/test-suites.json
```

See `pattern-support` (`InvalidPatternSchemaValidationRule.kt` and `PatternSupportModule.kt`) for a production module example.

## Custom generators

Implement `ArtifactGeneratorFactory` (validate options up front, return a fresh generator per run) and expose it from a `TestGenerationModule`:

```kotlin
import art.galushko.openapi.testgen.config.TestGenerationModule
import art.galushko.openapi.testgen.generator.ArtifactGeneratorFactory
import art.galushko.openapi.testgen.model.TestSuite
import art.galushko.openapi.testgen.spi.ArtifactGenerator
import java.io.File

public object MyGeneratorFactory : ArtifactGeneratorFactory {
    override val id: String = "my-generator"
    override val description: String = "Writes custom test artifacts"

    override fun create(outputDir: File, options: Map<String, Any?>): ArtifactGenerator =
        object : ArtifactGenerator {
            override fun generateTests(testSuite: TestSuite) {
                outputDir.mkdirs()
            }
        }
}

public class MyGeneratorModule : TestGenerationModule {
    override val id: String = "my-generator-module"
    override fun artifactGeneratorFactories(): List<ArtifactGeneratorFactory> = listOf(MyGeneratorFactory)
}
```

## Custom modules

`TestGenerationModule` wires optional generators, `SchemaValueProvider` instances, and extra schema or auth rules without reflection:

```kotlin
import art.galushko.openapi.testgen.config.TestGenerationModule
import art.galushko.openapi.testgen.config.TestGeneratorExecutionOptions
import art.galushko.openapi.testgen.example.spi.SchemaValueProvider
import art.galushko.openapi.testgen.generator.ArtifactGeneratorFactory
import art.galushko.openapi.testgen.spi.SimpleSchemaValidationRule
import com.example.rules.SuffixValidationRule

public class MyModule(
    private val provider: SchemaValueProvider,
) : TestGenerationModule {
    override val id: String = "my-module"

    override fun schemaValueProviders(options: TestGeneratorExecutionOptions): Map<String, SchemaValueProvider> =
        mapOf("my-provider" to provider)

    override fun artifactGeneratorFactories(): List<ArtifactGeneratorFactory> = emptyList()

    override fun extraSimpleSchemaRules(options: TestGeneratorExecutionOptions): List<SimpleSchemaValidationRule> =
        listOf(SuffixValidationRule())
}
```

If your module owns a settings block under `testGenerationSettings`, implement `ModuleSettingsExtractor` and register it with `TestGenerationRunner.builder().addModuleExtractor(...)` (keep `DistributionDefaults.extractors()` and `DistributionDefaults.modules(...)` if you also want built-in `template` and `pattern-support`). Extractors run before core unknown-key validation.

## Custom providers

Adding a `TestCaseProvider<T>` requires modifying `core` wiring (`TestGeneratorConfigurer.createTestSuiteGenerator` and `ProviderOrchestrator`) because modules cannot contribute providers. Prefer adding a `SchemaValidationRule` or `AuthValidationRule` when possible.

When adding a provider in `core`:

1. Implement `TestCaseProvider<T>` under `core/src/main/kotlin/.../providers/`, returning `Outcome<List<TestCase>>` wrapped with `runProviderSafely`.
2. Never mutate `validCase`, `OpenAPI`, or `Operation`, and keep output order deterministic.
3. Wire it in `TestGeneratorConfigurer` at the intended stage (auth, parameters, then request body) and add unit tests asserting exact names, status codes, and order.

## Determinism requirements

All extensions must validate inputs early, avoid randomness and timestamps, sort map keys and sets before output, and use stable unique ids.

## Related docs

- [Core SPI](../reference/spi.md)
- [Distribution-bundle module](../modules/distribution-bundle.md)
- [Pattern-support module](../modules/pattern-support.md)
