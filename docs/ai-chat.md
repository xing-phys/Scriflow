# AI chat

Open **Settings → AI providers** from the time/battery/Wi-Fi pill. Tap a
provider to edit its connection and models. **Add provider** offers DeepSeek,
ChatGPT, OpenAI (API key), Anthropic, Google Gemini, and custom HTTPS endpoints.

## Add a derivation to a note

Open a notebook beside the chat and navigate to the destination page. Try
asking “Derive the continuity equation and add each step to my notes.”
A model that returns a note proposal opens a preview in the active chat.
You can also tap **Add to note** under any completed reply while a notebook
is open. This uses the saved reply and makes no extra AI request.

Scriflow groups the answer into editable [Markdown boxes](markdown-blocks.md)
using the section headings and paragraphs. It renders the equations locally
and measures the boxes. The preview shows the notebook name, placement and
number of boxes. Use the arrows to review additional pages, then tap **Add
to note** to save. Closing the preview leaves the notebook unchanged.

Boxes line up below existing writing and figures. If the current page has a
PDF background or lacks space, the whole derivation goes on new paper after
that page. Use **Undo** for an insertion on the current page. For new pages,
open page management and choose **Undo page change**. Each box can be
moved, resized or edited independently after insertion.

Placement uses the page content on your tablet. The chat receives notebook
content only when you explicitly attach it.

## Connect a ChatGPT plan

1. Select **Add provider → ChatGPT** and tap **Continue with ChatGPT**. A system
   browser opens. Sign in to the intended account and workspace, then allow
   ChatGPT plan usage. Signing in alone leaves replies disabled.
2. Return to Scriflow after the browser confirms the callback. If you leave the
   browser early, **Cancel sign-in** lets you try again. Keep Settings open
   during sign-in. If Android closes Scriflow, start again.
