---
description: Guide for writing and validating MkDocs documentation, frontmatter descriptions, DOCS_MAP sync, anchor checks, and style conventions.
---

# Documentation guide

Site documentation lives under `docs/` and builds with MkDocs Material in strict mode with anchor validation enabled (`validation.links.anchors: warn`).

## Build and preview

Gradle creates an isolated Python venv under `.gradle/docs-python` from `requirements.txt` (override Python with `-PdocsPython=/path/to/python`):

```bash
./gradlew docsBuild       # Full strict build (runs dokkaHtmlAll and syncs CHANGELOG.md)
./gradlew docsFullBuild   # Adds Dokka pages to sitemap.xml(.gz) and stages build/docs-public/openapi-test-generator
./gradlew docsServe       # Local live preview
```

To dry-run or preview the Cloudflare Worker route (`wrangler.jsonc`) locally:

```bash
./gradlew docsFullBuild
npx wrangler@4.177.0 deploy --dry-run
npx wrangler@4.177.0 dev
```

Do not run bare `mkdocs build` without Gradle; `docsBuild` generates the changelog page and Dokka output first.

## Frontmatter and DOCS_MAP sync

Every site page listed in `mkdocs.yml` `nav:` requires YAML frontmatter with a concise `description` (1 to 3 sentences). Snippets under `mkdocs/includes/` have no frontmatter.

```yaml
---
description: Concise summary of what this page covers.
---
```

After adding, moving, or updating descriptions, sync `DOCS_MAP.md`:

```bash
.gradle/docs-python/bin/python3 skills/project-docs/scripts/sync_docs_map.py
.gradle/docs-python/bin/python3 skills/project-docs/scripts/sync_docs_map.py --check
```

## Writing rules

- Verify every class name, signature, CLI flag, config key, and default value against source code before editing.
- Keep one canonical page per fact and cross-link from other pages rather than repeating tables or commands.
- Use lowercase hyphenated filenames (`my-guide.md`), sentence-case headings (`#` through `###`), active voice, plain words, and concise table cells (under ~100 characters so `mkdocs-llmstxt` avoids wide padding).
- Keep `Related docs` to at most three links not already linked in the body.
- Follow the Diataxis directories: `getting-started/`, `how-to/`, `concepts/`, `reference/`, `modules/`, `samples/`, `contributing/`.
- Never remove or rename a published page URL without checking inbound links and external README anchors.

## Related docs

- [Development setup](development-setup.md)
- [Publishing artifacts](publishing.md)
