---
description: Build, verify, and publish @openapi-testgen/cli and platform-specific native npm packages from release-candidate tarballs or local builds.
---

# npm publishing

The CLI publishes five packages under `@openapi-testgen`. Native platform packages are `optionalDependencies` of `@openapi-testgen/cli` and must be published before the main package.

| Package | Contents | Platform constraints |
|---|---|---|
| `@openapi-testgen/cli` | Wrapper script and bundled fat JAR (~15 MB compressed) | `node >= 18.0.0` |
| `@openapi-testgen/cli-linux-x64` | Statically linked native Linux x64 binary | `os: ["linux"]`, `cpu: ["x64"]` (no `libc` restriction) |
| `@openapi-testgen/cli-linux-arm64` | Native Linux ARM64 binary | `os: ["linux"]`, `cpu: ["arm64"]`, `libc: ["glibc"]` |
| `@openapi-testgen/cli-darwin-arm64` | Native macOS Apple Silicon binary | `os: ["darwin"]`, `cpu: ["arm64"]` |
| `@openapi-testgen/cli-win32-x64` | Native Windows x64 binary | `os: ["win32"]`, `cpu: ["x64"]` |

## Publish from Release Candidate tarballs (recommended)

Use **Manual Release Publication** with target `npm` for standard releases (see [Publishing artifacts](publishing.md#release-checklist)).

For local recovery, download and extract `npm-tarballs-<version>` from the **Release Candidate** workflow:

```bash
VERSION="0.13.0"
./scripts/publish-npm-tarballs.sh "$VERSION" --tarball-dir ./npm-tarballs --dry-run
./scripts/publish-npm-tarballs.sh "$VERSION" --tarball-dir ./npm-tarballs --yes
```

The script enforces native-first ordering and prints a dry-run plan unless `--yes` is passed.

## Build packages locally

Versions come from `openapi-testgen` in `gradle/libs.versions.toml` (or pass `"$VERSION"` explicitly to `build-packages.sh`).

```bash
VERSION="0.13.0"

# Build the fat JAR first, then prepare the main npm package
./gradlew :cli:shadowJar
./npm/scripts/build-packages.sh "$VERSION"

# Optional: build and stage a local native binary (example: Linux x64).
# Static Linux x64 release binaries require a GraalVM musl toolchain plus -Pstatic-linux.
./gradlew :cli:testDistributions -Pstatic-linux
mkdir -p cli/build/native-artifacts/native-linux-x64
cp cli/build/native/nativeCompile/openapi-testgen cli/build/native-artifacts/native-linux-x64/
NATIVE_DIR="cli/build/native-artifacts" FAT_JAR_DIR="./cli/build/libs" ./npm/scripts/build-packages.sh "$VERSION"

# Verify package layout and pack tarballs
./npm/scripts/verify-packages.sh
mkdir -p cli/build/npm-tarballs
for pkg in cli-linux-x64 cli-linux-arm64 cli-darwin-arm64 cli-win32-x64 cli; do
  if [[ -d "cli/build/npm/$pkg" ]]; then
    npm pack "cli/build/npm/$pkg" --pack-destination cli/build/npm-tarballs
  fi
done
```

Authenticate before local publishing with `npm login --scope=@openapi-testgen`.

## Test against a local Verdaccio registry

Mount the repository's `.github/verdaccio/config.yaml` (which allows local `@openapi-testgen/*` publishing and large native tarballs up to 200 MB) and use an isolated npm config file so global npm settings stay untouched:

```bash
docker run -d -p 4873:4873 --name verdaccio \
  -v "$(pwd)/.github/verdaccio/config.yaml:/verdaccio/conf/config.yaml:ro" \
  verdaccio/verdaccio:7.2.1
until curl -fsS http://localhost:4873/-/ping > /dev/null; do sleep 1; done

VERDACCIO_TOKEN="$(curl -fsS -X PUT \
  -H "Content-Type: application/json" \
  -d '{"name":"local-test","password":"local-test-password","type":"user"}' \
  http://localhost:4873/-/user/org.couchdb.user:local-test | jq -er '.token')"

NPM_CFG="$(mktemp)"
cat <<EOF > "$NPM_CFG"
registry=http://localhost:4873
//localhost:4873/:_authToken=$VERDACCIO_TOKEN
EOF

for pkg in cli-linux-x64 cli-linux-arm64 cli-darwin-arm64 cli-win32-x64 cli; do
  if [[ -d "cli/build/npm/$pkg" ]]; then
    (cd "cli/build/npm/$pkg" && npm publish --access public --userconfig "$NPM_CFG")
  fi
done

npm install -g @openapi-testgen/cli --registry http://localhost:4873 --userconfig "$NPM_CFG"
openapi-testgen --version

rm -f "$NPM_CFG"
docker stop verdaccio && docker rm verdaccio
```

## Troubleshooting

- **Version conflict.** Bump `openapi-testgen` in `gradle/libs.versions.toml`, rebuild with `./npm/scripts/build-packages.sh`, and republish.
- **Auth failure.** Re-run `npm login --scope=@openapi-testgen` and verify with `npm whoami`.
- **Oversized package.** Inspect contents with `npm pack --dry-run` (fat JAR compresses to ~15 MB).
- **Native binary errors.** Check `os`/`cpu`/`libc` metadata in `package.json`, executable permissions (`chmod +x`), and test `./cli/build/npm/<pkg>/bin/openapi-testgen --version`.

## Related docs

- [Publishing artifacts](publishing.md)
- [Installation](../getting-started/installation.md#cli-via-npm)
