---
description: Catalog of built-in schema, pattern, and authentication validation rules with registration order, disabling syntax, and pattern transport-safety rules.
---

# Rules

Rules encode OpenAPI constraints into negative test inputs. `SchemaValidationRule` returns `RuleValue` entries that providers turn into `TestCase` objects. `AuthValidationRule` returns complete `TestCase` objects with explicit 401 or 403 status codes.

## Registration and ordering

`ManualRuleRegistry` combines `BuiltInRules` with extra rules from `TestGenerationModule` and sorts them by fully qualified class name (FQCN). `TestGeneratorConfigurer` appends composed rules after simple rules in fixed order: `ArrayItemSchemaValidationRule`, then `ObjectItemSchemaValidationRule`. Unknown names in ignore lists log a warning.

### Disable a rule by fully qualified class name

Add the rule FQCN to `ignoreSchemaValidationRules` or `ignoreAuthValidationRules`. Parameterized date rules share one class (`DateSchemaValidationRule` or `DateTimeSchemaValidationRule`), so ignoring the class disables all of its date variants.

YAML:

```yaml
testGenerationSettings:
  ignoreSchemaValidationRules:
    - art.galushko.openapi.testgen.rules.schema.InvalidEnumValueSchemaValidationRule
    - art.galushko.openapi.testgen.rules.schema.DateSchemaValidationRule
  ignoreAuthValidationRules:
    - art.galushko.openapi.testgen.rules.auth.InsufficientScopesAuthValidationRule
```

CLI:

```bash
openapi-testgen \
  --spec-file openapi.yaml \
  --output-dir ./generated \
  --generator test-suite-writer \
  --generator-option outputFileName=test-suites.json \
  --setting 'ignoreSchemaValidationRules[]=art.galushko.openapi.testgen.rules.schema.InvalidEnumValueSchemaValidationRule'
```

Gradle:

```kotlin
openApiTestGenerator {
    testGenerationSettings {
        ignoreSchemaValidationRules.add(
            "art.galushko.openapi.testgen.rules.schema.InvalidEnumValueSchemaValidationRule"
        )
    }
}
```

## Built-in schema rules

All simple rules below live in package `art.galushko.openapi.testgen.rules.schema`.

| Class | Trigger | Emitted violation |
|---|---|---|
| `BelowMinItemsArraySchemaValidationRule` | `minItems` | Fewer items than `minItems`. |
| `AboveMaxItemsArraySchemaValidationRule` | `maxItems` | More items than `maxItems` (skipped above `maxArrayItems`). |
| `NonUniqueItemsArraySchemaValidationRule` | `uniqueItems: true` | Duplicate array items. |
| `OutOfMinimumBoundaryNumberSchemaValidationRule` | `minimum`, `exclusiveMinimum` | Closest value below the bound that keeps the type and `multipleOf`. |
| `OutOfMaximumBoundaryNumberSchemaValidationRule` | `maximum`, `exclusiveMaximum` | Closest value above the bound that keeps the type and `multipleOf`. |
| `MultipleOfBreakingSchemaValidationRule` | `multipleOf` | Non-multiple inside bounds (skipped when none exists). |
| `InvalidEnumValueSchemaValidationRule` | `enum` | Value outside enum set (`invalidEnumValue`). |
| `InvalidTypeValidationRule` | `number`, `integer`, `boolean` | Wrong primitive type. |
| `IntegerBreakingSchemaValidationRule` | `type: integer` | Decimal value (`nonIntegerValue`). |
| `WrongInt32FormatSchemaValidationRule` | `format: int32` | Value outside 32-bit range (`outOfInt32RangeValue`). |
| `WrongInt64FormatSchemaValidationRule` | `format: int64` | Value outside 64-bit range (`outOfInt64RangeValue`). |
| `OutOfMinimumLengthStringSchemaValidationRule` | `minLength` | String shorter than `minLength`. |
| `OutOfMaximumLengthStringSchemaValidationRule` | `maxLength` | String longer than `maxLength` (skipped above `maxStringLength`). |
| `WrongEmailFormatSchemaValidationRule` | `format: email` | Malformed email (`invalidEmailValue`). |
| `WrongUuidFormatSchemaValidationRule` | `format: uuid` | Malformed UUID (`invalidUuidValue`). |
| `MissedRequiredObjectPropertiesSchemaValidationRule` | `required` | Omits one non-`readOnly` required property. |
| `NullForRequiredPropertySchemaValidationRule` | `required` (non-nullable) | Sets one non-`readOnly` required property to `null`. |
| `UnexpectedAdditionalPropertySchemaValidationRule` | `additionalProperties: false` | Adds undeclared property (`unexpectedAdditionalPropertyValue`). |
| `DateSchemaValidationRule` | `format: date` | Six invalid date variants (3/5-digit year, month 00/13, day 00/32). |
| `DateTimeSchemaValidationRule` | `format: date-time` | Nine invalid date-time variants (date variants plus hour 24, min 60, sec 61). |

