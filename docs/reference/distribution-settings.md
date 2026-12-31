---
description: Shared settings reference for the CLI and Gradle plugin, covering top-level options, budgets, filters, security values, example values, override keys, pattern options, and parser limits.
---

# Distribution settings

Both the CLI and Gradle plugin use `TestGenerationRunner.withDefaults` from `distribution-bundle`. They load the same default modules (`TemplateGeneratorModule`, `PatternSupportModule`), extract `patternGeneration` via `PatternModuleSettingsExtractor`, and insert the `pattern` example-value provider before `plain-string`.

## Configuration sources and precedence

1. The runner loads the optional YAML config file via `GeneratorConfigLoader`.
2. CLI flags or Gradle DSL properties apply as `TestGeneratorOverrides` and override YAML values.
3. Missing values fall back to built-in defaults. Nested maps deep-merge, and lists replace earlier lists.

Module settings extractors run before core settings parsing, so module keys such as `patternGeneration` are claimed before unknown-key validation runs.

## Top-level settings

| Setting | CLI | Gradle | Type | Required | Description |
|---|---|---|---|---|---|
| Config file | `--config-file` | `configFile` | String | No | YAML base config path. May provide required settings. |
| Spec file | `--spec-file` | `specFile` | String | Yes | OpenAPI 3.x or Swagger 2.0 YAML or JSON path or URL. |
| Output dir | `--output-dir` | `outputDir` | String | Yes | Output directory for generated artifacts. |
| Generator id | `--generator` | `generator` | String | Yes | `template`, `test-suite-writer`, or custom id. |
| Generator options | `--generator-option` | `generatorOptions` | Map | No | Options for the chosen generator. |
| Always write tests | `--always-write-test` | `alwaysWriteTests` | Boolean | No | Write output even when errors occur (default `false`). |
| Log level | `--log-level` | `logLevel` | String | No | `ALL`, `TRACE`, `DEBUG`, `INFO`, `WARN`, `ERROR`, `OFF`. |

When `alwaysWriteTests` is `true` and errors occur, artifacts are written but execution still fails (CLI exit code `1` or Gradle task failure). See [Generators](../how-to/generators.md) for `generatorOptions`.

## testGenerationSettings

YAML root, `testGenerationSettings`, `exampleValues`, `parserSettings`, and built-in `generatorOptions` reject unknown keys (`templateVariables` stays free-form). Duplicate module settings keys also fail configuration. Unknown keys in `patternGeneration` and `overrideBasicTestData` log a warning instead of failing.

### Budget controls

| Setting | Type | Default | Behavior |
|---|---|---|---|
| `maxSchemaDepth` | Integer | `50` | Stops deeper schema validation traversal without throwing. |
| `maxMergedSchemaDepth` | Integer | `50` | Stops deeper composed-schema merging without throwing. |
| `maxSchemaCombinations` | Integer | `100` | Operation-wide cap on composed combinations; throws `BudgetExceededException`. |
| `maxTestCasesPerOperation` | Integer | `1000` | Per-operation case cap checked before deduplication; records a `GenerationError`. |
| `maxErrors` | Integer | `100` | Stops generation once this many errors are collected (later operations are skipped). |
| `errorMode` | String | `COLLECT_ALL` | `FAIL_FAST` stops on first error; `COLLECT_ALL` runs until `maxErrors`. |

`maxTestCasesPerOperation` counts the optional baseline positive case when `includeValidCase` is `true`. `maxErrors` is checked after each operation's errors are recorded, so the final error count may exceed `maxErrors` if one operation produces several errors.

### Output options

| Setting | Type | Default | Description |
|---|---|---|---|
| `includeValidCase` | Boolean | `false` | Adds one baseline positive `Test Valid Case` per operation. |

The baseline status code is the lowest numeric 2xx response in the normalized spec (`2XX` and `default` map to `200`). See [Positive testing](../how-to/positive-testing.md).

### Response assertion policy

| Setting | Type | Default | Description |
|---|---|---|---|
| `responseAssertion` | String | `STATUS` | `STATUS` checks HTTP status only; `EXACT` asserts `expectedBody`. |

With `STATUS`, `TestCase.expectedBody` stays populated as `expectedBodyKind: EXAMPLE`. Built-in templates emit it as a comment, and suite consumers skip body comparison. With `EXACT`, cases with a response body carry `expectedBodyKind: ASSERTION`.

```yaml
testGenerationSettings:
  responseAssertion: EXACT
```

### Security

| Setting | Type | Default | Description |
|---|---|---|---|
| `validSecurityValues` | Map&lt;String, String&gt; | `{}` | Maps security scheme names to valid credentials. |

Keys match scheme names under `components.securitySchemes`, not header names. OAuth2 and OpenID Connect schemes accept two key forms:

