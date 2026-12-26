# Scriflow architecture: foundation milestone (0.22)

Status: implemented foundation; [PDF notebooks](pdf-import.md) extend it in 0.31.
Typed rich content and AI remain later milestones.
The immediate target is MatePad Paper on Android 10. File models and transactions stay
Android-independent so future device support does not require a new document format.

Version 0.33 development adds [figures and a multi-note workspace](figures-and-workspace.md),
including page format 6, image-aware undo/backup/export, and serialized
cross-notebook reads. The earlier milestones below are historical context.

Version 0.35 adds [reading preferences](pdf-reading.md) in a separate atomic
store, without changing notebook format 8. Crop geometry keeps original source
coordinates. Content detection and embedded-text extraction use a bounded
optional worker, independently of the ink writer; screen-resolution PDF tiles
apply contrast after rasterization. A transparent Eudic pause retains the
paused native surface; a full stop releases it.

Version 0.43 adds [local screen casting](screen-cast.md). An unexported
MediaProjection foreground service in private process `:cast` captures only while a shareable Scriflow
screen has app-owned window focus. It detaches the capture surface on pause,
revokes asynchronous frame ownership, and performs JPEG encoding on a background
thread. A Wi-Fi-bound, bounded HTTP server authenticates each browser using
session cookies. Cast credentials and frames remain in memory; capture has no
document-writing or remote-control path. Screen-off and network changes end
the session. The local HTTP transport requires trusted Wi-Fi. Alpha.2 isolates
capture/JPEG/HTTP heaps from native pen/UI, paces latest-image acquisition,
and sends only visibility leases and DOWN/UP contact over IPC. Waiting frame
delivery and browser decode-before-swap avoid fixed polling and blank replacements.

## Decisions and ownership

- Keep Java 8 and Android Views. Live handwriting remains the validated Huawei native path.
  Kotlin can be introduced incrementally; native code requires a measured need or a library.
- `NotebookInkBackend` is the editor/device boundary. `NotebookInk` implements it using firmware
  APIs. Live trails and temporary eraser marks belong to the backend; completed samples belong
  to the immutable document. Never save transient marks or render rich content during pen MOVE.
- `NotebookDocument` owns page commands/history; `NotebookBook` owns page selection/order;
  `NotebookLibrary` owns the catalog. These classes and their stores have no Android dependencies.
- `NotebookSession` bridges Activities to a single document writer. Immutable pages cross worker
  boundaries. Thumbnail replay runs on a bounded render queue; PDF/backup generation runs on
  an export worker. File-picker transfer uses a file worker. No worker may synchronously wait
  for a task submitted to itself. The export worker may request a short source-read writer barrier.
- An export captures the writer generation. A source mutation before a subsequent page read
  fails the job rather than producing a mixed-revision document. Output is prepared privately
  before the system save picker. This is conservative: even navigation can invalidate preparation.
- Native `NotebookStrokeRenderer` reconstructs pressure outlines from immutable samples.
  `NotebookPdf.OutlineSource` already separates the portable PDF writer from this device-specific
  geometry. A portable brush or persisted, versioned outline cache is a future decision; there is
  deliberately no silent fixed-width fallback. Native replay must remain identical across preview
  and export. This milestone does not make exports renderable on non-Huawei Android devices.
- `NotebookTransform` makes page/view mappings explicit and preserves pressure/event time.
  Existing page dimensions remain fixed logical units. Rotation/crop support must use transforms,
  never rescale or rewrite saved samples to match a new screen.

## Durable identities and migration

Version 0.31-dev.2 adds version-5 strokes with capture scale and exact native
width, keeping pressure geometry independent of the current zoom. Reads of
versions 1–4 remain non-mutating. See [ink capture geometry](ink-capture-scale.md).
Disposable navigation/PDF metadata caches avoid opening every page or parsing
every annotation on startup; source files remain authoritative.

Version 0.31 adds version-4 snapshots with a source PDF page reference, durable
UUID-based outlines, and version-2 editable backups containing the unchanged
source PDF. Earlier formats remain readable. See [PDF notebooks](pdf-import.md)
for the current extension; the sections below describe the foundation history.

Version 0.30 adds version-3 page snapshots with optional physical paper
dimensions, leaving legacy page coordinates and PDF printing scale unchanged.
See [paper, zoom, and orientation](paper-zoom-orientation.md) for the current
format extension and viewport behavior. The version-2 description below records
the earlier identity migration.

