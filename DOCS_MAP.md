# Documentation map

Maps documentation pages to `mkdocs.yml` navigation. Keep in sync when adding, moving, or renaming pages.

Run `.gradle/docs-python/bin/python3 skills/project-docs/scripts/sync_docs_map.py --check` to verify sync status.

---

## Repository documentation (outside MkDocs)

| File | Purpose |
|------|---------|
| `README.md` | Project entry point, installation, quick starts |
| `CLAUDE.md` | Claude Code entry point; imports `AGENTS.md` plus Claude-specific notes |
| `AGENTS.md` | Canonical repository guidelines for AI agents and automation |

### Module READMEs

| File | Purpose |
|------|---------|
| `cli/README.md` | CLI installation and usage |
| `plugin/README.md` | Gradle plugin configuration |
| `distribution-bundle/README.md` | Programmatic API (`TestGenerationRunner`) |
| `core/README.md` | Provider-rule engine overview |
| `example-value/README.md` | Schema value generation |
| `pattern-value/README.md` | Regex-based value generation |
| `pattern-support/README.md` | Pattern module integration |
| `generator-template/README.md` | Mustache template generator |
| `model/README.md` | Core data types |
| `npm/cli/README.md` | npm package README |

### Sample READMEs

| File | Purpose |
|------|---------|
| `samples/java-spring-file-writer/README.md` | JSON/YAML test suite generation |
| `samples/java-spring-rest-assured/README.md` | Java RestAssured tests (Spring Boot 3) |
| `samples/kotlin-spring-rest-assured/README.md` | Kotlin RestAssured and custom templates (Spring Boot 3) |
| `samples/java-spring-boot-4-rest-assured/README.md` | Java RestAssured tests (Spring Boot 4, JUnit 6, Jackson 3) |
| `samples/kotlin-spring-boot-4-rest-assured/README.md` | Kotlin RestAssured tests (Spring Boot 4, JUnit 6, Jackson 3) |

---

## Site Documentation (`docs/`)

### Home

- `docs/index.md` - Entry point for OpenAPI Test Generator documentation covering quick starts, task guides, concepts, references, modules, samples, and contributor guides.

### Getting Started

- `docs/getting-started/index.md` - Quick start for generating your first OpenAPI-derived test suites with the CLI or Gradle plugin, plus sample output.
- `docs/getting-started/installation.md` - Install OpenAPI Test Generator via npm, GitHub Releases, Gradle Plugin Portal, or source builds, with platform compatibility and JVM launcher notes.
- `docs/getting-started/gradle-integration.md` - Minimal Gradle plugin setup to wire OpenAPI-generated test classes or JSON/YAML suites into a Java or Kotlin build.
- `docs/getting-started/end-to-end-workflow.md` - Step-by-step tutorial creating an OpenAPI spec, generating and inspecting JSON suites, generating executable RestAssured tests via Gradle, and running them in CI.

### Samples

- `docs/samples/index.md` - Runnable Spring Boot sample projects covering test-suite-writer JSON/YAML suites, RestAssured Java/Kotlin templates, custom Mustache templates, and Spring Boot 4 with JUnit 6.
- `docs/samples/java-spring-file-writer.md` - Sample using test-suite-writer to emit JSON and YAML suites with MERGE mode, protected fields, and a data-driven JUnit runner.
- `docs/samples/java-spring-rest-assured.md` - Sample using the built-in restassured-java template set on Spring Boot 3 with automatic source-set wiring and a secondary YAML config task.
- `docs/samples/kotlin-spring-rest-assured.md` - Sample using the built-in restassured-kotlin template set and custom Mustache templates on Spring Boot 3 with three Gradle generation tasks.
- `docs/samples/java-spring-boot-4-rest-assured.md` - Sample running built-in restassured-java tests on Spring Boot 4, JUnit 6, Jackson 3, and RestAssured 7 using springBootVersion=4.
- `docs/samples/kotlin-spring-boot-4-rest-assured.md` - Sample running built-in restassured-kotlin tests on Spring Boot 4, JUnit 6, Jackson 3, and RestAssured 7 using springBootVersion=4.

### How-to

- `docs/how-to/configuration.md` - Task guide for configuring YAML files, operation targeting with includeOperations, exclusions with ignoreTestCases, and security credentials across CLI and Gradle.
- `docs/how-to/negative-testing.md` - Guide to generated negative (4xx) test cases across path, query, header, request body, and authentication inputs, with OpenAPI snippets and JSON output excerpts.
- `docs/how-to/positive-testing.md` - Generate one baseline positive (2xx) test case per operation with includeValidCase, covering setup, request assembly, credentials, TODO notes, and limits.
- `docs/how-to/generators.md` - Configure the built-in template and test-suite-writer generators, write custom Mustache templates, and integrate with RestAssured and Spring Boot 3 or 4.
- `docs/how-to/extending.md` - Extend OpenAPI Test Generator with custom validation rules, artifact generators, modules, and providers using deterministic, reflection-free wiring.
- `docs/how-to/ci-cd.md` - Run OpenAPI test generation in CI pipelines using Gradle or the CLI, including split generation/test jobs, secret overrides, caching, and exit codes.
- `docs/how-to/troubleshooting.md` - Symptom-indexed troubleshooting guide quoting exact error messages for generation errors, unexpected output, Gradle behavior, and CLI/npm platform issues.
- `docs/how-to/faq.md` - Short answers to common questions about installing, configuring, filtering, customizing, and running tests generated by OpenAPI Test Generator.