- `<scheme>` for the valid case and for invalid or missing credential cases.
- `<scheme>[<scope1>,<scope2>]` with sorted comma-separated scopes (`<scheme>[]` for no scopes, `<scheme>[some_invalid_scope]` for an invalid scope). Scope-negative cases emit only when matching fixtures exist. A key that fits several scope sets, because a scope name contains a comma, is ignored.

```yaml
testGenerationSettings:
  validSecurityValues:
    ApiKeyAuth: "my-api-key"
    BearerAuth: "Bearer eyJ..."
    oauth2: "Bearer full-scope-token"
    "oauth2[read]": "Bearer read-only-token"
    "oauth2[]": "Bearer no-scope-token"
    "oauth2[some_invalid_scope]": "Bearer wrong-scope-token"
```

CLI `--setting` splits keys on `.` and parses trailing `[]` as list appends. Configure bracketed scoped keys or dotted scopes in YAML or the Gradle DSL.

Operations whose `security` list includes `{}` allow anonymous access and produce no auth-negative cases. When several OR alternatives exist, any case still authorized by another alternative is dropped.

### Include configuration

| Setting | Type | Default | Description |
|---|---|---|---|
| `includeOperations` | Map&lt;String, List&lt;String&gt;&gt; | `{}` | Exact path mapped to HTTP methods; empty includes all. |

Accepted shapes are `"/path": ["GET", "POST"]` and single-method shorthand `"/path": "GET"`.

- Path keys match literally without globbing. Use `*` to match all paths.
- Method matching is case-insensitive. Use `*` to match all methods on a path.
- Exact path entries override `*` wildcard path entries rather than merging with them.
- Unknown spec paths are skipped with a warning.

```yaml
testGenerationSettings:
  includeOperations:
    "/users/{userId}": ["GET"]
    "/orders": ["POST"]
    "*": ["OPTIONS"]
```

### Ignore configuration

| Setting | Type | Default | Description |
|---|---|---|---|
| `ignoreTestCases` | Map | `{}` | Exact paths, methods, or case names to skip. |
| `ignoreSchemaValidationRules` | Set&lt;String&gt; | `[]` | Fully qualified schema rule class names to skip. |
| `ignoreAuthValidationRules` | Set&lt;String&gt; | `[]` | Fully qualified auth rule class names to skip. |

`ignoreTestCases` supports three levels:

| Level | Shape | When applied |
|---|---|---|
| Path | `"/internal": "*"` | Before generation |
| Method | `"/users": { "DELETE": "*" }` | Before generation |
| Test case name | `"/users": { "GET": ["Exact Case Name"] }` | After suite generation |

Path keys and test case names match literally. In `ignoreTestCases`, `*` works as a path key (`"*": { "OPTIONS": "*" }`) or as an ignore-all value (`"/users": "*"`, `"DELETE": "*"`). Method keys must be concrete HTTP methods (only `includeOperations` accepts `*` as a method). Wildcard path rules merge with path-specific rules, and wildcard method values win on collisions. The `*:*:*` pattern is rejected with a warning. Operations whose cases are all filtered out appear under `notTestedOperations`.

```yaml
testGenerationSettings:
  ignoreTestCases:
    "/internal": "*"
    "/pets/{petId}":
      "GET":
        - "Invalid Path petId parameter: Wrong UUID Format"
    "*":
      "OPTIONS": "*"
  ignoreSchemaValidationRules:
    - "art.galushko.openapi.testgen.rules.schema.OutOfMinimumLengthStringSchemaValidationRule"
```

### Basic test data overrides

`overrideBasicTestData` (`Map<String, String>`, default `{}`) overrides default invalid strings from `BasicTestDataProvider`. Unknown keys log a warning.

| Key | Default value |
|---|---|
| `invalidEnumValue` | `"invalid_enum1"` |
| `invalidUuidValue` | `"8e258b27-c787-49ef-9539-11461b251ffg"` |
| `invalidEmailValue` | `"invalid.email.example.com"` |
| `invalidApiKey` | `"some_really_invalid_api_key"` |
| `invalidAuthorizationHeader` | `"bearer some_really_invalid_authorization_header"` |
| `invalidSecurityScope` | `"some_invalid_scope"` |
| `nonIntegerValue` | `"1.5"` |
| `outOfInt32RangeValue` | `"2147483648"` |
| `outOfInt64RangeValue` | `"9223372036854775808"` |
| `unexpectedAdditionalPropertyValue` | `"unexpected-additional-property-value"` |
| `threeDigitYearDate` | `"917-07-21"` |
| `fiveDigitYearDate` | `"10017-07-21"` |
| `zeroMonthDate` | `"2017-00-21"` |
| `thirteenMonthDate` | `"2017-13-21"` |
| `zeroDayDate` | `"2017-07-00"` |
| `thirtySecondDayDate` | `"2017-07-32"` |
| `threeDigitYearDateTime` | `"917-07-21T17:32:28Z"` |
| `fiveDigitYearDateTime` | `"10917-07-21T17:32:28Z"` |
| `zeroMonthDateTime` | `"2017-00-21T17:32:28Z"` |
| `thirteenMonthDateTime` | `"2017-13-21T17:32:28Z"` |
| `zeroDayDateTime` | `"2017-07-00T17:32:28Z"` |
| `thirtySecondDayDateTime` | `"2017-07-32T17:32:28Z"` |
| `twentyFourHourDateTime` | `"2017-07-21T24:32:28Z"` |
| `sixtyMinutesDateTime` | `"2017-07-21T17:60:28Z"` |
| `sixtyOneSecondsDateTime` | `"2017-07-21T17:32:61Z"` |

