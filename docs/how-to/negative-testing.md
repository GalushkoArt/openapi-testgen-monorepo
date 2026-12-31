---
description: Guide to generated negative (4xx) test cases across path, query, header, request body, and authentication inputs, with OpenAPI snippets and JSON output excerpts.
---

# Negative testing

Negative test cases verify that your API rejects invalid requests with 4xx status codes according to your OpenAPI contract. For the optional baseline positive (2xx) case, see [Positive testing](positive-testing.md).

## Coverage summary

| Category | Checks | Status | Example case name |
|---|---|---|---|
| Path parameters | Type, format, pattern, length, bounds, enum | 400 | `Invalid Path userId parameter: Invalid Pattern` |
| Query parameters | Missing required, schema and nested object constraints | 400 | `Invalid Query page parameter: Out Of Minimum Boundary Number` |
| Header parameters | Missing required non-security headers, schema constraints | 400 | `Missed Required Header Parameter X-Request-ID` |
| Request body | Missing required body, missing properties, nested constraints | 400 | `Incorrect Request Body: Missed Required Object Properties items` |
| Authentication | Missing credentials, invalid tokens, insufficient/invalid scopes | 401 / 403 | `No security values provided` |

## Run and inspect output

Generate a JSON suite with credentials configured (scheme names come from `components.securitySchemes`):

```bash
openapi-testgen \
  --spec-file ./openapi.yaml \
  --output-dir ./generated \
  --generator test-suite-writer \
  --generator-option format=json \
  --generator-option outputFileName=test-suites.json \
  --setting 'validSecurityValues.ApiKeyAuth=test-api-key-123'
```

Inspect generated suites with `jq`:

```bash
# List operation keys
jq 'keys' generated/test-suites.json

# Total generated test cases
jq '[.[].testCases[]] | length' generated/test-suites.json

# Filter by category
jq '.[].testCases[] | select(.name | startswith("Invalid Path"))' generated/test-suites.json
jq '.[].testCases[] | select(.name | contains("Missed Required"))' generated/test-suites.json
jq '.[].testCases[] | select(.name | startswith("Incorrect Request Body"))' generated/test-suites.json
```

## Path parameters

Path parameters are always required in OpenAPI, so `ParameterSchemaValidationTestProvider` generates only invalid-value cases (never missing-parameter cases).

```yaml
paths:
  /users/{userId}:
    get:
      operationId: getUser
      parameters:
        - name: userId
          in: path
          required: true
          schema:
            type: string
            pattern: '^[a-z0-9_]+$'
```

Generated case excerpt (pattern rule from `pattern-support`, enabled in `distribution-bundle`):

```json
{
  "name": "Invalid Path userId parameter: Invalid Pattern",
  "method": "GET",
  "path": "/users/{userId}",
  "pathParams": { "userId": "A" },
  "headers": [{ "key": "X-API-Key", "value": "test-api-key-123" }],
  "expectedStatusCode": 400,
  "rule": "art.galushko.openapi.testgen.pattern.support.InvalidPatternSchemaValidationRule"
}
```

For `format: uuid`, `WrongUuidFormatSchemaValidationRule` emits `"8e258b27-c787-49ef-9539-11461b251ffg"` (contains non-hex `g`).

## Query parameters

Query parameters produce missing-required cases (`MissedRequiredParameterTestProvider`) when `required: true`, and schema violation cases (`ParameterSchemaValidationTestProvider`) from `parameter.schema` or `parameter.content[*].schema` (when both exist, `parameter.schema` wins with a warning).

Missing required query parameter:

```json
{
  "name": "Missed Required Query Parameter person",
  "method": "GET",
  "path": "/persons",
  "queryParams": {},
  "expectedStatusCode": 400,
  "rule": "art.galushko.openapi.testgen.providers.parameter.MissedRequiredParameterTestProvider"
}
```

Object query parameters also traverse nested properties using composed rules (`ObjectItemSchemaValidationRule`):

```json
{
  "name": "Invalid Query person parameter: Object Property age Invalid Type",
  "method": "GET",
  "path": "/persons",
  "queryParams": {
    "person": { "age": "abc", "name": "a" }
  },
  "expectedStatusCode": 400,
  "rule": "art.galushko.openapi.testgen.rules.composed.ObjectItemSchemaValidationRule"
}
```

## Header parameters

Non-security headers under `operation.parameters` expect `400`:

- Missing required header: `Missed Required Header Parameter X-Request-ID` (`MissedRequiredParameterTestProvider`).
- Invalid header value: `Invalid Header X-Request-ID parameter: Wrong UUID Format` (`WrongUuidFormatSchemaValidationRule`).

Security headers defined in `components.securitySchemes` are handled by `AuthTestCaseProviderForOperation` and expect `401` (missing or invalid credentials) or `403` (insufficient or invalid OAuth2/OpenID scopes when scoped fixtures are configured).

```json
{
  "name": "No security values provided",
  "method": "GET",
  "path": "/users",
  "headers": [{ "key": "X-Request-ID", "value": "d5a5495b-cbdc-4237-a66e-000000000000" }],
  "expectedStatusCode": 401,
  "rule": "art.galushko.openapi.testgen.rules.auth.AllSecurityMissedAuthValidationRule"
}
```

Without `validSecurityValues`, secured requests use placeholders such as `<valid_BearerAuth_placeholder>`. Configure real credentials in [Security values](configuration.md#security-values).

## Request body schema

`MissedRequiredRequestBodyTestProvider` emits `Required Request Body is missing` when `requestBody.required: true`. `RequestBodySchemaValidationTestProvider` runs schema rules across every supported media type (see [Providers catalog](../reference/catalogs/providers-catalog.md#parameter-and-request-body-providers)).

Excerpt for a nested array item violation on `POST /orders`:

```json
{
  "name": "Incorrect Request Body: Object Property items Array Item Object Property price Out Of Minimum Boundary Number",
  "method": "POST",
  "path": "/orders",
  "headers": [{ "key": "X-API-Key", "value": "test-api-key-123" }],
  "body": { "items": [{ "price": -1, "quantity": 1, "sku": "a" }], "userId": "a" },
  "requestBodyMediaType": "application/json",
  "expectedBody": { "code": "bad_request", "message": "Invalid input" },
  "responseBodyMediaType": "application/json",
  "expectedStatusCode": 400,
  "rule": "art.galushko.openapi.testgen.rules.composed.ObjectItemSchemaValidationRule"
}
```

For nested properties and array items, the `rule` field records the wrapping composed rule (`ObjectItemSchemaValidationRule` or `ArrayItemSchemaValidationRule`). To disable a specific simple rule globally, add its fully qualified class name to `ignoreSchemaValidationRules`.

To filter operations, skip individual cases, or disable rules, see [Configuration](configuration.md#include-operations) and [Rules catalog](../reference/catalogs/rules-catalog.md#disable-a-rule-by-fully-qualified-class-name).

## Related docs

- [Rules catalog](../reference/catalogs/rules-catalog.md)
- [Providers catalog](../reference/catalogs/providers-catalog.md)
- [Configuration](configuration.md)
