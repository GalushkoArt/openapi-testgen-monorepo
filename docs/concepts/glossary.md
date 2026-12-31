---
description: Short definitions of core terms used across OpenAPI Test Generator documentation, including providers, rules, outcomes, budgets, and model types.
---

# Glossary

## Artifact generator

Output backend (`ArtifactGenerator`) that turns `TestSuite` objects into files. Built-in implementations are `TemplateArtifactGenerator` (`template`) and `TestSuiteWriter` (`test-suite-writer`).

## Budget

Limit on generated schema combinations, test cases per operation, traversal depth, or collected errors (`maxSchemaDepth`, `maxMergedSchemaDepth`, `maxSchemaCombinations`, `maxTestCasesPerOperation`, `maxErrors`).

## CombinationBudget

Operation-scoped counter tracking composed-schema combinations. Throws `BudgetExceededException` when `maxSchemaCombinations` is exceeded.

## ErrorContext

Location attached to a `GenerationError`: `Operation` (path, method, optional `operationId`), `Parameter`, or `RequestBody`.

## ErrorMode

Controls error handling: `FAIL_FAST` stops on the first error, and `COLLECT_ALL` stops generation once `maxErrors` errors are collected (default `100`).

## GenerationError

Captured generation failure containing `providerClass`, `message`, `context`, and optional `exceptionText`.

## GenerationReport

Aggregated result across all operations containing `successfulSuites`, `errors`, `summary`, and `hasErrors`.

## ModuleSettingsExtractor

SPI interface that parses a module-owned settings block under `testGenerationSettings` before core settings validation runs (for example, `PatternModuleSettingsExtractor` owns `patternGeneration`).

## Outcome

Public sealed result type: `Success<T>`, `PartialSuccess<T>`, or `Failure`.

## OutcomeAggregator

Internal helper that merges provider `Outcome` results into one aggregated list of test cases and errors.

## Provider

Component (`TestCaseProvider<T>`) that turns a baseline valid `TestCase` into negative cases for one concern (auth, parameters, or request body).

## Rule

Component encoding one OpenAPI constraint. `SchemaValidationRule` returns `RuleValue` entries; `AuthValidationRule` returns full `TestCase` objects.

## RuleContainer

Interface giving composed rules (`ArrayItemSchemaValidationRule`, `ObjectItemSchemaValidationRule`) access to all active schema rules for recursive traversal.

## SchemaMerger

Component in `example-value` that flattens composed schemas with meet semantics while respecting `maxMergedSchemaDepth` and `CombinationBudget`.

## SchemaValueProvider

Functional SPI in `example-value` that generates a deterministic example value for a schema (such as `PlainStringValueProvider`, `EnumValueProvider`, or `PatternValueProvider`).

## TestCase

Single test scenario holding request inputs, `securityValues`, expected status code, optional `expectedBody`, `expectedBodyKind`, and `rule` FQCN.

## TestSuite

Per-operation container holding `path`, `method`, `operationName`, and `testCases` (including `Test Valid Case` when `includeValidCase` is `true`).

## TestGenerationContext

Per-operation execution context carrying the OpenAPI model, current operation, baseline valid case, providers, `SchemaMerger`, traversal depth, `CombinationBudget`, and cycle tracking.

## ValidCaseBuilder

Builds one baseline valid `TestCase` per operation from required parameters, the first supported request-body media type, and valid security fixtures.

## Webhook

OpenAPI 3.1 outbound server callback definition (`webhooks`). Parsed but skipped during suite generation because the generator targets inbound `paths` operations.