Notes on schema rules:

- `Out Of Maximum Length String`, `Out Of Minimum Length String`, `Above Max Items Array`, and `Non Unique Items Array` skip and log `Boundary case unrepresentable` when the value would exceed `exampleValues.maxStringLength` or `maxArrayItems`.
- Boundary rules support exclusive bounds in both spellings: 3.0 `exclusiveMinimum: true` next to `minimum`, and 3.1 numeric `exclusiveMinimum: 5`. The case then sends the bound itself when it keeps the type and `multipleOf`. A number without `multipleOf` moves by one from an inclusive bound.
- `Above Max Items Array` keeps items unique when the array declares `uniqueItems: true` and the generator finds enough distinct values.
- `readOnly` properties (declared directly, behind a `$ref`, or by an `allOf` conjunct) are skipped by `MissedRequiredObjectProperties`, `NullForRequiredProperty`, and `ObjectItem` rules.
- `NullForRequiredProperty` skips properties marked nullable via 3.0 `nullable: true`, 3.1 `"null"` type, any `oneOf`/`anyOf` branch, or every `allOf` conjunct that constrains the type. Conjuncts with only documentation, limits such as `maxLength`, or a `not` of another type accept `null` and do not count. In 3.1 it also skips properties without any type and enums that list `null`. It never skips other properties whose own `type` excludes `"null"`.

Composed rules live in package `art.galushko.openapi.testgen.rules.composed`:

| Class | Behavior |
|---|---|
| `ArrayItemSchemaValidationRule` | Applies all schema rules to flattened array item schemas. |
| `ObjectItemSchemaValidationRule` | Applies all schema rules to non-`readOnly` object property schemas. |

## Pattern module rules

Package: `art.galushko.openapi.testgen.pattern.support` (enabled by default in `distribution-bundle`).

- `InvalidPatternSchemaValidationRule` (rule name `Invalid Pattern`): generates a deterministic non-matching string for string schemas with `pattern`, using `pattern-value`. It prefers a value that headers, cookies, and paths all carry unchanged.

Patterns without a transport-safe witness within `exampleValues.maxStringLength` log a message and skip:

- Backreferences (`\1`, `\k<name>`), atomic groups, possessive quantifiers, and unpinned or nested multi-character lookarounds are unsupported. Top-level pinned lookarounds, `\b`/`\B`, and `\p{...}` Unicode properties are supported.
- Universal patterns (such as `.*`) have no transport-safe non-matching witness.
- Location filters reject unsafe witnesses:
  - **Header.** Allows only printable ASCII (`0x20` to `0x7E`) and inner tabs, with no leading or trailing spaces or tabs (checked recursively inside array and object headers).
  - **Cookie.** Allows only RFC 6265 `cookie-octet` characters and rejects arrays or objects because JSON contains `"`.
  - **Path.** Rejects empty strings, `.`, `..`, control characters, `/`, `?`, `#`, `\`, `{`, and any JSON object (alone or nested in arrays, where nested `"` is also rejected).
- The path filter validates the complete request path, so an `Invalid Pattern` case for any parameter or body is skipped if the valid baseline already carries an unsafe path value (such as `example: 'a{'` or an object path parameter). Cases from other rules stay unaffected.
- Query parameters and request bodies allow non-ASCII witnesses such as `"à"` when the request path is safe.

## Built-in auth rules

Package: `art.galushko.openapi.testgen.rules.auth`.

Every auth case starts from a credential-free baseline, fills the tested requirement with valid values (`A AND B` keeps B valid while mutating A), and drops any case still authorized by another OR alternative. Operations allowing anonymous access (`security: [{}]`) emit no auth cases.

| Class | Status | Case name pattern | Condition |
|---|---|---|---|
| `AllSecurityMissedAuthValidationRule` | `401` | `No security values provided` | Security is required. |
| `MissingSecurityValuesAuthValidationRule` | `401` | `Missing Authorization header security` / `Missing {name} API key security` (joined with ` and `) | Multiple schemes required together (AND). |
| `InvalidSecurityValuesAuthValidationRule` | `401` | `Invalid Authorization header security` / `Invalid {name} API key security` (joined with ` and `) | Any security scheme is required. |
| `InsufficientScopesAuthValidationRule` | `403` | `Missing [s1,s2] scopes of {scheme} in security` | Single Authorization-header OAuth2/OpenID scheme with configured `validSecurityValues["{scheme}[<remaining>]"]`. |
| `IncorrectScopesAuthValidationRule` | `403` | `{scheme} security scheme has invalid scope` | Single Authorization-header OAuth2/OpenID scheme with scopes and configured `validSecurityValues["{scheme}[<invalidScope>]"]`. |

## Related docs

- [Core SPI](../spi.md#validation-rules)
- [Extending the generator](../../how-to/extending.md#custom-validation-rules)
- [Negative testing](../../how-to/negative-testing.md)
