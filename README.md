<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/assets/wordmark-dark.svg">
    <img src="docs/assets/wordmark.svg" alt="openapi-testgen" width="380">
  </picture>
</p>

# OpenAPI Test Generator

[![CI](https://github.com/GalushkoArt/openapi-testgen-monorepo/actions/workflows/ci.yml/badge.svg)](https://github.com/GalushkoArt/openapi-testgen-monorepo/actions/workflows/ci.yml)
[![codecov](https://codecov.io/gh/GalushkoArt/openapi-testgen-monorepo/branch/main/graph/badge.svg)](https://codecov.io/gh/GalushkoArt/openapi-testgen-monorepo)
[![License: MIT](https://img.shields.io/badge/License-MIT-blue.svg)](LICENSE)
[![Maven Central](https://img.shields.io/maven-central/v/art.galushko.openapi.testgen/core)](https://central.sonatype.com/artifact/art.galushko.openapi.testgen/core)
[![Gradle Plugin Portal](https://img.shields.io/gradle-plugin-portal/v/art.galushko.openapi-test-generator)](https://plugins.gradle.org/plugin/art.galushko.openapi-test-generator)
[![npm](https://img.shields.io/npm/v/@openapi-testgen/cli)](https://www.npmjs.com/package/@openapi-testgen/cli)

Generate deterministic negative (`4xx`) and optional baseline positive (`2xx`) API tests from OpenAPI 3.0, OpenAPI 3.1, and Swagger 2.0 specs. Tests verify API contract enforcement (parameter validation, request-body constraints, and security rules), not business logic.

**[Documentation](https://docs.galushko.art/openapi-test-generator/)** |
**[Quick start](https://docs.galushko.art/openapi-test-generator/getting-started/)** |
**[API reference](https://docs.galushko.art/openapi-test-generator/api/)**

## What it generates

- Parameter validation cases for missing required values, wrong types, bounds, formats, enums, and regex patterns.
- Request-body validation cases for missing bodies, missing required properties, nulls, additional properties, and nested schemas.
- Authentication cases for missing credentials, invalid credentials, and configured OAuth2/OpenID scope fixtures.
- Optional baseline positive (`2xx`) `Test Valid Case` per operation via `includeValidCase: true`.
- Deterministic output across runs (targets `paths` operations; `webhooks` are parsed and skipped).

## Example

Given `openapi.yaml`:

```yaml
openapi: 3.0.3
info: { title: Demo, version: 1.0.0 }
paths:
  /users:
    get:
      operationId: listUsers
      parameters:
        - name: page
          in: query
          schema: { type: integer, minimum: 1 }
      responses:
        "200": { description: OK }
```

Run:

```bash
openapi-testgen \
  --spec-file openapi.yaml \
  --output-dir ./generated \
  --generator test-suite-writer \
  --generator-option outputFileName=test-suites.json
```

`generated/test-suites.json` (excerpt):

```json
{
  "listUsers": {
    "path": "/users",
    "method": "GET",
    "operationName": "listUsers",
    "testCases": [
      {
        "name": "Invalid Query page parameter: Integer Breaking",
        "method": "GET",
        "path": "/users",
        "queryParams": { "page": 1.5 },
        "headers": [],
        "expectedStatusCode": 400
      },
      {
        "name": "Invalid Query page parameter: Invalid Type",
        "method": "GET",
        "path": "/users",
        "queryParams": { "page": "abc" },
        "headers": [],
        "expectedStatusCode": 400
      },
      {
        "name": "Invalid Query page parameter: Out Of Minimum Boundary Number",
        "method": "GET",
        "path": "/users",
        "queryParams": { "page": 0 },
        "headers": [],
        "expectedStatusCode": 400
      }
    ]
  }
}
```

## Installation

Gradle plugin ([Plugin Portal](https://plugins.gradle.org/plugin/art.galushko.openapi-test-generator)):

```kotlin
plugins {
    id("art.galushko.openapi-test-generator") version "<version>"
}
```

CLI via npm (uses native binaries where available, falls back to bundled JAR requiring Java 21+):

```bash
npm install -g @openapi-testgen/cli
openapi-testgen --help
```

Native and JVM ZIP archives are on [GitHub Releases](https://github.com/GalushkoArt/openapi-testgen-monorepo/releases). See [Installation](https://docs.galushko.art/openapi-test-generator/getting-started/installation/#version-placeholders) for platform notes and versions.

## Quick start

Gradle (`./gradlew generateOpenApiTests`):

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

CLI (RestAssured Java tests or YAML config):

```bash
openapi-testgen \
  --spec-file openapi.yaml \
  --output-dir ./generated-tests \
  --generator template \
  --generator-option templateSet=restassured-java \
  --generator-option templateVariables.package=com.example.generated \
  --generator-option templateVariables.baseUrl=http://localhost:8080

# Or load shared settings from YAML
openapi-testgen --config-file openapi-testgen.yaml
```

Built-in generators:

| Generator | Output | Best for |
|---|---|---|
| `template` | Java, Kotlin, or custom Mustache classes (`restassured-java`, `restassured-kotlin`, Spring Boot 3 and 4, JUnit 5 and 6) | Running tests directly in your build |
| `test-suite-writer` | JSON or YAML test suites | Data-driven and custom test runners |

## Samples

- [Java + Spring Boot 3 + RestAssured](samples/java-spring-rest-assured/README.md)
- [Kotlin + Spring Boot 3 + RestAssured + custom templates](samples/kotlin-spring-rest-assured/README.md)
- [Java + Spring Boot 4 + JUnit 6 + Jackson 3 + RestAssured 7](samples/java-spring-boot-4-rest-assured/README.md)
- [Kotlin + Spring Boot 4 + JUnit 6 + Jackson 3 + RestAssured 7](samples/kotlin-spring-boot-4-rest-assured/README.md)
- [Java + Spring Boot 3 + File Writer](samples/java-spring-file-writer/README.md)

## Documentation

- [Quick start](https://docs.galushko.art/openapi-test-generator/getting-started/)
- [Configuration](https://docs.galushko.art/openapi-test-generator/how-to/configuration/)
- [Distribution settings](https://docs.galushko.art/openapi-test-generator/reference/distribution-settings/)
- [Generators](https://docs.galushko.art/openapi-test-generator/how-to/generators/)
- [Architecture](https://docs.galushko.art/openapi-test-generator/concepts/architecture/) and [Modules](https://docs.galushko.art/openapi-test-generator/modules/)
- [SPI reference](https://docs.galushko.art/openapi-test-generator/reference/spi/)

## Building from source

Requires Java 21 (Kotlin 2.4.x is managed by the Gradle wrapper):

```bash
./gradlew check               # Lint, tests, binary compatibility, and samples
./gradlew :cli:installDist    # JVM CLI distribution
./gradlew :cli:nativeCompile  # GraalVM native binary
```

See [CONTRIBUTING.md](CONTRIBUTING.md) and [Development setup](https://docs.galushko.art/openapi-test-generator/contributing/development-setup/) to contribute.

## License

MIT License. See [LICENSE](LICENSE). Built with [swagger-parser](https://github.com/swagger-api/swagger-parser) and [Mustache.java](https://github.com/spullara/mustache.java).
