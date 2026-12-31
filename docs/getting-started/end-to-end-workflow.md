---
description: Step-by-step tutorial creating an OpenAPI spec, generating and inspecting JSON suites, generating executable RestAssured tests via Gradle, and running them in CI.
---

# End-to-end workflow

Generate JSON suites for three operations, then run the generated Java tests in Gradle.

Prerequisites: Java 21, Node.js 18+ (`npx`), `jq`, and Gradle 8.5+ (or a project wrapper).

## 1. Create an OpenAPI spec

Create `src/test/resources/openapi.yaml`:

```yaml
openapi: 3.0.3
info:
  title: Demo API
  version: 1.0.0
servers:
  - url: http://localhost:8080
security:
  - ApiKeyAuth: []

paths:
  /users:
    get:
      operationId: listUsers
      parameters:
        - name: page
          in: query
          required: true
          schema: { type: integer, minimum: 1 }
        - name: limit
          in: query
          required: false
          schema: { type: integer, minimum: 1, maximum: 100 }
      responses:
        "200":
          description: OK
          content:
            application/json:
              schema:
                type: array
                items: { $ref: '#/components/schemas/User' }
        "400": { $ref: '#/components/responses/BadRequest' }
        "401": { $ref: '#/components/responses/Unauthorized' }

  /users/{userId}:
    get:
      operationId: getUser
      parameters:
        - name: userId
          in: path
          required: true
          schema: { type: string, format: uuid }
      responses:
        "200":
          description: OK
          content:
            application/json:
              schema: { $ref: '#/components/schemas/User' }
        "400": { $ref: '#/components/responses/BadRequest' }
        "401": { $ref: '#/components/responses/Unauthorized' }

  /orders:
    post:
      operationId: createOrder
      parameters:
        - name: X-Request-ID
          in: header
          required: true
          schema: { type: string, format: uuid }
      requestBody:
        required: true
        content:
          application/json:
            schema: { $ref: '#/components/schemas/NewOrder' }
      responses:
        "201":
          description: Created
          content:
            application/json:
              schema: { $ref: '#/components/schemas/Order' }
        "400": { $ref: '#/components/responses/BadRequest' }
        "401": { $ref: '#/components/responses/Unauthorized' }

components:
  securitySchemes:
    ApiKeyAuth: { type: apiKey, in: header, name: X-API-Key }
  responses:
    BadRequest:
      description: Bad request
      content:
        application/json:
          schema: { $ref: '#/components/schemas/Error' }
          example: { code: bad_request, message: Invalid input }
    Unauthorized:
      description: Unauthorized
      content:
        application/json:
          schema: { $ref: '#/components/schemas/Error' }
          example: { code: unauthorized, message: API key required }
  schemas:
    User:
      type: object
      required: [id, name]
      additionalProperties: false
      properties:
        id: { type: string, format: uuid }
        name: { type: string, minLength: 1, maxLength: 100 }
    OrderItem:
      type: object
      required: [sku, quantity, price]
      additionalProperties: false
      properties:
        sku: { type: string, minLength: 1, maxLength: 64 }
        quantity: { type: integer, minimum: 1 }
        price: { type: number, minimum: 0 }
    NewOrder:
      type: object
      required: [userId, items]
      additionalProperties: false
      properties:
        userId: { type: string, format: uuid }
        items:
          type: array
          minItems: 1
          items: { $ref: '#/components/schemas/OrderItem' }
    Order:
      type: object
      required: [id, userId, items]
      additionalProperties: false
      properties:
        id: { type: string, format: uuid }
        userId: { type: string, format: uuid }
        items:
          type: array
          items: { $ref: '#/components/schemas/OrderItem' }
    Error:
      type: object
      required: [code, message]
      additionalProperties: false
      properties:
        code: { type: string }
        message: { type: string }
```

## 2. Generate and inspect JSON suites

```bash
npx @openapi-testgen/cli \
  --spec-file ./src/test/resources/openapi.yaml \
  --output-dir ./generated \
  --generator test-suite-writer \
  --generator-option format=json \
  --generator-option outputFileName=test-suites.json \
  --setting 'validSecurityValues.ApiKeyAuth=test-api-key-123'
```

Inspect the output, a map of operation names to test suites, with `jq`:

```bash
# Operation keys
jq -r 'keys[]' generated/test-suites.json

# Total test cases
jq '[.[].testCases[]] | length' generated/test-suites.json

# Counts by category
jq '[.[].testCases[] | select(.name | startswith("Invalid Path"))] | length' generated/test-suites.json
jq '[.[].testCases[] | select(.name | (contains("Missed Required Query") or startswith("Invalid Query")))] | length' generated/test-suites.json
jq '[.[].testCases[] | select(.name | (contains("Missed Required Header") or startswith("Invalid Header")))] | length' generated/test-suites.json
jq '[.[].testCases[] | select(.name == "Required Request Body is missing" or (.name | startswith("Incorrect Request Body")))] | length' generated/test-suites.json
jq '[.[].testCases[] | select(.rule | contains(".rules.auth."))] | length' generated/test-suites.json
```

Exact case counts depend on schema constraints and enabled modules, so assert category presence rather than fixed totals.

## 3. Wire RestAssured test generation in Gradle

Add the plugin and test dependencies in `build.gradle.kts` (see [Version placeholders](installation.md#version-placeholders)):

```kotlin
plugins {
    id("java")
    id("art.galushko.openapi-test-generator") version "<version>"
}

repositories {
    mavenCentral()
}

java {
    toolchain { languageVersion = JavaLanguageVersion.of(21) }
}

dependencies {
    testImplementation("io.rest-assured:rest-assured:5.5.7")
    testImplementation("org.junit.jupiter:junit-jupiter:5.14.4")
    testImplementation("com.fasterxml.jackson.core:jackson-databind:2.23.1")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.test {
    useJUnitPlatform()
}

openApiTestGenerator {
    specFile.set("src/test/resources/openapi.yaml")
    outputDir.set(layout.buildDirectory.dir("generated/openapi-tests"))
    generator.set("template")
    generatorOptions.putAll(
        mapOf(
            "templateSet" to "restassured-java",
            "templateVariables" to mapOf(
                "package" to "com.example.generated.tests",
                "baseUrl" to (System.getenv("API_BASE_URL") ?: "http://localhost:8080"),
            ),
        )
    )
    testGenerationSettings {
        validSecurityValues.put("ApiKeyAuth", System.getenv("API_TEST_KEY") ?: "test-api-key-123")
    }
}
```

## 4. Run locally and in CI

```bash
./gradlew generateOpenApiTests
./gradlew test
```

!!! warning "Generated tests call a real API"
    Start your API locally or set `API_BASE_URL` and `API_TEST_KEY` before running `./gradlew test`.

In CI, set `API_BASE_URL` and `API_TEST_KEY` and run `./gradlew test`. To narrow generation to one operation in Gradle, add `includeOperations.put("/users/{userId}", listOf("GET"))` inside `testGenerationSettings` and run `./gradlew clean test` so previously generated classes do not stay on disk. For filtered CLI `test-suite-writer` runs, pass `--setting 'includeOperations./users/{userId}[]=GET'` to the Step 2 command with a fresh output directory (default `MERGE` keeps existing suites).

## Related docs

- [CI/CD integration](../how-to/ci-cd.md)
- [Configuration](../how-to/configuration.md#include-operations)
- [Generators](../how-to/generators.md#custom-mustache-templates)
