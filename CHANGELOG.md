---
description: Release history of OpenAPI Test Generator covering breaking changes, new features, behavioral changes, bug fixes, and consumer dependency updates.
---

# Changelog

All notable changes to this project are documented in this file. The format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and this project uses [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## 0.13.0

Generated tests assert HTTP status codes only by default. This release also adds Spring Boot 4 and Jackson 3 template support, strict configuration validation, and temporal/binary example normalization.

### Breaking changes

- **Generated tests assert HTTP status codes only by default.** Built-in RestAssured templates render `expectedBody` as a comment instead of comparing JSON bodies. Set `testGenerationSettings.responseAssertion` to `EXACT` (`responseAssertion.set(ResponseAssertion.EXACT)` in Gradle) to restore exact body assertions. `TestCase` adds `expectedBodyKind` (`EXAMPLE` by default, `ASSERTION` under `EXACT`). Custom Mustache templates receive `expectedResponseBody` only under `EXACT`; under `STATUS` the example arrives as a comment in `notes`.
- **`alwaysWriteTests` no longer turns errored runs into successes.** Artifacts are still written when enabled, but the CLI exits with code `1` and the Gradle task fails while errors exist. Programmatic callers can inspect `TestGenerationResult.Failure.testsWritten`.
- **Configuration blocks reject unknown keys and invalid enum values.** Unknown keys now fail generation in the YAML config root, `testGenerationSettings` (after module extractors claim their keys), `exampleValues`, `parserSettings`, and built-in `generatorOptions` (`templateVariables` stays free-form except for the validated `springBootVersion`, `jacksonVersion`, and `springBootTest`). Invalid `writeMode`, `outputMode`, or `format` values and duplicate module settings keys also fail fast, and `preventOverwriteSuites` and `preventOverwriteCases` accept only Booleans (the string `yes` used to select the default silently). Built-in `generatorOptions` that expect a string reject other values (`Invalid 'templateSet' option: '1'. Expected string.`); Gradle accepts Groovy strings such as `"${name}.java"`, also inside `testGenerationSettings` maps such as `includeOperations`. The writer's `indent` accepts only spaces and tabs, because `indent=2` wrote invalid JSON, and `protectedTestCaseFields` rejects non-string entries instead of ignoring them. Unknown keys in `patternGeneration` and `overrideBasicTestData` continue to log warnings.
- **Request-body and colliding case names changed.** Operations with multiple supported request-body media types now include the media type in case names (`Incorrect Request Body (application/xml): ...`). Duplicate requests are removed per operation on full request plus expectation identity, and remaining display-name collisions get `#2` suffixes. Update exact-match `ignoreTestCases` entries and review name-keyed `MERGE` suites.
- **JVM binary compatibility changed for library consumers.** Data-class constructors and `copy` signatures changed (with new `componentN` accessors added) on `TestCase` (`model`), `TestGenerationSettings` (`core`), `ExampleValueSettings` and `SchemaExampleValueGeneratorOptions` (`example-value`), and `TestGenerationResult.Failure` (`distribution-bundle`). `ValidCaseBuilder` (`core`) has a new optional last constructor parameter, `schemaMerger`, and `PlainStringValueProvider` (`example-value`) changed its default synthetic constructor. `getSubsetsOfValues` (`core`) rejects more than 16 elements, so an operation whose security requirement combines more than 16 schemes reports an error. Recompile pre-compiled JVM consumers against 0.13.0. Kotlin source callers using named arguments or the original five positional parameters of `SchemaExampleValueGeneratorOptions` remain source-compatible.

### Added

- **`expectedBodyKind` in `test-suite-writer` files.** The file shapes of 0.12.0 stay as they are. Cases whose `expectedBody` must be compared (`responseAssertion: EXACT`) carry `"expectedBodyKind": "ASSERTION"`; without the field the body is an example, so runners should stop comparing it. Default output has no new fields. With `EXACT`, strict readers pinned to the 0.12 `model` must upgrade it or ignore unknown fields. The file format has no version number and grows only by optional fields; see [Test suite files](https://docs.galushko.art/openapi-test-generator/reference/model/#test-suite-files). Default `MERGE` (`preventOverwriteCases=true`) keeps old cases, so upgrade into a fresh output directory, or back up and reconcile manual edits.
- **Spring Boot 4 and Jackson 3 template support.** Built-in `restassured-java` and `restassured-kotlin` templates accept `templateVariables.springBootVersion` (`3` or `4`) and `templateVariables.jacksonVersion` (`2` or `3`) to emit Jackson 3 (`tools.jackson.databind.json.JsonMapper`, `JacksonException`, `asString()`) while working on both JUnit 5 and JUnit 6. `springBootTest` now accepts explicit booleans (`true` or `false`). Added runnable Spring Boot 4 Java and Kotlin samples.
- **Cookie rendering in built-in templates.** `restassured-java` and `restassured-kotlin` now emit `requestSpec.cookie(...)` for cookie parameters and cookie auth schemes.
- **Disabled tests for unsupported structured request bodies.** Built-in templates emit `@Disabled("...")` with the reason when a structured non-JSON request body cannot be rendered faithfully, keep scalar non-JSON bodies enabled, and log disabled counts.
- **`responseAssertion` setting.** Added `testGenerationSettings.responseAssertion` (`STATUS` or `EXACT`) to YAML, CLI `--setting`, and the Gradle `testGenerationSettings { }` DSL.
- **`ExampleValueNormalizer` public API.** Added in `example-value` for deterministic, timezone-safe normalization of Swagger/Jackson temporal types, `UUID`, `URI`/`URL`, `ByteArray`, and `JsonNode` examples.
- **Payload bounds and public generator options.** `SchemaExampleValueGenerator.options` is now public. Added `includeReadOnly`, `maxStringLength` (`10000`), and `maxArrayItems` (`1000`) with `with*` methods on `SchemaExampleValueGeneratorOptions`, plus `exampleValues.maxStringLength` and `exampleValues.maxArrayItems` in configuration.
- **Schema and security helpers for library consumers.** Added `NumericConstraints` (created with `NumericConstraints.of(schema)`), `SchemaMerger.withoutUnionBranches`, and `SchemaTypeHelpers.isReadOnly`/`isWriteOnly` (`example-value`), plus `SecurityValueProvider.scopedKey` and `hasScopedCredential` (`core`).
- **JVM launcher options override.** Both the npm CLI wrapper and GitHub Release JVM launchers default to `-XX:+IgnoreUnrecognizedVMOptions -XX:TieredStopAtLevel=1` for faster startup and honor `OPENAPI_TESTGEN_JVM_OPTS`.

### Changed

- **Pattern generation migrated from `regexp-gen` to [`deregex`](https://github.com/GalushkoArt/deregex).** Generated valid and invalid pattern values now use deterministic shortlex order and support Unicode properties (`\p{...}`), word boundaries (`\b`/`\B`), top-level pinned lookarounds, inline flags, and lengths above `10000` UTF-16 code units. `Invalid Pattern` skips witnesses unsafe for HTTP headers, cookies (RFC 6265 `cookie-octet`), and full request paths. Among the possible invalid values it prefers one that headers, cookies, and paths all carry unchanged, so fewer parameters lose the case. An unanchored pattern with a wide repeat, such as `[a-z0-9][-.a-z0-9]{1,61}[a-z0-9]`, can exceed the work limit of the library; it then loses the `Invalid Pattern` case, and a warning names it. Unanchored patterns whose own match is shorter than `minLength` (`^https?://` with `minLength: 10`) are padded to a matching value instead of falling back to a string that does not match.
- **Multi-branch `oneOf` and `anyOf` constraints are skipped.** Constraints declared only inside multi-branch `oneOf` or `anyOf` log `Not generated: unsupported composition` instead of emitting false 4xx cases. Whole-schema and merged `allOf` constraints still mutate normally, and object cases keep the properties of a valid branch, so a missing branch property no longer hides the mutation.
- **Auth rules rebuild each requirement from a credential-free baseline.** `A AND B` keeps B valid while mutating A, cases still authorized by another OR alternative are dropped, and `security: [{}]` emits no auth cases. OAuth2/OpenID `validSecurityValues` entries are used in valid cases, and `Insufficient Scopes` / `Incorrect Scopes` emit only when matching scoped fixtures (`<scheme>[<scopes>]`, `<scheme>[]`, `<scheme>[some_invalid_scope]`) are configured.
- **Schema-derived requests omit `readOnly` properties.** `readOnly` properties are skipped in request examples (even when `required`) and by `Missed Required Object Properties`, `Null For Required Property`, and `Object Property` rules. Response examples keep them. `readOnly` and `writeOnly` count when declared on the property, behind its `$ref`, or by an `allOf` conjunct.
- **Numeric baselines and `MultipleOf Breaking` use feasible bounds.** `maximum`-only and fractional continuous number ranges work, infeasible constraints fail fast, and `MultipleOf Breaking` picks an in-bounds non-multiple, also from ranges narrower than half a step, or skips when none exists. `Out Of Minimum Boundary Number` and `Out Of Maximum Boundary Number` use the closest outside value that keeps the type and `multipleOf` (`3` for `minimum: 5` with `multipleOf: 3`).
- **Default invalid email is `invalid.email.example.com`.** Validators such as Hibernate Validator accept the old default `invalid.email@example`. Set `overrideBasicTestData.invalidEmailValue` to keep it.
- **Bounded payload generation.** String baselines start at `minLength` instead of `maxLength`. Baselines exceeding `exampleValues.maxStringLength` or `maxArrayItems` fail as unrepresentable; boundary cases above those limits skip and log instead of allocating oversized payloads. Explicit examples and `enum`, `const`, `uuid`, `email`, and date values are never cut to `maxStringLength`.
- **Operation-level error boundary for case budgets.** Exceeding `maxTestCasesPerOperation` records a structured `GenerationError` for that operation and continues remaining operations per `errorMode` instead of aborting the run.
- **Schema merging and rule fixes.** `SchemaMerger` preserves parent scalar keywords and `additionalProperties` schemas without Jackson serialization round-trips and enforces `CombinationBudget` before Cartesian products. `ArrayItemSchemaValidationRule` evaluates flattened item schemas, so arrays with composed items get more cases and use more of `maxSchemaCombinations`, and `Null For Required Property` treats `allOf` as nullable only when every conjunct that constrains the type is nullable. `uniqueItems` baselines step over generated values that repeat an explicit item example, and `Above Max Items Array` keeps the items of such arrays unique when the generator finds enough distinct values.
- **Valid examples satisfy more constraints.** Objects get optional properties until they reach `minProperties`. `const` wins over other keywords, and `example` or `const` written in an `allOf` conjunct is used. Required array query parameters send one item, because an empty array sends no parameter at all, unless the schema declares `maxItems: 0` or an empty value.
- **Option values and log levels.** `writeMode` of the `template` generator ignores case, as in `test-suite-writer`. A pattern that every string matches, such as `.*`, is logged by `Invalid Pattern` as INFO instead of ERROR.
- **Faster parsing, generation, and suite writing.** Reduced repeated spec parsing, response extraction, regex compilation, and suite I/O across CLI, Gradle, and core runs.

### Deprecated

- **Gradle task `logLevel` property.** Marked `@Deprecated` like the property of the extension: it has no effect inside Gradle. Use `--info` or `--debug` instead.

### Fixed

- **Temporal and `JsonNode` normalization (Issue #27).** Parsed temporal, `UUID`, `ByteArray`, and `JsonNode` examples normalize cleanly at the extraction boundary without Jackson serialization failures or epoch-millis corruption.
- **Query arrays, null-only schemas, and debug redaction.** `ArrayNode` query parameters render as repeated query parameters, null-only schemas are rejected, and `validSecurityValues` values are redacted in debug logs.
- **OpenAPI 3.1 types and bounds.** Composed properties without their own `type` (such as `anyOf: [{type: string}, {type: "null"}]`) use the types of their branches instead of becoming `{}`. Numeric `exclusiveMinimum` and `exclusiveMaximum` produce boundary cases, and `Null For Required Property` skips untyped properties and enums that list `null`.
- **Operations that share a name.** Operations with a repeated `operationId`, or one equal to the method and path of an unnamed operation, no longer overwrite each other's suite or test class. Each of them is named after its method and path instead (`get /users`, or `get /users #2` when that name is taken), whatever their order, and a warning names them. An empty `operationId` counts as missing; until now such an operation got no suite. Files written under the shared name are not migrated: save your edits before regenerating, and delete the old files afterwards.
- **Runs without test cases.** `testsWritten` of `TestGenerationResult.Success` and `Failure`, and the messages, no longer claim that artifacts were written when no operation produced test cases.
- **CLI `--log-level`.** The level now also applies to the generator's own logs, which always stayed at `INFO`.
- **OpenAPI 3.0 binary format provenance.** `format: byte` and `format: binary` string schemas preserve raw string values without double-Base64 encoding, including across composed schemas.
- **Generated Java and Kotlin escaping.** Built-in templates escape `$` (`\u0024`), string literals, `@Disabled` reasons, and multiline response comments (including JLS §3.3 backslash-`u` escapes). Java bodies and parameter values over 64 KB are chunked via `StringBuilder`.
- **Generated identifiers and custom HTTP methods.** Templates render `TRACE` and custom HTTP methods via `requestSpec.request(...)`, sanitize class and method identifiers and imported-type collisions, and fail before writing the first file when two operations lead to the same output file, also when `outputFileNamePattern` has no `{{className}}`.
- **`TestSuiteWriter` `MERGE` preservation.** Decimal values keep every digit, YAML files larger than 3 MiB merge without hitting SnakeYAML's 3 MiB limit, and in `MULTIPLE_FILES` mode a suite stays in the file that already holds it, even if that file was renamed. A `fileNamePrefix` with folders (`suites/`) finds its existing files instead of replacing them.
- **`TestSuiteWriter` `MERGE` validation.** `MERGE` no longer starts from scratch when it cannot read an existing file. It aborts without overwriting on corrupt files, unknown fields or enum values, duplicate keys, trailing tokens, YAML aliases, status codes that are not integers (including quoted ones such as `"202"`), and `null` suites or test cases. In `MULTIPLE_FILES` mode it also aborts on matching files that are not a single test suite, on a repeated `operationName`, and when the file of a new suite already holds another suite. A warning names a suite whose operation now has another method or path, because its kept cases still call the former one.
- **CLI fat JAR and GraalVM native parity.** Preserves merged `META-INF/services/**` registrations in `shadowJar` (Shadow 9.5+) and adds Swagger v1/v3 and Jackson native reflection metadata for identical JVM and native output.
- **Numeric and Gradle 8.x edge cases.** Fixed 64-bit integer range handling, `multipleOf` LCM merging, single-character string alphabets, deep shared-schema null checks, and Gradle `8.5` and `8.14.9` runtime compatibility.

### Dependencies

- Kotlin `2.3.21` to `2.4.21` (`apiVersion` and `languageVersion` remain `2.2` with `coreLibrariesVersion` pinned to `2.2.21` for Kotlin 2.2/2.3 and Gradle `8.5` to `9.9.4` consumer compatibility).
- Jackson `2.22.1` to `2.23.1` (`jackson-annotations` `2.23`, includes CVE-2026-150521 fix; stays on Jackson 2.x).
- `swagger-models` `2.2.52` to `2.2.56`; `swagger-parser` remains pinned at `2.1.42` (2.1.43+ breaks OAS 3.1 `$defs` + `$id`, swagger-parser#2331).
- `swagger-parser-v1` and `swagger-compat-spec-parser` `1.0.76` to `1.0.77`, and `io.swagger:swagger-core` to `1.6.17` (`core` declares `swagger-compat-spec-parser:1.0.77` and `swagger-core:1.6.17` as `runtimeOnly` so Gradle and Maven consumers receive the swagger-parser#2416 fix removing `java-json-tools`/`rhino` and Guava `33.8.0-android` fixing CVE-2026-102554).
- `org.cornutum.regexp:regexp-gen` `3.0.0` replaced with `art.galushko.deregex:deregex` `0.1.0`.
- SLF4J `2.0.20`, `commons-lang3` `3.22.0`, and Gradle wrapper `9.9.4` (consumer plugin compatibility tested on Gradle `8.5`, `8.14.9`, `9.6.1`, and `9.9.4`).

## 0.12.0

### Breaking changes

- **`OpenApiTestGeneratorTask.configFile` changed to `RegularFileProperty`.** It was previously `Property<String>`. The `openApiTestGenerator { configFile.set("...") }` extension DSL is unchanged; directly registered tasks must pass a file such as `layout.projectDirectory.file("config.yaml")`.
- **`SchemaExampleValueGeneratorOptions.REQUEST_DEFAULTS` and `RESPONSE_DEFAULTS` became `@JvmField` static fields.** Kotlin sources compile unchanged; Java callers using `Companion.getREQUEST_DEFAULTS()` must switch to static fields, and pre-compiled 0.11.0 binaries must recompile.

### Added

- **New schema validation rules.** Added `Null For Required Property` (skips nullable 3.0/3.1 properties including composed branches and `$ref`), `Unexpected Additional Property` (for `additionalProperties: false`), and `Wrong Int64 Format` (for `format: int64`). Added `overrideBasicTestData` keys `outOfInt64RangeValue` and `unexpectedAdditionalPropertyValue`.
- **Swagger 2.0 input support.** CLI, Gradle plugin, fat JAR, native binary, and `core` accept Swagger 2.0 YAML and JSON specs by normalizing them into the OpenAPI 3 model pipeline.
- **Java-friendly `example-value` API.** Added SAM-convertible `ResponseBodyGenerator` on `ResponseExampleExtractor`, `SchemaTypeHelpers.resolveSchemaRef`, `SchemaMerger.mergeWithSubSchemas(input, openAPI)`, `with*` methods on `SchemaExampleValueGeneratorOptions`, `ExampleValueSettings.defaults()`, and `@JvmOverloads` entry points.
- **Snapshot update mode and compatibility checks.** Added `UPDATE_SNAPSHOTS=true` for `core` and `cli` golden suites, `checkJacksonCompatibility`, root `publishAllToMavenLocal`, and the `scripts/compat-check.sh` consumer compatibility suite across Gradle 8.5, 8.14.5, and 9.6.1.
- **LLM documentation index.** Docs site now publishes `llms.txt` (`mkdocs-llmstxt`), and `context7.json` gained project metadata and agent usage rules.

### Changed

- **Atomic artifact writes.** `TemplateArtifactGenerator` and `TestSuiteWriter` write via temp files and atomic moves (`AtomicFileWriter`); write failures now fail the run instead of being swallowed.
- **Gradle configuration cache and up-to-date tracking.** Plugin task wiring is lazy (no `afterEvaluate` or `Task.project` at execution time), local `specFile` edits invalidate UP-TO-DATE checks (including YAML-only specs), Kotlin source wiring honors `manualOnly`, `OpenApiTestGeneratorTask` declares `@DisableCachingByDefault`, and `generatorOptions` is typed `MapProperty<String, Any>`.
- **Shared config loading and parser diagnostics.** CLI and Gradle share `TestGenerationExecution` and `LogLevelResolver` (rejecting invalid log levels up front). Parser failures report the detected spec version and reject Swagger versions other than 2.0; Swagger 2.0 conversion honors `ParserSettings`.
- **`ResponseExampleExtractor` media-type reporting.** Returns non-null `mediaType` with `body = null` when response content is declared without an extractable example.
- **Dependencies and build.** Upgraded Gradle wrapper to `9.6.1`, Kotlin to `2.3.21`, Jackson to `2.22.1`, `swagger-core` to `2.2.52`, and `swagger-parser` to `2.1.42`. Root `./gradlew check` aggregates all included builds and samples.

### Deprecated

- **Gradle plugin `logLevel` property.** Marked `@Deprecated` because SLF4J is bound to the Gradle daemon; use `--info` or `--debug` instead. Invalid values still fail validation.

### Fixed

- **Template escaping for `/` and `$`.** Stopped emitting invalid `\/` escapes in Java/Kotlin source and escaped `$` (`\u0024`) and form feed (`\u000c`).
- **Gradle YAML-only `generator` and `specFile`.** Empty DSL defaults no longer shadow `generator` or fail when `specFile` is declared only in YAML.
- **CLI `--log-level` help text.** Added missing `ALL` and `OFF` levels to help output.

## 0.11.0

### Breaking changes

- **`ExampleValueSettings` and `SchemaExampleValueGeneratorOptions` signatures changed.** Added `fullExample` to constructors, `copy`, and `componentN` methods; use named arguments where possible.

### Added

- **Full schema examples.** `ExampleValueSettings.fullExample` and `SchemaExampleValueGeneratorOptions.fullExample` populate all declared object properties and non-empty arrays when constraints allow.

## 0.10.0

### Breaking changes

- **`TestCase` constructor signature changed.** Inserted `requestBodyMediaType` and `responseBodyMediaType` between `body` and `expectedBody`. Update positional constructor calls and destructuring; named `copy()` calls are unaffected.
- **Media-type constants moved out of `core`.** Removed `Consts.APPLICATION_JSON`, `Consts.APPLICATION_XML`, `Consts.APPLICATION_XWWW_FORM_URLENCODED`, and `Consts.supportedMediaTypes`; use `MediaTypeHelper` in `example-value`.

### Added

- **Media-type tracking and multi-media-type request bodies.** Added `requestBodyMediaType` and `responseBodyMediaType` to `TestCase`. `RequestBodySchemaValidationTestProvider` covers JSON, `text/json`, JWT, XML, YAML, form-urlencoded, and `+json`/`+jwt`/`+xml` suffixes with deduplication. Built-in templates emit dynamic `Content-Type` and `Accept` headers.
- **SnakeYAML parser settings.** Added `ParserSettings` (`yamlCodePointLimit`, `yamlMaxAliasesForCollections`, `yamlAllowRecursiveKeys`, `yamlNestingDepthLimit`), CLI `--parser-setting`, and Gradle `parserSettings { }`.
- **Response extraction APIs.** Added `ExtractedResponseExample`, `ResponseExampleExtractor.extractExpectedResponseExampleWithMediaType()`, and public `MediaTypePrioritizer`.

### Changed

- **Parameter `content` schema fallback.** Uses `parameter.schema` first (warning if both exist) and falls back to `parameter.content` schema.
- **Cycle detection.** Replaced structural hashing with `$ref` history plus schema-instance identity checks so identical sibling schemas do not trigger false cycles.
- **JSON-first built-in templates.** Built-in RestAssured templates focus automatic body assertions on JSON-like payloads, emit scalar non-JSON request bodies as raw literals, and emit TODO comments for structured non-JSON bodies.

### Fixed

- **Media-content handling in `ValidCaseBuilder`.** Preserved structured header/cookie values from `content` and generated required bodies from media-type `example`/`examples` when no schema is declared.
- **`alwaysWriteTests` exit status.** Returned success in 0.10.0 when artifacts were written via `alwaysWriteTests=true` while preserving errors in reports (later reversed in 0.13.0).
- **Parser settings isolation and deterministic writes.** Restored global swagger-parser YAML limits after each parse, failed fast on filename collisions in `MULTIPLE_FILES` mode, and removed HTML-escaping artifacts from template literals.

## 0.9.2

### Added

- **`--prefer-jar` flag (npm).** Bypasses native binary detection in the npm wrapper.

### Fixed

- **`TestSuiteWriter` merge and field protection.** Returned updated test cases when no protected fields are set, added `securityValues` to mergeable fields, and rejected invalid `protectedTestCaseFields` names.

## 0.9.1

### Added

- **Linux compatibility and automatic JAR fallback.** Statically linked Linux x64 binaries with musl libc, built Linux ARM64 on glibc 2.35 (Ubuntu 22.04), and added runtime glibc detection with automatic JAR fallback and postinstall warnings.

## 0.9.0

### Breaking changes

- **`SchemaTypeHelpers.tryGetResponseFromRef` removed.** Use `SchemaTypeHelpers.resolveResponseByStatus` (exact status, range, then `default`).
- **`SchemaExampleValueGenerator.extractExpectedResponseExample` removed.** Use `ResponseExampleExtractor`.

### Added

- **Response body example extraction.** Populated `expectedBody` on valid cases using exact-to-range-to-default response lookup, media-type priority, named examples, and schema-derived fallbacks (excluding `writeOnly` properties). Added `findSuccessStatusCode` and `resolveExampleRef`.
- **Filtering, merge controls, and npm distribution.** Added `includeOperations`, `preventOverwriteCases`, `protectedTestCaseFields`, `needToComplete` on valid cases, `securityValues.other.authorizationScopes` for OAuth2/OpenID, and cross-platform `@openapi-testgen/cli` npm packages.

### Changed

- Standardized Kotlin language version to 2.2 via `build-logic` convention plugins and treated any non-alphanumeric character as a word separator when deriving template `className`.

### Fixed

- Handled parameterized media types (such as `application/json; charset=utf-8`), `externalValue` fallback, circular schema references in response examples, and single-element date rule sequences.

## 0.8.0

Initial public release.

---

For detailed commit history, see the [git log](https://github.com/GalushkoArt/openapi-testgen-monorepo/commits/main).
