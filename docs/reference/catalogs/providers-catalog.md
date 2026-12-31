---
description: Catalog of built-in test case providers covering execution order, parameter and body schema resolution, status codes, filtering, and budget handling.
---

# Providers

Providers generate negative test cases for a single OpenAPI operation using `TestGenerationContext` (the parsed spec, current operation, and baseline valid `TestCase`). `ProviderOrchestrator` runs providers inside `runProviderSafely`, and `OutcomeAggregator` merges their outcomes.

## Execution order

`TestGeneratorConfigurer.createTestSuiteGenerator` runs operation providers in fixed order for deterministic output:

1. `AuthTestCaseProviderForOperation`
2. `ParameterTestCaseProviderForOperation`
3. `RequestBodyTestCaseProviderForOperation`

## Provider catalog

### Operation-level providers

| Provider | Scope | Status |
|---|---|---|
| `AuthTestCaseProviderForOperation` | Applies ordered `AuthValidationRule` instances when operation or root security exists. | 401 / 403 |
| `ParameterTestCaseProviderForOperation` | Iterates operation parameters and delegates to parameter providers. | 400 |
| `RequestBodyTestCaseProviderForOperation` | Delegates to request-body providers when content exists after dereference. | 400 |

### Parameter and request-body providers

| Provider | Case name pattern | Status | Behavior |
|---|---|---|---|
| `MissedRequiredParameterTestProvider` | `Missed Required {Location} Parameter {name}` | 400 | Omits a required query, header (non-security), or cookie parameter. Skips path parameters. |
| `ParameterSchemaValidationTestProvider` | `Invalid {Location} {name} parameter: {rule}` | 400 | Applies schema rules to `parameter.schema` (falls back to first `parameter.content` schema; logs a warning and uses `schema` if both exist). |
| `MissedRequiredRequestBodyTestProvider` | `Required Request Body is missing` | 400 | Omits the body when `requestBody.required: true`. |
| `RequestBodySchemaValidationTestProvider` | `Incorrect Request Body: {rule}` or `Incorrect Request Body (<mediaType>): {rule}` | 400 | Applies schema rules to all supported media types with schemas. Includes `(<mediaType>)` when several are supported. |

Supported request-body media types are `application/json`, `text/json`, `application/jwt`, `application/xml`, `text/xml`, `application/yaml`, `application/x-www-form-urlencoded`, and `+json`, `+jwt`, and `+xml` suffixes. Unsupported media types are skipped with a warning.

After all providers finish for an operation, `TestCaseIdentity` removes cases whose request and expectations duplicate an earlier case, and appends `#2` suffixes to any remaining display-name collisions.

## Filtering and budgets

- `includeOperations` and path-level or method-level `ignoreTestCases` filter operations before generation (`TestGenerationProcessor`).
- `ignoreSchemaValidationRules` and `ignoreAuthValidationRules` filter rule lists before providers run.
- Test-case-name entries in `ignoreTestCases` filter cases after suite assembly (`IgnoreConfigHandler`).
- `maxSchemaCombinations` is shared across one operation (`CombinationBudget`); overruns convert to `Outcome.Failure` inside `runProviderSafely`.
- `maxSchemaDepth` stops deeper composed-rule recursion without throwing.
- `maxTestCasesPerOperation` is checked before deduplication by `TestCaseBudgetValidator` inside `DefaultTestSuiteGenerator`, which converts `BudgetExceededException` into a structured `GenerationError` and continues remaining operations per `errorMode`.

## Related docs

- [Rules catalog](rules-catalog.md)
- [Core SPI](../spi.md#test-providers)
- [Negative testing](../../how-to/negative-testing.md)
