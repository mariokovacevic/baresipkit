# Releasing the Swift package

How **Release iOS** (`.github/workflows/release-ios.yml`) publishes a version. Versioning and the
pull request that prepares a release are in [Releasing.md](../Releasing.md).

## What the workflow does

Run **Release iOS** from the Actions tab on the default branch with the version. **Dry run** is on by
default: it performs every check, assembles every asset and uploads them as a workflow artifact
named `release-<version>`, and publishes nothing. Review that artifact, then run the workflow again
with dry run off.

1. **Checks** the version's shape, that the run is on the default branch, that `VERSION` matches,
   that `CHANGELOG.md` has a dated section and a link for the version, and that the latest CI run
   for the commit succeeded.
2. **Takes the XCFramework that CI built and tested** for that commit (the
   `BaresipKitCore.xcframework` artifact of the CI run, `MODULE_SET=default`), instead of
   building a new one, and checks its SwiftPM checksum.
3. **Assembles** the other assets:
   - `BaresipKitCore-licenses.zip`: BaresipKit's `LICENSE`, `LICENSES/` and
     `THIRD_PARTY_NOTICES.md`.
   - `BaresipKitCore.spdx.json`: an SPDX 2.3 SBOM from `Scripts/sbom.py`, listing the pinned
     components, the patches applied to them and the SHA-256 of the XCFramework.
   - `checksum.txt`: the SwiftPM checksum.
   - `SHA256SUMS`: the SHA-256 of every other asset.
   - Release notes: the version's section of `CHANGELOG.md` and the CI run that built the
     XCFramework.
4. Without dry run, from here on:
   - **Attests** the provenance of the assets (`actions/attest-build-provenance`). Check an
     asset with `gh attestation verify <file> --repo mariokovacevic/baresipkit`.
   - Creates a **draft** release `v<version>` with the assets.
   - Creates a release commit that sets `coreReleaseURL` and `coreReleaseChecksum` in
     `Package.swift`, **tags it** `v<version>` and pushes **only the tag**. The default branch
     keeps an empty URL, so it always builds the core from source; only the tag points SwiftPM at
     the published binary.
   - **Checks** the draft against the tag: every asset is there, `SHA256SUMS` matches, and the
     tagged `Package.swift` names this release's URL and the asset's checksum.
   - **Publishes** the release.
   - **Assembles the Swift distribution package** and publishes it in
     `mariokovacevic/baresipkit-swift`, see below.

## The distribution repository

SwiftPM clones a whole repository and cannot skip folders, so an app that depends on this
repository would download the Android code too. Swift users therefore depend on
`https://github.com/mariokovacevic/baresipkit-swift` instead. Nothing is developed there: only
this workflow writes to it, and BaresipKit stays one repository.

`Scripts/assemble-distribution.sh` builds the package from an allowlist: `Apple/Sources`,
`LICENSE`, `LICENSES/`, `THIRD_PARTY_NOTICES.md` and `CHANGELOG.md`, plus a `Package.swift` and a
`README.md` made from the templates in `Apple/Distribution/`. The `Package.swift` points at the
release asset of this repository (URL and checksum), has no local core path, no
`BARESIPKIT_LOCAL_CORE` and no test target, and the script refuses to finish if the result holds
a symbolic link, an `Android/`, `Core/`, `Examples/` or `Tools/` folder, a Gradle or Kotlin file,
or a reference to a file outside the package. The script also fails when the template falls
behind `Package.swift`: change a target in both.

The package is assembled and checked before the release is published, so a defect in it costs
nothing. After the release is published, the workflow writes **one commit per version** on `main`
of the distribution repository (its message names the commit and the run it was assembled from) and tags
it `v<version>`, with one atomic push. The binary stays a release asset of this repository.

- **A run of the same version again** never replaces a tag. If `v<version>` exists in the
  distribution repository with exactly the contents this run assembles, the run leaves it; with
  other contents, it fails.
- **A dry run** assembles the package and uploads it as the workflow artifact
  `swift-distribution-<version>`, and pushes nothing.
- **Every pull request** assembles the package with the XCFramework of the macOS job, checks it,
  builds it for the simulator and a device, and builds a clean package that depends on it as
  `baresipkit-swift` (the **Swift distribution package for iOS** job).

### Set up once

1. Create the empty repository `mariokovacevic/baresipkit-swift` with `main` as its default
   branch, no README, no license file. It may stay private while only you use it (Xcode then
   uses your Git credentials); make it public before anyone else installs the package. This
   repository must be public as long as the XCFramework is a release asset here, because SwiftPM
   downloads binary targets without credentials.
2. Make a key pair that is used for nothing else:
   `ssh-keygen -t ed25519 -N "" -C "baresipkit release" -f baresipkit-swift-deploy`.
3. In `baresipkit-swift`: Settings > Deploy keys > Add deploy key, paste
   `baresipkit-swift-deploy.pub` and tick **Allow write access**.
4. In this repository: Settings > Secrets and variables > Actions > New repository secret, name
   `SWIFT_DIST_DEPLOY_KEY`, value the content of `baresipkit-swift-deploy` (the private key).
   Delete both key files afterwards.
5. Run **Release iOS** as a dry run and check the artifact `swift-distribution-<version>`.

A real run checks the secret and proves write access before it publishes anything: it pushes an
empty throwaway tag `preflight-<run id>` to the distribution repository and deletes it. It is a
tag and not a branch because GitHub refuses to delete the default branch, and the first branch
pushed to an empty repository becomes the default branch.

## Resuming a failed run

- **Failed before the tag was pushed:** run the workflow again with the same version. It replaces
  the draft release.
- **Failed after the tag was pushed:** run it again with the same version. It finds the tag, skips
  assembling, checks the draft against the tag, publishes it and then the distribution package.
- **The release or an asset was deleted after the tag was pushed:** the tagged `Package.swift`
  can no longer be satisfied, because a new zip has a different checksum. Delete the tag
  (`git push --delete origin v<version>`) and run the workflow again, or release a new version.

## How SwiftPM resolves the core

In the distribution repository the manifest always names the release asset. In this repository:

`Package.swift` uses `Core/Build/out/BaresipKitCore.xcframework` when `coreReleaseURL` is empty, which
is always the case on the default branch, or when the environment variable
`BARESIPKIT_LOCAL_CORE` is `1`. Otherwise, at a release tag, it downloads the release asset and
verifies its checksum. An app that depends on a version therefore always gets the binary that
was published for it, even if a local `Core/Build/out` exists in a checkout of that tag.

## Not covered

- The XCFramework is a plain zip verified by its SwiftPM checksum and attestation. It is not
  code-signed.
