---
description: Sample running built-in restassured-java tests on Spring Boot 4, JUnit 6, Jackson 3, and RestAssured 7 using springBootVersion=4.
---

# Java Spring Boot 4 RestAssured sample

Module: `samples:java-spring-boot-4-rest-assured`. Runs the built-in `restassured-java` template set against Spring Boot 4.2.1, JUnit 6.1.3, Jackson 3 (`tools.jackson.databind.json.JsonMapper`), and RestAssured 7.0.1 with no `com.fasterxml.jackson.databind` dependency by setting `templateVariables.springBootVersion = "4"`.

[View on GitHub](https://github.com/GalushkoArt/openapi-testgen-monorepo/tree/main/samples/java-spring-boot-4-rest-assured){ .md-button }

## Plugin and YAML configuration

```kotlin
openApiTestGenerator {
    specFile.set(file("${rootDir}/samples/openapi.yaml").toURI().toString())
    outputDir.set(layout.buildDirectory.dir("generated/openapi-tests/art/galushko/java/spring/boot4/rest/assured"))
    generator.set("template")
    generatorOptions.putAll(
        mapOf(
            "templateSet" to "restassured-java",
            "templateVariables" to mapOf(
                "package" to "art.galushko.java.spring.boot4.rest.assured.generatedtests",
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

A second task loads [`open-api-test-generation-config.yaml`](https://github.com/GalushkoArt/openapi-testgen-monorepo/blob/main/samples/java-spring-boot-4-rest-assured/open-api-test-generation-config.yaml) with `springBootVersion: 4`.

## Run commands

```bash
./gradlew :samples:java-spring-boot-4-rest-assured:generateOpenApiTests
./gradlew :samples:java-spring-boot-4-rest-assured:test
```

## Related docs

- [Spring Boot integration](../how-to/generators.md#spring-boot-integration)
- [Kotlin Spring Boot 4 RestAssured sample](kotlin-spring-boot-4-rest-assured.md)
- [Java Spring RestAssured sample](java-spring-rest-assured.md)
