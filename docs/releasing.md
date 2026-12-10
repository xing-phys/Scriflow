# Preparing a Scriflow release

The signed build normally stages its APK under `build/releases`. To prepare a
local, unpublished variant without replacing an existing artifact, set
`SCRIFLOW_RELEASE_OUTPUT_DIR` to a different directory when invoking
`scripts/build-release.sh`. Do not publish a different APK under an existing
release version or tag.

The local build workflow prepares artifacts without publishing or installing
them. The first public beta, [0.28.0-beta.1](https://github.com/xing-phys/Scriflow/releases/tag/v0.28.0-beta.1),
was published as **Scribblow** on 2026-10-26 after the owner's tablet acceptance.
**Scriflow 0.28.0-beta.2** was published on 2026-10-26 with the owner’s explicit
authorization. **Scriflow 0.29.0-dev.2** follows on the same date after the owner's
tablet acceptance and explicit release authorization. Publishing is a separate
step described below.

**Scriflow 0.29.0-dev.3** is an explicitly authorized development prerelease
of the floating dock/status UI update. No tablet is connected for this release;
physical acceptance remains pending and is disclosed in the release notes.

**Scriflow 0.30.0-dev.1** is the next explicitly authorized development
prerelease, adding paper sizes, zoom, and screen orientation settings. No tablet
is connected for this release either; physical acceptance remains pending.

## Version numbering

Use **MAJOR.MINOR.PATCH**, choosing the base version for the release scope:
PATCH for a separate bug-fix release, MINOR for a new-feature release (starting
PATCH at zero). Within an ongoing alpha/beta/rc release cycle, a fix may simply
increment the prerelease number while keeping the base version unchanged.
For example, 0.36.1-alpha.1 → 0.36.1-alpha.2 does not require 0.36.2-alpha.1.
A separate task or commit is not, by itself, a reason for a PATCH bump.

This follows [Semantic Versioning's prerelease distinction](https://semver.org/#spec-item-9).
SemVer also permits flexibility during [0.y.z initial development](https://semver.org/#spec-item-4);
the patch/minor conventions above are the project's release-scope policy,
not an additional SemVer requirement on each development task.

Android versionCode is independent and must increase for every published APK,
including prerelease-only increments. Published tags and assets remain
immutable; do not rename older releases to retrofit this policy.

The earlier 0.36.0-alpha.1 through alpha.5 labels distinguished AI prerelease
builds. Keeping their base unchanged was permissible during that alpha cycle.
The resize correction was published as **0.36.1-alpha.1**, versionCode **88**;
that base bump was a release choice, not a requirement for an alpha fix.
Further fixes in this cycle can use 0.36.1-alpha.2, alpha.3, and so on. A later
separate bug-fix release could use 0.36.2; a new-feature release could use 0.37.0.
The release builder rejects version labels outside the stable/alpha/beta/rc
format. Stable promotion removes the prerelease suffix from its base version;
it does not arbitrarily change the patch number or signing identity.

## Before publishing

**0.49.0-rc.1** (versionCode **132**) adds browser downloads, larger notebook
previews, time-based unnamed notes and notebook-identity-safe workspace restore.
It also adds Settings → About and verified in-app update installation. Validate
browser transfers, collisions, interruption and Files access, together
with naming and shelf layouts on the connected MatePad. Publish the permanent-key
APK and checksum as the requested RC; retain 0.33.2 as Latest stable.

**0.48.0-beta.5** (versionCode **131**) fixes delayed reading-view updates and
refines page-information and bookshelf controls. Verify live note/PDF redraws
while the panel remains open, crop and contrast, thumbnail image/name/date
actions, and list overflow icons. Physical MatePad and e-ink acceptance remain
pending.

**0.48.0-beta.4** (versionCode **130**) refines shelf thumbnails, reading and
page-information controls, and retains an active cast across screen sleep when
Android allows it. Validate Files-based PDF/ebook opening, multi-choice reading
settings, cast pause/resume and private-frame clearing. Build and publish the
signed APK and checksum; physical MatePad and e-ink acceptance remain pending.

**0.48.0-beta.3** (versionCode **129**) refines bookshelf/chat/contents
controls and remembers per-site microphone decisions. Verify bookshelf history,
selected chat and floating layout, Files and Trash icon bars, note/PDF contents,
and Allow/Block in Settings. Build and publish the signed APK and checksum;
physical MatePad and e-ink acceptance remain pending.

**0.48.0-beta.2** (versionCode **128**) refines shared dialogs in the ongoing
beta cycle. Verify chat history, note/PDF outline actions, list dialogs,
reading settings and ebook panels, including cancellation and confirmation.
Build and publish the signed APK and checksum; retain 0.33.2 as Latest stable.
Physical MatePad and e-ink acceptance remain pending.

**0.43.0-alpha.2** (versionCode **118**) improves lecture casting without
putting pixel/encoding work in the pen/UI heap. Validate the private process,
input-aware/readback budgets, idle suspension, waiting-frame authorization and
16-viewer control responsiveness, decode-before-swap/corrupt-frame recovery,
private/background focus and controller death, source-size/rotation and all
existing lifecycle cases. Run host/browser regressions and Android lint/builds,
then build with the permanent key. Commit/push and publish the signed APK and
checksum as an immutable alpha, retaining 0.33.2 Latest stable. The owner
confirmed initial casting works; physical dashed-line latency and lecture
performance require retesting. Do not infer hardware latency from emulator timings.

**0.43.0-alpha.1** (versionCode **117**) adds password-protected local Wi-Fi
screen casting. Validate real-socket authentication, independent browser
sessions, expiry, throttling, malformed requests and stale encoders; the
bundled viewer in desktop/mobile Chromium; actual Android consent, capture,
rotation, private Settings, background/focus pause, Stop, Wi-Fi loss and
screen-off cleanup. Run host regressions and Android lint/builds, then use
the permanent release key through `scripts/build-release.sh`. Commit/push and
publish the verified signed APK/checksum as an alpha before owner testing;
retain 0.33.2 Latest stable. Disclose trusted-Wi-Fi HTTP, view-only/IPv4 scope,
and pending physical Huawei ink, performance, Safari and real LAN acceptance.

**0.42.0-alpha.3** (versionCode **116**) puts ebooks on the main shelf and uses
native floating corner bars plus the movable icon toolbox. Validate existing
imports without reimport, list/thumbnail modes, mixed selection, name/folder/
Trash persistence and original/state preservation, plus the full-screen reader,
actual toolbox movement and font menus, reflow and native handwriting/PDF-copy
workflows. Publish the permanently signed APK/checksum as an alpha before owner
testing and retain 0.33.2 Latest stable. Preserve existing release tags.

**0.42.0-alpha.2** (versionCode **115**) fixes CBZ title suffix accumulation
and connects native font/layout choice dialogs. Keep the alpha.1 source tag immutable;
publish alpha.2 as the first ebook APK, with the permanent key and checksum.
Verify a comic title across repeated openings, touch-selected font/size settings
and saved state, the format/layout/security regressions and signed APK.
Keep 0.33.2 Latest stable.

**0.42.0-alpha.1** (versionCode **114**) adds offline ebook reading and
passage-linked native handwriting, plus fixed-view PDF copies. Validate EPUB,
MOBI/KF8/AZW3, FB2/FBZ, CBZ, HTML/TXT and bundled DjVu in the actual Gecko reader;
font and orientation changes, restored text anchors, imported fonts, linked
notebook creation, a nonblank PDF copy, DRM rejection and offline isolation.
Run host regressions and Android lint/builds. Publish the permanently signed APK
and checksum as an alpha before owner testing; verify the pinned certificate,
source/tag and downloaded bytes. Keep 0.33.2 Latest stable. Physical Huawei pen,
e-ink, representative owner books and large-book acceptance remain pending.
See [Books and adjustable text](ebook-reading.md).

**0.41.0-alpha.1** (versionCode **113**) adds a shared-storage file manager.
Validate real-file copy/move/rename/delete, collision preflight, cancellation,
Unicode and hidden files, root boundaries and symbolic links, plus Android 10
permission denial/grant, navigation, selection, rotation and open/share flows.
Build with the permanent key through `scripts/build-release.sh`, verify the
pinned certificate, and publish the signed APK/checksum as an alpha before
owner testing. Keep 0.33.2 Latest stable. Physical Huawei storage permissions,
removable storage and e-ink acceptance remain pending. See [Tablet files](file-manager.md).

**0.37.0-alpha.3** (versionCode **91**) protects native handwriting across rapid
strokes and pending native completions. Hold optional paper/history/chat/clock/
inactive-note updates until a 300 ms quiet interval, coalesce obsolete notices,
and cancel retired owners. Retain the native input/brush path, immediate stroke
saving, explicit edit/navigation barriers, format 8 and chat archive format 1.
Validate fake-clock races and actual production callbacks, full host/browser/PDF
regressions and Android debug/release lint/builds. Publish the permanently signed
APK and checksum before tablet testing; verify the pinned certificate, exact
source/tag and downloaded bytes. Keep 0.33.2 Latest stable. Automated scheduling
checks do not establish physical pen latency or native/e-ink acceptance.

**0.37.0-alpha.2** (versionCode **90**) refines the current multi-chat alpha UI.
Move New chat and History to the toolbox tray, remove the chat settings shortcut,
move model selection below the composer and use an icon-only action beside the
message field. Validate history without a visible window, confirmed deletion
after dismissal, draft flushing, model contact ordering and Send/Stop/Retry/Save
states. Publish the permanently signed APK and checksum before owner testing;
retain the data formats and 0.33.2 Latest stable. This refinement increments
only the alpha number within the current release cycle.

**0.37.0-alpha.1** (versionCode **89**) is a new-feature release for multiple
floating chats. Notes and chats share corner gestures, outline resizing,
position/size menus and toolbox trays. Validate independent session/request
ownership, single ownership of reopened history, minimize/restore, all docking
directions, Activity restoration and native exclusions for every visible window.
Publish the permanently signed APK and checksum before owner testing; verify
downloaded bytes, version and pinned signer. Retain notebook/backup format 8,
chat archive format 1 and 0.33.2 Latest stable. Physical multi-window/IME/stylus
acceptance remains pending without the owner's tablet.

**0.36.1-alpha.1** (versionCode **88**) fixes the AI resize frame by drawing its
four edges inside a separate clipped popup viewport. Test border pixels after
growth/shrink and clipping flags alongside existing anchored geometry tests.
Publish the permanently signed alpha APK and checksum before owner testing;
keep 0.33.2 Latest stable and all data formats unchanged. The tablet is unavailable,
so do not claim the reported Huawei behavior was physically reproduced or verified.

**0.36.0-alpha.5** (versionCode **87**) replaces Model ID/Manage controls with
an inline name-only model list and per-model settings gears. Prefill parameters
automatically, support durable manual overrides and reset to fetched defaults.
Publish the signed alpha before owner testing; keep 0.33.2 Latest stable,
format 8 and chat archives unchanged. Verify source/tag, permanent signer and
downloaded assets. Physical and live-account acceptance remain pending.

**0.36.0-alpha.4** (`versionCode` **86**) adds selected model profiles with
automatic provider specifications, supported thinking efforts and bounded
request budgets. Retain saved chat sessions, format 8 and the permanent signer.
Publish the signed alpha APK and checksum before owner testing; keep 0.33.2
Latest stable. Verify source/tag, certificate and downloaded bytes. Disclose
OpenAI's credential-free public documentation requests, provider-default
fallbacks and pending tablet/live-provider acceptance.

**0.36.0-alpha.3** (`versionCode` **85**) adds independently saved AI sessions,
fresh chats by default, and history with reopen/delete actions. Import older
conversations and retain notebook/backup format 8. Publish the permanently
signed APK and checksum before owner testing; keep 0.33.2 Latest stable. Verify
the exact source/tag, certificate and downloaded assets. Automated session and
renderer checks do not replace physical tablet or live-provider acceptance.

**0.36.0-alpha.2** (`versionCode` **84**) adds the requested resize fixes,
model fetching and selection-to-chat actions. Publish the signed APK and
checksum as an alpha before owner testing. Keep 0.33.2 Latest stable; disclose
model-dependent image support and pending physical/live-provider acceptance.
Chat files now write version 2 with images while reading version 1; notebook
and backup format 8 is unchanged. Verify tag/source, signer and downloaded assets.

Implemented features awaiting the owner's testing must be published as alpha
prereleases with a signed APK and checksum on GitHub. Tablet acceptance follows
publication; do not make it a prerequisite for an alpha download.

**0.36.0-alpha.1** (`versionCode` **83**) follows the owner's correction of the
AI build's release label and instruction to release before tablet testing.
Promote dev.1 with version/documentation changes only. Compare all DEX bytes
against the verified dev.1 APK, retain the permanent signer and format 8,
publish the alpha APK and checksum, and verify the exact tag/source commit and
downloaded assets. Keep 0.33.2 as Latest stable. No new device or live-provider
acceptance is claimed.

**0.36.0-dev.1** (`versionCode` **82**) publishes the floating AI chat build
after the owner's GitHub release follow-up on 2026-11-01. Tag exact APK source
commit `be8e4f32881e0aa85b83598ae9febe08920d5b63`; subsequent release records
change documentation only. Keep this a development prerelease and retain
0.33.2 as Latest stable. Attach only the permanently signed APK and its checksum,
then download and compare both assets. Disclose optional AI network access,
provider data/usage policies, and pending tablet/live-account acceptance.

**0.35.0-alpha.1** (`versionCode` **74**) follows the owner's explicit request
for PDF cropping, single-page reading, Eudic word lookup and contrast, followed
by GitHub publication with version selection delegated. Publish as an alpha
prerelease because the new interactions lack tablet acceptance. Retain format 8
and the permanent signer; keep **0.33.2** as Latest stable. Validate host/browser
regressions, real PDF text geometry, debug/release lint/builds, exact source/tag,
and downloaded signed release assets. Disclose text-layer/Eudic requirements,
display-only crop/contrast, local view preferences outside backups and pending
physical tests. Attach only the verified APK and checksum.

**0.34.0-alpha.1** (`versionCode` **73**) follows the owner's explicit request
on 2026-10-30, delegating the prerelease label. Use alpha because the new Markdown
compiler, native tile display and source-editing input have not had tablet
acceptance. Promote dev.1 with version/documentation changes only; compare DEX
bytes, retain the permanent signer, and publish **v0.34.0-alpha.1** as a GitHub
prerelease, keeping **0.33.2** as Latest stable. Attach only the signed APK and
checksum; verify the tag/source commit and re-download both assets. Disclose
format-8 edits/new backups and pending physical checks in the public notes.

**0.33.2** (`versionCode` **71**) follows the owner's explicit release request
on 2026-10-29 after dev.6, retaining the instruction to continue without the
tablet. Promote dev.6 with version/documentation changes only; verify identical
DEX code and the permanent signer. Publish **v0.33.2** as a normal Latest release
with the signed APK and checksum. Disclose format-7 edits/new backups and pending
physical UI/native/firmware checks. Verify the tag's exact source commit and
re-download both release assets to compare their bytes with the staged files.

**0.33.1** (`versionCode` **64**) follows the owner's explicit GitHub release
request after dev.9, with continued authorization to work without the tablet.
Promote dev.9 with version/release metadata changes only, retain the permanent
signer, and publish **v0.33.1** as a normal Latest release with the signed APK
and checksum. Verify the final host/lint/build results, unchanged compiled
application code, exact source commit and downloaded release bytes. Clearly
distinguish the device-tested optimization candidates through dev.4 from later
UI changes and the final APK, which have no fresh physical validation. The
existing firmware, battery, optical, cover and long-session limits still apply.

**0.33.0** (`versionCode` **54**) follows the owner's request to install/test
through USB, implement the M-Pencil body gesture, audit/optimize the app against
the tablet system, and then release formally. Publish the verified dev.7
implementation with only release metadata changed, after checking the exact
signed stable APK on the connected HMW-W09. Retain the signer/application ID;
publish tag **v0.33.0** as a normal Latest release with only the signed APK and
checksum attached. Disclose page format 6 and the firmware/optical/battery/cover/
long-session limits in the [audit](matepad-audit-0.33.md).

**0.32.0** (`versionCode` **46**) is the first stable release, explicitly
requested by the owner after testing the development candidates on the connected
MatePad. Include all fixes through **0.32.0-dev.4**, retain the permanent signing
identity and data formats, and publish tag **v0.32.0** as a normal GitHub release
marked Latest. Attach only the verified signed APK and checksum. The stable
designation does not extend hardware/firmware support or imply completed
cover-lock, battery or sustained-use validation.

The following entries record earlier development-release decisions.

**0.32.0-dev.1** (`versionCode` **42**) is the compact-layout update for
bookshelf grids, folders/Trash, page insertion and foreground screen-on settings.
The owner explicitly authorizes commit, push and release after automated
verification. Publish as a development prerelease with the permanent signing
identity; tablet installation and acceptance remain pending. Check cover/power sleep and both
orientations on the MatePad before claiming physical acceptance. The library
catalog upgrades to version 2; page and backup formats are unchanged.

**Scriflow 0.31.0-dev.5** (`versionCode` **41**) restores the optimized direct
native AHW live path from `0.30.0-dev.3` after the owner's dev.4 latency report.
Delete the Java-driven second pen and callback bitmap drawing. Preserve PDFs,
stored ink, rotation history, page format and signing identity. Both width
settings use direct AHW; identical pressure across zoom remains unresolved.
Continue the authorized signed APK workflow as a development prerelease. Source
comparison and build tests do not measure physical latency; no tablet is
connected. Staged files: `scriflow-0.31.0-dev.5.apk` and
`scriflow-0.31.0-dev.5.apk.sha256`.

**Scriflow 0.31.0-dev.4** (`versionCode` **40**) preserves rotation history and
adds both requested pen width modes, defaulting to page width. The unchanged
installed native brush receives page-space input in page mode, while screen
mode retains direct AHW with a constant native nib. Publish within the owner's
authorized implementation/push/APK workflow as a development prerelease. Host
contracts and cached firmware analysis do not establish acceptance of the new
live framebuffer bridge; disclose that no tablet is connected. Staged files:
`scriflow-0.31.0-dev.4.apk` and `scriflow-0.31.0-dev.4.apk.sha256`.

**Scriflow 0.31.0-dev.3** (`versionCode` **39**) fixes the owner's blocking
handwriting failure: “Cannot update notebook ink: Could not clip handwriting to
its page.” Draw the complete pressure outline under a Canvas rectangle clip;
remove the fallible boolean path intersection. Rendering errors use “Writing
paused” rather than claiming storage failed. Continue the authorized signed APK
prerelease workflow, with tablet acceptance pending. Staged files:
`scriflow-0.31.0-dev.3.apk` and `scriflow-0.31.0-dev.3.apk.sha256`.

**Scriflow 0.31.0-dev.2** (`versionCode` **38**) follows the owner's PDF testing
feedback on 2026-10-27. It fixes export stream ownership, zoom display tiles,
new-stroke capture geometry, navigation history, external-link confirmation,
and large-PDF import/open overhead. Continue the authorized APK release workflow
as a development prerelease; native handwriting/visual checks and timing on the
tablet remain pending. Preserve the permanent signing identity. Staged files:
`scriflow-0.31.0-dev.2.apk` and `scriflow-0.31.0-dev.2.apk.sha256`.

**Scriflow 0.31.0-dev.1** (`versionCode` **37**) adds PDF notebooks, source
preserving PDF export, editable outlines, and view history. The owner explicitly
requested implementation, commit, push, and APK release on 2026-10-26. Publish
as a development prerelease with physical tablet acceptance pending; no tablet
is connected. Preserve the permanent signing identity. The staged artifacts are
`scriflow-0.31.0-dev.1.apk` and `scriflow-0.31.0-dev.1.apk.sha256`.

- Retain the [MIT License](../LICENSE) and applicable
  [third-party notices](../THIRD_PARTY_NOTICES.md) with source distributions.
- Confirm the permanent application ID, currently `org.eink.inkprobe`, and
  preserve the dedicated release signing identity originally selected for
  Scribblow and retained for Scriflow. Its public certificate SHA-256 is recorded in
  [release-signing-certificate.sha256](../release-signing-certificate.sha256).
  Keep a secure independent backup of the private key and credentials. Future
  updates require signing continuity.
- Preserve the existing development key and verified editable backups before
  migrating any current installation. A new public key cannot silently update
  the app signed by the old development key.
- Keep the README download link current. Any screenshots added should use
  disposable notes rather than personal handwriting or private notebooks.

## Signing configuration

Release signing is explicitly separate from debug signing. Gradle uses these
environment variables:

| Variable | Meaning |
| --- | --- |
| `SCRIFLOW_KEYSTORE` | Existing private keystore path; absolute or relative to the project root |
| `SCRIFLOW_KEY_ALIAS` | Alias of the selected signing key |
| `SCRIFLOW_STORE_PASSWORD` | Keystore password |
| `SCRIFLOW_KEY_PASSWORD` | Signing-key password |

The `SCRIFLOW_*` names are preferred. For existing private setups, a complete
legacy `SCRIBBLOW_*` set is accepted only when **no** `SCRIFLOW_*` variables are
set. Never mix the two variable families. If any new variable is present, all
four new variables must be nonempty; legacy values cannot fill missing entries.

With **neither family** set, `assembleRelease` produces
`app/build/outputs/apk/release/app-release-unsigned.apk`. With **all four** set,
it produces signed `app/build/outputs/apk/release/app-release.apk`. Any partial
configuration fails, including empty values. The release helper requires all
four; it never falls back to a development key or silently creates a key.

Keep the keystore and credentials out of source control. `signing.env.example`
contains placeholders only. For a local setup, copy it into ignored `.tools/`
and fill in the real values privately:

```bash
mkdir -p .tools
cp signing.env.example .tools/signing.env
chmod 600 .tools/signing.env
```

Edit `.tools/signing.env`, keeping values valid shell assignments. Quote passwords
as shell literals; use single quotes for values containing `$` or backticks so
loading the file does not expand them. Then load it in your shell:

```bash
set -a
source .tools/signing.env
set +a
```

Do not paste credentials into issue reports, command histories, tracked files,
or public build logs. Keep the permanent private key in a protected location
with an independent recovery copy.

The owner's local release setup uses `.tools/release-signing/scribblow-release.keystore`
with its existing alias `scribblow`, and `.tools/signing.env`. The filename
and alias deliberately retain the former name: preserving the same key is what
allows Scriflow to update the public Scribblow beta. The local environment file
now uses `SCRIFLOW_*` variables. Restore these private files on a new computer
and adjust the keystore path if necessary; do not generate a replacement key
for public updates. These files are ignored by Git and restricted to the owner.
The public fingerprint file is safe to include in the repository;
the release helper checks that the configured key matches it. Contributors can
build unsigned release APKs without possessing the permanent key.

## Version numbers

The current prerelease is **0.41.0-alpha.1**, Android `versionCode` **113**,
adding shared tablet file management while preserving the PDF import, browser
continuity, saved reading positions and coordinated note/chat/tool layers. It retains the
existing notebook/backup formats (8, or 9 for individually sized Markdown) and
chat archive compatibility from 0.39. New website snapshots use self-contained HTML and NWS2 metadata, outside
notebook backups; NWS1/MHTML archives remain readable. Versions 1–7 remain readable
unchanged; APKs before 0.34 cannot read format-8 pages or backups. Alpha status
reflects pending physical acceptance of writing, e-ink composition and recent UI
features; scheduling regressions do not measure physical pen-to-ink latency.

Choose a release series for the agreed scope, not for each chat or task. New
features use MINOR; a separate bug-fix release uses PATCH. Fixes and refinements
within the ongoing browser alpha advance its suffix, such as
`0.40.0-alpha.1` → `0.40.0-alpha.2`. After `0.40.0` is stable, separate fixes
would use `0.40.1`, `0.40.2`, and so on. Every published APK still receives a
higher Android versionCode, independently of the semantic version. Never
rewrite published tags.

The latest stable release is **0.33.2**, Android `versionCode` **71**,
including all changes through **0.33.2-dev.6** (`versionCode` **70**). The previous
stable is **0.33.1** (`versionCode` **64**); **0.33.0** used code 54 and **0.32.0**
used code 46. Promotion retains dev.6's compiled application code and permanent
signing identity. Format 7 begins with dev.5 and is the first public format-7
release in 0.33.2. Existing versions 1–6 read without mutation; edits and new
editable backups require this version (or dev.5+) to reopen. Physical acceptance
of the exact stable APK and recent UI changes remains pending.

Earlier releases are historical records. Direct native handwriting was restored
in **0.31.0-dev.5** (code 41); **0.31.0-dev.4** (code 40) added rotation history
and pen modes, but its manual page-mode drawing was rejected for latency.
**0.31.0-dev.3** (code 39) fixed handwriting clipping; **0.31.0-dev.2** (code 38)
fixed PDF/ink regressions; **0.31.0-dev.1** (code 37) added PDF notebooks/outlines.
The previous
**0.30.0-dev.3** (`versionCode` **36**) synchronized screen direction across the app. Version
**0.30.0-dev.2** (`versionCode` **35**) added page outlines, direct sensor rotation,
and palm/pinch safeguards; the owner reports those bugs are solved. Version **0.30.0-dev.1** (`versionCode` **34**) introduced physical
paper sizes, zoom, and orientation preferences. The owner explicitly requested implementation, commit,
push, and APK publication on 2026-10-26. Physical validation remains pending.
Publish the verified staged file without rebuilding or changing its internal
version. The previous **0.29.0-dev.3** (`versionCode` **33**) introduced compact
tools and floating status islands with tablet validation pending. Earlier
**Scriflow 0.29.0-dev.2** (`versionCode` **32**) was accepted on the tablet and
released for lasso selection and page management.
**Scriflow 0.28.0-beta.2** (`versionCode` **30**) and **Scribblow 0.28.0-beta.1**
(`versionCode` **29**) remain available with their original APKs and checksums.
Broader hardware support and sustained-use performance still need testing;
the stable release retains the documented compatibility limits.

Release names use `MAJOR.MINOR.PATCH` with an optional suffix such as
`-beta.1` or `-rc.1`. The earlier two-part development versions remain in the
history. Subsequent fixes can use `0.32.1` and development builds can append
`-dev.1` or `-rc.1`. Every new distributed APK must increase
`versionCode`, including when only the prerelease suffix changes. Moving to
1.0.0 will be a separate decision about the supported core experience, not a
requirement for GitHub publication. See [Semantic Versioning](https://semver.org/spec/v2.0.0.html)
and [Android versioning](https://developer.android.com/studio/publish/versioning).

## Build and verify

1. Update `app/version.properties` with a higher `versionCode` and the intended
   `versionName`; summarize user-visible changes in `CHANGELOG.md`.
2. Bootstrap and run contributor checks before loading signing credentials:

   ```bash
   ./scripts/bootstrap-gradle.sh
   JAVA_HOME="$PWD/.tools/jdk-17.0.21+9" ./gradlew hostTest :app:lint :app:assembleDebug :app:assembleRelease
   ```

3. Load the chosen signing environment and build the candidate:

   ```bash
   ./scripts/build-release.sh
   ```

   Use `./scripts/build-release.sh --offline` once Gradle dependencies are cached.
   The helper runs release lint and assembly, copies the candidate privately,
   verifies those exact bytes and the configured signing certificate, then
   stages a versioned APK and SHA-256 checksum under
   `build/releases/`. The default build contains ARM64 and 32-bit ARM libraries
   and produces `scriflow-<version>.apk` and `scriflow-<version>.apk.sha256`.

   Stage the smaller companion with `./scripts/build-release.sh --arm64` (add
   `--offline` as needed). It uses the same release version, increased
   `versionCode`, and signing certificate, and produces
   `scriflow-<version>-arm64-v8a.apk` and its matching `.apk.sha256`.

4. Compare the printed signer certificate SHA-256 with the intended permanent
   certificate. For later builds, pin that known digest during verification:

   ```bash
   python3 scripts/verify-apk.py build/releases/scriflow-0.41.0-alpha.1.apk --certificate-sha256 YOUR_KNOWN_CERTIFICATE_SHA256
   (cd build/releases && sha256sum -c scriflow-0.41.0-alpha.1.apk.sha256)
   ```

   Substitute the current version and the actual known digest. For the
   companion APK, use its filename and pass `--abi arm64-v8a` to the verifier.
   Include each APK checksum and the common signer certificate digest in the
   release notes.

The verifier checks version, application ID, API 29, Scriflow label/icon,
the exact networking/storage/Gecko/AndroidX permission set, disabled cleartext traffic
and automatic backup, bundled engine and capture assets,
component exposure, debugging state, and cryptographic signature validity.
Those checks do not establish the tablet behaviors below.

## Tablet acceptance

Run on **the exact signed candidate** on MatePad Paper HMW-W09, firmware
`HMW-W09 2.1.0.222(C00E170R1P8)`, Android 10/API 29. Record APK checksum, signer
digest, version, device/firmware, and which steps passed. Use a disposable
notebook and keep real notes backed up.

- [ ] Install/update with the intended certificate; the existing library remains.
- [ ] Check the launcher name and icon, notebook creation, renaming, page
  addition, and blank/lined paper.
- [ ] Write at several widths, wait for saving, close/reopen, and continue writing.
- [ ] Erase at normal and large widths; check trail cleanup, undo, and redo.
- [ ] Scroll with a finger and write immediately after release on both visible
  pages; check for flashes, inversion, freezes, and misplaced strokes.
- [ ] Move/rotate tools, adjust widths, open/close the overview, and jump pages.
- [ ] Tap the grip to collapse/expand in both orientations, drag the collapsed
  grip, reopen to check remembered state, and check writing around both status
  islands and across the former header area.
- [ ] Export PDF to an actual provider; inspect every test page and pressure
  shape. Cancel/retry the picker and exercise a failed destination write.
- [ ] Save an editable `.inkbook` to an actual provider, restore it as a new
  notebook, and compare page order, names, writing, and styles. Cancel/retry
  the picker and confirm failure does not replace an existing notebook.
- [ ] Repeat write/reopen and scrolling after a longer writing session. Report
  memory/performance observations without claiming untested maximum capacity.
- [ ] Complete the paper-size, zoom, and rotation checks in
  [the 0.30 feature record](paper-zoom-orientation.md), including PDF dimensions,
  backup round trips, writing near page margins, and rotation after pen lift.

Earlier physical results are retained in the [device record](device-testing.md)
and [refresh record](fast-refresh.md). They do not replace acceptance of a new
APK. Synthetic debug checks are described in [Building](building.md).

## Moving from a development key

If the public certificate differs from the installed development certificate,
Android rejects an ordinary update. Plan the migration before removing anything:

1. Keep the current APK and its development key. In the installed app, save
   **every notebook** as an editable `.inkbook` outside private app storage.
   Retain a second independent copy; optional PDFs provide readable copies too.
2. Restore each backup into the current app as a separate notebook and check its
   pages, or verify it on another supported installation. Confirm the exported
   files can still be accessed outside the app.
3. Only after those copies have been verified, deliberately uninstall the old
   installation if required to install the chosen public identity. Uninstalling
   erases private notebooks and settings; this step is irreversible without
   usable independent backups.
4. Install the new APK and restore the verified backups. Check notebook contents
   again before removing any recovery copy. Undo history and device preferences
   are not included in backups.

Do not use raw private version-1 files as a portable migration format, downgrade
an APK over version-2 pages, or assume a signature change preserves app data.

## Publish only after acceptance

For **0.40.0-alpha.10** (versionCode **110**), verify rotation preserves Activity,
engine and document identity, unsent form text and tab history. Check background
closing does not reactivate the current session, and that repeated closes keep
the same list/thumbnail picker open. Verify the compact toolbox has no routine
status row, remains above floating chats/notes after opening, focus and restore,
and that closing/minimizing the last chat preserves the browser and notes.
Exercise note/chat input, resizing, minimize/restore and keyboard use together.
Test durable offline positions through close/reopen and process restart, top-of-
page overwrite, legacy/HTML copies and safe handling of corrupted checkpoints.
Run regressions and Android lint/builds; use native emulator layout/controller
checks and disclose physical Huawei pen, rotation, Eudic and e-ink acceptance as
pending. Sign with the permanent key, verify downloaded APK/checksum bytes and
publish an alpha for tablet testing; keep 0.33.2 Latest stable.

For **0.40.0-alpha.7** (versionCode **107**), verify settings popups above floating
notes and independent native-ink exclusions for split-note corner controls.
Adjust both pen and eraser widths and exercise split Position, resizing, Minimize,
reopen and Close. Launch a floating PROCESS_TEXT window from the website context
without the note dictionary flag: preserve note pixels and native-surface identity
through pause/resume, and still release them on full stop. Verify online → saved
page workspace transfer, changes flowing back to older screens, stale-owner write
rejection and cold-start persistence. Use the existing explicit debug-only software
note surface for emulator controller checks; disclose physical Huawei pen/Eudic
acceptance as pending. Publish the permanent-key signed APK and checksum and keep
0.33.2 Latest stable.

For **0.40.0-alpha.6** (versionCode **106**), validate fresh Home startup while
retaining existing tabs, recreation/direct-link behavior, the permanent device
pill and note-style Zen clock. Check browser floating/split notes on both 4:3
orientations, including resize/minimize/reopen. Exercise Android PNG clipboard
pasting into a real Gecko contenteditable and preserve the private vector copy.
Save and cold-reopen the Paul Graham mobile article with no network; verify
legacy-comment CSS and ordinary math captures. Emulator note-controller checks
use an explicitly selected debug-only software surface; they do not verify the
Huawei pen driver. Keep physical pen, Eudic and authenticated ChatGPT behavior
pending until owner testing. Publish the permanently signed alpha APK and
checksum with 0.33.2 remaining Latest stable.

For **0.40.0-alpha.5**, validate native 4:3 portrait/landscape previews, independent
view choices, a floating PROCESS_TEXT Activity, cache deletion and offline capture.
Run production visibility/connection-retry callbacks, the shipped content bridge
with a permanently pending resource and cached-page restoration, existing
regressions and debug/release lint/builds. Commit/push and publish the permanently
signed alpha APK/checksum before asking for tablet testing; verify downloaded
bytes and signer. Retain 0.33.2 as Latest stable. Emulator overlay checks do not
replace acceptance with the actual Huawei/Eudic window and e-ink display.

For **0.40.0-alpha.4**, inspect browser layouts on the native Android emulator
at tablet and narrow widths, including long tab names, wrapping, touch targets,
offline navigation, collapse and Zen. Run existing regressions and debug/release
lint/builds. Commit/push and publish the permanently signed APK and checksum under
a new immutable alpha tag before owner tablet testing. Verify the downloaded
assets and retain 0.33.2 as Latest stable.

For **0.40.0-alpha.3**, validate browser-library and data-isolation tests, native
Android start-page/bookmark/tab/data flows, debug/release lint/builds and the
permanent signer. Commit/push, publish the signed APK and checksum under a new
immutable alpha tag, verify the downloaded assets, and preserve 0.33.2 as Latest
stable before asking for owner tablet acceptance.

For **0.40.0-alpha.2**, follow the required alpha workflow: validate, commit/push,
build with the permanent signing key, and publish a new immutable tag with the
signed APK/checksum before owner testing. Verify downloaded assets and retain
0.33.2 as Latest stable. Physical browser and e-ink acceptance remain pending.

For **0.40.0-alpha.1**, the repository workflow requires publishing implemented
features as an alpha with the permanently signed APK and checksum before the
owner's tablet testing. Commit and push the validated source, publish a new
immutable tag, verify downloaded assets, keep 0.33.2 as Latest stable, and disclose
that browser/WebView, touch, layout and e-ink acceptance remain pending.

For **0.34.0-alpha.1**, the owner's explicit request authorizes choosing the
prerelease label, committing, pushing, tagging and publishing. Publish as an
alpha prerelease with the permanently signed APK and checksum; leave 0.33.2 as
Latest stable. No additional tablet approval is required for this authorized
prerelease. Record the exact source commit, verify downloaded bytes and retain
the format-8 and physical-validation limits in the release notes.

For **0.33.2**, the owner's explicit request authorizes commit, push, tag and
formal publication without new tablet tests. Publish the verified signed APK
and checksum as normal Latest, preserving previous releases. Record the exact
commit, pin the permanent signer, compare downloaded assets byte-for-byte and
retain the format-7 and physical-validation limits in the public notes.

For **0.32.0**, the owner's explicit request authorizes the first formal release,
including the commit, push, tag and signed APK publication. Publish without the
prerelease flag, mark it Latest, and preserve the earlier prereleases. Record
the exact commit and verify the downloaded APK/checksum against the staged
bytes. Keep the existing compatibility and incomplete physical checks visible.

For **0.32.0-dev.1**, the owner explicitly authorizes commit, push and release
once ready. Publish the verified signed APK and checksum as a development
prerelease. Disclose the catalog-v2 upgrade and pending physical validation of
layout, handwriting, cover/power sleep and battery behavior. Retain the
permanent signing identity and do not imply tablet acceptance from host checks.

For **0.31.0-dev.5**, the owner explicitly authorizes restoring the optimized
native writing implementation. Continue the established commit/push/APK workflow
with the same key and a higher versionCode. Keep the latency report visible;
verify the old live callbacks are restored and the second pen is absent from
the APK. Do not claim tablet latency acceptance from host checks.

For **0.31.0-dev.4**, the owner's requested follow-up fixes and explicit choice
of both width modes continue the authorized signed APK workflow. Retain
development status, preserve the existing key/files, and disclose pending
physical acceptance of the manual native page-width bridge. The owner confirms
the preceding dev.3 clipping fix; this does not accept the new brush routing.

For **0.31.0-dev.3**, the owner explicitly requires fixing the blocking error
reported after dev.2. This continues the authorized implementation/push/APK
workflow. Verify the exact renderer under forced path-operation failure and
save/reopen tests; publish as a development prerelease and disclose that no
tablet is connected for physical confirmation.

For **0.31.0-dev.2**, this is a follow-up correction within the owner's authorized
implementation/push/APK workflow. Keep development status and the unverified
native restoration and tablet timing visible. Old strokes retain their prior
rendering because their capture scale was not recorded; do not claim their
original low-latency geometry has been recovered.

For **0.31.0-dev.1**, the user's explicit instruction authorizes publishing a
development prerelease after automated verification, with tablet acceptance
pending. The checklist remains the physical acceptance record; do not claim
that host tests verify stylus latency, display refresh, or system picker behavior.

For **0.30.0-dev.3**, the owner requested follow-up fixes to the previous
explicitly authorized implementation and APK release workflow. Publish as a development prerelease with tablet
validation pending. This authorization does not establish physical acceptance.
Keep that limitation visible in the release, README, and device record; do not
carry over an earlier APK's acceptance to this build.

Review the exact files selected for source distribution: exclude private keys,
filled signing environment files, `.tools/`, build outputs, personal device
captures, and recovery copies. Include the MIT license and third-party notices,
preserve the selected key, and record remaining limitations. Any screenshots
must use disposable notes.

Mark a GitHub development or beta release as a **pre-release** and use its full version in the
tag and title, such as `v0.29.0-dev.2`. This identifies it as a test build
without changing the ordinary APK installation process.

When publishing is explicitly authorized, attach the accepted signed universal
APK and its checksum. Publish any accepted ARM64 companion and its checksum
alongside that pair. Document the signer certificate, compatibility,
installation and backup procedure, and known limits. Add the release link to
the README. Keep the permanent signing key private.
