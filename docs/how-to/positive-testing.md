---
description: Generate one baseline positive (2xx) test case per operation with includeValidCase, covering setup, request assembly, credentials, TODO notes, and limits.
---

# Positive testing

Enable `includeValidCase` to emit one baseline positive (`2xx`) test case per operation alongside negative (`4xx`) cases. The generator always builds this baseline internally for negative providers to mutate; `includeValidCase` adds it to the output suite.

## Enable the baseline valid case

YAML:

```yaml
testGenerationSettings:
  includeValidCase: true
```

CLI:

```bash
openapi-testgen \
  --spec-file openapi.yaml \
  --output-dir ./generated \
  --generator test-suite-writer \
  --generator-option outputFileName=test-suites.json \
  --setting includeValidCase=true
```

Gradle DSL:

```kotlin
openApiTestGenerator {
    testGenerationSettings {
        includeValidCase.set(true)
    }
}
```

## How the valid case is built

`ValidCaseBuilder` creates one case named `Test Valid Case` per operation:

- **Parameters.** Only required path, query, header, and cookie parameters are populated from `parameter.schema` (falling back to `parameter.content` schema).
- **Request body.** Uses the first supported media type. Explicit `example` or `examples` take precedence over schema-derived values. If a required body has no supported media type, generation fails for that operation.
- **Security.** Satisfies the first security requirement object using `validSecurityValues` keyed by scheme name under `components.securitySchemes`. Missing keys fall back to placeholders such as `<valid_BearerAuth_placeholder>`. <a id="provide-valid-credentials-for-secured-operations"></a>
- **Expected status.** Uses the lowest numeric `2xx` response (`2XX` and `default` map to `200`). Operations without a success response fail with `Success status code not found in responses`.
- **Expected body.** Extracts a response example using media-type priority (explicit examples first, schema-derived fallback second).

Because negative providers mutate this baseline, an operation whose valid case cannot be built fails regardless of `includeValidCase`. When enabled, the valid case counts toward `maxTestCasesPerOperation`.

## Example output

Excerpt of `Test Valid Case` in JSON output (`POST /pets` secured by `BearerAuth` without `validSecurityValues`):

```json
{
  "name": "Test Valid Case",
  "method": "POST",
  "path": "/pets",
  "headers": [
    { "key": "authorization", "value": "<valid_BearerAuth_placeholder>" }
  ],
  "body": { "petType": "cat", "meowVolume": 7 },
  "requestBodyMediaType": "application/json",
  "expectedBody": {
    "data": { "meowVolume": 1, "petType": "cat" },
    "requestId": "d5a5495b-cbdc-4237-a66e-000000000000",
    "status": "success",
    "timestamp": "2025-05-05T17:32:28Z"
  },
  "responseBodyMediaType": "application/json",
  "needToComplete": true,
  "expectedStatusCode": 201
}
```

## Why generated positive tests carry a TODO note

The valid case sets `needToComplete: true` because schema-derived values satisfy data types and bounds, not business rules such as existing database IDs or unique emails. Built-in templates therefore add a comment:

```text
TODO: Review this generated case before relying on it as a fully automated test.
```

To make positive cases runnable against a real service:

- Add realistic spec `example` or `examples` entries, or tune [exampleValues](../reference/distribution-settings.md#testgenerationsettingsexamplevalues).
- Supply real credentials in [validSecurityValues](configuration.md#security-values).
- With `test-suite-writer`, keep manual edits across regenerations using `writeMode: MERGE` and `protectedTestCaseFields` (see [Merge semantics](generators.md#merge-semantics)).

## Verify output

Count emitted positive cases in a single-file suite (expect one per generated operation):

```bash
jq '[.[].testCases[] | select(.name == "Test Valid Case")] | length' generated/test-suites.json
```

## Limitations

- Emits one baseline case per operation, not multiple valid input permutations.
- Populates only required parameters (unless `exampleValues.fullExample: true` populates optional object properties).
- Asserts `expectedBody` only when `responseAssertion: EXACT` is configured.

## Related docs

- [Negative testing](negative-testing.md)
- [Distribution settings](../reference/distribution-settings.md#output-options)
- [Model reference](../reference/model.md)
