---
description: Configure the built-in template and test-suite-writer generators, write custom Mustache templates, and integrate with RestAssured and Spring Boot 3 or 4.
---

# Generators

Select the output backend with `generator`:

- `template` renders Java, Kotlin, or custom source files from Mustache templates.
- `test-suite-writer` writes JSON or YAML test suites for data-driven runners.

## Template generator

Set `generator` to `template` to emit compilable test classes from Mustache templates. Built-in sets (`restassured-java`, `restassured-kotlin`) target RestAssured with JUnit Jupiter (JUnit 5 and JUnit 6) and support Spring Boot 3 (Jackson 2) and Spring Boot 4 (Jackson 3).

### Template generator options

Configure options under `generatorOptions` (YAML/Gradle) or `--generator-option` (CLI). Unknown keys fail generation; `templateVariables` stays free-form.

| Option | Type | Default | Description |
|---|---|---|---|
| `templateSet` | String | `restassured-java` | Built-in template set (`restassured-java`, `restassured-kotlin`). |
| `classTemplatePath` | String | `templates/{{templateSet}}/class.mustache` | Class template path; supports `{{templateSet}}`. |
| `customTemplateDir` | String | `null` | Filesystem directory for custom Mustache templates. |
| `templateVariables` | Map | `{}` | Variables exposed to templates as `customVariables.*`. |
| `templateVariables.package` | String | unset | Package declaration for generated classes. |
| `templateVariables.baseUrl` | String | `""` | Assigned to `RestAssured.baseURI`; set it so generated tests target your host. |
| `templateVariables.springBootTest` | Boolean | `false` | Emits `@SpringBootTest` and `@Autowired` JSON mapper (defaults to `true` when `springBootVersion` is set). |
| `templateVariables.springBootVersion` | Number / String | `null` | `3` or `4` (or full version such as `"4.2.1"`). `4` selects Jackson 3 by default. |
| `templateVariables.jacksonVersion` | Number / String | `null` | `2` or `3`. Overrides the Jackson line (`ObjectMapper` vs `JsonMapper`). |
| `templateVariables.classSuffix` | String | `Test` | Suffix appended to sanitized class names. |
| `templateVariables.methodPrefix` | String | `""` | Prefix prepended to sanitized method names. |
| `templateVariables.methodSuffix` | String | `""` | Suffix appended to sanitized method names. |
| `outputFileExtension` | String | inferred | Usually `java` or `kt`; required when template set name includes neither. |
| `outputFileNamePattern` | String | `{{className}}.{{outputFileExtension}}` | File name pattern supporting `{{className}}` and `{{outputFileExtension}}`. Without `{{className}}` it fits a single operation only. |
| `writeMode` | String | `OVERWRITE` | `OVERWRITE` or `SKIP_IF_EXISTS`. Neither removes stale files from removed or filtered operations (run `./gradlew clean` or use a fresh directory). |
| `fileHeaderComment` | String | `null` | Optional file header comment exposed to templates. |

Built-in rendering behavior:

- Tests assert the HTTP status code only by default and emit `expectedBody` as a comment. Set `testGenerationSettings.responseAssertion` to `EXACT` to emit `assertExpectedJsonBody(...)` for JSON bodies.
- Headers, path parameters, query parameters, and cookies (`requestSpec.cookie(...)`) are all rendered. `Content-Type` comes from `requestBodyMediaType` (defaulting to `application/json` for `POST`, `PUT`, `PATCH`), and `Accept` comes from `responseBodyMediaType`.
- Built-in templates handle JSON-like payloads automatically and pass scalar non-JSON bodies through as raw literals. Structured non-JSON request bodies emit `@Disabled("...")` with a reason and log disabled counts per class.
- Class names derive from `operationName` (or HTTP method and path), sanitize non-alphanumeric separators, guard imported type collisions, and fail generation before writing any file when two operations lead to the same output file (`Output file collision: ...`). Method names are deduplicated per class.

Example output excerpt (`samples/java-spring-rest-assured/.../CreateOrderTest.java`):