Version-2 `page.nbk` retains version-1 framing, checksums and journal semantics. A snapshot now
starts with a 128-bit page ID before dimensions; every stroke starts with its 128-bit object ID
before style and samples. IDs are UUIDs; within a page stroke IDs must be unique. Page IDs must
be unique within a backup/document. Display page numbers are positions rather than permanent
object references. Development version 0.29.0-dev.1 adds a version-2 book index mapping those
positions to stable storage slots; slot 1 retains the legacy root directory. See
[page management](page-management.md) for publication, undo and recovery behavior.

Reading v1 is non-mutating. Legacy page IDs are deterministically derived from the canonical
page directory, and stroke IDs from that page ID plus original record order. The first successful
edit writes an atomic v2 snapshot and retains the v1 predecessor as `.bak`. The migration preserves
sample coordinates, style, pressure, event time, and ordering. IDs survive edits, undo/redo,
reopening and backup. Opening and exporting an old notebook does not migrate its original files;
a portable backup contains canonical snapshots with explicit IDs (version 3
from 0.30). Do not move raw v1
files around as a substitute for portable backup. Unknown versions fail closed.

After a page migrates, APKs predating that format cannot read its data. Use the editable backup format
before major updates; preserve the local signing key. No automatic downgrade migration exists.
The app still keeps history only within the running process, up to 100 actions per page.

## Editable backup and restore

Library rows have **Backup**. **Restore backup** accepts `.inkbook` files through Scriflow's
Files browser, using the app's shared-storage permission. The archive is a ZIP with a binary `manifest`
(magic `INKB`, version 1, Java modified-UTF notebook name, page count), followed in order by
`pages/1.nbk` ... `pages/N.nbk`. Entries contain canonical snapshots, not journals or filesystem
paths. Checksums, page bounds, duplicate IDs, entry order, counts, and resource limits are checked.
The uncompressed limit is 2 GiB per backup and 64 MiB per page; the existing 1,000-page and
point/stroke limits also apply. There is no encryption in this format.

A restore first validates in private staging. It then publishes as a **new notebook**; existing
notebooks are never replaced. IDs and source samples are preserved, while viewport selection
starts at Page 1. Undo history, caches, device settings, and credentials are excluded.
A redo transaction (`restore.pending`, private ownership marker) makes directory/catalog
publication resumable after process death. Unexpected target files or corrupt metadata are
preserved, not adopted or overwritten. A destination-provider write failure may leave an
incomplete external backup; choose a fresh destination to retry. Losing the process during
validation/preparation requires restarting the transfer; an already published restore is recovered
without duplicating it. Abandoned pre-intent staging files may require later cache cleanup.

## Build and dependency boundary

The existing checksum-pinned offline SDK build remains supported. A standard Android Gradle
project is added for dependencies and IDE support, pinned to Gradle 8.11.1 / Android plugin
8.9.2 / JDK 17 / Build Tools 35.0.0. It still compiles and targets API 29 and Java 8 bytecode.
Both build routes use `app/version.properties`. Debug builds preserve the original local
signing key or initialize a new ignored development key on a clean checkout. Release builds
use explicit environment-based signing credentials, or produce an unsigned APK for contributor
checks. They are unshrunk to retain firmware reflection. See [Building](building.md) and
[Releasing](releasing.md) for the current setup, added after this foundation milestone.
This foundation introduced no runtime dependency or network access. Version 0.31
adds PDFBox Android for source-preserving PDF import/export; see its pinned
dependency and [third-party notices](../THIRD_PARTY_NOTICES.md).

## Next extensions (design constraints, not current features)

The next document schema should represent a page background (paper or an immutable PDF asset
plus source-page/crop/rotation) and ordered, identified objects (ink, text, Markdown, image).
Do not introduce placeholder PDF objects which today's renderer silently ignores. Add each
object type with its codec, commands, rendering, backup assets and export support together.
Use explicit schema versions and migration fixtures. Preserve original PDF vectors; tile only
its display rasterization. Evaluate a compatible PDF engine and license with one import/write/
reopen/export prototype before expanding reader features. A vector appearance and interoperable
editable PDF annotations are separate acceptance criteria.

Text/Markdown retain source text and bounded layout; cache rendered results independently.
Evaluate offline math rendering and vector PDF output before adopting KaTeX. Avoid full-page
WebView replacement of native ink. AI providers belong behind separate service interfaces,
with explicit context selection, credential protection, cancellation and batched e-ink updates.
AI edits must enter the document as undoable commands. Neither network work nor rich-content
layout may occupy the writer or the live pen callback.

## Verification and performance

