---
description: Standalone example-value module for schema-derived value generation, OpenAPI example normalization, response example extraction, schema merging, and the SchemaValueProvider SPI.
---

# Module: `example-value`

`example-value` generates schema-derived example values, normalizes parsed OpenAPI examples, extracts response examples with media-type priority, and merges composed schemas. It owns the `SchemaValueProvider` SPI and has a Java-friendly API (`@JvmOverloads`, presets, `with*` methods, SAM interfaces).

It depends on `model` and is used by `core`, `pattern-value`, `pattern-support`, and standalone JVM consumers.

## Installation

```kotlin
dependencies {
    implementation("art.galushko.openapi.testgen:example-value:<version>")
}
```

## Public API

### `SchemaExampleValueGenerator`

Tries configured providers in order until one returns a non-null value. Create instances via `SchemaExampleValueGeneratorFactory(extraProviders = ...).create(settings)`. The configured `options` snapshot is public (`generator.options`).

| Method | Purpose |
|---|---|
| `getExampleValue(name, schema, openAPI, variationIndex = 0)` | Example value for a schema; explicit `schema.example` wins at variation `0`. |
| `getExampleValueWithOptions(name, schema, openAPI, options, variationIndex = 0)` | Same with per-call `SchemaExampleValueGeneratorOptions`. |
| `getExampleArrayValues(name, schema, openAPI)` | Array satisfying `minItems` and `uniqueItems`. |
| `getExampleObject(name, schema, openAPI)` | Object with required properties, plus optional ones (scalars first) up to `minProperties`. |

A map without declared properties (`additionalProperties` only) stays `{}` even when `minProperties` is set; give it an explicit example. An optional property whose value would be recursive or very large is passed over, so the object can stay below `minProperties` when no other property is left.

### `SchemaExampleValueGeneratorOptions`

Immutable options with static presets (`REQUEST_DEFAULTS`, `RESPONSE_DEFAULTS`) and `with*` methods for Java callers.

| Property | Default (`REQUEST_DEFAULTS`) | Description |
|---|---|---|
| `maxExampleDepth` | `50` | Recursion depth limit. |
| `includeOptionalExampleProperties` | `false` | Include optional properties carrying explicit examples. |
| `includeWriteOnly` | `true` | Include `writeOnly` properties (`false` in `RESPONSE_DEFAULTS`). |
| `useSchemaExampleFallback` | `false` | Fall back to `schema.examples` and `schema.default` (`true` in `RESPONSE_DEFAULTS`). |
| `fullExample` | `false` | Populate all declared properties and non-empty arrays when constraints allow. |
| `includeReadOnly` | `false` | Include `readOnly` properties (`true` in `RESPONSE_DEFAULTS`). |
| `maxStringLength` | `10_000` | Largest plain, `pattern`, or boundary string that may be allocated. |
| `maxArrayItems` | `1_000` | Largest array a baseline or boundary rule may allocate. |

```java
var options = SchemaExampleValueGeneratorOptions.RESPONSE_DEFAULTS
    .withFullExample(true)
    .withMaxStringLength(2048);
```

### `ExampleValueNormalizer`

Normalizes Swagger and Jackson parsed example values (`OffsetDateTime`, `ZonedDateTime`, `Instant`, `LocalDate`, `LocalDateTime`, `OffsetTime`, `LocalTime`, `java.util.Date`, `Duration`, `Period`, `UUID`, `URI`, `URL`, `ByteArray`, and Jackson `JsonNode` trees) into deterministic, timezone-safe strings and plain collections.

```kotlin
val normalized = ExampleValueNormalizer.normalize(rawValue, schema)
```

`null`, `NullNode`, and `MissingNode` normalize to `null` at top level while explicit `null` entries inside containers are preserved. Reference cycles, nesting past depth `64`, or graphs exceeding `100_000` visited nodes fail fast with `IllegalStateException`.

### `ResponseExampleExtractor`

Selects response examples by status priority (exact status, status range such as `2XX`, then `default`), media-type priority (JSON/JWT-like, XML, `application/yaml`, `application/x-www-form-urlencoded`, then alphabetical), explicit spec examples first, and schema-derived fallback second.

Pass a SAM-convertible `ResponseBodyGenerator` to customize fallback generation while keeping explicit-example precedence:

```java
var extractor = new ResponseExampleExtractor((schema, api) -> generator.getExampleValue("response", schema, api));
var extracted = extractor.extractExpectedResponseExampleWithMediaType(operation, openAPI, 200);
```

`ExtractedResponseExample` holds `body` and `mediaType` (a non-null `mediaType` with a null `body` means content was declared without an extractable example). The `ResponseExampleExtractor(SchemaExampleValueGenerator)` constructor copies `generator.options` and overrides the four response flags (`includeOptionalExampleProperties = true`, `includeWriteOnly = false`, `includeReadOnly = true`, `useSchemaExampleFallback = true`), inheriting `maxExampleDepth`, `fullExample`, `maxStringLength`, and `maxArrayItems`.

### `SchemaMerger` and `SchemaTypeHelpers`

- `SchemaMerger().mergeWithSubSchemas(schema, openAPI)` resolves `$ref` against `#/components/schemas/` and flattens composed schemas with meet semantics. `withoutUnionBranches` strips multi-branch `oneOf`/`anyOf` for negative generation; `getSchemaFlatCombinations` expands unions under an optional `CombinationBudget`.
- `SchemaTypeHelpers` offers `@JvmStatic` `$ref` helpers (`resolveSchemaRef`, `tryGetSchemaFromRef`), status lookup (`resolveResponseByStatus`, `findSuccessStatusCode`), and type checks (`isObject`, `isArray`, `isNumber`).
- `ExampleValueSettings.defaults()` and `fromMap(map)` configure `SchemaExampleValueGeneratorFactory`.

## Extending via `SchemaValueProvider`

Register custom providers by id and add the id to `ExampleValueSettings.providers`:

```kotlin
val factory = SchemaExampleValueGeneratorFactory(
    extraProviders = mapOf("my-format" to MyFormatValueProvider()),
)
val settings = ExampleValueSettings(
    providers = listOf("my-format") + ExampleValueSettings.DEFAULT_PROVIDER_ORDER,
)
val generator = factory.create(settings)
```

## Testing and API reference

```bash
./gradlew :example-value:check   # tests, detekt, 95% coverage, apiCheck
```

- Dokka API reference: [`docs/api/example-value/index.html`](../api/example-value/index.html)

## Related docs

- [Schema composition](../concepts/schema-composition.md)
- [Distribution settings](../reference/distribution-settings.md#testgenerationsettingsexamplevalues)
- [Pattern-value module](pattern-value.md)