```java
@Test
@DisplayName("Incorrect Request Body: Missed Required Object Properties items")
public void incorrectRequestBodyMissedRequiredObjectPropertiesItems() {
    RequestSpecification requestSpec = RestAssured.given();
    requestSpec.header("X-API-Key", "test-api-key-123");
    requestSpec.header("Content-Type", "application/json");
    requestSpec.header("Accept", "application/json");
    String requestBody = "{\"userId\":\"a\"}";
    requestSpec.body(requestBody);

    Response response = requestSpec.post("/orders");
    response.then().statusCode(400);
}
```

### RestAssured integration

<a id="templatevariables"></a>

Built-in RestAssured sets (`restassured-java`, `restassured-kotlin`) assign `templateVariables.baseUrl` to `RestAssured.baseURI` (empty string if omitted). Set `package` and `baseUrl` for runnable tests:

```kotlin
openApiTestGenerator {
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

### Spring Boot integration

- **Spring Boot 3 (Jackson 2).** Set `springBootTest` to `true` (or `springBootVersion` to `3`). Templates emit `@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.DEFINED_PORT)` and inject `com.fasterxml.jackson.databind.ObjectMapper`.
- **Spring Boot 4 (Jackson 3).** Set `springBootVersion` to `4` (or `"4.2.1"`). Templates imply `@SpringBootTest` (unless `springBootTest` is explicitly `false`) and emit `tools.jackson.databind.json.JsonMapper`, `tools.jackson.core.JacksonException`, and `asString()`.
- **Jackson override.** Set `jacksonVersion` to `3` for non-Spring Jackson 3 tests, or combine `springBootVersion: 4` with `jacksonVersion: 2` when using `spring-boot-jackson2`.

See the [Spring Boot 3 Java](../samples/java-spring-rest-assured.md), [Spring Boot 3 Kotlin](../samples/kotlin-spring-rest-assured.md), [Spring Boot 4 Java](../samples/java-spring-boot-4-rest-assured.md), and [Spring Boot 4 Kotlin](../samples/kotlin-spring-boot-4-rest-assured.md) samples.

## Custom Mustache templates

Point `customTemplateDir` at a directory containing `class.mustache` and optional partials (for example `method.mustache`, included via `{{> method}}`) to target another framework, assertion style, or language.

```yaml
generator: template
generatorOptions:
  customTemplateDir: "./templates"
  classTemplatePath: "class.mustache"
  outputFileExtension: "kt"
  templateVariables:
    package: "com.example.generated"
    baseUrl: "http://localhost:8080/v1"
    springBootTest: true
