---
description: Command-line interface reference for openapi-testgen covering flags, nested key syntax, separators, JVM tuning, and exit codes.
---

# CLI reference

Command: `openapi-testgen [options]`

See [Installation](../getting-started/installation.md) for npm, native binary, JVM distribution, and source build setup.

## Operation scope

`--spec-file` accepts OpenAPI 3.0.x, OpenAPI 3.1.x, and Swagger 2.0 YAML or JSON files and URLs. Generation targets operations under `paths`. OpenAPI `webhooks` are parsed and skipped; a webhook-only spec exits `0` with zero suites.

## Core options {#core-options}

| Flag | Value | Description |
|---|---|---|
| `-h`, `--help` | none | Print usage and exit `0`. |
| `-V`, `--version` | none | Print version and exit `0`. |
| `--config-file` | `<path>` | YAML base config file path. |
| `--spec-file` | `<path>` | OpenAPI 3.x or Swagger 2.0 spec path or URL. |
| `--output-dir` | `<path>` | Output directory for generated artifacts. |
| `--generator` | `<id>` | Generator id (`template` or `test-suite-writer`). |
| `--always-write-test` | none | Write artifacts even on errors; still exits `1` when errors exist. |
| `--log-level` | `<level>` | `ALL`, `TRACE`, `DEBUG`, `INFO`, `WARN`, `ERROR`, `OFF` (default `INFO`). |

## npm wrapper options {#npm-options}

- `--prefer-jar`: skip native binary detection and run the bundled JAR (requires Java 21+). Available only in the npm wrapper.

## Generator options {#generator-options}

- `--generator-option <key=value>`: repeatable generator option. Supports dot notation for nested maps and `[]` for lists. Multiple values inside one flag are separated by commas (`,`).

## Settings {#settings}

- `--setting <key.path=value>`: repeatable `testGenerationSettings` override. Supports dot notation and `[]` list appends. Multiple values inside one flag are separated by semicolons (`;`).
- `--parser-setting <key=value>`: repeatable `parserSettings` override (for example `yamlCodePointLimit=10000000`). Multiple values inside one flag are separated by commas (`,`).

Keys containing `.` (such as paths like `/v1.0/users` or dotted OAuth2 scopes) and bracketed scoped security keys (such as `oauth2[read]` or `oauth2[]`) cannot be passed reliably via `--setting`. Configure them in a YAML config file.

## Nested option examples

Template variables:

```bash
openapi-testgen \
  --spec-file ./openapi.yaml \
  --output-dir ./build/generated-tests \
  --generator template \
  --generator-option templateVariables.package=com.example.generated \
  --generator-option templateVariables.baseUrl=http://localhost:8080
```

List values via `[]`:

```bash
openapi-testgen \
  --spec-file ./openapi.yaml \
  --output-dir ./build/generated-tests \
  --generator template \
  --generator-option templateVariables.baseUrl=http://localhost:8080 \
  --setting 'ignoreSchemaValidationRules[]=art.galushko.openapi.testgen.rules.schema.InvalidEnumValueSchemaValidationRule'
```

Parser settings and operation filtering:

```bash
openapi-testgen \
  --spec-file ./openapi.yaml \
  --output-dir ./generated \
  --generator test-suite-writer \
  --generator-option outputFileName=test-suites.json \
  --parser-setting yamlCodePointLimit=10000000 \
  --setting 'includeOperations./users/{userId}[]=GET'
```

Environment variable override (YAML config files do not expand variables):

```bash
export API_TEST_KEY="my-secret-key"
openapi-testgen \
  --config-file openapi-testgen.yaml \
  --setting "validSecurityValues.ApiKeyAuth=${API_TEST_KEY}"
```

## JVM launcher options

The npm JAR fallback and GitHub Release JVM launchers pass `-XX:+IgnoreUnrecognizedVMOptions -XX:TieredStopAtLevel=1` by default for faster CLI startup. Set `OPENAPI_TESTGEN_JVM_OPTS` to override those flags (for example, `OPENAPI_TESTGEN_JVM_OPTS="-Xmx4g"`).

## Exit codes

| Code | Meaning |
|---|---|
| `0` | Generation succeeded, or help/version was printed. |
| `1` | Generation failed, config validation failed, or errors occurred (even with `--always-write-test`). |
| `2` | Invalid command syntax or unknown CLI flag. |

## Related docs

- [Distribution settings](distribution-settings.md)
- [Configuration](../how-to/configuration.md)
- [Generators](../how-to/generators.md)
