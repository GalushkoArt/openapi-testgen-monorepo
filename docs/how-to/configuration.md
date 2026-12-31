---
description: Task guide for configuring YAML files, operation targeting with includeOperations, exclusions with ignoreTestCases, and security credentials across CLI and Gradle.
---

# Configuration

Configure generation using a YAML config file, CLI flags, or the Gradle DSL. Overrides from the CLI or Gradle DSL win over YAML values; nested maps deep-merge and lists replace earlier lists. See [Distribution settings](../reference/distribution-settings.md) for every key, default, and validation rule.

## YAML configuration

Create a YAML file (any name works; examples use `openapi-testgen.yaml`):

```yaml
specFile: "openapi.yaml"
outputDir: "./build/generated"
generator: "test-suite-writer"
generatorOptions:
  outputFileName: "openapi-test-suites.json"
  writeMode: "MERGE"
testGenerationSettings:
  maxSchemaDepth: 50
  maxMergedSchemaDepth: 50
  maxSchemaCombinations: 100
  maxTestCasesPerOperation: 1000
  maxErrors: 100
  errorMode: "COLLECT_ALL"
  validSecurityValues:
    ApiKeyAuth: "test-key"
alwaysWriteTests: false
logLevel: "INFO"
```

Load it from the CLI (flags override YAML values):

```bash
openapi-testgen \
  --config-file ./openapi-testgen.yaml \
  --spec-file ./src/test/resources/openapi.yaml
```

Or from Gradle:

```kotlin
openApiTestGenerator {
    configFile.set("openapi-testgen.yaml")
}
```

## Include operations

Use `includeOperations` to target specific paths and methods before generation runs. Filtering before generation is faster than removing cases after generation with `ignoreTestCases`.

Full CLI example:

```bash
openapi-testgen \
  --spec-file ./openapi.yaml \
  --output-dir ./generated \
  --generator test-suite-writer \
  --generator-option format=json \
  --generator-option outputFileName=test-suites.json \
  --setting 'validSecurityValues.ApiKeyAuth=test-api-key-123' \
  --setting 'includeOperations./users/{userId}[]=GET'
```

Use `--setting 'includeOperations.*[]=GET'` to match `GET` on all paths.

YAML examples:

```yaml
testGenerationSettings:
  includeOperations:
    "/users/{userId}": ["GET", "DELETE"]  # Exact path takes precedence over "*"
    "/orders": ["POST"]
    "/health": ["*"]                      # All methods on /health
    "*": ["OPTIONS"]                      # OPTIONS on all other paths
```

Gradle DSL delta:

```kotlin
openApiTestGenerator {
    testGenerationSettings {
        includeOperations.put("/users/{userId}", listOf("GET"))
    }
}
```

Exact path keys override the `*` wildcard path rather than merging with it. Verify targeted suites with `jq`:

```bash
jq -c 'keys' ./generated/test-suites.json
jq '.getUser.testCases[].name' ./generated/test-suites.json
```

When both `includeOperations` and `ignoreTestCases` are set, `includeOperations` runs first and `ignoreTestCases` filters the remaining operations and cases.

## Ignore rules

Use `ignoreTestCases` to skip paths, methods, or exact test case names. Path-level and method-level ignores filter before generation; test-case-name ignores filter after suite assembly.

YAML example:

```yaml
testGenerationSettings:
  ignoreTestCases:
    "/health": "*"
    "*":
      "OPTIONS": "*"
    "/users":
      "GET":
        - "Missed Required Query Parameter page"
    "/users/{userId}":
      "DELETE": "*"
```

CLI delta for skipping one test case name:

```bash
openapi-testgen --config-file ./openapi-testgen.yaml \
  --setting 'ignoreTestCases./users/{userId}.GET[]=No security values provided'
```

Path keys and test case names match literally without globbing or regex. See [Distribution settings](../reference/distribution-settings.md#ignore-configuration) for wildcard merge semantics and rule-level ignores (`ignoreSchemaValidationRules`, `ignoreAuthValidationRules`).

## Security values

`validSecurityValues` supplies valid credentials for the baseline request and for negative auth variations. Keys must match scheme names under `components.securitySchemes` (such as `ApiKeyAuth`), not header names (`X-API-Key`).

YAML:

```yaml
testGenerationSettings:
  validSecurityValues:
    ApiKeyAuth: "test-api-key-123"
```

CLI delta:

```bash
--setting validSecurityValues.ApiKeyAuth=test-api-key-123
```

Gradle DSL delta:

```kotlin
openApiTestGenerator {
    testGenerationSettings {
        validSecurityValues.put("ApiKeyAuth", "test-api-key-123")
    }
}
```

For OAuth2 and OpenID Connect scoped fixtures (`<scheme>[<scopes>]`), configure keys in YAML or Gradle (CLI `--setting` parses `[]` and `.` as structural operators). See [Distribution settings](../reference/distribution-settings.md#security) and [Model reference](../reference/model.md#authorizationscopes).

## Positive testing

Set `testGenerationSettings.includeValidCase` to `true` to add one baseline positive (`2xx`) `Test Valid Case` per operation. See [Positive testing](positive-testing.md).

## Related docs

- [Generators](generators.md)
- [CLI reference](../reference/cli.md)
- [Gradle plugin reference](../reference/gradle-plugin.md)
