# OpenAPI Test Generator CLI

Command-line interface (`openapi-testgen`) for generating negative (`4xx`) and optional baseline positive (`2xx`) API tests from OpenAPI 3.x and Swagger 2.0 specs. Emits JSON/YAML test suites or runnable Java/Kotlin RestAssured tests.

## Installation

```bash
npm install -g @openapi-testgen/cli
# or run without installing
npx @openapi-testgen/cli --help
```

Native binaries and JVM ZIP distributions are also on [GitHub Releases](https://github.com/GalushkoArt/openapi-testgen-monorepo/releases). See [Installation](https://docs.galushko.art/openapi-test-generator/getting-started/installation/#cli-via-npm) for platform support, JAR fallback, and `OPENAPI_TESTGEN_JVM_OPTS`.

## Quick start

```bash
openapi-testgen \
  --spec-file openapi.yaml \
  --output-dir ./test-data \
  --generator test-suite-writer \
  --generator-option outputFileName=tests.json
```

Use `--generator template --generator-option templateSet=restassured-java --generator-option templateVariables.package=com.example.generated --generator-option templateVariables.baseUrl=http://localhost:8080` to generate runnable RestAssured classes.

## Documentation

- [CLI reference](https://docs.galushko.art/openapi-test-generator/reference/cli/)
- [Distribution settings](https://docs.galushko.art/openapi-test-generator/reference/distribution-settings/)
- [Configuration](https://docs.galushko.art/openapi-test-generator/how-to/configuration/)
- [Generators](https://docs.galushko.art/openapi-test-generator/how-to/generators/)
- [Native image considerations](https://docs.galushko.art/openapi-test-generator/contributing/development-setup/#native-image-considerations)

## Development

```bash
./gradlew :cli:installDist          # JVM distribution
./gradlew :cli:shadowJar            # Fat JAR
./gradlew :cli:nativeCompile        # Native binary (requires GraalVM)
./gradlew :cli:test :cli:testFatJar # Unit and fat-JAR smoke tests
./gradlew :cli:testDistributions    # Full JAR + native parity tests
```
