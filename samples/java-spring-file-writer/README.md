# Java Spring file writer sample

Generates JSON test suites with `test-suite-writer` (`MERGE` mode and protected fields) and runs them in a parameterized Spring Boot 3 JUnit test. A second task generates YAML output with `OVERWRITE`.

## Quick start

```bash
./gradlew :samples:java-spring-file-writer:generateOpenApiTests
./gradlew :samples:java-spring-file-writer:generateOpenApiTestsYaml
./gradlew :samples:java-spring-file-writer:test
```

## Documentation

- [Sample walkthrough](https://docs.galushko.art/openapi-test-generator/samples/java-spring-file-writer/)
- [Test-suite-writer generator](https://docs.galushko.art/openapi-test-generator/how-to/generators/#test-suite-writer-generator)
- [Gradle plugin reference](https://docs.galushko.art/openapi-test-generator/reference/gradle-plugin/)