3. Tap **Fetch models**. The first available model is selected initially.
   Add any other models you want. Tap a selected model to prefer it or choose
   a reasoning effort. You can also change [effort in the composer](#choose-reasoning-effort).
   Select **Use as default provider** if desired.
   Tap **Save** to apply model choices. The connection itself is saved at sign-in.
4. Choose a ChatGPT model in a chat. Tap its name in the composer, then
   **Model** if shown, to see **Using ChatGPT plan**.
   Tap **Manage usage** there or in the chat title menu to
   open [ChatGPT usage settings](https://chatgpt.com/settings/usage).
   Eligible requests count against your existing allowance or enabled credits.
   If you hit a limit, check both your app and plan limits. Scriflow leaves
   changing provider or billing method up to you.

For [dictation and read aloud](#deepseek-tools), connect a DeepSeek API key
separately. You can leave ChatGPT selected for replies.

**Sign out** removes the local tokens and tries to end the renewable session.
The profile keeps its account binding and selected models for reconnection.
Use a separate provider profile for another account or workspace. **Delete
provider** also removes the local registration and model choices. To disconnect
the app in ChatGPT, use **Settings → Security and login → Login connections**.
Local conversations remain readable. Scriflow cannot access your existing
ChatGPT conversations or memories through this connection.

This alpha uses OpenAI's [open-source registration flow](https://developers.openai.com/siwc/token-sharing-open-source/sign-in).
It opens Scriflow Browser directly and returns to a temporary listener on
`127.0.0.1` on the same device. The browser shares Scriflow’s Android app identity, so this does not provide independent browser isolation. Compatibility with this
flow still needs confirmation on MatePad Paper. Account, workspace, model
and [regional availability](https://help.openai.com/en/articles/7947663-chatgpt-and-openai-api-supported-countries-and-territories)
apply. See [ChatGPT plan usage](https://help.openai.com/en/articles/20001542-using-your-chatgpt-plan-in-other-apps-and-sites).

## Connect an API key

Enter the endpoint and key in the provider's editor. **Fetch models** opens a
searchable catalog where you can select several models. **Add model** accepts
an exact model ID. Tap a model for its settings or to prefer it for new chats.
The trash icon removes it from the saved model list. Tap **Save** to apply
your edits. **Delete provider** removes the provider, key, and saved models
after confirmation. The conversation archive remains readable.

Each provider profile remembers its own name, endpoint, models, and encrypted
key, including multiple profiles of the same type. A blank key field keeps an
existing saved key for the same endpoint; enter the key again when changing a
saved endpoint. **Remove saved key** removes it. Custom HTTPS endpoints may use an
empty key. Provider API subscriptions, account access and charges are managed
by the provider, independently of its chat website subscriptions.

Custom URLs accept an API base such as https://host.example/v1 or the complete
/chat/completions endpoint. Anthropic uses /messages. Cleartext endpoints,
embedded credentials, query strings and fragments are rejected. Redirects are
not followed; enter the final endpoint directly.

## Automatic defaults and optional model settings

ChatGPT uses the model choices returned for the connected account. Its
[streaming Responses requests](https://developers.openai.com/siwc/token-sharing-open-source/models-and-inference)
send the active history with `store: false` and `stream: true`. OpenAI controls
the output budget for this route. The manual controls below apply to API-key profiles.

**Model settings** shows the model's context and input limits, maximum output,
reply token budget, image support, and supported and preferred thinking effort.
It also shows the source and date of the provider metadata when available.

**Apply** stages changes in the editor. Save the provider to apply them to
future replies. **Use fetched defaults** clears your overrides in the form.
Blank limits use provider defaults when available. A blank reply budget uses
automatic sizing.

**Automatic** leaves the reasoning level unset. You can choose a different
level in the [composer](#choose-reasoning-effort). For a manually configured
API model, enter the levels supported by that endpoint under **Supported
thinking efforts** in **Model settings**.

Each provider can save up to 64 models. Its preferred model is preselected in
the provider configuration. Choose **Use as default provider** to make that
provider the starting point for new chats. The chat's model picker can switch
models later.

Anthropic and DeepSeek catalogs include native capability metadata. Google's
standard endpoint uses its native model API for limits and the same model IDs
with the chat interface. OpenAI's model catalog supplies identities. Saving
a model can retrieve its missing settings from public OpenAI documentation.
These public GETs never carry the API key, conversation or notebook content.
Cached known details can open without a new request. Custom endpoints use their
own metadata; similar model IDs do not imply another provider's limits.

The automatic reply budget is normally 8,192 tokens, 16,384 for OpenAI, or
32,768 when thinking capabilities are reported, capped by the model's output
maximum and one quarter of a reported total context window. A manual reply
budget must fit its configured output maximum and leave input space in a known
context window. The gear shows model limits separately from a reply preference.

## Context and long chats

Tap **Context** above the composer to inspect the estimated input and the
model's available input budget. The estimate includes the instructions,
active history, sources, attachments and current draft. It uses character
and punctuation counts for text, image dimensions, PDF page markers and
file sizes. Compressed documents and model-specific tokenization can make
these estimates inaccurate. A question too large to send on its own stays
editable.

When you send a message near 80% of a known input budget, Scriflow can use
one additional request to the **selected model** to summarize older
exchanges. That request counts toward your plan or API usage. It excludes
the pending question and uses no web tools. **Context → Compact context**
runs a summary on demand without sending your draft. If the model does
not report an input or context limit, compaction is manual.

The model normally receives the saved summary and up to three recent
exchanges in full after compaction. The cutoff depends on the remaining
space. New turns then accumulate normally, keeping the summary stable.
Tap **Context** to read the summary and see its reported token counts.
Summaries can omit details. Reattach a file if you need the model to
inspect it again. The original messages and attachments remain in History.
Editing an earlier message starts a branch without any summary that
includes that message or later replies.

A much smaller model may need several manual compactions. If a single
exchange is too large to summarize, choose a model with more room.
A failed or stopped summary leaves the original context intact. An
interrupted question waits for Retry.

## Token usage and caching

Expand **Tokens** under a reply to see the counts reported by the provider.
The cached percentage is the share of input tokens read from cache. Missing
counts are omitted. A multi-step web search combines the model calls and
shows only counters reported throughout. This excludes standalone tools such
as speech and OCR.

ChatGPT requests put the app's standing instructions first in the conversation
so they can be reused. [OpenAI prompt caching](https://developers.openai.com/api/docs/guides/prompt-caching/)
requires a matching prefix long enough for the model. A turn can write tokens
to cache while reading zero. [DeepSeek context caching](https://api-docs.deepseek.com/guides/kv_cache/)
is automatic and requires a matching saved prefix. A first question, a short
chat, or changing tools can all yield 0% cached. A web search may reuse
the same input across several model calls in a single turn.

On the official Claude endpoint, Scriflow requests automatic ephemeral
prompt caching. The input total includes ordinary input, cache reads and
cache writes. Other providers manage their own caching. Repeating a stable
prefix can allow reuse, but cache hits, lifetimes and pricing depend on the
provider. A cached file still travels with the request and uses context space.

## Chat windows

Tap **AI chats** on Home to browse saved sessions without starting a chat or
contacting a provider. Search by title, provider or model, or choose **Drafts**
to find unfinished messages. Use a card’s **…** menu to pin, unpin or delete
that session. Pinned sessions appear first, newest first within each group.
Holding the desktop shortcut still offers **New chat** and **Open chat history**.

Tap a session card or **New chat** to open an independent workspace.
Tap the toolbox notes button and choose a note to open it in a floating
window. Only notes you minimize appear in the notes tray.

Tap the **sparkle in a chat bubble** in the toolbox to toggle a tray beside
the button, just like the notes tray. It contains **+** for a new floating chat,
**History** for saved sessions, and bubble icons for minimized chats. Each
minimized chat's tooltip/accessibility name identifies its title and model.
The tray remains available when no chat windows are open, so History does not
require creating a blank conversation. **+** uses the selected default model.
Each new window starts a new session without replacing or stopping other chats.

Floating chat windows have rounded corners and a monochrome composer.

- Tap the **chat title** to open the icon bar beneath it. Tap the four-way
  arrow for position choices, the horizontal line to minimize or the X to
  close. Tap outside to dismiss. Drag the title to move a floating chat.
- Drag the **bottom-right corner** of a floating chat to resize. A thin
  boundary follows the finger and the content refits on release. The top-left
  corner stays anchored. Cancelling the drag restores the original size.
- **Position:** Left, Right, Top, Bottom, Floating window or Main window. A dock reserves
  the remaining area for notes. Docking another chat floats the previous chat
  dock. Main window makes the selected chat the background and presents notes
  as floating windows. You can minimize every note; the top-left note bar hides
  and the device status remains. Use the toolbox notes tray to restore notes.
  In a workspace opened from a note, minimizing or closing the main chat returns
  the note workspace. In a workspace opened from **AI chats**, closing or
  minimizing the only chat returns to the chat homepage if no other windows are open.
- The inward arrows shrink the pane, the divided rectangle restores an equal
  split or resets a floating window, and the outward arrows enlarge the pane.

Windows keep independent conversations, drafts, models and pending replies.
Touching an overlapping chat focuses it and brings it in front after the
current touch gesture. Its relative order is restored with the windows.
Minimizing preserves a reply already requested with Send and releases the
chat view until restoration. Closing stops that window's request and
keeps its saved history and draft. Other windows continue independently.
Window identities, position/size, original destinations and minimized states
restore after rotation, Settings, backgrounding and app reopen. Rotating or
minimizing the workspace leaves replies running while the app process lives.
If Android ends the process, an unanswered question waits for an explicit Retry.
At most 64 chat windows can be retained at once; close one to free a slot.

The chat header shows the conversation title and offers **Branches** when an
alternative exists. **New chat** and **History** are in the toolbox tray.
Tap the title to open the window options.

Tap the **model name in the message bar**, then **Model** if shown, to
choose a saved provider and model for the next reply. The choice also
becomes the default for new chats. Existing messages retain their author
labels. Send shares the active context, including any summary, remaining
sources and attachments, with the chosen provider.

Use the pencil under a question to edit it or the circular arrow under a reply
to regenerate it using the current model. Use the arrows next to a message's
version count to switch between its alternatives or open **Branches** to see
all saved paths. Each branch keeps its own draft and shares one history entry.

### Choose reasoning effort

The composer shows the model and current effort together, for example
**deepseek-flash High**. Tap that label to open **Intelligence**. A checkmark
shows the current level. Tap a level to use it for the next reply, retry or
regeneration. In a short window, scroll the list to see more levels.
Tap outside or press Escape to close the menu. Changing effort preserves
your draft, attachments and web search setting.

Scriflow remembers the choice for each saved model and provider profile.
Other open windows keep their current choice. For a model removed from the
picker but still used by a saved chat, the choice lasts for that window.
Choose **Auto** to remove the override.

When Scriflow has no reasoning levels for a model, tapping its name opens
the saved model list directly. ChatGPT uses the connected account's model
list. For API models, use **Fetch models** or check **Model settings** if
levels are missing. Scriflow also knows
the documented levels for [DeepSeek Flash and V4 Pro](https://api-docs.deepseek.com/guides/thinking_mode/)
and [selected Gemini models](https://ai.google.dev/gemini-api/docs/thinking#thinking-levels)
on their official endpoints. Custom servers use their own metadata or your
manual settings.

### DeepSeek tools

Save an official DeepSeek API key in **Settings → AI providers**. In ChatGPT
chats the microphone and speaker are always visible. Without a key, either
opens a setup prompt. Tap **AI providers**, save the DeepSeek key, return to
the chat and tap the action again.

In a ChatGPT chat, tapping the microphone starts [dictation](https://api-docs.deepseek.com/guides/asr/)
with your configured DeepSeek account. If several accounts are available,
choose one once. Scriflow remembers it while it remains available. Finishing
dictation sends the recording to DeepSeek. [Read aloud](https://api-docs.deepseek.com/guides/tts/)
asks before sending the selected reply text. Both use the selected DeepSeek API balance. ChatGPT
receives the edited transcript only when you send the message.

- Tap the microphone to dictate. The composer shows the microphone level and
  elapsed time. Tap the microphone again to insert the transcript at the cursor,
  or tap the cancel icon beside the recording status to discard it.
- The globe toggles **Web search**. Paste a URL into the message and ask
  the model to read it with the globe enabled. Access depends on the model
  and site. A specific URL may be unavailable.
- Use **Attach a file** to add images and PDFs for supported models. ChatGPT
  also accepts DOCX, XLSX, PPTX and UTF-8 TXT, MD, CSV, JSON, TeX and Julia
  files. The local import limit is 8 MiB per file and 1 MiB for text.
  Scriflow converts photos to PNG and may shrink them. Files stay in the
  draft until you send them. Model-specific format limits still apply.
- Outside ChatGPT, **Recognize with DeepSeek** sends the selected file to
  DeepSeek for OCR as soon as you choose it. Review or remove the extracted
  text under **Sources attached** before sending it to the chat model.
- Use the speaker icon under a reply to read it aloud. Tap the stop icon in the
  same position to end playback.

### Automatic web search

Turn on the globe, ask a question normally, and tap **Send**. The model can
formulate its own queries when it needs outside information. Search starts off
when you open a chat. During generation, **Web search activity** shows the
queries and sources received so far. Open **Web sources** under the reply to
review the links later, including from History. The stop square cancels the
current reply and any search in progress.

For ChatGPT, the globe enables OpenAI's hosted web search when the model and
account allow it. It works without a DeepSeek key. Switching provider profiles
turns the globe off. Only dictation and read aloud use DeepSeek in ChatGPT
chats. There is no automatic fallback for unsupported files or web search.

Official DeepSeek Flash uses DeepSeek's [server-side search](https://api-docs.deepseek.com/guides/web_tools/).
**Auto** keeps lightweight search with thinking off. Selecting **Low**,
**High** or **Max** enables thinking during search.
The remaining tool-capable models use Scriflow's DeepSeek search function. Scriflow
sends the model's query to the selected DeepSeek search account and returns
the results to the model. It runs up to three distinct searches per reply.
For native DeepSeek search, Scriflow stops the stream if it observes more
than eight server-side operations. That limit is enforced by the client as
events arrive. Automatic search requires a model and endpoint with tool support.

DeepSeek bills standalone Search API calls on the selected search account.
The selected model provider bills reply generation. DeepSeek describes native
server-side search in its current pricing guide. [Search and billing](https://api-docs.deepseek.com/guides/search/)

## Messages and Markdown

Write a message and tap the **up-arrow icon at its right**, or use **Ctrl+Enter**
on a keyboard; Enter inserts a line break. The AI receives the conversation's
earlier turns so you can ask follow-up questions. The rounded composer grows
as you type and keeps the model picker and action icons in reach. The send
button shows a **stop square** during generation or a
**retry arrow** for an unanswered question or a storage
failure. Tooltips and accessibility labels describe the current action.
Stop cancels the local request and saves any visible partial reply. Retry resends an unanswered question after interruption or failure;
the app never retries automatically. Cancellation may arrive after a provider
has started processing, so provider billing can still apply.

Replies normally stream as text arrives. With automatic search on third-party
models, Scriflow displays tool progress and shows the answer when the final
provider response arrives. Display updates are coalesced for e-ink and wait
for handwriting to settle. A visible partial reply is saved if a stream stops
or is interrupted.
In **Settings → AI providers → Chat display**, choose English and Chinese
fonts, reply size and attachment height. Chat uses the same Fonts folder as
ebooks and Markdown, with independent selections. Reopen a chat to apply
font changes. Choose **Default** to restore the bundled fonts.
The chat reuses the note-block Markdown engine for headings, lists, tables,
highlighted code, LaTeX/MathJax, Mermaid diagrams, and multilingual text.
Use `$…$` and `$$…$$` for inline and display math. Existing rendered turns stay
attached when a follow-up arrives. Use **Copy** on a reply to copy its
original Markdown. Ordinary text selection also works. Links can open in the browser. The chat display does not load remote images. A rendering
problem retains the original reply, which remains available through that menu.

## Saved sessions

Each newly created window starts a new session by default. Conversations and
unsent text/image drafts save automatically. **+** starts another floating
session while keeping the previous window, without a deletion prompt. Untouched
empty sessions are not added to history. To close a chat, tap its title and
choose **Close chat**. The toolbox icon opens the tray; it does not close conversations.

The history box uses a circular **×** in the top-right title row to close it.

Tap the **history list icon in the toolbox AI tray** to find earlier sessions,
shared across notebooks and providers. Rows show an automatic title from the
first question or draft, provider/model, last activity time, message count and
a draft indicator. The most recently saved session appears first. Tap a row to
reopen its messages, attachments and unsent draft in another window. If that
session already has a window, it is restored and raised instead of creating a
second writer. Only that session's messages
are sent on follow-ups. Opening history or a saved session makes no provider
request. Tap a row's **trash icon**, then confirm, to delete that session's local
transcript and drafts. Deleting a session shown in another window closes that
window, including the active window if it owns that session.
Other sessions and provider-side records are unaffected.

Reopened sessions use their last selected provider profile, endpoint and model. API keys are
looked up separately and are not included in history. A saved chat remains
readable if its key is missing or cannot be unlocked. If that provider now uses
a different endpoint in Settings, the session remains readable; configure its
original endpoint and key before sending. Restored windows retain their original
provider/model even when Settings changes the default; credentials are resolved
again when returning to the editor. Interrupted questions wait for an explicit Retry.

Existing version-1/2 conversations are imported into history automatically,
including saved drafts and images. Older files store only a configuration
fingerprint. If its provider/model cannot be matched to saved Settings, opening
it asks whether to use the current configuration. It never sends automatically.

## Append selected notebook content

After selecting handwriting with Lasso, tap the **chat-bubble sparkle** beside
the existing copy/export controls. The same icon appears when selecting an
image or Markdown block. Configure the AI provider first. Appending opens or
raises the last active chat and prepares a draft; a minimized target is restored,
and a new chat is created if none exists. Tap a chat before selecting content to
choose the destination. Appending never sends a request by itself
and does not edit the notebook or clipboard.

Selected Markdown appends its original source to the message field. Selected
handwriting becomes a tightly cropped PNG containing only the selected strokes,
with the native pressure outlines and white background. Images append a copy
of their source pixels. Image copies are bounded to 2048 pixels per edge and
1 MiB each, downscaling if necessary. Up to four attachments can accompany a
message; the chat has a 16 MiB total attachment budget in addition to text.

Pending images appear as removable thumbnail cards inside the composer.
Review them, add your question, and tap the **send arrow**. Sent images appear in
the conversation and remain available to the model until summarized.
Appending while a reply is being generated prepares the next draft without
changing the in-flight request. Unsent image drafts survive closing and are
restored when their session is reopened from History.
Your selected provider and model must support image input to analyze images.

Tap the paperclip and choose **Attach a notebook** to attach all
of its pages, handwriting, figures and source PDF content as a PDF snapshot.
Each notebook PDF is limited to 8 MiB. If the notebook changes during export,
preparation fails and can be retried; no partial attachment is sent. Attaching
does not contact the provider. The finished notebook appears as its own
removable chip and is sent only with the message.

ChatGPT and OpenAI API models that support files receive inline PDFs.
OpenAI and Anthropic use their documented
[file](https://developers.openai.com/api/docs/guides/file-inputs) and
[document](https://platform.claude.com/docs/en/build-with-claude/pdf-support)
formats. Standard Gemini uses its [native document API](https://ai.google.dev/gemini-api/docs/generate-content/document-processing)
for chats containing PDFs. Scriflow translates your effort choice into a
native thinking level or the [corresponding Gemini 2.5 budget](https://ai.google.dev/gemini-api/docs/openai#thinking).
A custom OpenAI-compatible endpoint may support OpenAI's file format.
DeepSeek and nonstandard Gemini endpoints cannot receive these PDF parts here;
Send explains the limitation and leaves the draft intact. A model must support
the relevant visual/document input, and provider limits still apply.

## Data and request handling

Sending transmits the active context and the app's Markdown formatting
instructions directly to the selected provider over HTTPS. Compaction
sends earlier exchanges, including their files, to the same provider.
Scriflow only includes notebook material that you chose to attach.
Fetching models sends authenticated GET requests to the configured provider's
model metadata API, without conversation or notebook content. For the standard
OpenAI endpoint, selected-model specifications can also be fetched from public
OpenAI documentation without credentials. Choosing a saved model makes no chat
request; Send remains explicit.
The provider's privacy and retention policies
apply to submitted content. OpenAI requests explicitly set `store: false`;
that setting does not override the provider's other data policies.

API keys are encrypted using AES-GCM with an app-owned Android Keystore key.
They are never placed in the Markdown WebView, saved text-field state, notebook
files, exported backups or logs. **Remove saved key** removes the stored
credential for that provider. Conversation history and unsent drafts are
unencrypted files in app-private storage, outside notebook backups. Android
automatic backup remains disabled. Window preferences separately store geometry,
minimized state, public destinations, session IDs and short titles, without
credentials or full transcripts. Uninstalling or clearing app storage removes
these local settings and histories.

Chats saved with newly added provider profiles include their profile identity in
the archive header. Earlier APKs cannot read those chat archives or restore the
new window layout; existing legacy-provider chats and notebook files remain
readable by the versions that already supported their formats.

There is no fixed 40-round cutoff. A branch has a 4 MiB text and draft
budget including 512 bytes of overhead per message, 128 KiB per message
including sources, and a separate 16 MiB attachment budget. The complete
archive across branches also has a size limit. Compaction frees model
context space while preserving the original files on the device. A full
local archive requires a new chat.

Scriflow reads previous chat snapshots. New snapshots with usage data
use version 5 and compacted snapshots use version 6. Earlier APKs may be
unable to open newer histories. Notebook and backup format 8 is
unchanged. Questions and attachments are saved atomically before a provider
request starts. Storage errors retain the in-memory text and offer Retry/Save;
opening another window flushes the source draft and leaves its controller intact.
Each session's requests still wait for their own durable question save. Damaged history
is reported and kept for recovery, and can be deleted from History. New chat
starts fresh without overwriting the damaged archive. The previous durable
transcript survives a failed replacement. Deletion markers prevent late saves
or cancelled replies from recreating a deleted chat. Replies that hit a
provider's output-token limit are marked so you can ask it to continue.

Each visible WebView has blocked network loads and the same local content
security policy and sanitizer as note Markdown. No JavaScript bridge is
installed. API requests run separately from Markdown rendering and native ink;
they use finite connection/read timeouts and bounded response reads.
All visible chat windows and the tray contribute native pen exclusions.
Panel contacts pause native input before child dispatch. Writer barriers run
before resuming; moving or resizing updates native exclusions and restores
newly uncovered paper. Dock changes wait for the writer barrier before note
relayout. History, deletion and window-option dialogs keep native input paused.
The software keyboard's visible area is also excluded from native handwriting
while typing in chat, including while keyboard dismissal completes.

## Validation

`scripts/test-ai.sh` includes a local ChatGPT browser callback, test signing
keys, an in-memory Keystore fixture and simulated HTTPS responses. It exercises
consent, identity checks, token rotation, concurrent windows, disconnection,
attachments, citations and partial failures without using a live account.
The offline composer test in `scripts/test-markdown.cjs` covers ChatGPT web
search without DeepSeek, speech buttons with and without a saved key,
and the model and effort menus on narrow and wide layouts. The native speech fixture
checks account selection and the setup prompt before any recording or upload.

Run `scripts/test.sh` and Android debug/release lint and builds. AI tests use
the production HTTP, transcript, and session code with deterministic connection
and worker fixtures; they make no paid provider calls. They cover all provider
formats, role order, authentication headers, redirects, errors, bounds,
cancellation, retries, file corruption, publication failure, reopening and stale
callbacks. Session-history fixtures cover independent new chats, draft/image
round trips, metadata-only listing, original destinations, legacy migration,
deletion/retry and preventing resurrection by late replies. Production
window-callback checks exercise native contact and writer ordering, history
modal barriers, multi-window suspension/restoration, active selection routing,
single ownership of reopened history, minimized request retention and renderer
disposal. State tests cover independent geometry, all docks, minimized restore
and damaged preferences. Concurrent controller tests interleave same-model
requests, cancel/close one owner, and reopen their independent archives.
The production shared note/chat resize grip is exercised at size/position limits.
Composer fixtures verify the message/send row, model placement, reserved corner
space, friendly names and icon-only Send/Stop/Retry/Save availability. Model tap
fixtures cover synchronous dialog opening before native input resumes, finger
jitter, dragging, cancellation and multiple fingers. Tray/history fixtures
cover access with no windows, draft flushing, modal barriers, late confirmed
deletions after dismissal and avoiding stale UI callbacks.
Separate border tests execute the production outer-frame drawing
with oversized children, scan all four painted edges after growth/shrink,
check invalidation at the new size, and check the popup's clipping flags. These
are host raster tests and do not reproduce Huawei's physical display compositor.
Model fixtures cover provider metadata, native Gemini pagination,
public documentation without credentials, snapshot identity, saved profiles,
supported effort parameters, bounded replies and editable context rejections.
Manual-parameter fixtures cover save/reopen, actual request fields, refresh,
invalid edits and reset to the newest defaults. Production model-row callbacks
verify name-only labels, inline selection, matching gears and worker guards.
Sixteen real-browser cases
cover live reflow, note/chat Markdown, math, CJK, diagrams, follow-up retention, local image
previews, invalid image URLs, reset, sanitization and zero external requests.

The host AI test bootstrap downloads checksum-pinned JSON-java **20240303**
into ignored `.tools/ai-tests`; Android uses its built-in `org.json` instead.
No new runtime dependency is added. Prepare tablet updates only with
`scripts/build-release.sh` and the permanent release signing certificate.
Page and backup format 8 are unchanged.

The alpha.4 validation run passed **276,370 JVM assertions in 119 suites**,
sixteen browser cases, debug/release lint and builds, and permanent-signer
verification. The final composer and multitouch cancellation changes were
rerun in their focused fixtures after the full suite.
The new action icons were visually inspected from the production vector paths.
The Markdown chat screenshot was visually inspected for text, equations,
tables, code, diagrams and Chinese; it does not verify the native panel on e-ink.

No tablet is connected for this task. Physical keyboard/IME layout, drag/resize,
multiple-window stacking, docking, stylus exclusions, e-ink appearance, RAM use
over long chats, and live calls
with the owner's provider accounts still need acceptance on MatePad Paper.

Implementation references:
[OpenAI Chat Completions](https://developers.openai.com/api/reference/resources/chat/subresources/completions/methods/create),
[GPT-6 Luna](https://developers.openai.com/api/docs/models/gpt-6-luna),
[Anthropic Messages](https://platform.claude.com/docs/en/api/messages/create),
[Claude models](https://platform.claude.com/docs/en/models/overview),
[Gemini OpenAI compatibility](https://ai.google.dev/gemini-api/docs/openai),
and [DeepSeek API](https://api-docs.deepseek.com/).
Model discovery follows [OpenAI's model list](https://developers.openai.com/api/reference/resources/models/methods/list),
[Anthropic's paginated model list](https://platform.claude.com/docs/en/api/models/list)
and Gemini's OpenAI-compatible model-list API. Image payloads follow the
providers' chat image content formats, including [Anthropic vision](https://platform.claude.com/docs/en/build-with-claude/vision).
Automatic specifications follow [Claude's model capabilities](https://platform.claude.com/docs/en/api/http/models/list),
[Gemini's native model metadata](https://ai.google.dev/api/models),
[DeepSeek's model metadata](https://api-docs.deepseek.com/api/list-models/), and
[OpenAI's public model documentation](https://developers.openai.com/api/docs/models).
