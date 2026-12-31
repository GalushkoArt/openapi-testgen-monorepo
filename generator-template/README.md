# Generator-template module

Mustache-based `template` artifact generator rendering `TestSuite` objects as Java, Kotlin, or custom source files. Built-in `restassured-java` and `restassured-kotlin` template sets target JUnit Jupiter (JUnit 5 and JUnit 6) and support Spring Boot 3 (Jackson 2) and Spring Boot 4 (Jackson 3).

Included by default in `distribution-bundle` (CLI and Gradle plugin). Add directly only when embedding `core`.

## Installation

```kotlin
dependencies {
    implementation("art.galushko.openapi.testgen:generator-template:<version>")
}
```

## Documentation

- [Generator-template module](https://docs.galushko.art/openapi-test-generator/modules/generator-template/)
- [Template generator options](https://docs.galushko.art/openapi-test-generator/how-to/generators/#template-generator)
- [Custom Mustache templates](https://docs.galushko.art/openapi-test-generator/how-to/generators/#custom-mustache-templates)
- [API reference (Dokka)](https://docs.galushko.art/openapi-test-generator/api/generator-template/index.html)

## Development

```bash
./gradlew :generator-template:check
```
