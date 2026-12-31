# Kotlin Spring RestAssured sample

Generates executable Kotlin RestAssured tests with both the built-in `restassured-kotlin` template set and custom Mustache templates under `templates/` against Spring Boot 3.

## Quick start

```bash
./gradlew :samples:kotlin-spring-rest-assured:generateOpenApiTests
./gradlew :samples:kotlin-spring-rest-assured:generateOpenApiTestsCustomTemplate
./gradlew :samples:kotlin-spring-rest-assured:test
```

## Documentation

- [Sample walkthrough](https://docs.galushko.art/openapi-test-generator/samples/kotlin-spring-rest-assured/)
- [Custom Mustache templates](https://docs.galushko.art/openapi-test-generator/how-to/generators/#custom-mustache-templates)
- [Gradle plugin reference](https://docs.galushko.art/openapi-test-generator/reference/gradle-plugin/)
