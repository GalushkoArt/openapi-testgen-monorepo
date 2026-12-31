---
description: Release and publishing guide for Maven Central, Gradle Plugin Portal, npm CLI packages, and GitHub Releases using the manual release workflows.
---

# Publishing artifacts

Releases are manual and two-stage:

1. The **Release Candidate** workflow builds, tests, and packages signed-off artifacts without publishing.
2. The **Manual Release Publication** workflow (`.github/workflows/release-publish.yml`) publishes one target per dispatch (`maven-central`, `gradle-plugin`, `npm`, or `github-release`) after verifying a green release-candidate run for the exact same commit on `main`.

Prerequisites: Java 21, an ASCII-armored GPG signing key whose public key is published to a keyserver (`gpg --keyserver keyserver.ubuntu.com --send-keys KEY_ID`), a verified `art.galushko` namespace on Maven Central Portal, Gradle Plugin Portal API keys, and npm access to `@openapi-testgen`.

## Release checklist

### 1. Prepare and verify locally

Check that the `deregex` version in `gradle/libs.versions.toml` is [on Maven Central](https://central.sonatype.com/artifact/art.galushko.deregex/deregex). A copy in `~/.m2/repository` hides a missing release from local builds.

Update `openapi-testgen` in `gradle/libs.versions.toml`, add the matching `## <version>` section to `CHANGELOG.md`, and run preflight:

```bash
VERSION="0.13.0"
./scripts/release-preflight.sh "$VERSION" --allow-dirty

# Metadata only:
./scripts/release-preflight.sh "$VERSION" --skip-gradle --allow-dirty

# Include GraalVM native tests:
./scripts/release-preflight.sh "$VERSION" --include-native --allow-dirty
```

Preflight checks the version catalog, changelog heading, aggregate `./gradlew build`, `:cli:testFatJar`, `docsBuild`, and `./scripts/compat-check.sh`.

### 2. Commit and merge to `main`

Merge the release commit to `main` without creating a tag. The final `github-release` job creates the tag only after all registries are public.

### 3. Run Release Candidate workflow

Dispatch **Release Candidate** from the release commit on `main` with `version` (matching `libs.versions.toml`) and `run_npm_matrix: true`. Record the workflow run id and inspect the uploaded artifacts:

- `github-release-assets-<version>`: JVM ZIP, four native platform ZIPs (`linux-amd64`, `linux-arm64`, `macos-arm64`, `windows-amd64`), and `SHA256SUMS`.
- `npm-tarballs-<version>`: ready-to-publish `.tgz` files.

### 4. Publish registries via Manual Release Publication

Dispatch **Manual Release Publication** once per target with the same `version` and `release_candidate_run_id`:

1. `maven-central`: uploads signed modules in manual-release mode (`automaticRelease = false`). Review the validated deployment at [central.sonatype.com/publishing/deployments](https://central.sonatype.com/publishing/deployments), click **Publish**, and wait until all modules resolve on `repo1.maven.org` (~30 minutes).
2. `gradle-plugin`: verifies all Maven Central modules are public, then publishes to the Gradle Plugin Portal.
3. `npm`: downloads `npm-tarballs-<version>` and publishes native packages before `@openapi-testgen/cli`. See [npm publishing](npm-publishing.md).
4. `github-release`: verifies Maven Central, Plugin Portal, and npm availability, creates the git tag and GitHub Release from the `## <version>` section of `CHANGELOG.md`, attaches the ZIPs and `SHA256SUMS`, and dispatches **Docs Deploy** from the tag.

`gradle-plugin` and `npm` may run in either order once Maven Central is public.

## CI secrets (`release` and `docs` environments)

| Environment | Secret | Target |
|---|---|---|
| `release` | `MAVEN_CENTRAL_USERNAME`, `MAVEN_CENTRAL_PASSWORD` | Maven Central Portal |
| `release` | `SIGNING_KEY`, `SIGNING_KEY_PASSWORD` | GPG artifact signing (ASCII-armored private key) |
| `release` | `GRADLE_PUBLISH_KEY`, `GRADLE_PUBLISH_SECRET` | Gradle Plugin Portal |
| `release` | `NPM_TOKEN` | npm registry |
| `docs` | `CLOUDFLARE_ACCOUNT_ID`, `CLOUDFLARE_API_TOKEN` | Cloudflare Workers Static Assets (`docs.galushko.art/openapi-test-generator*`) |

Create both environments with required reviewers before the first run that uses them. GitHub creates a missing environment without protection rules or secrets. **Docs Deploy** builds the site in a job without secrets, and only its deploy job uses the `docs` environment.

Create `CLOUDFLARE_API_TOKEN` from the **Edit Cloudflare Workers** template scoped to the account and the `galushko.art` zone only (without Cloudflare Pages permissions). Deploying the `openapi-test-generator-docs` Worker does not affect other paths on `docs.galushko.art`.

## Dry runs and local Maven verification

These commands stay local and do not upload artifacts to public registries:

```bash
VERSION="0.13.0"

# Publish all modules to ~/.m2/repository (signing is skipped when signingInMemoryKey is unset)
./gradlew publishAllToMavenLocal

# Print Maven Central publish tasks without uploading, or verify one module locally
./scripts/publish-to-maven-central.sh --dry-run
./scripts/publish-to-maven-central.sh --local --module core

# Local dry run of GitHub release packaging
./scripts/package-github-release-assets.sh "$VERSION" --allow-missing-native
```

## Manual publishing to public registries (recovery)

To publish from a developer machine instead of GitHub Actions:

- `./scripts/publish-to-maven-central.sh` reads only `ORG_GRADLE_PROJECT_mavenCentralUsername`, `ORG_GRADLE_PROJECT_mavenCentralPassword`, `ORG_GRADLE_PROJECT_signingInMemoryKey`, and `ORG_GRADLE_PROJECT_signingInMemoryKeyPassword` from environment variables.
- If you store credentials in `~/.gradle/gradle.properties` (`mavenCentralUsername`, `mavenCentralPassword`, `signingInMemoryKey`, `signingInMemoryKeyPassword`, `gradle.publish.key`, `gradle.publish.secret`), invoke Gradle directly instead of the shell script.
- For the Gradle Plugin Portal via environment variables, export `GRADLE_PUBLISH_KEY` and `GRADLE_PUBLISH_SECRET`.

```bash
# Uploads signed modules to public Maven Central Portal staging (requires ORG_GRADLE_PROJECT_* env vars)
./scripts/publish-to-maven-central.sh

# Same upload using ~/.gradle/gradle.properties credentials
./gradlew publishAllToMavenCentral

# Publishes to the public Gradle Plugin Portal
./gradlew :plugin:publishPlugins
```

## Troubleshooting

- **Signing failures.** Confirm the ASCII-armored key includes PGP headers, is not expired (`gpg --list-secret-keys`), and matches the passphrase.
- **401/403 upload failures.** Use Maven Central Portal user tokens (not legacy OSSRH credentials) and confirm `art.galushko` namespace verification.
- **Portal validation errors.** Check `description` in `build.gradle.kts`, GPG signature, and Dokka javadoc JAR output.

## Related docs

- [Development setup](development-setup.md)
- [Documentation guide](documentation-guide.md)
