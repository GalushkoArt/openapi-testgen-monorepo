---
description: Sample using the built-in restassured-java template set on Spring Boot 3 with automatic source-set wiring and a secondary YAML config task.
---

# Java Spring RestAssured sample

Module: `samples:java-spring-rest-assured`. Generates executable Java RestAssured tests against Spring Boot 3 using the built-in `restassured-java` template set, plus a secondary YAML-configured task (`generateOpenApiTestsToSrc`).

[View on GitHub](https://github.com/GalushkoArt/openapi-testgen-monorepo/tree/main/samples/java-spring-rest-assured){ .md-button }

## Plugin configuration

```kotlin
openApiTestGenerator {
    specFile.set(file("${rootDir}/samples/openapi.yaml").toURI().toString())
    outputDir.set(layout.buildDirectory.dir("generated/openapi-tests/art/galushko/java/spring/rest/assured"))
    generator.set("template")
    generatorOptions.putAll(
        mapOf(
            "templateSet" to "restassured-java",
            "templateVariables" to mapOf(
                "package" to "art.galushko.java.spring.rest.assured.generatedtests",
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
        maxSchemaCombinations.set(100)
        maxTestCasesPerOperation.set(1000)
        errorMode.set(ErrorMode.FAIL_FAST)
    }
    manualOnly.set(false)
}
```

With `manualOnly.set(false)`, Gradle adds `outputDir` to `sourceSets.test` and runs `generateOpenApiTests` before `compileTestJava`. A second task loads [`open-api-test-generation-config.yaml`](https://github.com/GalushkoArt/openapi-testgen-monorepo/blob/main/samples/java-spring-rest-assured/open-api-test-generation-config.yaml) to emit tests into `src/test/java/`.

## Generated code excerpt

Excerpt from `ListUsersTest.java`:

```java
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.DEFINED_PORT)
@DisplayName("Tests for listUsers")
public class ListUsersTest {
    @BeforeAll
    public static void setup() {
        RestAssured.baseURI = "http://localhost:8080/v1";
    }

    @Test
    @DisplayName("No security values provided")
    public void noSecurityValuesProvided() {
        RequestSpecification requestSpec = RestAssured.given();
        // Expected response body example (not asserted; set responseAssertion=EXACT to assert it): ...
        requestSpec.header("Accept", "application/json");

        Response response = requestSpec.get("/users");
        response.then().statusCode(401);
    }
}
```

## Run commands

```bash
./gradlew :samples:java-spring-rest-assured:generateOpenApiTests
./gradlew :samples:java-spring-rest-assured:generateOpenApiTestsToSrc
./gradlew :samples:java-spring-rest-assured:test
```

## Related docs

- [Template generator](../how-to/generators.md#template-generator)
- [Spring Boot integration](../how-to/generators.md#spring-boot-integration)
- [Java Spring Boot 4 RestAssured sample](java-spring-boot-4-rest-assured.md)