## testGenerationSettings.exampleValues

| Setting | Type | Default | Description |
|---|---|---|---|
| `providers` | List&lt;String&gt; | See order below | Ordered provider ids; first non-null result wins. |
| `maxExampleDepth` | Integer | `50` | Recursion depth limit for example generation. |
| `includeOptionalExampleProperties` | Boolean | `false` | Include optional properties with explicit examples or defaults. |
| `includeWriteOnly` | Boolean | `true` | Include `writeOnly` properties in request examples. |
| `useSchemaExampleFallback` | Boolean | `false` | Use `schema.examples` and `schema.default` when `schema.example` is absent. |
| `fullExample` | Boolean | `false` | Populate every declared property and non-empty arrays when allowed. |
| `maxStringLength` | Integer | `10000` | Largest plain, `pattern`, or boundary string that may be allocated. |
| `maxArrayItems` | Integer | `1000` | Largest array a baseline or boundary case may allocate. |

Schema-derived requests omit `readOnly` properties even when listed as `required`; explicit media-type examples pass through normalization unchanged. The programmatic `SchemaExampleValueGeneratorOptions.includeReadOnly` flag is not exposed in YAML. Response extraction uses response defaults (`includeOptionalExampleProperties = true`, `includeWriteOnly = false`, `includeReadOnly = true`, `useSchemaExampleFallback = true`) while keeping `maxExampleDepth`, `fullExample`, `maxStringLength`, and `maxArrayItems`.

Baselines needing more than `maxStringLength` characters or `maxArrayItems` items fail as unrepresentable. Boundary cases above those limits are skipped and logged instead of clipped. Explicit examples and values from the `enum`, `const`, `uuid`, `email`, `date`, and `date-time` providers are never cut to `maxStringLength`.

Default provider order: `enum`, `const`, `uuid`, `email`, `date`, `date-time`, `pattern` (added by `distribution-bundle`), `plain-string`, `number`, `boolean`.

### Provider-specific settings

| Provider | Key | Default | Description |
|---|---|---|---|
| `uuid` | `template` | `"d5a5495b-cbdc-4237-a66e-%s"` | UUID template with `%s` variation index. |
| `email` | `template` | `"test%s@example.com"` | Email template with `%s` variation index. |
| `date` | `startDate` | `"2025-05-05"` | ISO-8601 start date (`YYYY-MM-DD`). |
| `dateTime` | `startDate` | `"2025-05-05"` | ISO-8601 start date. |
| `dateTime` | `timeSuffixTemplate` | `"%sT17:32:28Z"` | RFC 3339 suffix template with `%s` date slot. |
| `plainString` | `validChars` | `"abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789"` | Allowed characters for generated strings. |

## testGenerationSettings.patternGeneration

Provided by `pattern-support`.

| Setting | Type | Default | Description |
|---|---|---|---|
| `defaultMinLength` | Integer | `3` | Preferred minimum length when schema omits `minLength`. |
| `spaceChars` | String | `" \t\f\n\r\u00a0"` | Characters matched by `\s`. |
| `anyPrintableChars` | String | `null` | Characters matched by `.`; `null` uses library default. |

## parserSettings

Shared SnakeYAML parser limits (`null` keeps the swagger-parser default).

| Setting | Type | Default | Description |
|---|---|---|---|
| `yamlCodePointLimit` | Integer | `null` | Maximum YAML code points. |
| `yamlMaxAliasesForCollections` | Integer | `null` | Maximum YAML collection aliases. |
| `yamlAllowRecursiveKeys` | Boolean | `null` | Allow or disallow recursive YAML keys. |
| `yamlNestingDepthLimit` | Integer | `null` | Maximum YAML nesting depth. |

## Gradle-only settings

| Setting | Type | Default | Description |
|---|---|---|---|
| `manualOnly` | Boolean | `false` | Drops task dependency for `template` (sources stay wired); disables wiring for `test-suite-writer`. |

## Related docs

- [Configuration](../how-to/configuration.md)
- [CLI reference](cli.md)
- [Gradle plugin reference](gradle-plugin.md)
