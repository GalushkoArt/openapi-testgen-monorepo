---
description: Sample using the built-in restassured-kotlin template set and custom Mustache templates on Spring Boot 3 with three Gradle generation tasks.
---

# Kotlin Spring RestAssured sample

Module: `samples:kotlin-spring-rest-assured`. Combines three generation tasks on Spring Boot 3: built-in `restassured-kotlin` output to `build/`, YAML-configured generation (`generateOpenApiTestsToSrc`), and custom Mustache templates under [`templates/`](https://github.com/GalushkoArt/openapi-testgen-monorepo/tree/main/samples/kotlin-spring-rest-assured/templates) (`generateOpenApiTestsCustomTemplate`).

[View on GitHub](https://github.com/GalushkoArt/openapi-testgen-monorepo/tree/main/samples/kotlin-spring-rest-assured){ .md-button }

## Built-in and custom template tasks

```kotlin
openApiTestGenerator {
    specFile.set(file("${rootDir}/samples/openapi.yaml").toURI().toString())
    outputDir.set(layout.buildDirectory.dir("generated/openapi-tests/art/galushko/kotlin/spring/rest/assured"))
    generator.set("template")
    generatorOptions.putAll(
        mapOf(
            "templateSet" to "restassured-kotlin",
            "templateVariables" to mapOf(
                "package" to "art.galushko.kotlin.spring.rest.assured.generatedtests",
                "baseUrl" to "http://localhost:8080/v1",
                "springBootTest" to "true",
            ),
        )
    )
    testGenerationSettings {
        ignoreTestCases.putAll(mapOf("/orders" to mapOf("GET" to listOf("Invalid Query page parameter: Integer Breaking"))))
        validSecurityValues.putAll(mapOf("ApiKeyAuth" to "test-api-key-123"))
        overrideBasicTestData.putAll(mapOf("invalidApiKey" to "unrealistic_key"))
        maxSchemaDepth.set(15)
        errorMode.set(ErrorMode.FAIL_FAST)
    }
}

tasks.register<OpenApiTestGeneratorTask>("generateOpenApiTestsCustomTemplate") {
    specFile.set(file("${rootDir}/samples/openapi.yaml").toURI().toString())
    outputDir.set(layout.projectDirectory.dir("src/test/kotlin/art/galushko/kotlin/spring/rest/assured/custom"))
    generator.set("template")
    generatorOptions.putAll(
        mapOf(
            "templateSet" to "restassured-kotlin",
            "customTemplateDir" to "samples/kotlin-spring-rest-assured/templates",
            "classTemplatePath" to "class.mustache",
            "outputFileExtension" to "kt",
            "templateVariables" to mapOf(
                "package" to "art.galushko.kotlin.spring.rest.assured.custom",
                "baseUrl" to "http://localhost:8080/v1",
                "springBootTest" to "true",
            ),
        )
    )
    testGenerationSettings {
        validSecurityValues.putAll(mapOf("ApiKeyAuth" to "test-api-key-123"))
    }
}
```

## Run commands

```bash
./gradlew :samples:kotlin-spring-rest-assured:generateOpenApiTests
./gradlew :samples:kotlin-spring-rest-assured:generateOpenApiTestsToSrc
./gradlew :samples:kotlin-spring-rest-assured:generateOpenApiTestsCustomTemplate
./gradlew :samples:kotlin-spring-rest-assured:test
```

## Related docs

- [Custom Mustache templates](../how-to/generators.md#custom-mustache-templates)
- [Template generator](../how-to/generators.md#template-generator)
- [Kotlin Spring Boot 4 RestAssured sample](kotlin-spring-boot-4-rest-assured.md)
