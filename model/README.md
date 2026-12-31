# Model module

Shared immutable data and error types for OpenAPI Test Generator (`TestCase`, `TestSuite`, `SecurityValues`, `Outcome`, `GenerationError`, `GenerationReport`). Has no dependency on `core`.

## Installation

```kotlin
dependencies {
    implementation("art.galushko.openapi.testgen:model:<version>")
}
```

## Documentation

- [Model reference](https://docs.galushko.art/openapi-test-generator/reference/model/)
- [Modules overview](https://docs.galushko.art/openapi-test-generator/modules/#model)
- [API reference (Dokka)](https://docs.galushko.art/openapi-test-generator/api/model/index.html)

## Development

```bash
./gradlew :model:check
```
