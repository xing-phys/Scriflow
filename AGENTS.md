# Repository workflow

## Keep routine work lightweight

- Run the full regression suite (`bash scripts/test.sh`) **only when preparing a release**. Completing a task, committing, or pushing does not by itself start release preparation.
- For small fixes, run the smallest check that verifies the affected behavior. Use focused tests for code changes, a targeted preview for UI tweaks, and a diff review for documentation. Expand targeted checks only when the change or a failure warrants it.
- Read only relevant files and keep command output concise. Reuse recent results when the relevant code is unchanged. Avoid repeated builds, screenshots, and emulator runs.
- Skip version bumps, signed APK builds, and release approval requests for routine fixes unless the owner requests them or release preparation is underway.

## Commits and releases

- Use `MAJOR.MINOR.PATCH` versions. Choose the base version for the release scope: PATCH for a separate bug-fix release, MINOR for a new-feature release. Fixes within an ongoing alpha/beta/rc cycle may increment only the prerelease number (for example, `0.36.1-alpha.1` → `0.36.1-alpha.2`); a new task does not itself require a PATCH bump. Increase Android versionCode for every published APK and never rewrite published release tags.
- After completing each agreed task, validate the changes, git commit, and git push before starting the next task, unless the user explicitly asks otherwise.
- Deliver installable APKs using the existing permanent release signing key through `scripts/build-release.sh`. Verify against `release-signing-certificate.sha256`; do not offer debug-signed or unsigned APKs for tablet updates.
- Before releasing, summarize the changes and verification results for the owner, state the recommended release version, and include screenshots when practical for visible changes. Explicitly ask the owner to approve both the release version and publication, and wait for both approvals before publishing. When the owner has requested a specific version, use it as the target and include it in the approval request.
- Target ARM64 only for release APK development, builds, and testing.
- After approval, publish only the signed ARM64 APK as `scriflow-<version>.apk` and its matching checksum as `scriflow-<version>.apk.sha256` on GitHub. Use these exact filenames so **Settings → About → Check for updates** can find the smaller download. Use an alpha prerelease for features awaiting tablet testing unless the owner requests a different release stage. Explicit approval also applies to updating an existing release or adding release assets.
