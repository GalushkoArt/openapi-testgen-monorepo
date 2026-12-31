---
description: Minimal Gradle plugin setup to wire OpenAPI-generated test classes or JSON/YAML suites into a Java or Kotlin build.
---

# Gradle integration

Use the Gradle plugin to generate tests directly inside your build lifecycle.

## 1. Apply the plugin

```kotlin
plugins {
    id("art.galushko.openapi-test-generator") version "<version>"
}
```

See [Version placeholders](installation.md#version-placeholders) for release versions.

## 2. Configure generation

For executable RestAssured test classes (`template`):

```kotlin
openApiTestGenerator {
    specFile.set("src/test/resources/openapi.yaml")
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
    testGenerationSettings {
        validSecurityValues.put("ApiKeyAuth", "test-api-key-123")
    }
}
```

For JSON or YAML test suite files (`test-suite-writer`):

```kotlin
openApiTestGenerator {
    specFile.set("src/test/resources/openapi.yaml")
    outputDir.set(layout.buildDirectory.dir("generated/openapi-tests"))
    generator.set("test-suite-writer")
    generatorOptions.put("outputFileName", "test-suites.json")
}
```

## 3. Run generation

```bash
./gradlew generateOpenApiTests
```

When `manualOnly` is `false` (default) and `generator` is set in the Gradle DSL, `template` output is added to test sources and wired before `compileTestJava`/`compileTestKotlin`, and `test-suite-writer` output is wired into `processTestResources`. Setting `manualOnly.set(true)` drops the generation task dependency for `template` (test sources stay registered) and disables resource wiring for `test-suite-writer`.

When using `template`, add RestAssured, JUnit Jupiter (`junit-jupiter` plus `junit-platform-launcher`), and Jackson to your test dependencies so generated tests compile and run. See [Step 3: Add test dependencies](../reference/gradle-plugin.md#step-3-add-test-dependencies).

## Related docs

- [Gradle plugin reference](../reference/gradle-plugin.md)
- [Generators](../how-to/generators.md)
- [Distribution settings](../reference/distribution-settings.md)
