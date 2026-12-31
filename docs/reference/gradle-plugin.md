---
description: Gradle plugin reference covering compatibility, extension fields, testGenerationSettings and parserSettings DSLs, task registration, and automatic test wiring.
---

# Gradle plugin reference

Plugin id: `art.galushko.openapi-test-generator`
Implementation: `art.galushko.openapi.testgen.plugin.OpenApiTestGeneratorPlugin`

Requires Java 21+. Consumer builds are tested against Gradle `8.5`, `8.14.9`, `9.6.1`, and `9.9.4`, and the plugin supports the Gradle configuration cache.

## Adding to an existing project

### Step 1: Apply the plugin

```kotlin
plugins {
    id("java")
    id("art.galushko.openapi-test-generator") version "<version>"
}

repositories {
    mavenCentral()
}
```

See [Version placeholders](../getting-started/installation.md#version-placeholders) for release versions.

### Step 2: Configure the generator

```kotlin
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

### Step 3: Add test dependencies

Built-in RestAssured Java and Kotlin templates target JUnit Jupiter (JUnit 5 or JUnit 6) and import Jackson (`com.fasterxml.jackson.databind` by default, or `tools.jackson.databind` when `jacksonVersion=3` or `springBootVersion=4`). Gradle 9 and JUnit 5.14+ require `junit-platform-launcher` on `testRuntimeOnly`:

```kotlin
dependencies {
    testImplementation("io.rest-assured:rest-assured:5.5.7")
    testImplementation("org.junit.jupiter:junit-jupiter:5.14.4")
    testImplementation("com.fasterxml.jackson.core:jackson-databind:2.23.1")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.test {
    useJUnitPlatform()
}
```

### Step 4: Run tests

```bash
./gradlew test
```

## Extension: `openApiTestGenerator` {#extension-properties}

| Property | Type | Default | Description |
|---|---|---|---|
| `configFile` | `Property<String>` | unset | Optional YAML config path relative to project dir. |
| `specFile` | `Property<String>` | unset | OpenAPI 3.x or Swagger 2.0 file path or URL. |
| `outputDir` | `DirectoryProperty` | unset | Output directory for generated artifacts. |
| `generator` | `Property<String>` | unset | `template` or `test-suite-writer`. Unset falls back to YAML without auto-wiring. |
| `generatorOptions` | `MapProperty<String, Any>` | `{}` | Generator-specific options. |
| `testGenerationSettings` | `TestGenerationSettingsExtension` | defaults | Typed nested DSL block. |
| `parserSettings` | `ParserSettingsExtension` | defaults | SnakeYAML parser limits DSL block. |
| `manualOnly` | `Property<Boolean>` | `false` | Drops task dependency for `template`; disables wiring for `test-suite-writer`. |
| `alwaysWriteTests` | `Property<Boolean>` | unset | Writes output on errors; task still fails when errors exist. |
| `logLevel` | `Property<String>` | unset | Deprecated. Ignored by the Gradle daemon; use `--info` or `--debug`. |

### Nested extension: `parserSettings`

Fields: `yamlCodePointLimit`, `yamlMaxAliasesForCollections`, `yamlAllowRecursiveKeys`, `yamlNestingDepthLimit`.

```kotlin
openApiTestGenerator {
    parserSettings {
        yamlCodePointLimit.set(10_000_000)
    }
}
```

## Nested extension: `testGenerationSettings` {#test-generation-settings}

| Field | Type |
|---|---|
| `includeOperations` | `MapProperty<String, Any>` |
| `ignoreTestCases` | `MapProperty<String, Any>` |
| `ignoreSchemaValidationRules` | `SetProperty<String>` |
| `ignoreAuthValidationRules` | `SetProperty<String>` |
| `maxSchemaDepth` | `Property<Int>` |
| `maxMergedSchemaDepth` | `Property<Int>` |
| `maxSchemaCombinations` | `Property<Int>` |
| `maxTestCasesPerOperation` | `Property<Int>` |
| `maxErrors` | `Property<Int>` |
| `errorMode` | `Property<ErrorMode>` |
| `includeValidCase` | `Property<Boolean>` |
| `responseAssertion` | `Property<ResponseAssertion>` |
| `validSecurityValues` | `MapProperty<String, String>` |
| `overrideBasicTestData` | `MapProperty<String, String>` |
| `exampleValues` | `MapProperty<String, Any>` |
| `patternGeneration` | `MapProperty<String, Any>` |

```kotlin
import art.galushko.openapi.testgen.config.ResponseAssertion
import art.galushko.openapi.testgen.model.error.ErrorMode

openApiTestGenerator {
    testGenerationSettings {
        errorMode.set(ErrorMode.COLLECT_ALL)
        responseAssertion.set(ResponseAssertion.STATUS)
        includeOperations.put("/users/{userId}", listOf("GET"))
        validSecurityValues.put("ApiKeyAuth", "test-key")
        exampleValues.put("fullExample", true)
    }
}
```

## Task: `generateOpenApiTests`

The plugin registers `generateOpenApiTests` in the `verification` group. It tracks local `specFile` content (from DSL or YAML) for up-to-date checks.

### Registering additional tasks

Extra `OpenApiTestGeneratorTask` instances do not inherit `openApiTestGenerator { ... }` settings and are not auto-wired. Configure inputs directly (`configFile` on the task is a `RegularFileProperty`):

```kotlin
import art.galushko.openapi.testgen.plugin.OpenApiTestGeneratorTask

tasks.register<OpenApiTestGeneratorTask>("generateOpenApiTestsYaml") {
    configFile.set(layout.projectDirectory.file("yaml-config.yaml"))
    outputDir.set(layout.projectDirectory.dir("src/test/resources"))
}
```

## Wiring behavior

Wiring applies when both `generator` and `outputDir` are set in the Gradle DSL (values coming only from YAML are not auto-wired):

- `template`: always adds `outputDir` to the test source set. When `manualOnly` is `false`, `compileTestJava` and `compileTestKotlin` depend on `generateOpenApiTests`; when `manualOnly` is `true`, only that task dependency is omitted.
- `test-suite-writer`: when `manualOnly` is `false`, adds `outputDir` to `processTestResources` with the task dependency; when `manualOnly` is `true`, omits both resource wiring and the task dependency.

## Operation scope

Generation processes operations under `paths` from OpenAPI 3.x and normalized Swagger 2.0 specs. OpenAPI `webhooks` are parsed and skipped; a webhook-only spec succeeds with zero suites.

## Related docs

- [Distribution settings](distribution-settings.md)
- [Gradle integration](../getting-started/gradle-integration.md)
- [CI/CD integration](../how-to/ci-cd.md)
