# @openapi-testgen/cli

Command-line interface (`openapi-testgen`) for generating deterministic negative (`4xx`) and optional baseline positive (`2xx`) API tests from OpenAPI 3.0, OpenAPI 3.1, and Swagger 2.0 specs.

## Installation

```bash
npm install -g @openapi-testgen/cli
# or run without installing
npx @openapi-testgen/cli --help
```

## Runtime behavior

The wrapper uses a native binary when available and falls back to the bundled fat JAR (requires Java 21+) otherwise.

| Platform | Optional package | Notes |
|---|---|---|
| Linux x64 | `@openapi-testgen/cli-linux-x64` | Statically linked (glibc and musl) |
| Linux ARM64 | `@openapi-testgen/cli-linux-arm64` | Requires glibc; JAR fallback on musl/Alpine |
| macOS ARM64 | `@openapi-testgen/cli-darwin-arm64` | Apple Silicon |
| Windows x64 | `@openapi-testgen/cli-win32-x64` | Native executable |

Pass `--prefer-jar` to force JAR execution. Override default JAR JVM startup flags (`-XX:+IgnoreUnrecognizedVMOptions -XX:TieredStopAtLevel=1`) via `OPENAPI_TESTGEN_JVM_OPTS`.

## Quick start

Generate RestAssured Java tests:

```bash
openapi-testgen \
  --spec-file openapi.yaml \
  --output-dir ./generated-tests \
  --generator template \
  --generator-option templateSet=restassured-java \
  --generator-option templateVariables.package=com.example.generated \
  --generator-option templateVariables.baseUrl=http://localhost:8080
```

Generate JSON test suites:

```bash
openapi-testgen \
  --spec-file openapi.yaml \
  --output-dir ./test-data \
  --generator test-suite-writer \
  --generator-option outputFileName=tests.json
```

## Options

| Flag | Description |
|---|---|
| `--config-file <path>` | YAML base config file |
| `--spec-file <path>` | OpenAPI 3.x or Swagger 2.0 spec file or URL |
| `--output-dir <path>` | Output directory |
| `--generator <id>` | `template` or `test-suite-writer` |
| `--generator-option <k=v>` | Generator option (repeatable, comma-separated within one flag) |
| `--setting <k.p=v>` | Test generation setting (repeatable, semicolon-separated within one flag) |
| `--parser-setting <k=v>` | SnakeYAML parser limit (repeatable, comma-separated within one flag) |
| `--always-write-test` | Write output on errors (still exits `1` when errors exist) |
| `--log-level <level>` | `ALL`, `TRACE`, `DEBUG`, `INFO`, `WARN`, `ERROR`, `OFF` (default `INFO`) |
| `--prefer-jar` | Skip native binary and run bundled JAR (npm wrapper only) |
| `-h`, `--help` / `-V`, `--version` | Show usage or version |

## Documentation

- [CLI reference](https://docs.galushko.art/openapi-test-generator/reference/cli/)
- [Installation](https://docs.galushko.art/openapi-test-generator/getting-started/installation/#cli-via-npm)
- [Distribution settings](https://docs.galushko.art/openapi-test-generator/reference/distribution-settings/)

## License

MIT
