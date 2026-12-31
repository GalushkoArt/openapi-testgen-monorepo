---
description: Install OpenAPI Test Generator via npm, GitHub Releases, Gradle Plugin Portal, or source builds, with platform compatibility and JVM launcher notes.
---

# Installation

Requirements: Java 21+ for the Gradle plugin and JVM CLI, or Node.js 18+ for the npm CLI wrapper. Native binaries require no Java installation. Supported input specs are OpenAPI 3.0.x, OpenAPI 3.1.x, and Swagger 2.0 (see [Supported specifications](../reference/supported-specifications.md)).

## Version placeholders

Examples use `<version>`. Look up the latest release at:

- CLI archives: [GitHub Releases](https://github.com/GalushkoArt/openapi-testgen-monorepo/releases)
- Gradle plugin: [Gradle Plugin Portal](https://plugins.gradle.org/plugin/art.galushko.openapi-test-generator)
- Library modules: Maven Central under `art.galushko.openapi.testgen`

## CLI via npm

=== "npm"

    ```bash
    npm install -g @openapi-testgen/cli
    openapi-testgen --help
    ```

=== "pnpm"

    ```bash
    pnpm add -g @openapi-testgen/cli
    pnpm dlx @openapi-testgen/cli --help
    ```

=== "yarn"

    ```bash
    # Yarn 1 (Classic)
    yarn global add @openapi-testgen/cli
    # Yarn 2+ (Berry)
    yarn dlx @openapi-testgen/cli --help
    ```

=== "bun"

    ```bash
    bun add -g @openapi-testgen/cli
    bunx @openapi-testgen/cli --help
    ```

### Native packages and JAR fallback

The npm wrapper uses a native binary when compatible and falls back to the bundled fat JAR (requires Java 21+) otherwise.

| Platform | Package | Notes |
|---|---|---|
| Linux x64 | `@openapi-testgen/cli-linux-x64` | Statically linked (works on glibc and musl) |
| Linux ARM64 | `@openapi-testgen/cli-linux-arm64` | Requires glibc (JAR fallback on musl/Alpine or old glibc) |
| macOS ARM64 | `@openapi-testgen/cli-darwin-arm64` | Apple Silicon |
| Windows x64 | `@openapi-testgen/cli-win32-x64` | Native executable |

- **Alpine Linux / musl.** Linux x64 runs the statically linked native binary without Java. On Linux ARM64 with musl, install Java 21+ (`apk add openjdk21`) for the JAR fallback.
- **Force JAR mode.** Pass `--prefer-jar` to the npm wrapper to skip native binary detection (`openapi-testgen --prefer-jar --help`).
- **JVM flags.** The npm JAR fallback and GitHub Release JVM launchers pass `-XX:+IgnoreUnrecognizedVMOptions -XX:TieredStopAtLevel=1` by default; override with `OPENAPI_TESTGEN_JVM_OPTS`.

## CLI via GitHub Releases

Download from [GitHub Releases](https://github.com/GalushkoArt/openapi-testgen-monorepo/releases):

- JVM distribution (`openapi-testgen-<version>.zip`): unpack and run `./openapi-testgen-<version>/bin/openapi-testgen --help`, or run `java -jar openapi-testgen-<version>/lib/openapi-testgen-<version>-all.jar --help`.
- Native distribution (`openapi-testgen-<version>-<platform>.zip`): unpack, enter `openapi-testgen-<version>-<platform>/`, run `chmod +x openapi-testgen` on Unix, and run `./openapi-testgen --help`.

## Gradle plugin

Apply the plugin from the [Gradle Plugin Portal](https://plugins.gradle.org/plugin/art.galushko.openapi-test-generator):

```kotlin
plugins {
    id("art.galushko.openapi-test-generator") version "<version>"
}
```

Legacy `buildscript` application uses `classpath("art.galushko.openapi.testgen:plugin:<version>")` with `apply(plugin = "art.galushko.openapi-test-generator")`.

## Build from source

Requires Java 21 (Kotlin 2.4.x is managed by the Gradle wrapper):

```bash
./gradlew :cli:installDist     # JVM distribution under cli/build/install/openapi-testgen/bin/
./gradlew :cli:shadowJar       # Fat JAR under cli/build/libs/
./gradlew :cli:nativeCompile   # Native binary (requires GraalVM)
```

## Related docs

- [Quick start](index.md)
- [Gradle integration](gradle-integration.md)
- [CLI reference](../reference/cli.md)
