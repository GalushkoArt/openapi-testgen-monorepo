---
description: Sample using test-suite-writer to emit JSON and YAML suites with MERGE mode, protected fields, and a data-driven JUnit runner.
---

# Java Spring file writer sample

Module: `samples:java-spring-file-writer`. Generates JSON suites with `test-suite-writer` (`MERGE` mode) and executes them from a parameterized JUnit test. A second task generates YAML output with `OVERWRITE`.

[View on GitHub](https://github.com/GalushkoArt/openapi-testgen-monorepo/tree/main/samples/java-spring-file-writer){ .md-button }

## Plugin configuration

```kotlin
openApiTestGenerator {
    specFile.set(file("${rootDir}/samples/openapi.yaml").toURI().toString())
    outputDir.set(layout.projectDirectory.dir("src/test/resources"))
    generator.set("test-suite-writer")
    generatorOptions.putAll(
        mapOf(
            "outputFileName" to "openapi-test-suites.json",
            "writeMode" to "MERGE",
            "preventOverwriteSuites" to "false",
            "preventOverwriteCases" to "true",
            "protectedTestCaseFields" to "expectedStatusCode,expectedBody",
            "indent" to "    ",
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
```

A second `OpenApiTestGeneratorTask` (`generateOpenApiTestsYaml`) reads [`open-api-test-generation-config.yaml`](https://github.com/GalushkoArt/openapi-testgen-monorepo/blob/main/samples/java-spring-file-writer/open-api-test-generation-config.yaml) and writes YAML output under `build/generated/test-suites/yaml` so generated files stay outside the source tree.

## Runtime deserialization

Add `art.galushko.openapi.testgen:model` and `jackson-module-kotlin`, register `KotlinModule`, and read the map of suites:

```kotlin
dependencies {
    implementation("art.galushko.openapi.testgen:model:<version>")
    implementation("com.fasterxml.jackson.module:jackson-module-kotlin:2.23.1")
}
```

```java
ObjectMapper mapper = new ObjectMapper()
    .registerModule(new KotlinModule.Builder().build())
    .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);
Map<String, TestSuite> suites = mapper.readValue(
    new File("src/test/resources/openapi-test-suites.json"),
    new TypeReference<>() {}
);

for (TestSuite suite : suites.values()) {
    for (TestCase testCase : suite.getTestCases()) {
        // Send request, assert testCase.getExpectedStatusCode(), and compare expectedBody
        // only when testCase.getExpectedBodyKind() == ExpectedBodyKind.ASSERTION
    }
}
```

## Run commands

```bash
./gradlew :samples:java-spring-file-writer:generateOpenApiTests
./gradlew :samples:java-spring-file-writer:generateOpenApiTestsYaml
./gradlew :samples:java-spring-file-writer:test
```

## Related docs

- [Test-suite-writer generator](../how-to/generators.md#test-suite-writer-generator)
- [Test suite files](../reference/model.md#test-suite-files)
- [Gradle plugin reference](../reference/gradle-plugin.md)
