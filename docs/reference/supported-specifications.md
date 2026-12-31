---
description: Supported OpenAPI 3.0, OpenAPI 3.1, and Swagger 2.0 specification versions, Swagger 2.0 normalization mapping, and generation limits.
---

# Supported specifications

All supported inputs parse into `io.swagger.v3.oas.models.OpenAPI`, so providers, rules, and generators share one model.

## Version support

The parser detects the version from the spec's top-level `openapi` or `swagger` field with no extra flag.

| Input version | Status | Notes |
|---|---|---|
| OpenAPI 3.0.x | Supported | Parsed directly by `swagger-parser-v3`. |
| OpenAPI 3.1.x | Supported best-effort | Parsed by `swagger-parser-v3`; covers features supported by core rules. |
| Swagger 2.0 | Supported via normalization | Converted to an OpenAPI 3 model before entering the standard pipeline. |
| Swagger 1.x | Unsupported | Fails before generation with an unsupported-version error. |

## Swagger 2.0 normalization

| Swagger 2.0 construct | Normalized OpenAPI 3 target |
|---|---|
| `host`, `basePath`, `schemes` | `servers` |
| `paths` operations and path-level parameters | `paths` operations with merged parameters (operation overrides same `in`/`name`) |
| Query, path, and header parameters | OpenAPI 3 parameters with deterministic `style` and `explode` |
| `body` parameters | `requestBody.content` |
| `formData` parameters | `application/x-www-form-urlencoded` or `multipart/form-data` request bodies |
| `consumes` and `produces` | Request and response media types (operation values override global values) |
| `definitions` and reusable components | `components.schemas` and `components` maps with OpenAPI 3 `$ref` targets |
| `securityDefinitions` (`apiKey`, `basic`, `oauth2`) | `components.securitySchemes` |
| `x-*` vendor extensions | Preserved on the model; ignored unless a custom rule reads them |

## Generation limits

- Generation targets operations under `paths`. OpenAPI 3 `webhooks` are parsed and skipped.
- Swagger 2.0 `multipart/form-data` request bodies and `file` upload schemas are parsed, but built-in request-body providers skip multipart media types with a warning. When a required request body defines only multipart media types, baseline valid-case generation fails for that operation.
- Built-in request-body generation supports JSON, `text/json`, JWT, XML, YAML, `application/x-www-form-urlencoded`, and `+json`, `+jwt`, and `+xml` suffixes.
- Swagger 2.0 shares the same SnakeYAML `parserSettings` limits as OpenAPI 3.
- Swagger 2.0 specs must be single documents; external file or URL `$ref` targets are not resolved on the Swagger 2.0 path (bundle first). OpenAPI 3 resolves external `$ref` targets normally.

## Related docs

- [Distribution settings](distribution-settings.md#parsersettings)
- [Schema composition](../concepts/schema-composition.md#limitations)
- [Troubleshooting](../how-to/troubleshooting.md)
