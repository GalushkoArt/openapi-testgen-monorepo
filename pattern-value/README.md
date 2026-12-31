# Pattern-value module

Standalone OpenAPI regex value generator built on [deregex](https://github.com/GalushkoArt/deregex) and implementing the `example-value` `SchemaValueProvider` SPI with no `core` dependency.

## Installation and quick start

```kotlin
dependencies {
    implementation("art.galushko.openapi.testgen:pattern-value:<version>")
}
```

```kotlin
val generator = PatternValueGenerator(PatternGenerationOptions(defaultMinLength = 5))
val valid = generator.generateValidValue("^[A-Z]{2}\\d{4}$", null, null, 0) // "AA0000"
val invalid = generator.generateInvalidValue("^[A-Z]{3}$", null, null)     // "aaa"
```

## Documentation

- [Pattern-value module](https://docs.galushko.art/openapi-test-generator/modules/pattern-value/)
- [API reference (Dokka)](https://docs.galushko.art/openapi-test-generator/api/pattern-value/index.html)

## Development

```bash
./gradlew :pattern-value:check
```
