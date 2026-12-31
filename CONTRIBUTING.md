# Contributing to OpenAPI Test Generator

Full contributor guides live on the documentation site:

- [Development setup](https://docs.galushko.art/openapi-test-generator/contributing/development-setup/)
- [Documentation guide](https://docs.galushko.art/openapi-test-generator/contributing/documentation-guide/)
- [Publishing artifacts](https://docs.galushko.art/openapi-test-generator/contributing/publishing/)

## Prerequisites

- Java 21 (the Gradle wrapper manages Gradle and Kotlin)

## Build and test

```bash
# Run lint (Detekt), unit and integration tests, binary compatibility, coverage, and samples
./gradlew check

# Run one module or test class
./gradlew :core:test
./gradlew :core:test --tests "ValidCaseBuilderTest"
```

## Pull request checklist

1. `./gradlew check` passes locally.
2. Intentional public API changes include updated `<module>/api/*.api` files (`./gradlew :<module>:apiDump`).
3. User-visible changes have an entry in [CHANGELOG.md](CHANGELOG.md) (mark breaking changes explicitly).
4. New behavior has deterministic, isolated JUnit 6 and AssertJ tests with exact assertions and no network I/O.
5. Affected documentation under `docs/` is updated and passes `./gradlew docsBuild`.

## Code style

- Detekt enforces Kotlin style (`build-logic/config/detekt.yml`, zero-issue policy).
- Avoid `!!`, validate inputs with `require` or `check`, and never swallow exceptions.
- Keep output deterministic by sorting collections on stable keys.
- Wire rules, providers, and modules explicitly without reflection for discovery.

## Issues and security

Open bugs and feature requests through the [issue templates](https://github.com/GalushkoArt/openapi-testgen-monorepo/issues/new/choose). Report security vulnerabilities privately per [SECURITY.md](SECURITY.md).
