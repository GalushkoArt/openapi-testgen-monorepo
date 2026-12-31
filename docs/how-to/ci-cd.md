---
description: Run OpenAPI test generation in CI pipelines using Gradle or the CLI, including split generation/test jobs, secret overrides, caching, and exit codes.
---

# Integrating test generation into CI test jobs

Run the same generation and test commands in CI that you run locally so contract regressions fail builds before deployment.

## Quick recipes

Gradle projects with the `template` generator wire generation into `test` by default:

```bash
./gradlew test
```

Non-Gradle builds or separate generation jobs can run the CLI via `npx` with a config file:

```bash
npx @openapi-testgen/cli --config-file openapi-testgen.yaml
```

Verify a generated suite locally before committing CI changes:

```bash
jq 'to_entries | map({operation: .key, tests: (.value.testCases | length)})' ./generated/test-suites.json
```

## Gradle CI patterns

When `manualOnly` is `false` and `generator` is set in the Gradle DSL, `template` output wires into `compileTestJava`/`compileTestKotlin` and `test-suite-writer` output wires into `processTestResources`.

- **Single job (default).** Run `./gradlew test` (or `./gradlew generateOpenApiTests test`).
- **Split generation and test jobs.** Run `./gradlew generateOpenApiTests` in Job 1 and archive `build/generated/openapi-tests/`. Restore that directory in Job 2 and run `./gradlew test`.

To skip re-running generation in Job 2, set `manualOnly.set(true)`. For `test-suite-writer`, add the restored directory to test resources:

```kotlin
val generatedSuitesDir = layout.buildDirectory.dir("generated/openapi-tests")

openApiTestGenerator {
    outputDir.set(generatedSuitesDir)
    manualOnly.set(true)
    generator.set("test-suite-writer")
    generatorOptions.putAll(mapOf("format" to "json", "outputFileName" to "test-suites.json"))
}

sourceSets.named("test") {
    resources.srcDir(generatedSuitesDir)
}
```

Keep CI runs bounded and strict with `errorMode`, `maxErrors`, and `maxTestCasesPerOperation`:

```kotlin
import art.galushko.openapi.testgen.model.error.ErrorMode

openApiTestGenerator {
    testGenerationSettings {
        errorMode.set(ErrorMode.FAIL_FAST)
        maxErrors.set(20)
        maxTestCasesPerOperation.set(500)
    }
}
```

## CLI CI pattern

Store shared options in `openapi-testgen.yaml` and run generation in Job 1, archive `build/generated-test-suites/`, and execute your test runner in Job 2:

```yaml
specFile: src/main/resources/openapi.yaml
outputDir: build/generated-test-suites
generator: test-suite-writer
generatorOptions:
  format: json
  outputFileName: test-suites.json
testGenerationSettings:
  errorMode: FAIL_FAST
  maxErrors: 20
```

## Environment-specific configuration

Pass target URLs and secrets through CI environment variables rather than committing them.

Gradle:

```kotlin
val apiBaseUrl = System.getenv("API_BASE_URL") ?: "http://localhost:8080"
val apiKey = System.getenv("API_TEST_KEY") ?: "test-key"

openApiTestGenerator {
    generatorOptions.put(
        "templateVariables",
        mapOf("package" to "com.example.generated", "baseUrl" to apiBaseUrl),
    )
    testGenerationSettings {
        validSecurityValues.put("ApiKeyAuth", apiKey)
    }
}
```

CLI (YAML config files do not expand environment variables; set the variable before invoking the CLI):

```bash
export API_TEST_KEY="${API_TEST_KEY:-default-key}"
openapi-testgen \
  --config-file openapi-testgen.yaml \
  --setting "validSecurityValues.ApiKeyAuth=${API_TEST_KEY}"
```

## Caching and artifacts

!!! warning "Generated files contain configured credentials"
    Generated source files and JSON/YAML suites embed `validSecurityValues` literally. Use dedicated test credentials, inject real secrets at runtime where supported, and restrict access to archived CI artifacts.

Cache `~/.gradle/caches`, `~/.gradle/wrapper`, and `.gradle/` across Gradle CI runs. Archive these artifacts on failure or across split jobs:

| Artifact | Purpose |
|---|---|
| `build/generated/openapi-tests/` | Generated test sources or JSON/YAML suites |
| `build/reports/tests/` | HTML test reports |
| `build/test-results/test/*.xml` | JUnit XML reports |

## Exit codes

CLI returns `0` on success, `1` on generation or config failure (even when `--always-write-test` is set), and `2` on invalid command syntax. Gradle fails the build with a non-zero exit code on generation or test errors.

## Related docs

- [Gradle integration](../getting-started/gradle-integration.md)
- [CLI reference](../reference/cli.md)
- [Error handling](../concepts/error-handling.md)
