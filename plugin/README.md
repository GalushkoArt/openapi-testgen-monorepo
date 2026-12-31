# OpenAPI Test Generator Gradle plugin

[![Gradle Plugin Portal](https://img.shields.io/gradle-plugin-portal/v/art.galushko.openapi-test-generator)](https://plugins.gradle.org/plugin/art.galushko.openapi-test-generator)

Gradle plugin (`art.galushko.openapi-test-generator`) that generates API tests from OpenAPI 3.x and Swagger 2.0 specs and wires `template` output into test sources and `test-suite-writer` output into test resources.

## Quick start

```kotlin
plugins {
    id("art.galushko.openapi-test-generator") version "<version>"
}

openApiTestGenerator {
    specFile.set("src/main/resources/openapi.yaml")
    outputDir.set(layout.buildDirectory.dir("generated/openapi-tests"))
    generator.set("template")
    generatorOptions.putAll(
        mapOf(
            "templateSet" to "restassured-java",
            "templateVariables" to mapOf(
                "package" to "com.example.generated",
                "baseUrl" to "http://localhost:8080",
            ),
        )
    )
}
```

```bash
./gradlew generateOpenApiTests
```

See [Version placeholders](https://docs.galushko.art/openapi-test-generator/getting-started/installation/#version-placeholders) for `<version>`.

## Documentation

- [Gradle plugin reference](https://docs.galushko.art/openapi-test-generator/reference/gradle-plugin/)
- [Distribution settings](https://docs.galushko.art/openapi-test-generator/reference/distribution-settings/)
- [Configuration](https://docs.galushko.art/openapi-test-generator/how-to/configuration/)
- [Generators](https://docs.galushko.art/openapi-test-generator/how-to/generators/)
- [API reference (Dokka)](https://docs.galushko.art/openapi-test-generator/api/)

## Development

```bash
./gradlew :plugin:check
./scripts/compat-check.sh
```