Host tests cover v1 fixtures, v2 identities, exact backup round trips, unknown/corrupt/truncated
input, cancellation, path rejection, interrupted restore publication/restart and worker isolation,
in addition to existing durability/geometry/PDF regressions. Physical optical latency still
requires real stylus testing. Device regression uses disposable synthetic pages only.

Next performance acceptance should measure sustained native writing, cold first-page time,
scroll frame time and bitmap memory on large notebooks/PDFs, and save latency during background
rendering. Bounded thumbnails are implemented; editor document/history caches and scroll tiles
still need measured memory budgets before large-document claims. Activity/controller separation
is incremental: the device boundary and job ownership are extracted; the entire Activity is not
rewritten in this milestone. Snapshot publication follows the pre-existing fsync+rename scheme;
this is process-interruption recovery, not a guarantee against every power-loss/filesystem failure.

### Verified on 2026-10-25

- 20,160 host assertions passed. Offline SDK build and cached Gradle debug/release builds passed;
  the APK signing certificate matches prior releases.
- The connected tablet passed synthetic native restoration/geometry checks.
  Blank/lined edit/undo/redo and page-switch checks, plus blank-paper pause-boundary
  checks, also passed from the app UID. Native replay,
  scrolling geometry and rendered PDF boundaries agree within one source pixel, with the same
  5/10-pixel light/heavy pressure widths. Two concurrent replay threads also produced exact
  reference geometry across repeated runs.
- Synthetic Android-runtime storage baseline (100 strokes / 12,800 samples): about 49 ms total
  appends, 126 ms backup, 14 ms validation/restore, 33,221-byte archive. Every ID, style and sample
  matched. These are one-run headless measurements, not optical latency or large-document bounds.
- Backup/open document pickers launched on device; cancelling Save retained the prepared archive
  for retry. Existing 10 page files remained byte-identical after update/library/backup UI checks.
- A private pre-update raw recovery copy was retained locally under ignored `artifacts/`.
  Actual new backup-provider writes and user-driven stylus acceptance remain useful follow-up
  checks; no personal notebook was restored or overwritten for testing.

## Optional AI chat

`NotebookAiConfig`, `NotebookAiClient` and `NotebookAiConversation` keep provider
protocols, bounded HTTPS requests and atomic local history independent of Android
UI. `NotebookAiHistory` stores an atomic archive per UUID session under
`files/ai-chat-sessions`, with a small checksummed metadata header followed by a
version-4 conversation snapshot. History lists headers without decoding images;
legacy profile-based chats are imported once. Deletion markers prevent stale
saves from recreating deleted sessions. `NotebookAiSession` serializes archive
reads/writes and durable question publication before sending, checkpoints before
switching sessions, and rejects cancelled or retired worker callbacks. Explicit
new windows create new sessions. Model selection within a window retains the session ID. Message branches share stored prefix and attachment records. Each reply carries model attribution and each question can carry retrieved evidence. Reopening uses the last selected provider,
endpoint and model, with credentials resolved separately for that endpoint.
`NotebookAiSettings` encrypts
credentials with Android Keystore; public provider/model/endpoint preferences
and private transcripts are separate from notebook data.

`NotebookAiModel` normalizes provider limits, modalities and advertised thinking
levels. `NotebookAiModelLibrary` persists a bounded selection per provider
endpoint, with no credentials or chat content. Discovery reads native Claude
and DeepSeek metadata, Google's native model API at its standard endpoint, and
OpenAI-compatible catalogs elsewhere. OpenAI's standard catalog exposes only
basic model identity; its public Markdown documentation supplies selected model
specifications without receiving the API key. Unknown metadata stays unknown.
The settings UI lists saved providers and opens one provider editor at a time.
The editor stages catalog selections, manually entered model IDs and removals.
`NotebookAiModelDialog` holds detailed parameters, initialized from fetched
metadata. Model records preserve an automatic baseline separately from manual
overrides, so refresh updates defaults without erasing edits and reset recovers
the newest defaults. The catalog supports 1,000 records, with 64 enabled per
endpoint. One preferences commit publishes the connection, encrypted key,
catalog and selected profiles. Thinking defaults to the provider's automatic
behavior. The request policy clamps output budgets to configured limits,
uses the appropriate provider effort/thinking fields, and rejects known
incompatible chat and image requests before network work.

`NotebookAiContext` estimates text and attachment tokens on immutable
messages. The input budget combines the input limit with the context window
less the reply reserve. Near 80% of that budget, Send may request one
summary of complete older exchanges from the selected model. Manual
compaction uses the same path. The session saves the question or draft
before starting a summary and checkpoints a successful result before
answer generation. Both requests share cancellation and stale callback
guards. Compaction excludes search tools and the pending question.

