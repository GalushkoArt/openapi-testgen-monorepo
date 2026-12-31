---
description: Entry point for Dokka-generated HTML API reference docs across all public modules.
---

# API reference

Dokka generates HTML API documentation for every public module and publishes it under this site.

## Modules

- [All modules (combined)](../api/index.html)
- [core](../api/core/index.html)
- [model](../api/model/index.html)
- [example-value](../api/example-value/index.html)
- [generator-template](../api/generator-template/index.html)
- [pattern-value](../api/pattern-value/index.html)
- [pattern-support](../api/pattern-support/index.html)
- [distribution-bundle](../api/distribution-bundle/index.html)
- [plugin](../api/plugin/index.html)
- [cli](../api/cli/index.html)

## Regenerate locally

```bash
./gradlew dokkaHtmlAll
./gradlew :core:dokkaGenerateHtml
```
