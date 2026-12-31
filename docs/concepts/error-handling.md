---
description: Explicit error handling with Outcome, GenerationReport, ErrorMode, operation-level error boundaries, and alwaysWriteTests semantics.
---

# Error handling

Generation models failures as explicit values (`Outcome` and `GenerationReport`) so one broken operation does not hide other problems or silently pass a build.

## Core types

- **`Outcome<T>`.** Public sealed result type returned by providers: `Success<T>` (value, no errors), `PartialSuccess<T>` (value plus errors), or `Failure` (errors only). Providers wrap work in `runProviderSafely` rather than throwing.
- **`GenerationReport`.** Spec-wide summary containing `successfulSuites`, `errors` (`GenerationError` entries with `ErrorContext`), `summary` (lists of successful, partial, failed, and not-tested operations), and `hasErrors`.
- **`ErrorMode`.** `FAIL_FAST` stops on the first error. `COLLECT_ALL` (default) stops generation after an operation pushes total errors to `maxErrors` (default `100`), skipping later operations.

## Operation error boundary

Each provider converts its own exceptions (including `maxSchemaCombinations` budget overruns) into `Outcome.Failure` via `runProviderSafely`. `DefaultTestSuiteGenerator` checks `maxTestCasesPerOperation` outside providers and catches `BudgetExceededException` into a structured `GenerationError`, marking that operation failed and continuing remaining operations according to `errorMode`.

## alwaysWriteTests

By default, artifacts are written only when `GenerationReport.hasErrors` is `false`. Enabling `alwaysWriteTests` (CLI `--always-write-test`) writes whatever suites succeeded so you can inspect partial output, but the run still fails:

- CLI exits with code `1`.
- Gradle fails the `generateOpenApiTests` task.
- `TestGenerationRunner` returns `TestGenerationResult.Failure` with `testsWritten = true`, or `false` when no operation produced test cases.

## Example report payloads

`GenerationError` from a combination budget overrun:

```json
{
  "providerClass": "art.galushko.openapi.testgen.providers.body.RequestBodySchemaValidationTestProvider",
  "message": "Budget exceeded for POST /partial-success:\n  Generated: 5 schema combinations\n  Limit: 3\n...",
  "context": {
    "operation": {
      "path": "/partial-success",
      "method": "POST",
      "operationId": "partialSuccessOperation"
    }
  },
  "exceptionText": null
}
```

Excerpt of `GenerationReport.summary` and `hasErrors` for a partial-success run (`successfulSuites` and `errors` omitted):

```json
{
  "summary": {
    "totalOperations": 2,
    "successfulOperations": [
      { "operationId": "simpleOperation", "path": "/simple-operation", "method": "GET" }
    ],
    "partialOperations": [
      { "operationId": "partialSuccessOperation", "path": "/partial-success", "method": "POST" }
    ],
    "failedOperations": [],
    "notTestedOperations": [],
    "totalTestCases": 7,
    "totalErrors": 1
  },
  "hasErrors": true
}
```

## Related docs

- [Model error types](../reference/model.md#error-types)
- [Troubleshooting](../how-to/troubleshooting.md)
- [Architecture](architecture.md#budget-controls)
