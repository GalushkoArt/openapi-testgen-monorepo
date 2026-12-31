---
description: Standalone OpenAPI regex value module built on the deregex library, implementing SchemaValueProvider without a core dependency.
---

# Module: `pattern-value`

`pattern-value` generates deterministic matching and HTTP-transport-safe non-matching strings for OpenAPI ECMA-262 `pattern` schemas. It has no dependency on `core`.

It depends on `example-value` (for the `SchemaValueProvider` SPI) and the [deregex](https://github.com/GalushkoArt/deregex) library, and is used by `pattern-support` (wired automatically by `distribution-bundle`).

## Installation

```kotlin
dependencies {
    implementation("art.galushko.openapi.testgen:pattern-value:<version>")
}
```

## Public API

### `PatternValueGenerator`

Wraps `Deregex` in `RegexDialect.ECMA_262` mode with a thread-safe weighted LRU compilation cache separated by match mode (`FULL` for valid values, `SUBSTRING` for invalid witnesses and padded valid values). Both methods return `null` and log a warning when generation is impossible.

| Method | Behavior |
|---|---|
| `generateValidValue(pattern, minLength?, maxLength?, variationIndex)` | Returns a deterministic full-match string in shortlex order within explicit length bounds. When no full match fits, pads an unanchored pattern (`^https?://` with `minLength` 10 gives `https://aa`). |
| `generateInvalidValue(pattern, minLength?, maxLength?)` | Returns a deterministic, HTTP-transport-safe non-matching witness. |

Length bounds cap at `65_536` UTF-16 code units. When `minLength` is omitted, valid generation prefers lengths at or above `defaultMinLength`, falling back to shorter strings and `""`. Invalid witnesses prefer visible ASCII that headers, cookies, and path segments all carry unchanged, then printable Latin-1 strings without control characters, line separators, edge whitespace, or URI dot segments, when bounds allow.

### `PatternValueProvider`

Implements `SchemaValueProvider` for string schemas with a non-null `pattern` property.

### `PatternGenerationOptions`

| Property | Type | Default | Constraint |
|---|---|---|---|
| `defaultMinLength` | `Int` | `3` | Must be `>= 0`. |
| `spaceChars` | `String` | `" \t\f\n\r\u00a0"` | Must be non-empty; defines `\s` and `\S`. |
| `anyPrintableChars` | `String?` | `null` | Non-empty when set; `null` uses `CharUniverse.LATIN_1_PRINTABLE`. |

`PatternGenerationOptions.fromMap(map)` parses the YAML/Gradle `testGenerationSettings.patternGeneration` block.

## Standalone usage

```kotlin
val generator = PatternValueGenerator(PatternGenerationOptions(defaultMinLength = 5))
val valid = generator.generateValidValue("^[A-Z]{2}\\d{4}$", null, null, 0) // "AA0000"
val invalid = generator.generateInvalidValue("^[A-Z]{3}$", null, null)     // "aaa"

val provider = PatternValueProvider(generator)
val value = provider.provide(schema, variationIndex = 0)
```

## Limitations

<a id="library-limitations"></a>

Returns `null` and logs a warning for backreferences (`\1`, `\k<name>`), atomic groups, possessive quantifiers, unpinned or nested multi-character lookarounds, universal patterns (`.*`, `[\s\S]*`) with no transport-safe non-matching witness, lengths above `65_536` UTF-16 code units, or automaton state/work budget overruns.

## Testing and API reference

```bash
./gradlew :pattern-value:check   # tests, detekt, apiCheck, 90% coverage
```

- Dokka API reference: [`docs/api/pattern-value/index.html`](../api/pattern-value/index.html)

## Related docs

- [Pattern-support module](pattern-support.md)
- [Rules catalog](../reference/catalogs/rules-catalog.md#pattern-module-rules)
