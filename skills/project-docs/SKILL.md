---
name: project-docs
description: Create and maintain project documentation from actual source code. Use this skill whenever the user mentions writing, creating, or updating docs, including site docs (`docs/`), repo docs (`README.md`, `CLAUDE.md`), module pages, how-to guides, or navigation sync. Also use when user references DOCS_MAP.md, mkdocs.yml, or asks to document a feature, module, or API.
---

# Project documentation

Write accurate, concise documentation derived from actual source code. Verify every class name, method signature, default value, CLI flag, config key, and `jq` or shell command against the code before writing.

## Step 1: Read the code

Read the authoritative files before editing any page:

- `<module>/src/main/kotlin/**/*.kt` for classes, signatures, defaults, and behavior
- `<module>/api/<module>.api` for exported public API
- `<module>/build.gradle.kts` for coordinates and module dependencies
- `<module>/src/test/kotlin/**/*.kt` for real usage and output snapshots
- `cli/src/main/kotlin/**/Main.kt` for CLI flags and exit codes

Do not trust existing READMEs or neighboring docs when verifying facts.

## Step 2: Check existing pages and avoid duplication

Read `DOCS_MAP.md` and `mkdocs.yml` to see where each fact lives.

- Keep one canonical page per fact and cross-link with relative paths (`[Topic](../path.md#anchor)`).
- Never duplicate full option tables, full CLI command boilerplate, or module inventories across pages.
- Preserve published page URLs and inbound `#anchor` IDs (including external README links and quoted error headings in `troubleshooting.md`).

## Step 3: Write the documentation

### Placement

| Category | Path | Reader goal |
|---|---|---|
| Tutorials | `getting-started/` | Complete a first run |
| Task guides | `how-to/` | Solve one task |
| Explanation | `concepts/` | Understand design and limits |
| Lookup | `reference/` | Find keys, flags, types, or SPI |
| Module docs | `modules/` | Embed or understand one module |
| Samples | `samples/` | Inspect runnable project examples |
| Contributor | `contributing/` | Build, test, and release |

### Required frontmatter

Every site page listed in `mkdocs.yml` `nav:` requires:

```yaml
---
description: What the reader will learn or do on this page (1 to 3 sentences).
---
```

### Style and token efficiency

- Use sentence-case headings (`#`, `##`, `###`; avoid `####` unless needed).
- Use active voice, plain words, and short sentences. Avoid filler, em dashes in prose, decorative emojis, and generic intros or conclusions.
- Keep table cells short (under ~100 characters) so `mkdocs-llmstxt` does not emit wide padding; put multi-sentence notes below the table.
- Prefer compact tables (`Setting`, `Default`, `Description`) over repeated bold-label bullet lists.
- Show delta snippets in task guides once a full example is shown.
- Limit `Related docs` at the end of a page to at most three links not already linked in the body.
- Use Kotlin language tags (` ```kotlin `), runnable examples, and verified `jq` queries.

## Step 4: Sync navigation and validate

1. If you added a page, add it to `mkdocs.yml` under `nav:`.
2. Sync the changelog copy (`./gradlew docsSyncChangelog`) if `CHANGELOG.md` changed, then regenerate and verify `DOCS_MAP.md`:
   ```bash
   ./gradlew docsSyncChangelog
   .gradle/docs-python/bin/python3 skills/project-docs/scripts/sync_docs_map.py
   .gradle/docs-python/bin/python3 skills/project-docs/scripts/sync_docs_map.py --check
   ```
3. Run `./gradlew docsBuild` (never bare `mkdocs build`). `mkdocs.yml` enforces strict mode with anchor validation (`validation.links.anchors: warn`).
4. Validate `context7.json` rules against the 255-character schema limit (`jq -e 'all(.rules[]; length <= 255)' context7.json`).

## Verification checklist

- [ ] Every class name, signature, flag, key, and default matches source code
- [ ] Code examples and shell/`jq` snippets are valid against `test-suite-writer` output
- [ ] No duplicated tables or boilerplate; cross-links point to canonical pages
- [ ] Frontmatter `description` is present on all site pages
- [ ] `sync_docs_map.py --check` and `./gradlew docsBuild` pass with zero warnings
- [ ] Terminology matches `docs/concepts/glossary.md`
