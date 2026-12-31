---
description: System architecture covering layered module dependencies, generation data flow, provider-rule design, budgets, schema processing, and determinism.
---

# Architecture

OpenAPI Test Generator turns OpenAPI 3.x and Swagger 2.0 specs into negative (`4xx`) and optional baseline positive (`2xx`) test cases. A deterministic `core` engine handles parsing, rule evaluation, and suite assembly; optional feature modules (`generator-template`, `pattern-support`) are wired explicitly without reflection for discovery so GraalVM native compilation works.

Generated tests check contract enforcement (parameter validation, request-body constraints, security requirements) rather than business logic such as state transitions or side effects.

## Module dependency graph

```mermaid
flowchart TB
    subgraph Entry["Entry Points"]
        CLI["cli (native + JVM)"]
        Plugin["plugin (Gradle)"]
    end

    subgraph Dist["Distribution Bundle"]
        Runner["distribution-bundle (TestGenerationRunner)"]
    end

    subgraph Features["Feature Modules"]
        PatternSupport["pattern-support"]
        Template["generator-template"]
    end

    subgraph Core["Core"]
        Engine["core (providers, rules, TestSuiteWriter)"]
    end

    subgraph Values["Value Generation"]
        PatternValue["pattern-value"]
        ExampleValue["example-value"]
    end

    subgraph Model["Model"]
        Types["model (TestCase, TestSuite, Outcome)"]
    end

    Deregex["deregex (external library)"]

    CLI --> Runner
    Plugin --> Runner
    Runner --> Template
    Runner --> PatternSupport
    PatternSupport --> Core
    Template --> Core
    PatternSupport --> PatternValue
    Core --> ExampleValue
    PatternValue --> ExampleValue
    PatternValue --> Deregex
    ExampleValue --> Model
```

Dependencies flow strictly inward so `model`, `example-value`, and `pattern-value` can be embedded standalone without pulling in `core`. See [Modules overview](../modules/index.md) for each module's responsibilities and public APIs.

## Data flow

1. **Entry point.** CLI or Gradle builds a `TestGenerationRunner` with an environment reporter.
2. **Configuration resolution.** `TestGeneratorExecutionOptionsFactory` merges CLI or Gradle overrides over YAML config (`GeneratorConfigLoader`), runs `ModuleSettingsExtractor` instances first, and rejects unknown keys.
3. **Spec parsing.** `OpenApiSpecParser` detects OpenAPI 3.0, OpenAPI 3.1, or Swagger 2.0 (normalizing Swagger 2.0 to the OpenAPI 3 model) and resolves references with `isResolveFully = true`.
4. **Pre-generation filtering.** `TestGenerationProcessor` filters `paths` and operations using `includeOperations` and path-level or method-level `ignoreTestCases` (skipping `webhooks`).
5. **Per-operation suite generation.**
   - `ValidCaseBuilder` builds one baseline valid `TestCase` from required parameters, the first supported request-body media type, and valid security fixtures.
   - `ProviderOrchestrator` runs providers in fixed order: auth, parameters, then request body.
   - `OutcomeAggregator` merges test cases and errors; `TestCaseBudgetValidator` checks `maxTestCasesPerOperation` (including the optional baseline positive case) inside `DefaultTestSuiteGenerator`'s operation error boundary.
   - `TestCaseIdentity` removes duplicates whose fields match on everything except `name` and `rule`, and numbers remaining display-name collisions (`#2`).
   - `responseAssertion: EXACT` marks cases with an extracted response body as `ExpectedBodyKind.ASSERTION`.
   - `IgnoreConfigHandler` removes test-case-name ignores after suite assembly.
6. **Reporting and artifact emission.** `TestGenerationEngine.createArtifactGenerator` validates options and creates the `template` or `test-suite-writer` generator up front. `GenerationReport` collects suites, errors, and operation counts. `generateTests()` runs on success or when `alwaysWriteTests` is `true`, and any error still returns `TestGenerationResult.Failure`.

