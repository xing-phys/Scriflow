# Privacy and local storage

Notebooks work locally on the tablet. Scriflow has no app account, analytics,
advertising, crash-reporting service, or cloud sync. Optional [AI chat](ai-chat.md)
uses Android's `INTERNET` permission to contact the provider you configure when
you connect or disconnect a provider, send or retry a chat message, use a tool
or fetch models. Ordinary notebook editing and
Markdown rendering do not make network requests. The optional
[Browser](browser.md) contacts the websites and resources you visit.
Optional [Screen cast](screen-cast.md) serves the visible Scriflow screen to
password-authorized browsers on the connected Wi-Fi while casting is on.

## alphaXiv

Connecting is optional. Scriflow encrypts your API key using a separate Android Keystore key and
sends it only to [alphaXiv’s MCP endpoint](https://www.alphaxiv.org/docs/mcp) over HTTPS.
The feeds, cloud folders, following list and extracted text are fetched on request. Literature
and researcher searches send your query and selected options to alphaXiv. PDF search sends the paper ID
and questions. No local PDF or annotation data is sent by these searches. Tapping a folder in
the bookmark menu adds or removes the paper on your connected account immediately.
Folder deletion, moving a paper and following changes require confirmation. If a connection fails during a change,
check your account before trying again.

Scriflow sends public arXiv IDs from the feeds to the [arXiv API](https://info.arxiv.org/help/api/user-manual.html)
for titles, authors and abstracts. Visible feed and library cards can request a versioned public preview from
`thumbnails.assets.alphaxiv.org` without the MCP key. These images are cached in memory.
Recent renders previews locally from your downloads. Scriflow requests library entries from
arXiv only when you ask for a public PDF or abstract. Lists and extracted text are held in memory. Downloaded papers, their IDs,
reading positions, annotations and attached notes live in a separate app-private catalog on the tablet. **Recent**
opens locally and remains available if you replace or remove the key, including when you switch accounts.
Deleting a download in **Recent** removes the PDF, its local annotations and its attached notes.
This leaves cloud folders intact.
Use **alphaXiv → Connection settings → Remove key** to disconnect. Revoke the key in alphaXiv settings
to invalidate it.

Opening website links uses the normal browser history, cookies and sign-in session.

## Wi-Fi Sharing

Wi-Fi Sharing starts from its own panel and listens on the tablet’s connected
Wi-Fi IPv4 address. A fresh pairing code authorizes browsers for that session.
The tablet and browsers exchange items directly over unencrypted HTTP on the
local network. Use trusted Wi-Fi.

Only files selected with Android’s file picker and links sent from the panel
are offered to paired browsers. Temporary copies of outgoing files are kept in
Scriflow’s private cache for the session. Pairing codes, browser sessions and
links are held in memory. Completed incoming files are saved to **Downloads →
Scriflow Wi-Fi Sharing** and remain there after Stop. Scriflow opens a received
link when you tap **Open link**. [Wi-Fi Sharing guide](wifi-sharing.md)

## Local screen casting

Casting starts only from its controls after Android capture consent, with a
persistent notification and Stop action. It uses the tablet's Wi-Fi IPv4
address and a local HTTP server. The password is an access gate; **HTTP does
not encrypt passwords, session cookies or screen images against traffic
interception**. Use a trusted network. No cast data is sent to a cloud service.

Passwords, random browser sessions and the latest JPEG remain in memory only.
Settings and cast controls are excluded. Leaving the app or losing app window
focus blocks new frames; returning resumes. Brief app-popup focus handoffs
retain only the previous safe picture. Private/background transitions clear
immediately. Capture/JPEG/HTTP use a private process, controlled through
visibility leases and stopped when the UI controller dies. Display off/lock, Wi-Fi loss/address
changes and Stop close the session. Other visible app content, including
private notes, AI replies or signed-in websites, is shared with authorized
viewers. The viewer is read-only and does not receive notebook files or remote
control. Each new cast requires fresh authorization. See the [cast guide](screen-cast.md).

## Notes and settings

Notebooks are stored in the app's private directory. They contain handwriting
coordinates, pressure, timing, pen styles, page order, paper choices, and notebook
names. Inserted figures are stored as PNG pixels within each page. Markdown blocks
retain their original text and source/rendered vector appearances. PDF notebooks also retain the complete original PDF and outline headings.
App preferences remember tool widths, tool position, reading position, and
second-note workspace placement, PDF crop areas, page mode and PDF contrast.
Reading preferences are stored separately from page content and excluded from
editable notebook backups, like other local view settings.
Scriflow does not add encryption to its notebook files; protection of the
tablet and its storage depends on the device and its configuration.

Markdown compilation uses a short-lived local WebView with bundled scripts and
fonts, no Java bridge and blocked network loads. Reading saved blocks uses native
PDF rendering. External Markdown images require embedding; remote URLs are
shown as placeholders. Unsaved typing has private recovery drafts, retained
across interruption until successful publication to the note. Those drafts are
not included in notebook backups until the block is committed.

Uninstalling the app or clearing its storage removes its private notes and
settings. Android automatic app backup is disabled. Make editable `.inkbook`
backups through the library and keep them outside the app's private storage.

## Offline books

Imported ebook originals, custom fonts, reading positions and text annotations
live in private app storage. They are separate from notebook backups. Explicit
JSON/Markdown export writes reading notes to the chosen destination; linked
handwriting is backed up through its ordinary notebook. Keep original ebooks
outside private storage before uninstalling or clearing app data.

The ebook reader bundles its parsers, DjVu decoder and browser assets. It strips
book scripts, embedded frames and forms and blocks network content with both
content policies and the engine request filter. Book frames receive no native
port. The trusted reader can read only its selected original and custom font.
An external web link asks before opening in Browser. **Dictionary** explicitly
hands the selected term to the installed Eudic app. See [Books](ebook-reading.md).

## Browser and saved websites

The Browser bundles GeckoView, the Firefox engine, for HTTPS websites. Live
pages can run JavaScript and use the engine's private cookies and website
storage. Third-party cookies are blocked by default; Browser data settings can
allow all cookies or block them entirely. Website permission requests are denied;
new-window links require a user gesture and open in the same browser screen.
Engine telemetry uploads, studies and predictive page loads are disabled.
Browser website data uses a separate engine profile from earlier WebView builds,
so a website may ask you to sign in again after this update. Web pages receive
no JavaScript bridge to app code, notebook files, AI conversations or credentials. The app's cleartext HTTP restriction remains
in force, and certificate errors are never bypassed.

Save writes a page snapshot and its title, original address, time and size
under the private `websites/` directory, independently of browser cache. An
app-owned isolated extension freezes the rendered document and fetches its
HTTPS resources, including styles, images and fonts, to embed them in HTML.
It can access the page for this capture, but does not expose an API to the page.
Saved copies can contain information visible in a logged-in page; password
input values are removed. Offline reading disables page JavaScript and blocks
network loads before opening the file, including loads from frames and styles.
A restrictive content security policy supplies an additional layer. Existing
MHTML copies use a separate WebView reader with scripts and network disabled.
The reader permits
only its selected local archive; following an external link offers an explicit
online opening. There is no automatic refresh or sync of saved copies.

Browser UI preferences remember the controls' position, collapse state, size,
contrast and font choices. The browser stores the selected English and Chinese
fonts in private app storage. Its isolated extension loads the fonts into live
pages or applies an in-memory stylesheet to offline HTML. It does not add paths
or font bytes to saved files. The legacy MHTML reader places a temporary
copy with fonts in private cache and removes it on close. Website scripts
can observe the resulting typography on live pages.
Remove the private copies in **Browser display**.

Bookmarks, named collections, pinned shortcuts and up to 1,000 recent addresses
are stored in a separate private catalog. Tab destinations and selection persist
locally; this metadata contains no copied form values or password vault. Search
queries go to your selected provider only when submitted; there are no automatic
suggestion requests. The native start page does not fetch pinned websites or
favicons. Restoring a selected website tab can contact that website.

Browser data settings can clear cookies/storage, caches and history independently,
or target a host. Clearing cookies can sign you out; clearing caches keeps login
cookies. Open website sessions close first, and restorable tab addresses are
removed. Android state snapshots from before the clear are rejected. Cookie-domain counts are read by the app-owned background extension;
cookie values are not displayed or exposed to page scripts. Bookmarks, pins,
collections, offline archives and notebooks are preserved. Clearing history also
clears its recovery generation. These controls affect Gecko's website profile;
they do not erase the older WebView profile used before the engine update.

Activity state retains Zen, scroll position and the current history across
recreation. Offline history is confined to the selected archive. These view
preferences do not modify snapshots or enter notebook backups.

Use the delete icon in Saved websites to remove a snapshot after confirmation.
Snapshots are excluded from editable notebook backups and Android automatic
backup. Clearing app storage or uninstalling removes them along with browser
website data. Scriflow adds no encryption to saved page files.

## Optional AI chat

**ChatGPT** uses OpenAI's [Sign in with ChatGPT](https://developers.openai.com/siwc/token-sharing-open-source)
flow. Your system browser handles sign-in. Scriflow creates a random installation
identifier and listens temporarily on this device's loopback interface for
the authorization code. The connection uses a verified account ID, email when
provided, client registration, permissions and tokens. These are encrypted with
an Android Keystore key in app-private storage. The installation ID, connection
status, provider name and model preferences are stored locally outside that
encrypted record. Avoid personal information in provider names if you share a tablet.

Scriflow renews access when needed for an authorized request. ChatGPT requests
go directly to OpenAI. ChatGPT plan usage requires your separate permission.
**Sign out** clears tokens and requests remote revocation. **Delete provider**
also removes the saved registration. If revocation cannot be confirmed, disconnect
in ChatGPT settings. Sign-out leaves your local chat history intact.
The account does not sync ChatGPT history into Scriflow.

Send shares the active text, attachments and Markdown formatting instructions directly
with the configured provider over HTTPS. Notebook pages, handwriting, figures
and PDFs are not attached automatically. Content pasted into chat becomes part
of that conversation. Selection controls can append Markdown source, selected
handwriting or image copies to a local chat draft. Appending does not send them;
Send submits the draft. Pending images can be removed first. Sent images are
included in follow-ups until summarized and stored in the private transcript.
Fetch available models authenticates with your entered/saved key and retrieves
model IDs, capabilities and limits without conversation or notebook content.
For Google's standard endpoint, discovery uses its native model API with the key
in a header. For OpenAI's standard endpoint, fetching enabled models or completing
a model's missing settings can also read its public documentation from
`developers.openai.com`, with no API key or chat content attached. Custom servers
use their own reported metadata and are not assumed to match official models
with similar IDs. Model specifications, selected IDs and optional thinking
preferences are cached locally by provider/endpoint, independently of credentials
and outside notebook backups. The cached catalog also keeps unchecked model
names, fetched defaults and optional manual overrides. Refresh preserves
overrides; resetting a model restores its fetched defaults. Unavailable metadata
uses provider defaults. Saving publishes the connection, encrypted key, selected
models and parameters together; API keys are never in model records.
Your provider's data and retention policies apply.
OpenAI requests set `store: false`. Providers may cache prompt prefixes.
Scriflow requests ephemeral prompt caching on the official Claude endpoint.
Token and cache counts returned with replies are saved locally with the chat.
They are excluded from the conversation text sent on subsequent turns.
When you send near the model's known input limit, Scriflow may make one
extra request to the same provider to summarize older turns. You can also
request this with **Context → Compact context**. The summary request
includes earlier messages, their files, sources and any previous summary.
It excludes the new question and draft. Subsequent requests use the
summary in place of those originals. Both remain stored locally. Summary
requests use the selected account's allowance or API balance.
Scriflow does not retry automatically, collect analytics or sync in the background.

API keys are encrypted with AES-GCM using Android Keystore and kept in private
preferences. They do not enter the Markdown WebView, notebook exports/backups,
text-field saved state or logs. Settings → AI chat → Remove saved key removes
the selected provider's credential. Chat histories and unsent drafts are
unencrypted private files, independent of notebooks and excluded from editable
backups. Sessions save independently with their provider, endpoint, model,
automatic title, timestamps, messages and draft attachments; no API key is stored
in a session. New chat and closing preserve earlier sessions. History lists local
sessions and can reopen or delete one after confirmation. Opening history makes
no provider request. Deletion removes that session's local transcript and drafts;
a small deletion marker prevents pending work from recreating it. This does not
delete any records held by the provider. Earlier local chats are imported
automatically. Clearing app storage or uninstalling removes histories and
credentials.

Multiple chat windows use independent sessions and requests. Reopening an
already-open session restores that window rather than creating a second writer.
Private window preferences store their session IDs, short titles, public
provider/endpoint/model, geometry and minimized state, without credentials or
full transcripts. History in the toolbox tray works without opening a chat;
listing and deletion use local archive operations without provider calls.
The send arrow submits the draft. An already-started reply can continue
during rotation, while minimized or when the editor is in the background.
While the app process is running, reopening that chat reconnects to the same
request. The stop button and **Close chat** cancel the local request.
Unsubmitted drafts in other windows are never mixed into its provider request.

Chat rendering uses bundled scripts and fonts, blocked WebView network loads,
sanitized content and no JavaScript bridge. Links cannot navigate and external
images are placeholders. The native HTTP client sends API requests separately,
rejects cleartext endpoints, and never follows redirects with your credential.

Page deletion in development version 0.29.0-dev.1 removes a page from the visible
notebook and future exports/backups. Its private ink files remain for undo and
recovery; this is not secure erasure or immediate storage reclamation. Independently
saved PDFs and backups also keep the content they contained when created.

## Exports and backups

Figure, PDF, ebook, font and backup imports and exports use Scriflow's Files
browser. It requests shared-storage access: Android 10 uses storage permissions
and newer Android versions use All files access. The picker browses mounted
shared storage, not cloud document providers. The writable transfer provider is
private to Scriflow; file sharing uses separate read-only URI grants.

- PDFs contain notebook names and visible page content; they are for reading
  and sharing, rather than restoring an editable notebook. Exports from imported
  PDFs also preserve original document metadata and catalog resources, including
  attachments when present. They are not a redaction tool.
- `.inkbook` backups contain the notebook's name, ordered pages, handwriting
  samples, pressure, styles, inserted figure pixels, Markdown source/appearances,
  and persistent object IDs. They exclude undo
  history and device settings. PDF notebooks include the entire original PDF,
  including source pages removed from the note, plus note outlines.
  **Backups are unencrypted.**
- Export preparation uses private temporary files. Share exports or backups
  only with people and storage providers you intend to receive their contents.

## Permission and diagnostics

`ACCESS_NETWORK_STATE` reads connection state for the Wi-Fi indicator.
`INTERNET` permits optional AI requests and browsing. The bundled browser also
declares `WAKE_LOCK` and `MODIFY_AUDIO_SETTINGS` for its standard runtime/media
support. AndroidX declares an app-private signature permission for internal
receivers. `RECORD_AUDIO` is requested on the first online Browser entry for
website voice input; microphone hardware is optional. Denial is not proactively
repeated on each entry. A foreground HTTPS page also needs explicit consent in
a prompt naming its exact origin. Allow or Block is remembered for that origin,
and can be changed in Settings; other origins and offline copies do not inherit
it. Android app settings can revoke the app-level microphone permission. Audio
is handled by the website you choose to use; Scriflow does not add a native
recording or transcription service. Files requests shared-storage access when
needed; the app does not request camera or location access.
Hidden browser sessions suspend media playback and capture-bridge retry timers;
clocks pause in the background. Explicit HTTP pages are allowed and identified
as unencrypted. The status bar also shows the
tablet's time and battery level.
Confirmed PDF web links and web links opened from Android use Scriflow Browser
with its usual cookies and history. Other supported PDF links, such as email
addresses, open in another installed app. PDF text selection stays local. Only tapping the
dictionary icon sends the selected text to the installed Eudic app through its documented floating-window URL
scheme. Eudic handles its own permissions, storage and any network use. Text
extraction stays on the tablet; Scriflow does not upload PDFs or run cloud OCR.
The clipboard changes only when you explicitly tap Copy.

**Desk Clock** uses the system time, local calendar and your lettering
preferences. By default it checks whether the tablet is plugged in
to decide whether to keep the display awake while visible. It stores no clock history and requires no Accessibility service
or battery exception. Android controls locking and authentication.

On MatePad Paper, floating apps can use the optional **Scriflow floating app
controls** Accessibility service. You enable it in Android Accessibility
settings. Scriflow checks the focused app's package and locates its native
title-bar buttons by identifier before tapping them. Window-control checks and
floating sessions stay in memory on the tablet.

Development builds include diagnostic screens and checks. Diagnostics can
export firmware metadata and captured diagnostic handwriting when explicitly
used. These tools are excluded from release entry points. Before sharing a bug
report, review screenshots, notebook titles, handwriting, device details, and
logs for personal information. Use a disposable notebook whenever possible.

The notebook chat uses the official DeepSeek tools API for speech. Outside
ChatGPT, the optional **Recognize with DeepSeek** action sends the file to
DeepSeek immediately for recognition. **Attach a file** prepares a local copy
for the selected model and sends it with the message. With multiple official
DeepSeek profiles, the tool prompts for the account to charge.

For ChatGPT, the globe allows OpenAI to search the web. Finishing dictation
sends the recording to DeepSeek without another prompt and uses its API balance.
With several eligible accounts, Scriflow remembers your dictation choice on
this device. Read aloud asks you to confirm which DeepSeek account will
receive the selected reply text and pay for speech. Without an official
DeepSeek key the buttons offer setup.
The transcript stays in the editable draft until you send it. Only those
two speech actions can use DeepSeek in a ChatGPT chat. Changing provider
profiles turns web search off.
Scriflow saves reasoning effort with each selected model on the device.
Changing the setting makes no network request. The next model request uses
the selected level.
With the globe enabled, official DeepSeek Flash can search as part of the
model request. Other tool-capable models outside ChatGPT can ask Scriflow to send a generated
query to the selected DeepSeek account. The query may include words from the
conversation or attached material. The search results return to the selected
model. Scriflow saves search queries and sources with the conversation.

Send shares the active context with the provider and model selected in
that chat. If you switch providers, the new provider may receive the previous
summary and the remaining messages, sources and attachments. Alternate
branches remain local. The first alpha’s separate Full AI history is not imported.

The embedded chat display receives the conversation and local previews for
its own window. It uses the Android app's local archive. The WebView has no
API keys, automatic network requests or browser history store. Opening a source
link takes you to the browser.
