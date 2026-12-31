# Pattern-support module

Bridges `pattern-value` into `core`. Contributes the `pattern` `SchemaValueProvider`, `InvalidPatternSchemaValidationRule`, and `PatternModuleSettingsExtractor` (`patternGeneration`).

Included by default in `distribution-bundle` (CLI and Gradle plugin). Add directly only when embedding `core`.

## Installation

```kotlin
dependencies {
    implementation("art.galushko.openapi.testgen:pattern-support:<version>")
}
```

## Documentation

- [Pattern-support module](https://docs.galushko.art/openapi-test-generator/modules/pattern-support/)
- [Pattern-value module](https://docs.galushko.art/openapi-test-generator/modules/pattern-value/)
- [Distribution settings](https://docs.galushko.art/openapi-test-generator/reference/distribution-settings/#testgenerationsettingspatterngeneration)
- [API reference (Dokka)](https://docs.galushko.art/openapi-test-generator/api/pattern-support/index.html)

## Development

```bash
./gradlew :pattern-support:check
```
