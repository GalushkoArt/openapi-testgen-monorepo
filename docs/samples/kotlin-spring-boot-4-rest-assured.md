---
description: Sample running built-in restassured-kotlin tests on Spring Boot 4, JUnit 6, Jackson 3, and RestAssured 7 using springBootVersion=4.
---

# Kotlin Spring Boot 4 RestAssured sample

Module: `samples:kotlin-spring-boot-4-rest-assured`. Runs the built-in `restassured-kotlin` template set against Kotlin 2.4.21, Spring Boot 4.2.1, JUnit 6.1.3, Jackson 3 (`tools.jackson.databind.json.JsonMapper` and `tools.jackson.module:jackson-module-kotlin`), and RestAssured 7.0.1 by setting `templateVariables.springBootVersion = "4"`.

[View on GitHub](https://github.com/GalushkoArt/openapi-testgen-monorepo/tree/main/samples/kotlin-spring-boot-4-rest-assured){ .md-button }

## Plugin configuration

```kotlin
openApiTestGenerator {
    specFile.set(file("${rootDir}/samples/openapi.yaml").toURI().toString())
    outputDir.set(layout.buildDirectory.dir("generated/openapi-tests/art/galushko/kotlin/spring/boot4/rest/assured"))
    generator.set("template")
    generatorOptions.putAll(
        mapOf(
            "templateSet" to "restassured-kotlin",
            "templateVariables" to mapOf(
                "package" to "art.galushko.kotlin.spring.boot4.rest.assured.generatedtests",
                "baseUrl" to "http://localhost:8080/v1",
                "springBootVersion" to "4",
            ),
        ),
    )
    testGenerationSettings {
        ignoreTestCases.putAll(mapOf("/orders" to mapOf("GET" to listOf("Invalid Query page parameter: Integer Breaking"))))
        validSecurityValues.putAll(mapOf("ApiKeyAuth" to "test-api-key-123"))
        overrideBasicTestData.putAll(mapOf("invalidApiKey" to "unrealistic_key"))
        errorMode.set(ErrorMode.FAIL_FAST)
    }
    manualOnly.set(false)
}
```

## Run commands

```bash
./gradlew :samples:kotlin-spring-boot-4-rest-assured:generateOpenApiTests
./gradlew :samples:kotlin-spring-boot-4-rest-assured:test
```

## Related docs

- [Spring Boot integration](../how-to/generators.md#spring-boot-integration)
- [Java Spring Boot 4 RestAssured sample](java-spring-boot-4-rest-assured.md)
- [Kotlin Spring RestAssured sample](kotlin-spring-rest-assured.md)
