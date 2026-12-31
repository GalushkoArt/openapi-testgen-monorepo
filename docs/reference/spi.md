---
description: Core SPI reference defining extension interfaces for validation rules, test providers, artifact generators, and schema value providers.
---

# Core SPI

Extension interfaces live under `core/src/main/kotlin/.../spi` (and `example-value` for `SchemaValueProvider`). All implementations must be deterministic and side-effect free.

## Validation rules

### SchemaValidationRule

Produces invalid values for a schema node as a lazy `Sequence<RuleValue>`. Return `emptySequence()` when the rule does not apply.

```kotlin
public interface SchemaValidationRule {
    fun getRuleName(): String
    fun apply(schema: Schema<*>, context: TestGenerationContext): Sequence<RuleValue>
}
```

### RuleValue

Carries a description stack (outermost prefix first) and an invalid substitution value. Composed rules call `grow` to prepend property or item context.

```kotlin
public data class RuleValue(
    val description: ArrayDeque<String>,
    val value: Any,
) {
    constructor(description: String, value: Any)
    fun buildDescription(): String
    fun grow(prefix: String, newValue: Any): RuleValue
}
```

### SimpleSchemaValidationRule

Marker interface for single-node schema rules. Composed rules (`ArrayItemSchemaValidationRule`, `ObjectItemSchemaValidationRule`) re-apply all schema rules to nested elements.

```kotlin
public interface SimpleSchemaValidationRule : SchemaValidationRule
```

### AuthValidationRule

Produces complete negative `TestCase` objects because auth mutations can affect multiple fields and status codes (401 or 403). Always set `expectedStatusCode` explicitly.

```kotlin
public interface AuthValidationRule {
    fun getRuleName(): String
    fun decide(context: TestGenerationContext): Boolean
    fun apply(context: TestGenerationContext): Sequence<TestCase>
}
```

Register custom rules via `TestGenerationModule.extraSimpleSchemaRules()` or `extraAuthRules()`. `ManualRuleRegistry` sorts rules by fully qualified class name and filters out classes listed in `ignoreSchemaValidationRules` or `ignoreAuthValidationRules`.

## Test providers

### TestCaseProvider

Turns an OpenAPI element (`Operation`, `Parameter`, or `RequestBody`) and `TestGenerationContext` into `Outcome<List<TestCase>>`.

```kotlin
public interface TestCaseProvider<T> {
    public fun provideTestCases(spec: T, context: TestGenerationContext): Outcome<List<TestCase>>
}
```

`ProviderOrchestrator` runs operation-level providers in fixed order: auth, parameters, then request body. Wrap provider logic in `runProviderSafely` so exceptions become structured failures, and never mutate input models. Prefer adding rules over custom providers unless you are changing core wiring.

## Generators

### ArtifactGenerator

Writes output artifacts for one or more suites.

```kotlin
public interface ArtifactGenerator {
    public fun generateTests(testSuite: TestSuite)
    public fun generateTests(testSuites: List<TestSuite>)
}
```

### ArtifactGeneratorFactory

Validates options up front and creates a fresh `ArtifactGenerator` per run. Register factories via `TestGenerationModule.artifactGeneratorFactories()` so `ArtifactGeneratorRegistry` resolves them by `id`.

```kotlin
public interface ArtifactGeneratorFactory {
    public val id: String
    public val description: String
    public fun create(outputDir: File, options: Map<String, Any?>): ArtifactGenerator
}
```

## Value providers

### SchemaValueProvider

Functional interface in `example-value` that returns a deterministic example value for a schema, or `null` when not applicable.

```kotlin
fun provide(schema: Schema<*>, variationIndex: Int): Any?
```

Register custom providers via `TestGenerationModule.schemaValueProviders()` and include their ids in `exampleValues.providers`.

## SecuritySchemeToScope

Pairs a resolved OpenAPI `SecurityScheme` with its scheme name and required scopes for auth rules and `SecurityValueProvider`.

## Implementation checklist

- Keep iteration order deterministic and sort keys before output.
- Never mutate `TestGenerationContext` or OpenAPI models.
- Return `emptySequence()` or `null` when an extension does not apply.
- Set `expectedStatusCode` explicitly in auth rules.
- Wrap provider execution with `runProviderSafely`.

## Related docs

- [Extending the generator](../how-to/extending.md)
- [Rules catalog](catalogs/rules-catalog.md)
- [Providers catalog](catalogs/providers-catalog.md)
