---
description: Reference for the model module's data types (TestCase, TestSuite, SecurityValues, KeyValuePair) and error types (Outcome, GenerationReport, BudgetExceededException).
---

# Model reference

The `model` module defines the shared immutable data types and error contracts consumed by `example-value`, `core`, generators, and test runners. It has no dependency on `core`.

## TestCase

`TestCase` represents one generated scenario.

```kotlin
data class TestCase(
    val name: String,
    val method: String,
    val path: String,
    val queryParams: Map<String, Any> = emptyMap(),
    val pathParams: Map<String, Any> = emptyMap(),
    val headers: List<KeyValuePair<String, Any>> = emptyList(),
    val cookie: List<KeyValuePair<String, Any>> = emptyList(),
    val securityValues: SecurityValues = SecurityValues(),
    val body: Any? = null,
    val requestBodyMediaType: String? = null,
    val expectedBody: Any? = null,
    val responseBodyMediaType: String? = null,
    val needToComplete: Boolean = false,
    val expectedStatusCode: Int = 0,
    val rule: String? = null,
    val expectedBodyKind: ExpectedBodyKind = ExpectedBodyKind.EXAMPLE,
)

enum class ExpectedBodyKind { EXAMPLE, ASSERTION }
```

| Field group | Semantics |
|---|---|
| `name`, `method`, `path` | Scenario name, HTTP method, and endpoint path. Names are unique per operation (`#2` suffixes when duplicates remain). |
| `queryParams`, `pathParams`, `headers`, `cookie`, `body`, `requestBodyMediaType` | Request inputs. `headers` and `cookie` preserve order and duplicates via `KeyValuePair`. |
| `securityValues` | Security credentials and metadata, kept separate from regular parameters. |
| `expectedStatusCode` | Expected HTTP status (`0` means unspecified). |
| `expectedBody`, `responseBodyMediaType`, `expectedBodyKind` | Response body and media type. Compare `expectedBody` only when `expectedBodyKind == ASSERTION` (`responseAssertion: EXACT`). |
| `needToComplete` | `true` on baseline positive cases that may need realistic data or business-rule review. |
| `rule` | Fully qualified class name (FQCN) of the rule or provider that produced the case. |

Within each operation, `TestCaseIdentity` removes duplicates whose fields match on everything except `name` and `rule`.

Examples using `externalValue` are skipped because generation does not fetch external example URLs; add an inline `example` or `examples` value as a fallback.

### Inspecting cases by rule

With JSON output (`test-suite-writer`, `SINGLE_FILE`), filter cases by `rule` FQCN:

```bash
# Find test cases for one rule
jq '.[] | .testCases[] | select(.rule == "art.galushko.openapi.testgen.rules.schema.InvalidEnumValueSchemaValidationRule")' \
  generated/test-suites.json

# Count test cases per rule
jq '[.[] | .testCases[].rule] | group_by(.) | map({rule: .[0], count: length})' \
  generated/test-suites.json
```

## TestSuite

`TestSuite` holds `path`, `method`, `operationName`, and `testCases` for one operation. `operationName` is the suite key and filename stem used by writers: the `operationId`, or the method and path (`get /users`) when the operation has none, has an empty one, or shares its `operationId` with another operation. When `includeValidCase` is `true`, `Test Valid Case` appears in `testCases`.

## Test suite files

`test-suite-writer` serializes these types as JSON or YAML:

- `SINGLE_FILE` writes a map of operation names to `TestSuite` objects.
- `MULTIPLE_FILES` writes one `TestSuite` object per file.

`expectedBodyKind` is written only when it is `ASSERTION`. A missing field means `EXAMPLE`: the body documents a possible response and must not be compared. Every other field is always written.

The format has no version number because it only grows:

- Root shapes, field names, types, and meanings do not change, and fields are not removed.
- New information arrives as optional fields. A missing field keeps the behavior that files had before the field existed.

Readers should follow the same contract:

- Ignore unknown fields. With Jackson, disable `FAIL_ON_UNKNOWN_PROPERTIES`; otherwise a runner pinned to an older `model` artifact fails on fields it does not know.
- Reject unknown values of `expectedBodyKind` instead of treating them as `EXAMPLE`.
- Compare `expectedBody` only when `expectedBodyKind` is `ASSERTION`. Runners written for 0.12 that compare every `expectedBody` keep doing so until you add this check.

`MERGE` rewrites the files it reads, so it is stricter than a reader and aborts on unknown fields. See [Merge semantics](../how-to/generators.md#merge-semantics).

## SecurityValues

`SecurityValues` separates security inputs (`queryParams`, `headers`, `cookie`, `other`) from regular request fields so auth rules can rebuild and mutate credentials cleanly.

### `authorizationScopes`

Present in `securityValues.other` whenever an operation uses any OAuth2 or OpenID Connect scheme (including empty scope lists). Entries are sorted by `name` and contain `name`, `type` (`"oauth2"` or `"openidconnect"`), and `scopes`:

```json
{
  "securityValues": {
    "headers": [{"key": "authorization", "value": "<oauth2:[read,write]>"}],
    "other": {
      "authorizationScopes": [
        {"name": "oauth2", "type": "oauth2", "scopes": ["read", "write"]}
      ]
    }
  }
}
```

## KeyValuePair

`KeyValuePair<K, V>` stores ordered key-value pairs for headers and cookies where repeated keys are valid.

## Error types

| Type | Role |
|---|---|
| `Outcome<T>` | Sealed result: `Success<T>`, `PartialSuccess<T>` (value plus errors), or `Failure` (errors only). |
| `GenerationError` | Captured failure with `providerClass`, `message`, `context`, and optional `exceptionText`. |
| `ErrorContext` | Location hierarchy: `Operation`, `Parameter`, or `RequestBody`. |
| `GenerationReport` | Aggregated `successfulSuites`, `errors`, `summary` (`GenerationSummary`), and `hasErrors`. |
| `ErrorHandlingConfig`, `ErrorMode` | Controls `FAIL_FAST` vs `COLLECT_ALL` up to `maxErrors`. |
| `BudgetExceededException` | Raised for `SCHEMA_COMBINATIONS` (`maxSchemaCombinations`) or `TEST_CASES_PER_OPERATION` (`maxTestCasesPerOperation`). |

Providers catch `BudgetExceededException` via `runProviderSafely` into `Outcome.Failure`, and `DefaultTestSuiteGenerator` catches `TEST_CASES_PER_OPERATION` overruns at the operation boundary into a `GenerationError` so remaining operations continue according to `errorMode`.

## Related docs

- [Error handling](../concepts/error-handling.md)
- [Test-suite-writer generator](../how-to/generators.md#test-suite-writer-generator)
- [Core SPI](spi.md)
