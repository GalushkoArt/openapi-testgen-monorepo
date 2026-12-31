# Distribution-bundle module

Bundles `core`, `pattern-support`, and `generator-template`, and provides `TestGenerationRunner` and `DistributionDefaults` for the CLI, Gradle plugin, and JVM embedders.

## Installation and quick start

```kotlin
dependencies {
    implementation("art.galushko.openapi.testgen:distribution-bundle:<version>")
    implementation("org.slf4j:slf4j-api:2.0.20")
}
```

```kotlin
val runner = TestGenerationRunner.withDefaults(
    reporter = Slf4jReporter(LoggerFactory.getLogger("openapi-testgen")),
)
val result = runner.execute(
    config = null,
    overrides = TestGeneratorOverrides(
        specFile = "openapi.yaml",
        outputDir = Path.of("build/generated"),
        generatorId = "test-suite-writer",
        generatorOptions = mapOf("format" to "json", "outputFileName" to "test-suites.json"),
    ),
)
if (result is TestGenerationResult.Failure) {
    error("Generation failed (testsWritten=${result.testsWritten}): ${result.message}")
}
```

## Documentation

- [Distribution-bundle module](https://docs.galushko.art/openapi-test-generator/modules/distribution-bundle/)
- [Distribution settings](https://docs.galushko.art/openapi-test-generator/reference/distribution-settings/)
- [API reference (Dokka)](https://docs.galushko.art/openapi-test-generator/api/distribution-bundle/index.html)

## Development

```bash
./gradlew :distribution-bundle:check
```
