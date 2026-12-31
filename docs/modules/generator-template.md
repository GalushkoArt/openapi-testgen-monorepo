---
description: Module contributing the Mustache-based template generator for Java, Kotlin, and custom source-file test output.
---

# Module: `generator-template`

`generator-template` contributes the `template` artifact generator (`TemplateGeneratorModule`), rendering one source file per `TestSuite` via Mustache templates. Built-in sets (`restassured-java`, `restassured-kotlin`) target RestAssured with JUnit Jupiter (JUnit 5 and JUnit 6) and support Spring Boot 3 (Jackson 2) and Spring Boot 4 (Jackson 3).

`distribution-bundle` registers this module by default for the CLI and Gradle plugin. Wire it explicitly only when embedding `core` directly.

It depends on `core` (and transitively `model`), and is wired by `distribution-bundle`.

## Public API and resolution

The public API is `TemplateGeneratorModule` (`object` implementing `TestGenerationModule` with `id = "template"`). `TemplateArtifactGeneratorFactory` and `TemplateArtifactGenerator` remain internal.

- **Template loading.** Resolves `templates/{{templateSet}}/class.mustache` from classpath by default, or from `customTemplateDir` on disk (failing fast with `Custom template not found` if missing). Compiled templates cache per path.
- **Output naming and writes.** Sanitizes `operationName` into a valid PascalCase identifier plus `classSuffix` (`Test`), checks for collisions with imported types or other operations before writing any file, writes atomically via temp files, and supports `OVERWRITE` or `SKIP_IF_EXISTS`.

See [Template generator options](../how-to/generators.md#template-generator-options) for the full options table and Mustache context variables.

## Installation and manual embedding

```kotlin
dependencies {
    implementation("art.galushko.openapi.testgen:generator-template:<version>")
}
```

```kotlin
import art.galushko.openapi.testgen.config.TestGenerationEngine
import art.galushko.openapi.testgen.config.TestGeneratorExecutionOptionsFactory
import art.galushko.openapi.testgen.config.TestGeneratorOverrides
import art.galushko.openapi.testgen.generator.template.TemplateGeneratorModule
import java.nio.file.Path

val options = TestGeneratorExecutionOptionsFactory.fromConfig(
    config = null,
    overrides = TestGeneratorOverrides(
        specFile = "openapi.yaml",
        outputDir = Path.of("build/generated-tests"),
        generatorId = "template",
        generatorOptions = mapOf(
            "templateSet" to "restassured-java",
            "templateVariables" to mapOf(
                "package" to "com.example.generated",
                "baseUrl" to "http://localhost:8080",
            ),
        ),
    ),
)

val modules = listOf(TemplateGeneratorModule)
val report = TestGenerationEngine.generateReport(options, modules)
TestGenerationEngine.createArtifactGenerator(options, modules).generateTests(report.successfulSuites)
```

## Testing and API reference

```bash
./gradlew :generator-template:check
```

- Dokka API reference: [`docs/api/generator-template/index.html`](../api/generator-template/index.html)

## Related docs

- [Generators](../how-to/generators.md#template-generator)
- [Custom Mustache templates](../how-to/generators.md#custom-mustache-templates)
- [Distribution-bundle module](distribution-bundle.md)
