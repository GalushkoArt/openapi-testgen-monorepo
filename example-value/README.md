# Example-value module

Standalone Kotlin/JVM library for schema-derived OpenAPI example generation, example normalization (`ExampleValueNormalizer`), response example extraction (`ResponseExampleExtractor`), composed-schema merging (`SchemaMerger`), and the `SchemaValueProvider` SPI.

## Installation and quick start

```kotlin
dependencies {
    implementation("art.galushko.openapi.testgen:example-value:<version>")
}
```

```kotlin
val generator = SchemaExampleValueGeneratorFactory().create()
val value = generator.getExampleValue("petId", schema, openAPI)
```

Java callers can use static presets (`REQUEST_DEFAULTS`, `RESPONSE_DEFAULTS`), `with*` methods, `@JvmOverloads`, and SAM-convertible `ResponseBodyGenerator`.

## Documentation

- [Example-value module](https://docs.galushko.art/openapi-test-generator/modules/example-value/)
- [Value providers SPI](https://docs.galushko.art/openapi-test-generator/reference/spi/#value-providers)
- [API reference (Dokka)](https://docs.galushko.art/openapi-test-generator/api/example-value/index.html)

## Development

```bash
./gradlew :example-value:check
```
