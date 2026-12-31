---
description: Quick start for generating your first OpenAPI-derived test suites with the CLI or Gradle plugin, plus sample output.
---

# Quick start

Generate deterministic negative (`4xx`) tests and optional baseline positive (`2xx`) tests from OpenAPI 3.0, OpenAPI 3.1, or Swagger 2.0 specs.

## Choose your path

| Setup | Tool | Output | Next |
|---|---|---|---|
| Any project or language | CLI (`openapi-testgen`) | JSON/YAML suites or Java/Kotlin sources | [CLI quick start](#cli-quick-start) |
| Java or Kotlin Gradle build | Gradle plugin | Sources or resources wired into `./gradlew test` | [Gradle integration](gradle-integration.md) |
| Embedded JVM library | `TestGenerationRunner` | Programmatic reports and files | [Distribution-bundle](../modules/distribution-bundle.md#testgenerationrunner) |

Choose a `generator`:

- `template` emits runnable Java or Kotlin RestAssured test classes (or custom Mustache output).
- `test-suite-writer` emits JSON or YAML test suites for data-driven runners.

Prerequisites: Node.js 18+ for the npm CLI, or Java 21+ for the JVM CLI and Gradle plugin. Generation targets operations under `paths` (webhook-only specs exit `0` with zero suites).

## CLI quick start

Run without installing via `npx`, or install globally with `npm install -g @openapi-testgen/cli`:

```bash
# Generate JSON test suites
npx @openapi-testgen/cli \
  --spec-file openapi.yaml \
  --output-dir ./generated \
  --generator test-suite-writer \
  --generator-option outputFileName=test-suites.json \
  --setting 'validSecurityValues.ApiKeyAuth=test-api-key-123'
```

Generate runnable RestAssured Java tests instead:

```bash
npx @openapi-testgen/cli \
  --spec-file openapi.yaml \
  --output-dir ./generated-tests \
  --generator template \
  --generator-option templateSet=restassured-java \
  --generator-option templateVariables.package=com.example.generated \
  --generator-option templateVariables.baseUrl=http://localhost:8080 \
  --setting 'validSecurityValues.ApiKeyAuth=test-api-key-123'
```

- Keys in `validSecurityValues` match scheme names under `components.securitySchemes` (`ApiKeyAuth`), not header names (`X-API-Key`). Omitting them still generates cases using placeholder credentials (`<valid_..._placeholder>`), while OAuth2/OpenID scope-negative cases require configured scoped fixtures.
- Put repeated options in `--config-file openapi-testgen.yaml`; CLI flags override config values. Inside one flag, `--setting` separates entries with `;`, while `--generator-option` and `--parser-setting` use `,`. See [CLI reference](../reference/cli.md).

## What the output looks like

`test-suite-writer` writes a map of operation names to test suites:

```json
{
  "getUser": {
    "path": "/users/{userId}",
    "method": "GET",
    "operationName": "getUser",
    "testCases": [
      {
        "name": "Invalid Path userId parameter: Invalid Pattern",
        "method": "GET",
        "path": "/users/{userId}",
        "pathParams": { "userId": "A" },
        "headers": [{ "key": "X-API-Key", "value": "test-api-key-123" }],
        "expectedStatusCode": 400
      },
      {
        "name": "No security values provided",
        "method": "GET",
        "path": "/users/{userId}",
        "headers": [],
        "expectedStatusCode": 401
      }
    ]
  }
}
```

`template` writes one Java or Kotlin class per operation using `restassured-java` or `restassured-kotlin`. Set `templateVariables.baseUrl` (defaults to an empty string if omitted) so tests target your API host. Built-in templates assert the HTTP status code only by default and emit `expectedBody` as a comment; set `testGenerationSettings.responseAssertion` to `EXACT` to assert JSON response bodies.

## Gradle quick start

Apply `art.galushko.openapi-test-generator`, configure `openApiTestGenerator { ... }`, and run `./gradlew generateOpenApiTests`. See [Gradle integration](gradle-integration.md) for the complete minimal setup and automatic source-set wiring.

## Related docs

- [Installation](installation.md)
- [End-to-end workflow](end-to-end-workflow.md)
- [Configuration](../how-to/configuration.md)
