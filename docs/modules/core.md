---
description: Core generation engine module covering package layout, TestGenerationEngine entry points, determinism, budgets, and extension SPIs.
---

# Module: `core`

`core` parses OpenAPI and Swagger specifications, builds per-operation suites using providers and rules, enforces budgets and filters, and runs artifact generators.

It depends on `model` and `example-value`, and is used by `pattern-support`, `generator-template`, and `distribution-bundle`.

## Key packages and entry points

| Package | Contents |
|---|---|
| `config/` | `TestGenerationEngine`, `TestGeneratorExecutionOptionsFactory`, `TestGenerationSettings`, `ResponseAssertion`, `ParserSettings`, `TestGenerationModule` |
| `generation/` | `DefaultTestSuiteGenerator`, `TestGenerationContext`, `TestCaseIdentity`, `TestCaseBudgetValidator`, `ProviderOrchestrator`, `OutcomeAggregator` |
| `providers/` | Operation, parameter, and request-body test case providers |
| `rules/` | Built-in schema, composed (`ArrayItem`, `ObjectItem`), and auth validation rules |
| `testdata/` | `ValidCaseBuilder`, `BasicTestDataProvider`, `SecurityValueProvider` |
| `generator/` | `GeneratorIds`, `ArtifactGeneratorRegistry`, `TestSuiteWriter`, `AtomicFileWriter` |

`core` ships `test-suite-writer` built in (`GeneratorIds.TEST_SUITE_WRITER`). Providers run in fixed order (auth, parameters, request body), and rules sort deterministically by fully qualified class name.

## Testing and API reference

```bash
./gradlew :core:test
./gradlew :core:check
```

- Dokka API reference: [`docs/api/core/index.html`](../api/core/index.html)

## Related docs

- [Architecture](../concepts/architecture.md)
- [Core SPI](../reference/spi.md)
- [Distribution-bundle module](distribution-bundle.md)