## Provider-rule architecture pattern

Providers decide **what** to vary for an operation; rules decide **how** to violate one constraint:

- `TestCaseProvider<T>` implementations return `Outcome<List<TestCase>>`, run inside `runProviderSafely`, and never mutate input models.
- `SchemaValidationRule` implementations return lazy `Sequence<RuleValue>` entries that providers inject into a copy of the baseline valid case. Composed rules (`ArrayItemSchemaValidationRule`, `ObjectItemSchemaValidationRule`) apply all schema rules recursively via `RuleContainer`.
- `AuthValidationRule` implementations return `Sequence<TestCase>` because auth mutations can span headers, cookies, query params, and 401/403 status codes.
- `ManualRuleRegistry` wires `BuiltInRules` plus module-contributed rules (`TestGenerationModule`) in deterministic FQCN order.

## Budget controls

| Budget | Scope | Exceeded behavior |
|---|---|---|
| `maxSchemaDepth` | Schema validation traversal | Stops deeper traversal without throwing. |
| `maxMergedSchemaDepth` | Composed-schema merging | Stops deeper merging without throwing. |
| `maxSchemaCombinations` | Shared across one operation | Throws `BudgetExceededException` (converted to `Outcome.Failure`). |
| `maxTestCasesPerOperation` | One operation (before deduplication) | Caught by `DefaultTestSuiteGenerator` into a `GenerationError`; later operations continue per `errorMode`. |
| `maxErrors` | Full generation run (`COLLECT_ALL`) | Stops generation once reached; later operations are skipped. |

See [Distribution settings](../reference/distribution-settings.md#budget-controls) for defaults and tuning.

## Schema processing and example value generation

### Schema processing

- `SchemaMerger` flattens `allOf` conjuncts and parent scalar constraints via reflection-free shallow copying (`SchemaShallowCopy`) and DAG-safe equivalence (`SchemaEquivalence`), charging `CombinationBudget` before materializing Cartesian products.
- Negative providers call `SchemaCombinations.forNegativeCases`, which strips multi-branch `oneOf` and `anyOf` branches first and logs `Not generated: unsupported composition` so branch-only constraints are never mutated. See [Schema composition](schema-composition.md).
- Cycle detection (`TestGenerationContext.withVisitedSchema`) tracks `$ref` history (`visitedSchemaRefs`) and schema-instance identity along the active traversal path, so structurally identical sibling schemas are not treated as cycles.

### Example value generation

`SchemaExampleValueGenerator` prefers explicit `schema.example` (plus `examples` and `default` when `useSchemaExampleFallback` is enabled), then tries `SchemaValueProvider` implementations in configured order (`enum`, `const`, `uuid`, `email`, `date`, `date-time`, `pattern`, `plain-string`, `number`, `boolean` in `distribution-bundle`).

Numeric baselines come from the feasible constraint set (`NumericConstraints`), strings start at `minLength`, objects get optional properties up to `minProperties`, schema-derived requests omit `readOnly` properties, and payloads are bounded by `exampleValues.maxStringLength` (`10000`) and `maxArrayItems` (`1000`).

## Determinism guarantees

Identical specs and settings always produce identical suites and files:

- Providers run in fixed order (auth, parameters, request body).
- Rules sort by fully qualified class name; composed rules append in fixed order (`ArrayItem`, then `ObjectItem`).
- Modules sort by `id` and class name.
- `pattern-value` enumerates values in deterministic shortlex order without randomness.
- `TestSuiteWriter` sorts suite keys and writes atomically via temp files.

CLI native compilation (`:cli:nativeCompile`) relies on explicit module wiring without classpath scanning. Reflection metadata under `cli/src/main/resources/META-INF/native-image/` covers only Mustache template contexts, Jackson, and swagger-parser models.

## Related docs

- [Error handling](error-handling.md)
- [Core SPI](../reference/spi.md)
- [Extending the generator](../how-to/extending.md)
