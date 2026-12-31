---
description: How OpenAPI Test Generator merges allOf schemas, skips constraints declared only inside multi-branch oneOf and anyOf schemas, detects cycles, and enforces composition budgets.
---

# Schema composition

OpenAPI composes schemas with `allOf`, `anyOf`, and `oneOf`.

| Keyword | OpenAPI semantics | Negative generation behavior |
|---|---|---|
| `allOf` | Instance must satisfy every subschema. | Merges parent and all subschemas, then mutates the merged schema. |
| `anyOf` | Instance must satisfy at least one subschema. | Multi-branch constraints are skipped; only whole-schema constraints mutate. |
| `oneOf` | Instance must satisfy exactly one subschema. | Multi-branch constraints are skipped; only whole-schema constraints mutate. |

## SchemaMerger

`SchemaMerger` (in `example-value`) flattens composed schemas with meet semantics:

- Properties declared in several subschemas merge recursively under the same rules.
- `required` lists combine by union.
- Numeric and length bounds keep the tightest constraint; `multipleOf` combines via least common multiple.
- `enum` values intersect.
- Parent scalar constraints, `title`, `deprecated`, `discriminator`, `default`, and `example` are preserved.

For `allOf`, the generator flattens all conjuncts and applies validation rules to the unified schema.

## anyOf and oneOf schemas

A value that violates one `anyOf` or `oneOf` branch can still satisfy another branch, causing false 4xx expectations against a compliant API. To avoid false failures, negative-case generation:

1. Strips multi-branch `oneOf` and `anyOf` (at the schema root and inside `allOf` conjuncts) via `SchemaMerger.withoutUnionBranches`.
2. Mutates only constraints that apply to the whole schema (the parent keywords plus merged `allOf`).
3. Applies object mutations to an object that satisfies the first branch, so missing branch properties do not hide the mutation.
4. Logs `Not generated: unsupported composition at <location> of operation <id>` at INFO level.

Nested schemas evaluate at their own level. A `oneOf` property gets no branch-derived negatives, while sibling properties still mutate. A single-branch `oneOf` or `anyOf` acts as a conjunction and merges like `allOf`. Baseline valid values pick the first branch that is not `{type: "null"}` via `SchemaMerger.mergeWithSubSchemas`.

## Budgets and cycle detection

- `maxMergedSchemaDepth` (default `50`) stops deeper composed-schema merging without throwing.
- `maxSchemaDepth` (default `50`) stops deeper validation recursion without throwing.
- `maxSchemaCombinations` (default `100`) caps combinations across one operation via `CombinationBudget`, charged before materializing Cartesian products; overruns record a `GenerationError`.
- Cycle detection (`TestGenerationContext.withVisitedSchema`) tracks `$ref` history (`visitedSchemaRefs`) and schema-instance identity along the active traversal path. Structurally identical sibling schemas (such as `to`, `cc`, and `bcc`) are not treated as cycles.

## Limitations

- **Multi-branch `oneOf` and `anyOf` (including `discriminator` polymorphism).** Branch-only constraints produce no negative cases until whole-schema candidate validation is added.
- **Conditional and dependent schemas (`if`, `then`, `else`, `dependentRequired`, `dependentSchemas`).** Not supported.
- **Overlapping `oneOf` branches.** The baseline satisfies the first branch but is not checked against the others, so it can match more than one.
- **Empty `enum` intersections in `allOf`.** Dropped rather than failing schema validation.

Keep compositions shallow, prefer `allOf` for shared constraints, and declare common bounds on the parent schema so whole-schema rules cover them.

## Related docs

- [Architecture](architecture.md#budget-controls)
- [Distribution settings](../reference/distribution-settings.md#budget-controls)
- [Error handling](error-handling.md)
