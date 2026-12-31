---
description: Runnable Spring Boot sample projects covering test-suite-writer JSON/YAML suites, RestAssured Java/Kotlin templates, custom Mustache templates, and Spring Boot 4 with JUnit 6.
---

# Samples overview

All five runnable samples under `samples/` share Java 21, OpenAPI Generator server interfaces, and [`samples/openapi.yaml`](https://github.com/GalushkoArt/openapi-testgen-monorepo/blob/main/samples/openapi.yaml) (5 Users and Orders operations with `X-API-Key` auth and validation rules).

[View samples on GitHub](https://github.com/GalushkoArt/openapi-testgen-monorepo/tree/main/samples){ .md-button }

## Available samples

| Sample | Generator | Stack | Focus |
|---|---|---|---|
| [Java Spring file writer](java-spring-file-writer.md) | `test-suite-writer` | Java, Spring Boot 3 | JSON/YAML suites, `MERGE` mode, runtime runner |
| [Java Spring RestAssured](java-spring-rest-assured.md) | `template` | Java, Spring Boot 3, JUnit 5 | Built-in `restassured-java`, auto-wiring, YAML task |
| [Kotlin Spring RestAssured](kotlin-spring-rest-assured.md) | `template` | Kotlin, Spring Boot 3, JUnit 5 | Built-in `restassured-kotlin` plus custom Mustache templates |
| [Java Spring Boot 4 RestAssured](java-spring-boot-4-rest-assured.md) | `template` | Java, Spring Boot 4, JUnit 6, Jackson 3, RestAssured 7 | Built-in `restassured-java` with `springBootVersion=4` |
| [Kotlin Spring Boot 4 RestAssured](kotlin-spring-boot-4-rest-assured.md) | `template` | Kotlin, Spring Boot 4, JUnit 6, Jackson 3, RestAssured 7 | Built-in `restassured-kotlin` with `springBootVersion=4` |

## Run samples from the repository root

```bash
# Generate tests for one sample
./gradlew :samples:java-spring-file-writer:generateOpenApiTests

# Run one sample (includes wired generation)
./gradlew :samples:java-spring-rest-assured:test

# Run all sample tests
./gradlew test
```