```

### Available template variables

Class-level context:

| Variable | Type | Description |
|---|---|---|
| `className` | String | Sanitized class name (such as `ListUsersTest`). |
| `operationName`, `escapedOperationName` | String | Raw and string-literal-escaped operation name. |
| `operationPath` | String | Endpoint path. |
| `escapedBaseUrl` | String | Escaped `customVariables.baseUrl` (`""` if unset). |
| `methods` | Array | Method-level contexts for the suite. |
| `customVariables` | Map | Map from `templateVariables`. |
| `springBootTest`, `useJackson3` | Boolean | Resolved Spring Boot and Jackson 3 flags. |
| `fileHeaderComment` | String | Optional header comment. |
| `escapeString` | Lambda | Escapes text for Java and Kotlin string literals. |

Method-level context (`methods` items):

| Variable | Type | Description |
|---|---|---|
| `methodName` | String | Unique, sanitized Java/Kotlin method name. |
| `testCaseName`, `escapedTestCaseName` | String | Raw and escaped test case name. |
| `description` | String | Test case description. |
| `httpMethod`, `httpMethodUpper`, `escapedHttpMethodUpper` | String | Lowercase, uppercase, and escaped HTTP method. |
| `useRequestMethod` | Boolean | `true` for methods without a RestAssured shortcut (such as `TRACE`). |
| `path`, `escapedPath` | String | Raw and escaped request path with placeholders. |
| `expectedStatusCode` | Integer | Expected HTTP status code. |
| `headers`, `pathParams`, `queryParams`, `cookies` | Array | Items with `{key, escapedKey, value, escapedValue}`. |
| `requestBody`, `expectedResponseBody` | Object | Nullable body contexts (fields below). `expectedResponseBody` is set only under `responseAssertion: EXACT`; under `STATUS` the example is a comment in `notes`. |
| `requestBodyMediaType`, `escapedRequestBodyMediaType` | String | Selected request media type (nullable). |
| `responseBodyMediaType`, `escapedResponseBodyMediaType` | String | Selected response media type (nullable). |
| `assertJsonResponseBody` | Boolean | `true` when JSON body comparison should run. |
| `requestBodyTodoComment`, `responseAssertionTodoComment` | String | Manual-completion comments for unsupported non-JSON payloads. |
| `notes` | Array | High-level TODO comments emitted by built-in templates. |
| `needToComplete` | Boolean | `true` on baseline positive cases. |
| `shouldHaveBody` | Boolean | `true` for `POST`, `PUT`, and `PATCH`. |
| `disabledReason` | String | Escaped `@Disabled` reason for unsupported structured request bodies (nullable). |
| `customVariables` | Map | Map from `templateVariables`. |

Body context (`requestBody` and `expectedResponseBody`):

| Variable | Type | Description |
|---|---|---|
| `rawBody`, `escapedRawBody` | String | Raw and escaped body text. |
| `isChunked` | Boolean | `true` when `rawBody` exceeds 16,384 UTF-16 code units (for Java `StringBuilder` chunking). |
| `escapedRawBodyChunks` | Array | Escaped body chunks (at most 16,384 UTF-16 code units before escaping). |
| `body` | Object | Parsed body object for structured access. |

### Example custom method partial

Excerpt modeled on `samples/kotlin-spring-rest-assured/templates/method.mustache` (uses `methodName` for valid JVM identifiers, triple braces for pre-escaped strings, and generic `request(...)` so `TRACE` and custom methods compile):

```mustache
    @Test
    @DisplayName("{{{escapedTestCaseName}}}")
    fun {{methodName}}() {
        val requestSpec = RestAssured.given()
{{#headers}}
        requestSpec.header("{{{escapedKey}}}", "{{{escapedValue}}}")
{{/headers}}
{{#cookies}}
        requestSpec.cookie("{{{escapedKey}}}", "{{{escapedValue}}}")
{{/cookies}}
{{#pathParams}}
        requestSpec.pathParam("{{{escapedKey}}}", "{{{escapedValue}}}")
{{/pathParams}}
{{#queryParams}}
        requestSpec.queryParam("{{{escapedKey}}}", "{{{escapedValue}}}")
{{/queryParams}}
{{#requestBodyMediaType}}
        requestSpec.header("Content-Type", "{{{escapedRequestBodyMediaType}}}")
{{/requestBodyMediaType}}
{{#requestBody}}
        requestSpec.body("{{{requestBody.escapedRawBody}}}")
{{/requestBody}}

        val response = requestSpec.request("{{{escapedHttpMethodUpper}}}", "{{{escapedPath}}}")
        response.then().statusCode({{expectedStatusCode}})
    }
```

Always use triple braces (`{{{...}}}`) for every `escaped*` field so Mustache does not HTML-escape quotes or operators. Start from a built-in template under `generator-template/src/main/resources/templates/` for full JSON assertion and `@Disabled` support.

## Test-suite-writer generator

Set `generator` to `test-suite-writer` to write JSON or YAML test suites. `TestSuiteWriter` is stateful and not thread-safe; create a fresh instance per run when embedding.

`SINGLE_FILE` output is a map of operation names to `TestSuite` objects; every `MULTIPLE_FILES` file holds one `TestSuite`. See [Test suite files](../reference/model.md#test-suite-files) for the schema and its compatibility rules.

### Options

Unknown keys, invalid enum values (`outputMode`, `format`, `writeMode`), and values other than `true` and `false` for the Boolean options fail generation. In a YAML config, unquoted `yes`, `no`, `on`, and `off` are Booleans too, and an empty value selects the default.

| Option | Type | Default | Description |
|---|---|---|---|
| `outputMode` | String | `SINGLE_FILE` | `SINGLE_FILE` writes one file; `MULTIPLE_FILES` writes one per suite. |
| `outputFileName` | String | required in `SINGLE_FILE` | File name written under `outputDir`. |
| `format` | String | `JSON` | `JSON` or `YAML`. |
| `indent` | String | 4 spaces | Indentation of JSON output; spaces and tabs only. |
| `writeMode` | String | `MERGE` | `MERGE` updates existing suites; `OVERWRITE` starts fresh. |
| `preventOverwriteSuites` | Boolean | `false` | In `MERGE` mode, keeps existing suites unchanged. |
| `preventOverwriteCases` | Boolean | `true` | In `MERGE` mode, keeps existing cases and appends new ones. |
| `protectedTestCaseFields` | List / String | `[]` | Fields kept when `preventOverwriteCases=false`. Use list syntax on CLI (`--generator-option 'protectedTestCaseFields[]=expectedBody'`). |
| `fileNamePrefix` | String | `""` | Prefix for filenames in `MULTIPLE_FILES` mode; may contain folders (`suites/v1-`). |

Output locations:

- `SINGLE_FILE`: `{outputDir}/{outputFileName}` (written once at batch end).
- `MULTIPLE_FILES`: `{outputDir}/{fileNamePrefix}{operationName}.{json|yaml}` (written in parallel).

### Merge semantics

- `OVERWRITE` ignores existing files and writes fresh ones. In `MULTIPLE_FILES` mode, `OVERWRITE` does not delete stale files from removed operations; write to a fresh directory when pruning old suites.
- `MERGE` loads existing files, including files written by earlier releases and YAML files larger than 3 MiB, and merges suites by `operationName` and cases by `name`. In `MULTIPLE_FILES` mode a suite stays in the file that already holds it, even if you renamed that file.
- An operation that gets another path or method under the same name, or a new operation that takes over a name, meets the suite of the former operation. Its kept cases still call the former path, and a warning names the suite. Delete that suite before regenerating to get only cases for the current operation.
- `preventOverwriteSuites=true` leaves existing suites untouched. Otherwise suite metadata updates and cases merge.
- `preventOverwriteCases=true` (default) keeps existing cases and their `expectedBodyKind` unchanged, appending only new case names. When upgrading to 0.13.0 or toggling `responseAssertion`, run against a fresh output directory (or back up and reconcile manual edits) so obsolete cases and stale `expectedBodyKind` flags do not persist. Set `preventOverwriteCases=false` to overwrite matching cases while keeping fields listed in `protectedTestCaseFields`.
- On the CLI, `--generator-option` splits on commas, so pass repeatable `[]` flags (`--generator-option 'protectedTestCaseFields[]=expectedStatusCode' --generator-option 'protectedTestCaseFields[]=expectedBody'`) instead of a comma-separated string.
- `MERGE` aborts without modifying existing files when it cannot keep everything it read:
    - A file is corrupt or unreadable, repeats a key, has a quoted or fractional status code, or contains a field or an enum value that this release does not know, because rewriting the file would change or drop it. Correct the value, or run the release that added the field.
    - A YAML file uses aliases (`*name`). Replace them with the values they refer to.
    - A file matching the configured extension and `fileNamePrefix` in `MULTIPLE_FILES` mode is not a single test suite, for example a `SINGLE_FILE` map left after a mode switch. Use a dedicated `outputDir` or a non-empty `fileNamePrefix` if other JSON or YAML files live in the directory.
    - Two files hold the same `operationName`, or the file name of a new suite is taken by a file that holds another suite.
- All file writes use temp files with atomic replacement.

Valid `protectedTestCaseFields` names: `name`, `method`, `path`, `queryParams`, `pathParams`, `headers`, `cookie`, `securityValues`, `body`, `requestBodyMediaType`, `expectedBody`, `responseBodyMediaType`, `needToComplete`, `expectedStatusCode`, `rule`, `expectedBodyKind`.

Your runner must serialize structured `queryParams` values according to each OpenAPI parameter's `style` and `explode` settings, and compare `expectedBody` only when `expectedBodyKind == ASSERTION`.

## Related docs

- [Extending the generator](extending.md#custom-generators)
- [Model reference](../reference/model.md)
- [Java Spring file writer sample](../samples/java-spring-file-writer.md)