### Concepts

- `docs/concepts/architecture.md` - System architecture covering layered module dependencies, generation data flow, provider-rule design, budgets, schema processing, and determinism.
- `docs/concepts/schema-composition.md` - How OpenAPI Test Generator merges allOf schemas, skips constraints declared only inside multi-branch oneOf and anyOf schemas, detects cycles, and enforces composition budgets.
- `docs/concepts/error-handling.md` - Explicit error handling with Outcome, GenerationReport, ErrorMode, operation-level error boundaries, and alwaysWriteTests semantics.
- `docs/concepts/glossary.md` - Short definitions of core terms used across OpenAPI Test Generator documentation, including providers, rules, outcomes, budgets, and model types.

### Reference

#### Catalogs

- `docs/reference/catalogs/rules-catalog.md` - Catalog of built-in schema, pattern, and authentication validation rules with registration order, disabling syntax, and pattern transport-safety rules.
- `docs/reference/catalogs/providers-catalog.md` - Catalog of built-in test case providers covering execution order, parameter and body schema resolution, status codes, filtering, and budget handling.

- `docs/reference/distribution-settings.md` - Shared settings reference for the CLI and Gradle plugin, covering top-level options, budgets, filters, security values, example values, override keys, pattern options, and parser limits.
- `docs/reference/supported-specifications.md` - Supported OpenAPI 3.0, OpenAPI 3.1, and Swagger 2.0 specification versions, Swagger 2.0 normalization mapping, and generation limits.
- `docs/reference/model.md` - Reference for the model module's data types (TestCase, TestSuite, SecurityValues, KeyValuePair) and error types (Outcome, GenerationReport, BudgetExceededException).
- `docs/reference/spi.md` - Core SPI reference defining extension interfaces for validation rules, test providers, artifact generators, and schema value providers.
- `docs/reference/api.md` - Entry point for Dokka-generated HTML API reference docs across all public modules.
- `docs/reference/cli.md` - Command-line interface reference for openapi-testgen covering flags, nested key syntax, separators, JVM tuning, and exit codes.
- `docs/reference/gradle-plugin.md` - Gradle plugin reference covering compatibility, extension fields, testGenerationSettings and parserSettings DSLs, task registration, and automatic test wiring.

### Modules

- `docs/modules/index.md` - Module catalog for the OpenAPI Test Generator Gradle composite build, covering dependency direction and responsibilities for all nine modules.
- `docs/modules/core.md` - Core generation engine module covering package layout, TestGenerationEngine entry points, determinism, budgets, and extension SPIs.
- `docs/modules/example-value.md` - Standalone example-value module for schema-derived value generation, OpenAPI example normalization, response example extraction, schema merging, and the SchemaValueProvider SPI.
- `docs/modules/pattern-value.md` - Standalone OpenAPI regex value module built on the deregex library, implementing SchemaValueProvider without a core dependency.
- `docs/modules/pattern-support.md` - Integration module bridging pattern-value into core with the pattern value provider, InvalidPatternSchemaValidationRule, and patternGeneration settings extractor.
- `docs/modules/generator-template.md` - Module contributing the Mustache-based template generator for Java, Kotlin, and custom source-file test output.
- `docs/modules/distribution-bundle.md` - Bundles core, generator-template, and pattern-support and provides TestGenerationRunner for CLI, Gradle plugin, and JVM embedding.

### Contributing

- `docs/contributing/development-setup.md` - Contributor setup guide covering convention plugins, build and test commands, native image metadata regeneration, code style, and testing conventions.
- `docs/contributing/documentation-guide.md` - Guide for writing and validating MkDocs documentation, frontmatter descriptions, DOCS_MAP sync, anchor checks, and style conventions.
- `docs/contributing/publishing.md` - Release and publishing guide for Maven Central, Gradle Plugin Portal, npm CLI packages, and GitHub Releases using the manual release workflows.
- `docs/contributing/npm-publishing.md` - Build, verify, and publish @openapi-testgen/cli and platform-specific native npm packages from release-candidate tarballs or local builds.

### Changelog

- `docs/changelog/CHANGELOG.md` - Release history of OpenAPI Test Generator covering breaking changes, new features, behavioral changes, bug fixes, and consumer dependency updates.