Each branch can hold a summary and an even boundary in the original
message list. Requests replay a stable user/assistant summary pair and
the remaining turns. The renderer still displays the full branch.
Forks before the boundary drop that summary. Snapshot version 5 stores
usage per shared message and version 6 also stores the summary, its
boundary and usage for each path. The reader accepts older snapshots.

`NotebookAiUsage` merges cumulative stream events and adds separate
search rounds. Unknown counters are omitted from display. Official
Claude requests opt into ephemeral prompt caching. ChatGPT uses
stateless streaming Responses for attachments, replies, hosted search
and summary text. The summary can be used after switching providers.

Model selection flushes the source draft and changes the next reply destination
within the same window and history. History reopens the saved destination. A
removed provider leaves its archived chats available for reading and model selection.

`NotebookAiWindows` owns one `NotebookAiChat` and `NotebookAiSession` per open
session; opening the same UUID restores/raises its existing window, preventing
competing writers. Each window has separate generation/cancellation state.
`NotebookAiWorkspace` stores bounded, versioned public window metadata and uses
`NotebookWorkspace` geometry with a background pane for the notes. Chat docking
reserves the complementary note area after the writer barrier, through the
existing note relayout/center-restoration path. Window/session IDs, destination,
short title, geometry and minimized state persist in private Activity preferences
and instance state, independently of keys and transcripts. Restoration retains
original destinations even when Settings changes its default, and presents the
active visible window last. The old single-window instance state is migrated.

Notes, chats, browser windows and ebook windows use the same
`NotebookWindowFrame`, `NotebookPaneBar`, `NotebookWindowControls` and
`NotebookResizeOutline`. Tap the chat title or the other windows’ bottom-left
grip to open the icon bar, or drag that control to move a floating window.
Minimize is in the bar. Two transparent strips along the bottom-right edges
accept resize gestures only in floating mode. An active note uses separate
overlay windows for these strips and excludes their rectangles from native
ink. The rectangular writing surface sits inside the curved border.
During resizing only the outline moves. It stays visible until the new content
size is ready.
Minimizing a chat destroys its WebView but retains its controller, so an explicit
in-flight request can finish and save. Activity suspension snapshots every window
before closing all controllers, preserves minimized state and stops all pending
requests. Restoration never automatically retries interrupted questions.
Notebook selections route to the last active chat, restoring it when minimized.

`NotebookAiHistoryDialog` owns toolbox-based history independently of a chat
window. It uses only the session controller's serialized archive listing and
deletion operations, without loading a conversation, creating a WebView or
making provider requests. Opening history flushes live composer drafts first.
The modal retains the native contact barrier until dismissal. A confirmed
deletion can finish after dismissal and still retire its matching window;
destroyed Activities cannot overwrite newer window ownership. Restoration
discards windows whose history has a deletion marker.

When a chat enables Web search, `NotebookAiSearch` handles official DeepSeek
Flash search events and citations, or a bounded function loop for compatible
Chat Completions, Claude Messages and native Gemini providers. Extra rounds
retain the provider's current-turn tool messages and signatures in memory.
Query and source descriptions persist with the reply. Requests and searches
share the session's cancellation token.

The DeepSeek chat-demo session view, message list and composer render in one
local WebView for each visible chat. The view gets the active path, sibling
versions, attachment previews and display state from `NotebookAiSurface`.
Native code owns the conversation archive, provider settings, model requests,
microphone, file picker and playback. An origin-scoped message port connects
each view to its window. Draft revisions protect native lasso and dictation
updates from stale editor events. The native title opens options and accepts
move gestures. A transparent corner touch target shares the resize outline and
geometry with notebook windows. The tray owns New chat and History.

`NotebookAiChat` is a movable/resizable focusable PopupWindow with native input
exclusions and contact/writer barriers. All visible windows and the tray join
the native exclusion set. Window/history/deletion dialogs retain the contact
barrier until dismissal. The shared frame clips children to the measured
viewport and draws a 2 dp black stroke after them. Floating windows have
14 dp corners. Docked panes keep square corners. Size changes invalidate the
new bounds, and native exclusions use the measured outer frame.
Host pixel tests complement the resize-coordinate tests; firmware display
behavior remains a physical acceptance check. The frame holds the writer
barrier through WebView tap dispatch and any resulting native modal. State
publication waits for the writing gate. The session uses the same sanitized
Markdown, MathJax, highlighting, diagram and CJK engine as note blocks.
The WebView serves local attachments and formatting assets and has no network,
browser storage or provider credentials.
See [AI chat](ai-chat.md) and [privacy](privacy.md).
