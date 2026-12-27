# Changelog

The first public release, 0.28.0-beta.1, used the name Scribblow. Current
development uses Scriflow. Earlier version numbers below
identify development milestones. Detailed historical verification is in
[development history](docs/development-history.md); pending checks in those
records describe their original milestone, not the current acceptance status.

## 0.59.0-alpha.1 — Editing, clipboard, typography and AI notes (2026-12-27)

- Tap Paste beside Magic Select, then tap where you want the copied strokes, snapshot, figure or Markdown block. Handwriting remains editable.
- Hold Backspace for faster deletion. Long-press text to select it and use Copy or Cut on the keyboard. The clock opens up to 12 recent text and image items kept in memory.
- Paste images into AI chat drafts and supported website message fields. Websites can process attachments as soon as you paste.
- Choose individual font styles in ebooks and Browser. Saved websites load custom fonts from a private display copy with scripts disabled.
- Set English and Chinese fonts independently for Markdown and AI chat. Markdown previews keep their zoom while reflowing.
- Preview AI derivations and insert them as arranged, editable Markdown boxes. Settings now groups preferences into seven adaptive panes.
- ARM64 · Android versionCode 209. Physical MatePad Paper testing remains pending.

## 0.58.3-beta.1 — Magic Select, PDF reading, fonts and floating windows (2026-12-26)

- PDF selection uses a lighter 15% black highlight and follows columns, captions and display equations more closely. Complex layouts can still be ambiguous. Copied math is plain text.
- Magic Select captures the paper or PDF, figures and handwriting inside a loop. Copy, duplicate, export or attach the snapshot to an AI draft.
- Hold Backspace for repeated deletion, including while composing Pinyin.
- The ebook and browser font pickers group styles by family and prefer the regular face. Browser display offers separate English and Chinese fonts, also available on saved websites. Tap outside to dismiss.
- Floating notes, browser windows and ebooks share the chat window’s rounded frame and compact controls. Tap the lower-left dots for position, size, minimize and close. Drag the bottom-right corner to resize. Chat controls open from the title.
- ARM64 · Android versionCode 208. Physical MatePad Paper testing remains pending.

## 0.58.2-rc.2 — PDF selection and keyboard paste (2026-12-26)

- Selected words now appear directly on the PDF page at 30% black, beneath annotations.
- Hold and drag across words and lines on one page. Adjust either end with the black handles. The rounded toolbar offers Copy and Eudic. Only tapping the dictionary icon opens Eudic.
- Tap the keyboard clipboard icon to paste plain text into the focused field, including floating and split chats. Multiline text and selection replacement are supported.
- ARM64 · Android versionCode 207. Physical MatePad Paper testing remains pending.

## 0.58.2-rc.1 — PDF links, AI replies and browser display (2026-12-26)

- Copy PDF links directly from the Open dialog. Selected words now use 30% black on the page.
- Attaching the current notebook no longer mistakes a view refresh for an edit. AI replies continue across rotation and minimization while the app process lives.
- ChatGPT dictation uses your configured DeepSeek account without repeated confirmation. If several accounts are available, choose one once. Transcription uses the DeepSeek API balance.
- Improved prompt reuse and reporting of cache reads and writes. Actual hits depend on the provider.
- Open **Browser display** to adjust contrast or import a TTF or OTF font up to 32 MiB.
- ARM64 · Android versionCode 206. Physical tablet and live provider checks remain pending.

## 0.58.2-beta.1 — Long AI chats and native attachments (2026-12-22)

- ChatGPT uses its own search and accepts files directly. Only dictation and read aloud use DeepSeek in ChatGPT chats. Turn on the globe and paste a URL to ask about a page. The separate manual search and link actions are gone.
- The 40-round cutoff is gone. Tap **Context** to inspect estimated usage, read the summary or compact earlier exchanges. Near 80% of a known input budget, Send may use one extra request to the selected model. Originals stay in local history.
- Expand **Tokens** under a reply to see reported input, output and cache usage. Scriflow enables ephemeral caching for the official Claude endpoint.
- Older APKs may be unable to open chats saved with usage data or summaries. Live provider behavior and tablet testing remain pending.
- ARM64 · Android versionCode 205.

## 0.58.1-beta.2 — AI chat and PDF selection (2026-12-22)

- Fixed “Invalid chat window” when starting or reopening a ChatGPT conversation.
- Tap the notebook icon beside the paperclip to attach the current note as a PDF. **Read a file** opens Scriflow Files.
- Removed extra title and focus borders, spaced out chat controls, and marked active web search and dictation with thin black circles. Handwriting previews keep the thumbnail and remove button.
- Holding a PDF word highlights it in light grey during Eudic lookup.
- ARM64 · Android versionCode 204.

## 0.58.1-beta.1 — alphaXiv, browser and dialog updates (2026-12-22)

- Manage paper folders from the bookmark menu. The overview shows the folder name or count. Sort compact library grids or lists by date added, title or publication date.
- Create floating notes for a paper and reopen them from Recent. Paper notes stay separate from the main Notebooks library.
- Scriflow opens web links internally and can be selected as the Android default browser.
- ChatGPT sign-in opens only Scriflow Browser. The browser shares the app’s security context. Live sign-in on the tablet remains unverified and may fail. Authorization and callback URLs are omitted from browsing history.
- White surfaces and black outlines distinguish dialog buttons from unframed selection rows, including in Settings.
- ARM64 · Android versionCode 203.

## 0.58.0-rc.1 — ChatGPT and reasoning controls (2026-12-22)

- Connect an eligible ChatGPT plan in **Settings → AI providers**. Choose a model, ask questions, and use web search where supported.
- Tap the model and effort in the composer to change reasoning levels or switch models. Scriflow remembers the level for each saved model and provider profile.
- Dictation and read aloud in ChatGPT chats require a separate DeepSeek API account. Scriflow asks before sharing the recording or reply text and using that account’s balance.
- Live ChatGPT sign-in, plan usage and speech still need testing on a physical tablet.
- ARM64 · Android versionCode 202. [AI chat guide](docs/ai-chat.md)

## 0.58.0-alpha.4 — Model and reasoning menu (2026-12-22)

- Tap the model and level beside the microphone to open **Intelligence**. A checkmark shows the current level. Tap another level to change it, or **Auto** to reset it.
- Choose **Model** in the same popup to switch providers or models. Models without reasoning levels open the saved model list directly.
- ARM64 · Android versionCode 201. [AI chat guide](docs/ai-chat.md#choose-reasoning-effort)

## 0.58.0-alpha.3 — Compact AI composer (2026-12-22)

- Tap the effort beside the model to open a small strip of tabs. The selected level is highlighted. Choose a level or tap outside to close the strip.
- ChatGPT's composer has the same one-line toolbar as the other providers. Open the model selector to see plan details. **Manage usage** is available there and in the chat title menu. The speech prompt identifies the DeepSeek account that will be charged.
- ARM64 · Android versionCode 200. [AI chat guide](docs/ai-chat.md#choose-reasoning-effort)

## 0.58.0-alpha.2 — Voice and reasoning controls (2026-12-22)

- In ChatGPT chats, tap the microphone to dictate or the speaker under a reply to hear it. Scriflow asks before sharing audio or reply text with DeepSeek and using its API balance. Without a key, either button opens setup.
- Tap **Effort** beside the model name to choose a supported reasoning level or **Automatic**. Scriflow remembers the choice for each saved model in each provider profile.
- Explicit effort choices now carry through to DeepSeek web search and Gemini notebook and search requests.
- ARM64 · Android versionCode 199. [AI chat guide](docs/ai-chat.md#choose-reasoning-effort)

## 0.58.0-alpha.1 — ChatGPT provider (2026-12-21)

- Open **Settings → AI providers → Add provider → ChatGPT** to connect an eligible ChatGPT plan in your system browser. Plan access requires separate consent. OpenAI API keys and DeepSeek accounts keep their existing billing.
- Choose from the account’s models, stream replies, and send selected handwriting or notebook PDFs to models that accept them. The globe offers ChatGPT web search where available. **Manage usage** opens your ChatGPT limits.
- Sign out to remove tokens while keeping local chats. DeepSeek tools ask for an account when used in a ChatGPT chat.
- Tablet testing is pending for live sign-in, plan access and replies. [Setup guide](docs/ai-chat.md#connect-a-chatgpt-plan)
- ARM64 · Android versionCode 198.

## 0.57.0-rc.1 — Desk Clock (2026-12-21)

- Tap the Home clock to open a full-screen dial, digital time and lunar calendar. Tap anywhere or press Back to return.
- Desk Clock keeps the tablet awake and unlocked, updates once a minute and leaves the frontlight under system control.
- Press Power to use Huawei’s lock screen. Scriflow’s sleep overlay, clock Accessibility service and minute alarms have been removed.
- If you enabled **Allow minute updates** in an earlier version, you can restore battery optimization for Scriflow in Android Settings. Desk Clock works without that exception.
- ARM64 · Android versionCode 197.

## 0.57.0-alpha.2 — Desk Clock brightness (2026-12-21)

- Desk Clock leaves the frontlight under system control and follows your brightness setting.
- ARM64 · Android versionCode 196.

## 0.57.0-alpha.1 — Desk Clock (2026-12-21)

- Tap the Home clock to show the full-screen dial, time and lunar calendar. Tap anywhere or press Back to return.
- Desk Clock keeps the display awake, requests minimum brightness and updates once a minute. The regular desktop still shows seconds.
- Huawei handles the lock screen again. Removed Scriflow’s sleep overlay, its Accessibility service and minute alarms. If you previously enabled **Allow minute updates**, you can restore battery optimization for Scriflow in Android Settings.
- ARM64 · Android versionCode 195.

## 0.56.2-rc.1 — Chat home, writing and daily agenda (2026-12-21)

- Open **AI chats** on Home to search conversations by title, provider or model. Reopen a session, pin it, filter drafts or start a new chat. Opening the page creates no session.
- Write on the last sheet of note paper to add a matching blank sheet without moving the view. Annotating a PDF page leaves the page count unchanged.
- Today's Agenda scrolls to the current task or gap. One border surrounds all handwritten rows of each active task, with times outside. Start-only entries stay highlighted for one minute. A thick line shows where the current time falls between tasks.
- In landscape, Recent Apps sits below Recent Ebooks, leaving the full column for Recent Notes.
- Keep the page background picker and browser loading indicator compact on wide displays.
- Android versionCode 194. Physical MatePad Paper testing is pending.

## 0.56.1-rc.1 — MatePad Paper sleep clock (2026-12-20)

Scriflow’s clock and calendar now keep updating on MatePad Paper during deep idle. The clock schedules the next minute before drawing and briefly holds the CPU awake for each refresh. The calendar advances at local midnight.

**After updating**, open **Settings → Desktop → Lock screen → Allow minute updates** and confirm **Allow**. If battery optimization is already off for Scriflow, no change is needed. This exception applies to the whole app and may increase standby battery use.

- Removed the sleep report and diagnostic counters from Settings.
- Verified seven consecutive updates on a USB-connected MatePad Paper, including six in deep idle. Midnight rollover passed emulator checks. Unplugged overnight battery use remains unmeasured.
- Signed ARM64 APK · Android versionCode 193.

## 0.56.0-alpha.8 — Lock screen settings (2026-12-20)

- Remove the sleep report and technical counters from **Settings → Desktop → Lock screen**. Keep the preview, accessibility shortcut and battery controls.
- Stop recording sleep diagnostics and delete the previous report when the clock service connects or its settings open.
- Android versionCode 192.

## 0.56.0-alpha.7 — Sleep clock in deep idle (2026-12-20)

- Open **Settings → Desktop → Lock screen → Allow minute updates** to request Android’s battery exception. Without it, Android can defer the next alarm after a single clock update. This optional setting affects all of Scriflow and may increase standby battery use.
- Schedule an idle-capable alarm from the first minute and arm the next one before drawing the clock and calendar.
- Keep **Last sleep** across app restarts, including a partial report if the clock was interrupted.
- Android versionCode 191. A USB-connected MatePad Paper received six consecutive minute alarms in deep idle and a seventh after normal power management resumed. All seven updates reached the display driver. Optical refresh and unplugged standby consumption remain unverified.

## 0.56.0-alpha.6 — Sleep clock refresh (2026-12-20)

- Send the clock and calendar directly to the Android display surface on each minute change. Briefly hold the CPU awake for the update and retry a failed post once.
- Schedule the wakeup just after the minute boundary so a slightly early alarm still reads the new time. Resume with the current time after display suspension.
- Show the last sleep session’s alarm and frame counts in **Settings → Desktop → Lock screen**.
- Android versionCode 190. The ARM64 emulator checks cover screen-off alarms and midnight pixel changes. Physical MatePad refresh and standby battery use are pending.

## 0.56.0-alpha.4 — alphaXiv contrast and math (2026-12-18)

- Mark selected controls with black outlines on white and use dark icons and labels throughout alphaXiv.
- Typeset LaTeX in paper titles, previews, abstracts, extracted text and PDF search snippets with the bundled offline MathJax renderer.
- Android versionCode 188. Live account and physical tablet checks remain pending.

## 0.56.0-alpha.3 — alphaXiv Explore (2026-12-18)

- Open directly on For You with AI search above the feed. Switch to Trending or open search options with the filter icon.
- Browse title-first paper cards with first-page previews and shortcuts for reading, saving and searching PDFs.
- Expand the icon sidebar for labels. On wide screens, find researchers from the current feed.
- Android versionCode 187. Live account and MatePad Paper testing are pending.

## 0.56.0-alpha.2 — alphaXiv reader and library (2026-12-18)

- Use the official alphaXiv mark on Home. Read and annotate downloaded arXiv PDFs in a dedicated catalog.
- Resume PDF reading offline from Recent. Local deletion removes the PDF and annotations without changing the cloud library.
- Discover papers, search indexed PDFs by question, jump to matching pages and follow researchers with alphaXiv.
- Create and manage cloud folders and save, move or remove paper memberships with confirmation.
- Android versionCode 186. Live account and MatePad Paper testing are pending.

## 0.56.0-alpha.1 — alphaXiv papers (2026-12-18)

- Replace the New note shortcut on Home with alphaXiv. Use **Notebooks → +** to create a notebook.
- Connect with an encrypted alphaXiv MCP key to browse For You, Hot and My library. View public arXiv abstracts, read extracted text where available or open the full website.
- Save public arXiv PDFs as local notebooks. Opening a paper again reuses its annotated copy. The integration makes no changes to your alphaXiv account.
- Android versionCode 185. Signed-in account and physical MatePad Paper checks are pending.

## 0.55.0-alpha.3 — Sleep clock updates (2026-12-18)

- Request a brief CPU wakeup for the next minute while the MatePad sleep clock is visible. Cancel it on wake or dismissal.
- Refresh the hands, digital time and calendar from the current local time, even after delayed delivery. The Settings preview also follows minute changes.
- Deep idle can delay alarms. Physical E Ink refresh and battery use remain unverified.
- Android versionCode 184.

## 0.55.0-alpha.2 — Sleep clock typography (2026-12-18)

- Match the desktop clock and calendar stickers in the sleep display and Settings preview.
- Show Chinese lunar dates, festivals and solar terms using the separate clock and calendar calligraphy preferences.
- Android versionCode 183.

## 0.55.0-alpha.1 — MatePad Paper sleep clock (2026-12-18)

- Preview an analog clock, digital time without seconds and a monthly calendar in Settings → Desktop → Lock screen.
- Add an optional display-only accessibility service for the MatePad Paper sleep screen. Keep the orientation at lock and leave authentication and sleep timing to the system.
- Android versionCode 182.

## 0.54.5-rc.3 — Desktop efficiency and faster reopening (2026-12-18)

- Keep seconds visible on Home and redraw just the seconds digits on ordinary ticks. The existing Keep screen on and Recent apps preferences are unchanged.
- Reuse unchanged planner data, ebook listings and pinned browser links. Lay out shelf thumbnails and browser controls earlier when opening a tool.
- Reuse the last visible PDF background when reopening the same notebook at the same scale and contrast. Release those pixels under memory pressure.
- Android versionCode 181.

## 0.54.5-rc.2 — PDF downloads, paper picker, and chalk wordmark (2026-12-16)

- Save PDFs from alphaXiv’s Download Paper menu, including both annotation options. PDFs served for inline viewing still open in Browser.
- Retry early website module load failures with a fresh request.
- Preview note paper templates and apply changes immediately.
- Use the approved chalk wordmark with the original S aligned across headers.
- Android versionCode 180.

## 0.54.5-rc.1 — PDF downloads, planner controls, and note paper (2026-12-15)

- Download papers directly from alphaXiv in Browser.
- Fetch the provider's current AI model list while keeping the settings of models already added.
- Tap the scan icon in Agenda to read a handwritten time. Tap the pencil to bring the strokes back for editing.
- Show completed To-do items in lighter gray. In Settings → To-do, choose to keep them indefinitely or delete them after 1 week, 2 weeks, or 30 days.
- Choose lined, ruled with a left margin, grid, dot grid, or blank paper for a note page. Gray and light-red rules appear in PDF exports and screen casting.
- Android versionCode 178.

## 0.54.4-rc.1 — Browser security update (2026-12-13)

- Update the built-in browser to GeckoView 162 (`162.0.20261204170453`) for
  Mozilla’s Firefox 162 security fixes.
- Android versionCode 177. [Release notes](docs/releases/0.54.4-rc.1.md).

## 0.54.3-rc.2 — Lighter completed tasks and a tighter note header (2026-12-12)

- Use the note eraser’s lighter gray for completed To-do text and handwriting, with a black wavy strike-through.
- Draw three centered dots in the note’s top-left menu button and reduce the space on either side.
- Android versionCode 176. [Release notes](docs/releases/0.54.3-rc.2.md).

## 0.54.3-rc.1 — Wordmark, status, and Agenda refinements (2026-12-12)

- Refine the chalk wordmark with rounder strokes and gentler changes in width. Use black UI borders and dividers.
- Show a 24-hour clock, Wi-Fi, and battery digits with contrasting ink inside the battery. Swipe down for Quick Settings or notifications.
- Tap the note or book title to go Home. Tap its status bar to go back to the shelf.
- Write a time or range in the Agenda field. Tap it for the existing picker or leave it blank for all day.
- Dim completed To-do text and handwriting to gray with a black wavy strike-through.
- Android versionCode 175. [Release notes](docs/releases/0.54.3-rc.1.md).

## 0.54.2-rc.1 — Desktop and reading refinements (2026-12-11)

- Refine the chalk wordmark and desktop lettering, align existing Home marks, and show the 干支 year on the lunar clock.
- Use compact matching toolboxes in notes and ebooks. Tap the left 40% to move back or the right 60% to advance. Notes move one screenful at a time.
- Use the device status bar as Back. Move site status into the browser toolbox and clip floating pages to their rounded frames.
- Preserve desktop app icon colors when casting, place About first in Settings, and use a wavy strike-through for completed tasks.
- Android versionCode 174. [Release notes](docs/releases/0.54.2-rc.1.md).

## 0.54.1-rc.1 — Smaller APK downloads (2026-12-10)

- Compress Android bytecode and omit unused cryptography tables to reduce APK size.
- Ship a single ARM64 APK using the standard filename so existing versions can find it through in-app updates.
- Android versionCode 173. [Release notes](docs/releases/0.54.1-rc.1.md).

## 0.54.0-rc.1 — Scriflow Home and calligraphy (2026-12-10)

- In landscape, use a shortcut rail on the right, side-by-side recent notes and ebooks, and an icon strip for recent apps.
- Read the analog dial and digital time with smaller seconds in both orientations. The dial sits above the time in landscape and beside it in portrait.
- Chalk lettering appears in the Scriflow wordmark, desktop card titles, and English date labels. Calendar day numbers are handwritten.
- Choose 米芾, 颜真卿, or 赵孟頫 for lunar dates, festivals, and solar terms. The calendar grid has its own setting with a Plain option.
- Android versionCode 172. [Release notes](docs/releases/0.54.0-rc.1.md).

## 0.53.0-rc.1 — Floating keyboard and Chinese handwriting (2026-12-09)

- Move the compact keyboard anywhere within Scriflow and switch between English, Chinese Pinyin, and Chinese handwriting.
- Type continuous Pinyin or initials, reuse frequently selected phrases, accept English completions, or expand text shortcuts.
- Use the same native pen surface as blank notes to write one character or a line of Chinese. Tap an offline recognition candidate to insert it.
- Android versionCode 171. [Release notes](docs/releases/0.53.0-rc.1.md).

## 0.53.0-alpha.6 — Spaced keyboard tabs

- Use smaller outlines and add gaps between language, Pinyin, and candidate tabs. Android versionCode 170.

## 0.53.0-alpha.5 — Handwriting pad border

- Inset the handwriting surface so all four rounded corners of the frame stay visible. Android versionCode 169.

## 0.53.0-alpha.4 — Chinese handwriting input

- Tap the pen on the floating keyboard, write Chinese characters or a phrase left to right, then select a candidate to insert it.
- The pad uses the blank notebook's Huawei pen surface and pressure brush. Offline recognition works from completed strokes after a pause. Android versionCode 168.

## 0.53.0-alpha.3 — Faster keyboard input

- Type complete Pinyin sentences, initials, or a mix of initials and full syllables.
- Tap to accept offline English word completions. Create personal text shortcuts in Settings and use them in either language.
- Android versionCode 167.

## 0.53.0-alpha.2 — Pinyin phrase learning

- The keyboard remembers selected Chinese phrases on the device and promotes frequent and recent choices for the same Pinyin. Android versionCode 166.

## 0.53.0-alpha.1 — Floating keyboard

- Drag Scriflow’s compact keyboard by its top handle. It remembers its position and leaves the current page in view.
- Type English or Simplified Chinese with offline Pinyin candidates in Scriflow fields, AI chat, and the built-in browser.
- Android versionCode 165. [Keyboard guide](docs/user-guide.md#floating-keyboard).

## 0.52.0-rc.1 — Automatic web search and e-ink chat (2026-12-07)

- Turn on the globe to let DeepSeek Flash or another tool-capable model search when a reply needs outside information. Search activity and sources are available in chat history.
- Use a monochrome chat. Tap the title for window options, drag it to move the chat, and drag the bottom-right corner to resize it.
- Open provider details from a list and add, edit, or remove models and providers.
- Android build 164 uses the former resize-button space for the composer. [Release notes](docs/releases/0.52.0-rc.1.md).

## 0.52.0-alpha.3 — DeepSeek chat interface in Scriflow (2026-12-05)

- Build Scriflow's unified chat on the DeepSeek chat-demo session and composer. Use the microphone, globe, paperclip and send controls in main, floating and split chat windows.
- Review dictation and notebook attachments together in the draft. Use copy, edit, regenerate, read aloud and version navigation on individual messages.
- Reopen existing Scriflow conversations with the same provider settings, attachments, drafts and branches. Android versionCode 162. [Release notes](docs/releases/0.52.0-alpha.3.md).

## 0.52.0-alpha.2 — Unified notebook chat (2026-12-05)

- Bring DeepSeek voice, web and file tools into the notebook chat, including floating and split windows.
- Switch reply providers in one conversation. Keep tool results, sources and model attribution across follow-ups.
- Edit questions, regenerate with another model and reopen alternate branches from one history entry.

## 0.52.0-alpha.1 — DeepSeek Full AI (2026-12-04)

- Add a DeepSeek workspace with search, citations, URL and file reading, voice input, spoken replies and its own conversation history.
- Show DeepSeek first in provider settings. Saving a DeepSeek key alone unlocks Full AI and preserves the provider selected for ordinary chat.

## 0.51.4-rc.1 — Browser security update (2026-12-04)

- Update the built-in browser to Gecko 161.0.1 (`161.0.20261130185826`)
  for Mozilla’s Firefox 160.0.1 and 161 security fixes.
- Android versionCode 159. [Release notes](docs/releases/0.51.4-rc.1.md)

## 0.51.3-rc.3 — Workspace tools and separate ebook folders (2026-12-04)

- Open Browser and Ebooks from dedicated toolbox icons. The Notes and AI chat
  icons also appear in the ebook toolbox.
- Browser windows use the main start page with shared tabs, pinned shortcuts and
  saved websites. Floating and split windows put their controls in one bottom row.
- Ebooks has its own folders. Existing folders used by ebooks carry over with
  their parent folders. Ebooks keeps highlights, text notes and bookmarks, and
  removes its handwriting links and fixed-copy writing tools.
- The Home calendar uses compact month arrows, a plain Today button, smaller
  date numbers and fine black rules between days.
- Android versionCode 158. [Release notes](docs/releases/0.51.3-rc.3.md)

## 0.51.3-rc.2 — Notebook access after an unavailable selection (2026-12-04)

- Opening an unavailable notebook leaves Recent Notes and Notebooks usable. You
  can open or create another notebook without using Retry.
- Android versionCode 157. [Release notes](docs/releases/0.51.3-rc.2.md)

## 0.51.3-rc.1 — Document windows and browser content size (2026-12-04)

- Open additional notes, ebooks, chats and websites from the toolbox. Move a
  floating document window by its lower-left corner or drag the lower-right
  corner to resize. The position menu docks it on any edge.
- Browser companions start at 80% content size. Choose 50–150% independently
  of the main browser. Browser and notebook toolboxes use lighter line icons.
- Android versionCode 156. [Release notes](docs/releases/0.51.3-rc.1.md)

## 0.51.2-rc.1 — Independent desktop tools and faster DjVu opening (2026-12-03)

- Open DjVu files directly in Ebooks. Full conversion for page-by-page native
  handwriting is available from Reading tools.
- Pages has a more compact toolbar, thumbnails, an icon bar on hold, and support
  for the Keep screen on preference in the overview window.
- Agenda shows scheduled ranges as a vertical timeline. Landscape Home fits up
  to six recent notes and six recent ebooks. Both Home clocks share one listener.
- Home launches each tool in its own Android task. Notebooks and Ebooks have
  their own listings, and the shared Scriflow header returns to Home.
- Android versionCode 155. [Release notes](docs/releases/0.51.2-rc.1.md)

## 0.51.1-rc.3 — Planner writing and Home shortcuts (2026-12-03)

- Agenda and Todo keep native ink active across pen strokes and finger taps.
  Completed strokes reach the row immediately, and the row redraw waits for a pause in writing.
- Calendar cells put festivals at the top and the lunar date at the bottom.
- Home has thinner, labeled icons, a one-tap A5 note, a dedicated ebook library,
  and direct access to AI and the other tools. Returning to a tool can reuse its open screen.
- Home keeps its app and document lists between visits, refreshes the date only
  while visible, and listens for floating window changes while it manages windows.
- **Settings → Desktop → Hide Scriflow in Recent apps** hides Scriflow tool tasks from Android’s overview.
- Android versionCode 154. [Release notes](docs/releases/0.51.1-rc.3.md)

## 0.51.1-rc.2 — Inline planner writing (2026-12-03)

- Open a sticker to edit its entries in one scrollable dialog. Write directly on
  the smaller lines, use entry-level time and task controls, and save the list
  together.
- The calendar uses larger white date cells, vertical lunar dates and festivals,
  and black agenda counts at the bottom of each date.
- The Home shortcuts use larger centered icons, with new designs for Files and
  Saved websites.
- Android versionCode 153. [Release notes](docs/releases/0.51.1-rc.2.md)

## 0.51.1-rc.1 — E-ink clock and planner refinements (2026-12-03)

- Use black numbers, a white dial with a black rim, and outlined selections in
  the agenda clock. The Home clock has a white background and fits AM/PM in
  landscape.
- Remove lines and adjust pen thickness in the smaller Agenda and To-do
  dialogs. The dialogs use the same size in both orientations for the same
  content. New agenda lines use the full width of the sticker.
- Scroll the recent-apps strip to reach up to eight apps with larger icons.
- Android versionCode 152. [Release notes](docs/releases/0.51.1-rc.1.md)

## 0.51.0-rc.2 — Desktop planner and handwriting (2026-12-03)

- Use the Home and Apps dots in the compact top row. Recent apps appear as a
  vertical strip of icons beside recent documents.
- Scroll directly inside the larger Agenda and To-do stickers. The two stickers
  share the same width in portrait and landscape.
- Handwrite multiple entries and add lines in one floating editor. Stickers draw
  the saved strokes as vector paths at a consistent line height.
- Set agenda times with the clock face or number wheels.
- Android versionCode 151. [Release notes](docs/releases/0.51.0-rc.2.md)

## 0.51.0-rc.1 — Scriflow desktop and floating apps (2026-12-03)

- Use Scriflow as the Home launcher, swipe between Home and Apps, and open the
  regular Bookshelf from Home. The dashboard fits portrait and landscape and
  includes handwritten agenda and to-dos, a Chinese lunar calendar, and shortcuts.
- Open multiple floating apps individually in either orientation. Use Huawei’s
  title bar for Full screen and Close, and drag the lower-right corner to resize.
- Keep floating apps above the Bookshelf, notes, and PDFs. Huawei controls the
  window shape during rotation and the limits of manual resizing.
- Android versionCode 150. [Release notes](docs/releases/0.51.0-rc.1.md)

## 0.51.0-alpha.8 — Fullscreen rendering on MatePad Paper (2026-12-02)

- Replace the frozen floating-window image that Huawei could leave over a black
  background when switching to fullscreen. Bring the same running task forward
  so it draws at fullscreen size.
- Android versionCode 146. [Launcher alpha notes](docs/releases/0.51.0-alpha.8.md)

## 0.51.0-alpha.7 — Three floating apps in landscape (2026-12-02)

- Keep Scriflow’s title bar attached to each floating app during focus changes and
  native window actions. The controls and restore bubble use circular buttons.
- In landscape, open up to three compatible apps side by side in narrow,
  portrait-shaped windows. Use **Open apps side by side** from the Apps page.
- Check the Android window before completing Full screen, Minimize, and Close.
- Android versionCode 145. [Launcher alpha notes](docs/releases/0.51.0-alpha.7.md)

## 0.51.0-alpha.6 — Phone-shaped floating apps (2026-12-02)

- Press and hold an icon on the MatePad Paper Apps page to open an app in a
  narrow, portrait-shaped window. The app lays out its content at phone width.
- The title bar places full screen on the left and minimize and close on the
  right. Restore minimized apps from the ball on the desktop edge.
- Android versionCode 144. [Launcher alpha notes](docs/releases/0.51.0-alpha.6.md)

## 0.51.0-alpha.5 — Lunar calendar on Home (2026-12-02)

- Use larger calendar cells that fill the month card. Each date shows its
  Chinese lunar date, applicable Chinese festivals and solar terms, and
  a count of agenda entries. Tap **Today** to jump back to the current date.
- The clock shows today's lunar date and any festivals or solar terms.
- Android versionCode 143. [Launcher alpha notes](docs/releases/0.51.0-alpha.5.md)

## 0.51.0-alpha.4 — Handwritten agenda and to-dos (2026-12-02)

- Write agenda entries and to-dos with the same MatePad pen input as notebooks.
  The Home cards show saved handwriting previews and retain earlier typed entries.
- Set an all-day entry, a start time, or a same-day time range using scrollable
  numbers in a light dialog. The background stays visible and the keyboard stays closed.
- Android versionCode 142. [Launcher alpha notes](docs/releases/0.51.0-alpha.4.md)

## 0.51.0-alpha.3 — Shared Bookshelf header and fixed Home layout (2026-12-01)

- Home, Apps, and Bookshelf share the Scriflow icon and name with the time,
  battery, and Wi-Fi strip. The Home shortcut opens the regular Bookshelf.
- Choose the default launcher in **Settings → Desktop → Default Home app**.
- Fit the Home cards and shortcuts into one portrait or landscape view. Find
  saved Today and Ideas text in **Settings → Desktop → Saved desktop stickers**.
- Android versionCode 141. [Launcher alpha notes](docs/releases/0.51.0-alpha.3.md)

## 0.51.0-alpha.2 — Swipeable desktop and Home dashboard (2026-12-01)

- Swipe left for Apps and right for Home. Open the existing Bookshelf from its Home shortcut.
- Use a live clock, month calendar, daily agenda, checklist, and recent notes, ebooks, and external apps from Home.
- Open AI chats, Browser, Files, Saved websites, and Scriflow settings from the shortcut row.
- Android versionCode 140. [Launcher alpha notes](docs/releases/0.51.0-alpha.2.md)

## 0.51.0-alpha.1 — Scriflow desktop (2026-12-01)

- Choose Scriflow from Android’s Home picker using **Desktop** on the Bookshelf.
- **Home** has two editable sticky notes and shortcuts to the Bookshelf,
  Browser, Files, and Saved websites.
- Use the current **Bookshelf** from the desktop and open installed apps,
  including System Settings, from **Apps**.
- Android versionCode 139. [Launcher alpha notes](docs/releases/0.51.0-alpha.1.md)

## 0.50.0-rc.3 — Offline page previews and sharing refinements (2026-11-30)

- Discover ebook font files in subfolders and label them by their relative paths.
- Save document titles and persistent thumbnails for individual and batch
  captures, and recover titles from older HTML archives when available.
- Embed deferred, responsive and referrer-dependent images more reliably.
- Show titles alongside URLs in Wi-Fi Sharing, with public title lookup for
  pasted addresses and support for titles supplied by the sender.
- Match both notebook header heights, tighten the writing toolbox spacing
  and let Android assign the screen cast port.
- Android versionCode 138.

## 0.50.0-rc.2 — Fonts, offline batches and reading gestures (2026-11-29)

- Use TrueType and OpenType files from a Fonts folder as independent English and
  Chinese ebook defaults.
- Select received Wi-Fi Sharing links and save them in a batch to Saved websites.
- Follow the finger during note and PDF drags and coast after a quick release.
  The speed preference adjusts the fling.
- Redo appears to the left of Undo. Note and PDF page arrows are unframed, the
  writing toolbox is a pill, and Files has more space above its results.
- Use a centered loading card for unreadable browser pages. Pause cast capture
  when a lasso or eraser tool is armed or the stylus is nearby.
- Discover updates from GitHub’s public release feed and stable-release link.
- Android versionCode 137.

## 0.50.0-rc.1 — Bookshelf, browser and reading refinements (2026-11-29)

- Keep Bookshelf previews cached and keep the grid in place when entering
  selection mode. Restore opens the file picker directly. Backup prepares beside
  the notebook, can be canceled, and opens the destination picker when ready.
- Add Downloads, History and Browser data settings to the browser toolbox.
  Show page-load progress and per-download progress and speed. The tabs panel
  closes with a tap outside. Standard confirmations use accessible action icons.
- Use black margins when casting. Restyle Settings → About and separate the
  Wi-Fi Sharing actions.
- Import new DjVu documents as fixed-page notebooks for direct handwriting.
  Add English and Chinese ebook typography defaults, a taller notebook contents
  list, and configurable note and PDF scroll speed.
- Use square corners on full-screen and split AI chat windows. Set the maximum
  display height of chat attachment images in Settings.
- Android versionCode 136.

## 0.50.0-alpha.1 — Wi-Fi Sharing (2026-11-28)

- Exchange files and web links with a browser on the same Wi-Fi. On the tablet,
  start Wi-Fi Sharing in Settings or Files, then enter the displayed pairing
  code in the other device’s browser.
- Upload or drop files into the browser. Scriflow saves completed uploads in
  Downloads → Scriflow Wi-Fi Sharing. Tap a received link to open it in the
  app’s browser.
- Choose tablet files or send a link from the Wi-Fi Sharing panel. The built-in
  browser can prefill the current page’s link for sending.
- Android versionCode 135. [Wi-Fi Sharing guide](docs/wifi-sharing.md)

## 0.49.0-rc.1 — Browser downloads and larger notebook previews (2026-11-26)

- Download website files to the tablet's Downloads folder, manage progress and
  history in Scriflow, and open the folder in Files. Existing downloads are not
  overwritten; interrupted responses can be downloaded again from their website.
- Give notebook thumbnail previews more space and name new unnamed notes using
  `yyMM.ddHHx`, with `x` the minute divided into six-minute intervals.
- Keep saved note-window positions tied to a notebook's identity when a deleted
  notebook's slot is reused. Existing workspace preferences are migrated.
- Show the installed version in Settings → About, check official releases,
  download and verify updates in the app, and optionally delete the installer
  after Android successfully installs it.
- VersionCode 132; notebook, catalog, ebook, backup and chat formats are unchanged.

## 0.48.0-beta.5 — Live reading controls and compact shelf cards (2026-11-26)

- Redraw note and PDF reading layouts and contrast while the settings panel stays
  open; keep handwriting paused until the panel closes.
- Align page-information actions on the right of its title row.
- Open thumbnail items from their previews and show actions from their names or
  dates. Remove the date label and draw list overflow as uncircled dots.
- VersionCode 131; notebook, catalog, ebook, backup and chat formats are unchanged.
  Physical tablet and e-ink acceptance remain pending.

## 0.48.0-beta.4 — Compact shelf and reading controls (2026-11-26)

- Shrink bookshelf shortcuts, place the directory in a bordered breadcrumb,
  and open PDFs and ebooks through Files instead of duplicate import buttons.
- Keep thumbnail, name, actions and last-opened time inside rounded cards.
  Notebook opening times are recorded from this version onward.
- Center and enlarge dialog titles; move page-information export, reset and
  close actions into its header. Keep reading settings open across choices.
- Pause an active screen cast and clear viewer frames while the screen sleeps;
  resume the same session after unlock when Android and Wi-Fi keep it alive.
  Android still requires consent for each new screen-capture session.
- VersionCode 130; notebook, catalog, ebook, backup and chat formats are unchanged.
  Physical tablet and e-ink acceptance remain pending.

## 0.48.0-beta.3 — Compact actions and remembered permissions (2026-11-26)

- Keep bookshelf chat history over the bookshelf; put its close control and the
  note/PDF contents editing controls in their title rows.
- Align bookshelf navigation and right-side actions, center trash overflow icons,
  and use anchored icon bars for Files and bookshelf item actions.
- Place chat controls outside the message bubble and round floating chat windows.
- Remember microphone Allow or Block per secure website; manage each decision in
  Settings while retaining Android's app-level permission.
- VersionCode 129; notebook, catalog, ebook, backup and chat formats are unchanged.
  Physical tablet and e-ink acceptance remain pending.

## 0.48.0-beta.2 — Consistent compact dialogs (2026-11-26)

- Match chat history, note and PDF contents, other app dialogs, ebook panels,
  and reading settings to the rounded note picker with circular close controls.
  Keep destructive confirmations and other actions available.
- Fit chat-history and contents lists to their visible entries where possible.
- VersionCode 128; notebook, catalog, ebook, backup and chat formats are unchanged.
  Physical tablet and e-ink acceptance remain pending.

## 0.48.0-beta.1 — Bookshelf folders and in-app file picking (2026-11-25)

- Put bookshelf, folder and trash actions on the shelf's existing shortcut row.
  Create folders at any level and navigate parents from the shelf or note picker.
- Choose PDF, ebook, backup, image and font imports and export destinations in
  Scriflow's Files. New exports cannot silently overwrite existing files.
- Offer selected-ink formats next to the lasso selection; use a compact rounded,
  folder-aware dialog and a clearer icon for opening another note.
- VersionCode 127. The library catalog advances to version 3 and reads versions
  1 and 2; earlier APKs cannot read a catalog written by this version. The beta
  label is at the owner's request. Physical tablet acceptance is pending.

## 0.47.0-alpha.2 — HTTP website access (2026-11-21)

- Open, bookmark, restore and save explicitly entered HTTP websites; addresses
  without a scheme still use HTTPS. An information icon identifies HTTP pages.
- Retain offline isolation, HTTPS microphone consent, certificate checks and
  protection against cleartext redirects in secure extension fetches.
  VersionCode 126. Physical tablet acceptance remains pending.

## 0.47.0-alpha.1 — Screenful reading taps (2026-11-21)

- In continuous note and PDF reading, finger taps move through the visible
  screen before reaching the next page. Set the retained screen overlap from
  0–80% independently for each notebook; existing preferences default to 10%.
- Preserve full-page navigation in Page turns mode and the page-arrow controls.
  VersionCode 125; reading preference files advance to version 5.

## 0.46.0-alpha.2 — Ebook chapter transitions (2026-11-21)

- Restore the ebook title and Android Back navigation used before alpha.1.
- Ignore late touch/selection callbacks from an already detached chapter and
  keep them from clearing a selection in the current chapter.
- Add repeated emulator tap/swipe coverage and a detached-document regression.
  The cause of the owner's reported return to the bookshelf remains unconfirmed
  without the tablet's crash or lifecycle logs. VersionCode 124.

## 0.46.0-alpha.1 — Spread alignment and input responsiveness (2026-11-21)

- Choose pages 1–2 or a standalone cover followed by 2–3 for double-page PDF
  and note views, with independent per-notebook settings and spread navigation.
- Prevent an upper-left ebook page-turn tap from immediately closing the book;
  keep an explicit bookshelf action and require two Back presses to exit.
- Hold the last safe casting frame during lasso/eraser contact and resume after
  lift, reducing capture contention for the native drawing trail.
- Navigate directly via file-path breadcrumbs and use smaller circular icons
  across Files, the bookshelf, browser and saved websites.
- VersionCode 123. Physical tablet and casting responsiveness remain unverified.

## 0.45.0-alpha.2 — File manager controls and types (2026-11-21)

- Center the file manager's icon-only controls and use icons for routine
  navigation, selection, clipboard and cancellation actions.
- Open search within the navigation row only when requested. Hide routine
  item-count instructions while retaining progress, errors and listing limits.
- Distinguish folders and file formats with high-contrast type badges in both
  list and thumbnail views, including on top of image and PDF previews.
- VersionCode 122. Physical MatePad touch and e-ink appearance remain pending.

## 0.45.0-alpha.1 — Collections and browser home (2026-11-21)

- Give Settings compact, spaced controls and clearer sections. Align the
  time, battery and Wi-Fi island at the top right across screen headers, page
  overview and the existing note, ebook, AI and browser workspaces.
- Give Files and Saved websites independent list/thumbnail switches. Lists use
  one column in portrait and two in landscape. Files preview local images and
  PDFs; saved pages use local browser previews when available.
- Show open tabs as well as pinned sites on Browser Home, with smaller cards,
  individual view choices and more shortcuts. Open or close tabs directly
  from Home while retaining the other tab sessions.
- VersionCode 121. Physical tablet appearance, e-ink refresh and touch behavior
  remain to be checked by the owner.

## 0.44.0-alpha.2 — Independent reading layouts and touch navigation (2026-11-18)

- Choose continuous scrolling or page turns independently of single-page or
  double-page layouts. Continuous PDF and note views scroll vertically or
  horizontally, with the direction remembered per notebook.
- Finger taps advance on the right or bottom half and go back in the upper-left
  quarter in ebook, PDF and note readers. Handle small finger movement and rapid
  ebook taps without losing page turns; preserve links, selections and stylus input.
- Short final pages remain reachable in continuous views; page positions and
  page-local ink remain associated with their original pages.
- VersionCode 120. Android emulator and host tests do not replace physical tablet
  acceptance of finger/stylus delivery, e-ink rendering or real X/Google sign-in.

## 0.44.0-alpha.1 — Reading views and sign-in windows (2026-11-17)

- Correct two-column paginated ebook spreads in portrait and landscape.
  Continuous scrolling uses one column; choosing two columns selects page turns.
- Show ebook contents as an expandable tree, opening around the current heading.
  Finger taps on the right or bottom half advance; the upper left goes back.
  Links, text selection, scrolling and zoomed fixed pages keep their own gestures.
- Add a two-page view for PDF notebooks and handwritten notes. Page arrows and
  whole-page swipes turn spreads; ink, cropping and links keep page-local geometry.
- Keep the originating browser session connected to sign-in popups and return to
  it when the popup closes. The request boundary still confines offline pages.
- VersionCode 119. Tablet acceptance, real Google sign-in to X, e-ink rendering
  and physical stylus behavior remain to be checked by the owner. This is an
  alpha prerelease; beta and release-candidate promotion follow device testing.

## 0.43.0-alpha.2 — Responsive lecture casting (2026-11-17)

- Isolate screen readback, JPEG memory/GC and HTTP in a private `:cast` Android
  process. The pen/UI process sends only small lifecycle and contact messages.
- Acquire the newest screen image only at a paced capture slot, reuse buffers,
  reserve more time during pen/lasso/region-eraser contact, and stop readback
  when no viewers remain. Native input and durable-save paths are unchanged.
- Keep native tablet resolution up to a 2048-pixel edge, with JPEG quality 94.
  Adapt from ceilings of eight frames/s normally and six during contact to the
  measured encoding cost; actual tablet/Wi-Fi rates still require measurement.
- Deliver changed frames through authenticated waiting requests, removing the
  fixed browser polling interval. Keep a decoded image visible until its
  replacement is decoded; reject incomplete replacements without blanking it.
  Confirm all-black frames for 250 ms to suppress brief compositor blackouts.
- Avoid display detach/reattach on ordinary app-popup focus handoffs. Preserve
  immediate private/background frame revocation and protect Settings at the
  Android window level. Stop capture if its UI controller dies.
- VersionCode 118; the owner confirmed initial casting works. The reported
  Huawei dashed-line latency and the new lecture performance need tablet retesting.

## 0.43.0-alpha.1 — Password-protected Wi-Fi screen cast (2026-11-17)

- Start a local, view-only screen cast from Settings and open the displayed
  address in a Mac, phone or tablet browser on the same Wi-Fi.
- Set or generate a session password. Each browser signs in independently;
  Stop ends every session. No viewer app, cloud service or Internet is required.
- Capture the composed app display with Android consent, background JPEG
  encoding, portrait/landscape resizing and a persistent Stop notification.
- Keep Settings/cast controls private, clear frames when leaving the app or
  losing app focus, and stop on display off or Wi-Fi loss/address changes.
- Bind only to Wi-Fi IPv4; bound HTTP requests, sessions and workers, throttle
  password guessing, and reject foreign Host/Origin requests. HTTP is not
  encrypted: use trusted Wi-Fi. Notebook and backup formats are unchanged.
- VersionCode 117; physical Huawei native ink, e-ink performance, Safari and
  cross-device Wi-Fi acceptance remain pending. See [Screen cast](docs/screen-cast.md).

## 0.42.0-alpha.3 — Unified shelf and floating ebook controls (2026-11-17)

- Show existing/imported ebooks directly alongside notebooks and PDFs on the
  homepage, with shared list/thumbnail layouts, folders, selection and Trash.
  Keep custom names when publisher metadata is refreshed; retain reading data.
- Replace full-width ebook button rows with the native notebook corner islands
  and a movable, collapsible icon toolbox. Reading fills the entire viewport.
- Use contextual selection icons, compact page/history controls and icon-only
  homepage shortcuts. Preserve reading, search, typography and handwriting.
- VersionCode 116; physical Huawei pen, e-ink and owner acceptance pending.

## 0.42.0-alpha.2 — Comic titles and reading controls (2026-11-17)

- Keep the CBZ parser extension out of saved shelf titles, preventing repeated
  suffixes when a comic is reopened.
- Add a title regression check in the real reader; versionCode 115.
- Connect native choice dialogs for the reading menus and validate actual touch
  selection of font family/size, including saved settings after leaving a book.
- This is the first published APK in the ebook alpha cycle. The alpha.1 source
  tag is retained unchanged.

## 0.42.0-alpha.1 — Offline books and adjustable reading (2026-11-17)

- Add Books and direct file opening for DRM-free EPUB, MOBI/AZW3, FB2 and zipped
  FB2, CBZ, local HTML/TXT and bundled DjVu. Preserve private immutable originals.
- Add per-book fonts and imported TTF/OTF, size, weight, spacing, margins,
  alignment, columns and scrolling; fixed books have fit/zoom controls.
- Add contents, text search, progress restoration, internal-link history,
  bookmarks, highlights, text notes, Eudic lookup and Markdown/JSON export.
- Link native handwritten notebooks to text anchors that survive font/layout
  changes. Optionally turn the visible reading view into a one-page PDF notebook
  for direct writing on that fixed layout.
- Bundle pinned MIT foliate-js and djvu-rs engines, retain licences, strip book
  scripts/frames/forms and block network resources. Reject unsupported DRM.
- Validate real files, reflow/CFI persistence, script isolation, publisher-font
  overrides, custom font import and native notebook/PDF-copy workflows. Existing
  notebook and PDF formats remain compatible.
- VersionCode 114; physical Huawei stylus, e-ink and owner-book acceptance pending.
  See [Books and adjustable text](docs/ebook-reading.md) for scope and limits.

## 0.41.0-alpha.1 — Tablet file manager (2026-11-17)

- Add Files on the bookshelf for internal storage, available SD/USB volumes,
  Downloads and other common folders, with ancestor navigation and storage space.
- Browse, search subfolders, sort, show hidden files and select multiple entries.
- Copy/move folders and files, create folders, rename, view details and confirm
  permanent deletion. Stage copies, refuse collisions and recursive destinations,
  preserve originals on cancelled copies, and retain jobs across screen rotation.
- Open PDFs directly in Scriflow; open/share other files with installed apps
  using individual read-only URI grants from an unexported provider.
- Request storage access from Files only: runtime permissions with legacy shared
  storage on Android 10, All files access settings on newer Android versions.
- Validate 45 filesystem assertions on the host and Android 10, 16 emulator UI
  checks, the full host regressions, Android lint/builds and the pinned signer.
- VersionCode 113; physical Huawei storage, SD/USB and e-ink acceptance pending.

## 0.40.0-alpha.12 — PDF import and Android file opening (2026-11-17)

- Open PDFs directly from file managers' Open with list and the PDF Share menu.
- Read page geometry, outline and destinations without loading all image/content,
  font, annotation appearance and attachment streams. Load links and selected-page
  text/resources on demand; keep the full original loader for source-preserving export.
- Accept PDFs with an empty opening password instead of rejecting every encrypted
  document. Preserve original encrypted bytes; annotated exports open without a password.
  Files with a nonempty opening password still require an unlocked copy.
- Raise PDF import and editable backup limits to 2 GiB. Stream copies with fixed
  buffers, storage checks and visible progress, including unknown-size providers.
- Validate a 384 MiB scan with a 128 MiB host heap, encrypted import/export,
  picker/external-intent callbacks and native PDF previews on an Android 10 emulator.
- VersionCode 112; physical Huawei large-PDF and file-manager acceptance remains pending.

## 0.40.0-alpha.10 — Browser continuity and window coordination (2026-11-16)

- Remove the routine toolbox status row; show saving progress/warnings only when relevant.
- Resize live browser documents and note surfaces through rotation without
  recreating their Activity. Avoid duplicate engine activation and preserve the
  current session when closing background tabs.
- Restore the toolbox/status above chats after their actual window raise. Keep
  the user's note/chat stacking choice, native writing barriers and IME behavior.
- Keep the browser and notes alive when its last floating chat is minimized or closed.
- Checkpoint and restore each offline copy's reading position, including after
  process restart; support Gecko's native scroll API without saved-page scripts.
- Keep the existing tab picker open and update its rows/count/selection after
  closing tabs in either list or thumbnail mode.
- VersionCode 110; physical Huawei handwriting, rotation and Eudic acceptance remain pending.

## 0.40.0-alpha.9 — One browser and note toolbox (2026-11-16)

- Put browser and note tools in the same movable window above floating and split
  notes. Keep one dotted grip, one Notes button and one Zen button.
- Show browser actions before a note is open. Add the writing row for visible
  notes; hide it when all notes are minimized or closed. Keep browser positions
  stable and preserve compact 32 dp buttons.
- Share native handwriting contact barriers and exclusions for the entire
  toolbox. Retain address entry, collapse/drag, Zen and shared online/offline notes.
- VersionCode 109; physical Huawei handwriting/Eudic acceptance remains pending.

## 0.40.0-alpha.8 — Note-sized browser buttons (2026-11-15)

- Match browser toolbox actions and grip to the note toolbox's 32 dp circular
  buttons and 20 dp symbols. Keep the tab counter, labels and tooltips.
- Pack fixed-size buttons with 6 dp gaps, wrap on narrow split views and reduce
  the floating panel's maximum width to 400 dp. Preserve the larger address field.
- VersionCode 108. Combining browser and writing tools remains under discussion.

## 0.40.0-alpha.7 — Shared browser notes and window fixes (2026-11-15)

- Share open notes, editing focus, positions and minimized state between online
  browsing and saved-page screens; persist the workspace across process restarts.
  An older screen cannot overwrite changes made in a newer browser screen.
- Show pen/eraser settings above floating notes and use separate corner controls
  above native ink in split editors, keeping Position, Minimize and Close usable.
- Retain browser notes behind floating dictionary windows launched from website
  selection menus. Pause handwriting while covered and resume the same surface;
  a full stop still releases native resources and transient settings panels.
- VersionCode 107; physical Huawei/Eudic acceptance remains pending.

## 0.40.0-alpha.6 — Browser note workspace and clipboard (2026-11-15)

- Open fresh browser entries on the pinned start page while retaining website
  tabs. Keep direct online links and screen recreation on their requested page.
- Keep the shared time/battery/Wi-Fi pill at the top-right even with collapsed
  controls; Zen uses the note's small rounded clock tab.
- Reuse the native note workspace from the browser toolbox: editable floating
  notes, four split positions, resizing, minimizing and reopening.
- Copy lasso ink and figures to Android's PNG clipboard as well as the internal
  note clipboard. Markdown copies supply plain source text. Website editors can
  accept pasted images and submit them using their own Send controls.
- Capture parsed browser CSS, including the legacy HTML-comment styles on Paul
  Graham's mobile pages; treat an unreadable style as a warning.
- VersionCode 106; physical Huawei pen/Eudic and live ChatGPT account checks remain pending.

## 0.40.0-alpha.5 — Browser previews and visible-page fixes (2026-11-15)

- Add independent list/thumbnail switches for pins, bookmark collections and
  tabs. Capture monochrome previews from visited pages in a bounded private
  cache; keep placeholders for unvisited sites and reset previews on data clear.
- Use smaller 20 dp symbols, preserve 48 dp touch targets and narrow the floating
  toolbox to 480 dp. Adapt thumbnail columns to portrait/landscape 4:3 layouts.
- Keep the selected browser session active while a floating dictionary window
  pauses the Activity. Deactivate only when fully covered or the tab is hidden.
- Connect capture at document start, enable saving on readable content, reconnect
  cached documents and allow a bounded connection grace period. Preserve capture
  ownership through cancellation and distinguish capture/storage errors from
  rendering. Do not block readable pages on unfinished network requests.
- VersionCode 105; physical Huawei/Eudic and e-ink acceptance remain pending.

## 0.40.0-alpha.4 — Tidy browser controls and tabs (2026-11-15)

- Replace browser action labels with centered monochrome icons, tooltips and
  accessibility names. Use 48 dp touch targets and consistent spacing; wrap
  actions on narrow screens instead of hiding them in a scrolling strip.
- Separate the status island from header actions. Align start-page shortcut
  tiles and add the shortcut action as a matching tile.
- Give tabs separate title/address lines, a current-tab checkmark and spaced
  close buttons. Show the number of open tabs in the toolbar icon.
- Apply consistent icon controls and spacing to bookmarks, history and browser
  data screens. Keep explicit text for destructive data confirmations.
- Continue the browser alpha series with versionCode 104. Physical tablet and
  e-ink acceptance remain pending.

## 0.40.0-alpha.3 — Browser start page, bookmarks, tabs and data settings (2026-11-15)

- Add a native start page with editable/reorderable pinned websites, an address
  or search field and quick access to bookmarks, history, tabs and browser data.
- Add named bookmark collections, search, editing/moving, pin/unpin and deletion.
  Keep this catalog independent of engine data and saved offline pages.
- Add up to 12 tabs with independent live navigation, persistent destinations and
  active-tab restoration. Add searchable recent history and individual deletion.
- Add cookie policy and search-provider choices, cookie-domain counts, per-host
  data deletion and independent cache/cookie/history clearing. Close website
  sessions before clearing and remove restorable tab addresses. Preserve notebooks,
  bookmarks and offline copies; scrub deleted history from its recovery file.
- Keep floating controls, clock-only Zen, current GeckoView, math rendering and
  offline archives. VersionCode 103; owner tablet acceptance remains pending.

## 0.40.0-alpha.2 — Current browser engine, floating tools and offline history (2026-11-14)

- Put all browser bars in a floating panel. Tap the dotted grip to collapse or
  expand; drag it in either state. Remember position/collapse state and keep it
  reachable across rotation and keyboard changes, without resizing the page.
- Add browser Zen mode that leaves only the top-right seconds clock. Tap the
  clock or press Back to restore the previous control state. Stop hidden and
  background clocks; expose recovery controls on a page failure.
- Enable offline Back/Forward for section jumps and retain native history
  across Activity recreation. Map original-page anchors to the selected archive
  and reject history outside it. Same-document history keeps page readiness.
- Bundle GeckoView 160.0.20261104181552, independent of an outdated firmware
  WebView, for current JavaScript/CSS and MathJax compatibility. Verify a real
  GitHub repository and all 168 formulas on the reported Quarto page in Android.
- Save new pages as self-contained HTML with rendered math, embedded fonts,
  styles and images; report unavailable resources. Keep existing MHTML saves
  readable. Offline sessions disable page scripts and network requests before
  loading the archive, with an additional restrictive content security policy.
- VersionCode 102. Notebook and chat formats stay compatible. New website saves
  use NWS2 metadata; earlier NWS1/MHTML saves remain supported. Physical tablet
  appearance, dragging, clock refresh and touch/zoom await testing.

## 0.40.0-alpha.1 — Browser and offline websites (2026-11-14)

- Add a Browser shortcut on the bookshelf, using the device's Chromium-based
  Android WebView with an HTTPS address bar, Back/Forward, Reload and pinch zoom.
- Add a permanent Saved websites folder in both bookshelf layouts. Save captures
  the current page as a private MHTML archive with its title, original URL,
  timestamp and size. Complete archive/metadata pairs publish together; failed
  or interrupted saves never appear as completed pages.
- Read saved pages with scripts and network loads blocked, independently of
  browser cache or an internet connection. External links offer an explicit
  online opening. Saved copies can be deleted after confirmation.
- Retain the existing HTTPS-only app policy and notebook/chat formats. Website
  snapshots have separate storage and are excluded from notebook backups.
- VersionCode 101. Host storage/address regressions, a real Chromium archive
  round trip, Android builds/lint and permanent-signer verification validate
  this alpha. Tablet appearance, WebView compatibility and e-ink behavior remain
  pending physical testing.

## 0.39.0-alpha.5 — Status bars above floating notes (2026-11-13)

- Keep the shared top status bars above a floating note in the AI main
  workspace. Opening or raising a note re-presents the status bars, then
  restores the toolbox and floating chats above them, matching the layering in
  ordinary notebooks.
- Refresh native ink exclusions after the status bars, toolbox and chats are
  re-presented, and resume writing only when no contact or save error is in
  progress.
- VersionCode 100; notebook and chat archive formats are unchanged from alpha.4.
  Host tests cover the raise order and guarded paths. The tablet was unavailable,
  so the physical window stack still requires device verification.

## 0.39.0-alpha.4 — Active floating-note controls (2026-11-08)

- Place the active floating note's options, minimize and view-history controls
  in small windows above the native pen surface. They follow the note when it
  moves or resizes; inactive notes retain their own embedded controls.
- Show lasso actions above an AI-main floating note and include their screen
  bounds in native ink exclusions, so the buttons remain accessible to the pen.
- VersionCode 99; notebook and chat archive formats are unchanged from alpha.3.
  Host and Android checks and release signing verification cover this alpha.
  The tablet was unavailable; actual rendering, controls and handwriting on the
  device still require verification.

## 0.39.0-alpha.3 — Independent AI workspace (2026-11-08)

- Open a new or saved AI chat directly from the bookshelf in a separate
  workspace, without opening the previous notebook or creating a minimized
  note. Closing or minimizing its main chat returns to the bookshelf.
- Choose notes explicitly from the toolbox; the first note opens as a floating
  window with its corner controls. Notes and their view state stay independent,
  including during activity recreation. Existing note-owned chat behavior is
  unchanged.
- VersionCode 98; notebook and chat archive formats are unchanged from alpha.2.
  Host and Android checks and release signing verification cover this alpha.
  No tablet was connected, so the physical window controls and lifecycle still
  require device testing.

## 0.39.0-alpha.2 — Chat-only workspace and streaming replies (2026-11-07)

- Allow confirmed permanent deletion of selected notebooks in Trash. Record
  deletion intent for the entire batch before removing files, and finish an
  interrupted deletion on retry or restart.
- Minimize all notes while a chat is the main window. Hide the note-specific
  top-left bar, retain the device status, and restore notes through the toolbox.
  Open a new main chat or select one from history directly from the bookshelf.
- Put floating note and chat resize guides above the windows while dragging in
  either direction. Reduce composer button gaps and center the icons vertically.
- Stream visible provider text into the offline Markdown view with updates
  coalesced for e-ink and writing. Stop or interruption saves the partial reply;
  providers returning ordinary JSON can still return a complete response.
- VersionCode 97. Notebook and chat archive formats are unchanged from alpha.1.
  Host tests, browser/PDF checks, Android builds and lint, and release signer
  verification cover this alpha. The tablet and live provider accounts were
  unavailable; physical window layering, handwriting and live streaming remain
  to be checked on device.

## 0.39.0-alpha.1 — Bookshelf selection and AI workspaces (2026-11-06)

- Open the outline with other branches collapsed and the current heading in
  bold. Share the note's top-right clock, Wi-Fi and battery control with the
  bookshelf and Settings, and display folders and Trash as selected tabs.
- Hold a notebook to select multiple notebooks or select all visible notebooks.
  Move the selection to a folder or Trash, or restore it from Trash. Individual
  permanent deletion and folder actions remain available from their menus.
- Put Reading view above the toolbox, reduce and space chat composer controls,
  and match floating note corners to the smaller chat controls.
- Let a chat occupy the main workspace with notes floating above it. Keep at
  least one note open and restore its workspace when the main chat is closed.
- Add named, independent provider profiles with separate saved models and
  encrypted keys, including multiple custom endpoints. Earlier APKs cannot read
  chat archives created with new profiles or restore the new window layout;
  existing legacy chats and notebook files retain their previous formats.
- VersionCode 96. Host tests, browser/PDF checks, Android builds and lint, and
  release signer verification cover this alpha. The tablet was unavailable;
  physical layout, window layers and handwriting still require device checks.

## 0.38.0-alpha.1 — Reader navigation and monochrome interface (2026-11-06)

- Refresh the bookshelf, page management and Settings screens with flat,
  outlined black-and-white controls and icons. Match the lasso action icons
  to the figure and Markdown toolbar.
- Collapse or expand nested outline headings. Show previous/next view controls
  only when available at the note's lower right or inside a floating note;
  direct page-overview jumps now enter view history.
- Keep the toolbox and status controls above note and split-chat content, put
  floating chats in front of the toolbox, and let the system keyboard cover the
  controls. Preview PDF contrast while the reading settings remain open.
- Keep file-transfer activities through orientation changes while the system
  picker is open. This is a candidate fix for landscape transfers; the cause
  and behavior on the owner's tablet remain unverified.
- VersionCode 95; no document format change. Host tests, browser/PDF checks,
  Android lint and signed release verification run for this alpha. The tablet
  was unavailable; visual layout, window layers, contrast and landscape
  import/export still require device testing.

## 0.37.0-alpha.6 — Markdown font and resize corrections (2026-11-05)

- Let each Markdown block set its rendered preview size with an A icon. The
  Settings default applies to new rendered/raw blocks and the source editor;
  changing a block's preview leaves its raw size intact. The choice survives
  editing, resizing, copy, undo and backup.
- Initialize the preview WebView at its actual layout width; keep the previous
  appearance at its original scale until the preview is ready. Coalesce drag
  updates, avoid full-paper redraws, and reuse the warmed preview to compile
  vector appearances after release. Correct multiline text conversion that
  previously compressed source lines and bound text-node measurement work.
- Center AI attachment labels vertically using explicit text gravity and font
  metrics. Increase versionCode to 94.
- Pages containing newly rendered Markdown with saved text sizes use format 9;
  other pages continue to use format 8. Older APKs cannot read format-9 pages
  or backups containing them. Existing pages are read without rewriting and
  retain their exact predecessor when migrated.
- The physical tablet was unavailable; verify resize smoothness, text scale,
  font controls, attachment alignment and e-ink behavior on the device.
- Pass 276,426 reported JVM assertions across 124 suites, the real-browser and
  PDF checks, Android debug/release lint and builds, and signer verification.

## 0.37.0-alpha.5 — Chat layout, text size and editing fixes (2026-11-05)

- Put smaller move/options and resize/minimize grips, attachment, model and send
  controls inside the message bar. Short prompts use one row; longer prompts
  expand to a full-width editor above the controls. Give attachment pills the
  note status-bar styling and separate them from the message bar.
- Add independent AI reply and Markdown block text sizes in Settings. AI replies
  default to 14 instead of 16 CSS pixels. New Markdown blocks use the selected
  size; saved blocks update when resized or rendered again from their editor.
- Retain available undo/redo while switching or using the pen, eraser and lasso,
  including edit barriers and incidental finger contact. Other operations may
  still dismiss the controls; unavailable history remains hidden.
- Prevent browser text autosizing and bound Markdown drag widths to the renderer's
  supported range so resizing does not inflate text at the width limits. Live
  preview and vector compilation use the same configured size.
- Increase versionCode to 93; document and chat formats remain unchanged. Tablet
  input, resizing, legibility and e-ink behavior remain to be checked on device.
- Pass 276,378 reported JVM assertions across 120 suites, the offline browser
  renderer cases, PDF checks, Android debug/release lint and builds, and the
  permanent signing-certificate verification.

## 0.37.0-alpha.4 — Flexible Markdown and compact chat (2026-11-04)

- Resize Markdown independently in both directions. A lightweight offline browser
  preview reflows existing content during a drag; the completed layout is saved
  as a vector appearance with editable source and one undoable change. Height
  grows when needed to keep the text visible.
- Remove the chat header, shrink its composer and controls, outline each
  removable attachment, and keep Copy last AI reply in the window options.
  Tapping an overlapping chat or note brings it forward after the contact
  completes; active note surfaces use the existing paused-writer handoff.
- Add a + action for attaching an entire selected notebook as a bounded PDF.
  OpenAI and Anthropic use their document formats; standard Gemini uses its
  native document API with automatic thinking. Custom compatible endpoints may
  accept OpenAI-style PDF files. DeepSeek rejects PDFs locally, retaining the draft.
- Show available undo/redo after pen, eraser and lasso editing, including a
  completed selection move. Preserve native input barriers and quiet periods.
- Bump versionCode to 92; notebook page and backup formats remain unchanged.
  New PDF-bearing chat snapshots use a newer conversation format. Physical
  e-ink, window stacking, IME, and live resizing remain to be tested on tablet.
- Pass 276,370 JVM assertions in 119 suites and sixteen real-browser cases;
  rerun the final composer and multitouch cancellation checks after review.
  Debug/release lint and builds pass, and the APK matches the permanent signer.

## 0.37.0-alpha.3 — Protect handwriting bursts (2026-11-03)

- Share one writing coordinator across optional display updates. Protect active
  strokes, unmatched native completions and a 300 ms interval after the latest
  pen-up. Coalesce each owner's notifications, recheck before execution, and
  cancel retired callbacks on canvas/window disposal.
- Defer automatic history/menu presentation and completed-ink paper redraws
  across rapid strokes. Retain the native live trails and immediate background
  stroke saving. Keep explicit editing/navigation and recovery paths responsive.
- Freeze Zen seconds during writing and catch up once afterward. Defer AI
  conversation presentation, Markdown formatting, render polling and automatic
  scrolling; keep requests and persistence running. Exclude intentional writing
  waits from the renderer timeout.
- Protect passive floating-note metadata/PDF/image refreshes and automatic tool
  hint expiration. Retain explicit reader gestures and immediate lifecycle cleanup.
- Add fake-clock and production-callback regressions for rapid strokes, delayed
  native commits, immediate save dispatch, JavaScript callback races, long writing,
  reply coalescing and owner retirement. Pass 276,325 JVM assertions in 114 suites,
  fourteen browser cases and Android debug/release lint/build checks. Publish
  versionCode 91 with permanent signing and unchanged formats. Physical stylus
  latency and e-ink behavior remain
  unverified; see the [design and limits](docs/handwriting-priority.md).

## 0.37.0-alpha.2 — Compact AI chat UI (2026-11-02)

- Move New chat and History into the toolbox AI tray alongside minimized chats.
  Open the tray even with no windows; browse history without creating a blank
  conversation. Remove the floating window's settings shortcut and header +/History.
- Keep a compact conversation title and Copy in the header. Show the selectable
  friendly model name below the message field, clear of both corner grips.
- Put an icon-only up-arrow beside the message field in one rounded composer
  row. Retain multiline input and Ctrl+Enter. Use Stop, Retry and Save symbols
  as appropriate, with matching accessibility names and tooltips.
- Keep history listing/deletion independent of window controllers; flush drafts
  before tray actions, preserve native modal barriers, and deliver confirmed
  deletion callbacks after dismissal. Remove restored windows with deleted histories.
- Pass 273,098 JVM assertions in 108 suites, fourteen browser cases and Android
  debug/release lint/build checks. Publish versionCode 90 with permanent signing.
  Notebook/backup and chat formats remain unchanged. Physical tablet acceptance
  of the revised controls remains pending.

## 0.37.0-alpha.1 — Multiple floating AI chats (2026-11-02)

- Open independent floating chats from the toolbox tray or a chat's + button.
  Keep each window's session, draft, model, request and history separate.
- Share the actual note corner controls, move/resize gestures, four-edge resize
  outline, geometry, position/size menus and tray. Drag bottom-left to move,
  bottom-right to resize with the top-left anchored; tap for options/minimize.
  Support Left/Right/Top/Bottom docks with the remaining space reserved for notes.
- Restore minimized chats from their tray icons. Minimizing preserves explicit
  in-flight replies while releasing the Markdown renderer; closing preserves
  history and stops only its own request. Other windows continue independently.
- Persist all window identities, original destinations, geometry and minimized
  states across Settings, rotation and app reopen. Reopening an already-open
  history restores its single owner. Route selections to the last active chat.
  Include every visible chat and tray in native handwriting exclusions.
- Pass 273,057 JVM assertions in 103 suites, fourteen browser cases and Android
  debug/release lint/build checks. Publish versionCode 89 with permanent signing;
  notebook/backup and chat archive formats stay unchanged. Physical multi-window,
  docking, IME and stylus acceptance remains pending without the owner's tablet.

## 0.36.1-alpha.1 — AI resize frame correction (2026-11-02)

- Replace the content-owned foreground stroke with a separate outer popup frame.
  Reserve its inset borders, clip children, and paint all four edges as filled
  strips inside the current measured viewport after children draw.
- Enable WindowManager clipping and remove the transparent background wrapper.
  Invalidate the new viewport after actual size changes and publish its measured
  bounds for native pen exclusions. Retain anchored top-left resize geometry.
- Add 63 production frame-pixel/clipping assertions to the existing coordinate
  tests. Cover growth, shrink, short/narrow viewports and oversized content.
  The earlier tests checked geometry without checking the painted edges.
- Adopt explicit patch-for-fixes/minor-for-features numbering. Publish this fix
  as 0.36.1-alpha.1, versionCode 88, and constrain release labels to supported
  stable/alpha/beta/rc forms. Earlier tags remain unchanged.
- Pass 272,982 JVM assertions in 99 suites, fourteen browser cases and Android
  debug/release lint/build checks. Keep permanent signing and data formats;
  physical Huawei resize verification remains pending because the tablet is unavailable.

## 0.36.0-alpha.5 — Inline model settings (2026-11-02)

- Remove the Model ID field, Add selected dialog and Manage saved models button.
  Show fetched models directly below Fetch as name-only checkbox rows with a
  settings gear. Use compact names in the chat model picker too.
- Move parameters into each gear: context/input limits, output maximum, reply
  budget, image support and thinking options. Prefill fetched defaults, allow
  manual edits, validate them, and provide Use fetched defaults.
- Preserve manual overrides across save/reopen and later fetches while updating
  the underlying defaults. Cache unchecked profiles and enable up to 64 checked
  models. Unchecking changes the picker without deleting chat history.
- Save the connection, encrypted key, catalog and selected parameters together.
  Allow connection-only saves before choosing a model; retain earlier profiles.
- Pass 272,919 JVM assertions in 98 suites, fourteen real-browser cases and
  Android debug/release lint/build checks. VersionCode 87 retains permanent
  signing and existing data formats; physical tablet acceptance is pending.

## 0.36.0-alpha.4 — Automatic model specifications (2026-11-02)

- Fetch model capabilities alongside IDs and add selected models to a local,
  endpoint-specific library. Read context/input and output limits, image support
  and advertised thinking efforts; keep up to 64 saved models per endpoint.
- Read native Claude/DeepSeek metadata and Google's native model API. Supplement
  the standard OpenAI catalog with public official model documentation, without
  credentials. Preserve unknown values and provider-default fallbacks rather
  than guessing specifications from model IDs.
- Configure model limits automatically and default thinking effort to Automatic.
  Offer only reported effort choices, apply each provider's request format and
  cap reply budgets to known limits. Keep locally rejected prompts editable;
  never silently truncate saved history to fit a model's context.
- Tap the chat's provider/model name to start a new session using a saved model
  and make it the default. Save the previous conversation before switching.
  Reopened chats retain their original destination and use its saved model profile.
- Pass 272,886 JVM assertions in 97 suites, fourteen real-browser cases and
  Android debug/release lint/build checks. VersionCode 86 retains permanent
  signing and notebook/backup format 8; physical/live-account acceptance is pending.

## 0.36.0-alpha.3 — Saved AI chat sessions (2026-11-02)

- Start a new session whenever the chat is explicitly opened. Save conversations
  and unsent text/image drafts automatically; **+** starts another chat while
  keeping the previous session. Untouched empty sessions do not fill history.
- Add a history icon to the chat header. List saved sessions across notebooks
  and providers by most recent activity, with automatic titles, provider/model,
  timestamps, message counts and draft indicators. Reopen a session or confirm
  its deletion without affecting other chats or provider-side records.
- Keep each reopened session's original provider, endpoint, model and follow-up
  context. Allow reading without an API key; require the saved endpoint and its
  configured key before sending. Rotation and temporary app suspension preserve
  the active session when Settings have not changed.
- Import existing version-1/2 chats, including image drafts, into atomic session
  archives. Prevent cancelled replies or stale windows from reviving deleted
  chats. Keep credentials outside history and notebook/backup format 8 unchanged.
- Pass 272,815 JVM assertions in 96 suites, fourteen real-browser cases and
  Android debug/release lint/build checks. VersionCode 85 uses the permanent
  signing key; publish the signed alpha APK and checksum for tablet acceptance.

## 0.36.0-alpha.2 — AI selections, models and resize fixes (2026-11-01)

- Keep the AI window's top-left corner fixed during bottom-right resizing.
  Bound its right/bottom edges to the visible screen and draw a foreground
  border so content cannot cover those edges.
- Fetch available models in Settings using the currently entered provider,
  endpoint and new/saved key. Support native Anthropic pagination and
  OpenAI-compatible model catalogs, an editable dropdown and manual fallback.
- Add an Append to AI chat icon to lasso, image and Markdown selection actions.
  Append Markdown source as text; snapshot selected ink/images as bounded PNG
  attachments. Keep pending image chips removable, save them across reopening,
  and include submitted images in provider requests and follow-up history.
  Appending never sends automatically or mutates the notebook/clipboard.
- Read existing chat files and write chat format 2 for attachments; notebook
  and backup format 8 is unchanged. VersionCode 84 retains permanent signing.
- Pass 272,750 JVM assertions in 93 suites, fourteen real-browser cases and
  Android debug/release lint/build checks. Publish the signed alpha for physical
  resize/input and live provider/model/vision acceptance.

## 0.36.0-alpha.1 — AI chat alpha (2026-11-01)

- Publish the implemented AI feature as an alpha prerelease for download and
  tablet testing. Promote dev.1 with version/documentation changes only;
  application behavior, page/backup format 8 and permanent signing identity
  are retained. VersionCode 83 permits in-place updates from dev.1.
- Make the signed APK and checksum available on GitHub before requesting the
  owner's tablet tests. Keep 0.33.2 as Latest stable. Tablet and live-provider
  acceptance remain pending; this does not prevent alpha publication.

## 0.36.0-dev.1 — Floating AI chat (2026-11-01)

- Add AI settings for OpenAI, Anthropic, Google Gemini, DeepSeek and custom
  OpenAI-compatible HTTPS providers, with editable model/endpoint and encrypted
  API keys protected by Android Keystore.
- Add a toolbox chat-bubble sparkle opening a movable, resizable window with
  conversation history, drafts, Send/Stop/Retry, Copy reply and New chat.
  Reuse the local Markdown/MathJax/code/table/Mermaid engine without generating
  PDFs for chat. Preserve earlier rendered turns on follow-ups.
- Send only explicitly submitted chat text and history to the configured
  provider. Add INTERNET permission, disable cleartext traffic, reject redirects,
  and retain the renderer's blocked network loads and sanitizer. Update privacy
  documentation to describe optional provider requests and local chat storage.
- Save questions before sending, retain unanswered questions for explicit Retry,
  cancel pending requests when closing, and reject stale worker callbacks.
  Protect the native ink surface through contact/writer barriers and input
  exclusions, including the software keyboard, moving/resizing and clear-chat
  confirmation.
- VersionCode 82; page/backup format 8 and permanent signing identity are
  unchanged. Physical tablet and live provider-account acceptance remain pending.
- Pass 272,567 JVM assertions in 91 suites, eleven real-browser cases,
  debug/release lint and builds, and permanent-signer verification.

## 0.35.0-alpha.8 — Region eraser (2026-11-01)

- Add Stroke/Region choices when tapping the selected Eraser icon. Region mode
  draws a native dashed loop like Lasso and erases whole selected handwriting
  strokes on lift. Keep normal eraser width and hide its slider in Region mode.
  Remember the mode, show its own toolbar symbol, and use it for Pen-to-Eraser
  stylus-body shortcuts.
- Reuse cancellation-safe native lasso completion and existing durable deletion,
  undo and redo. Clip loops to visible paper before mapping through zoom/pan
  and crop; support multiple visible pages with one undo entry per affected
  page. Leave figures, Markdown and PDF content intact. Cancel/no-hit gestures
  create no document edits.
- Pause native input throughout mode-button contacts, including accessibility
  changes and Back cancellation. Keep finger navigation, ordinary Lasso and
  persistent clear-paper composition unchanged.
- Pass 272,413 JVM assertions in 88 suites, six browser cases and Android
  debug/release lint/build/signature checks. VersionCode 81; physical dashed
  preview and mode interaction remain pending. Storage format 8 is unchanged.

## 0.35.0-alpha.7 — Right-side note actions (2026-11-01)

- Open the top-left action circles to the right of the note bar. Hide the
  three dots while open so the bar becomes shorter. Preserve the small gaps;
  on narrow panes, extra rows remain in the lane to the right of the bar.
- Remove the redundant Choose a figure action and its list dialog. Direct
  finger selection retains in-note move/resize/rotation and nearby figure
  actions. Keep Insert figure and conditional Paste figure in the menu.
- Closing the actions by choosing a function, interacting with the page or
  pressing Back restores the three dots and normal bar width. Preserve the
  detached history/tool circles, transparent clock and clear paper renderer.
- Pass 252,204 JVM assertions in 84 suites, six browser cases and Android
  debug/release lint/build/signature checks. VersionCode 80; physical placement
  confirmation remains pending. Data and storage format are unchanged.

## 0.35.0-alpha.6 — Separate floating controls (2026-11-01)

- Open the top-left three-dots actions as separate circular buttons below the
  note bar, with 6 dp gaps and wrapping on narrow panes. Keep the three dots
  visible as an open/close toggle and retain the compact note bar.
- Put conditional Undo/Redo circles outside the right status pill, with 8 dp
  spacing. Preserve the writing-only availability rules and Zen suppression.
- Remove the toolbox's enclosing pill and space its circles by 6 dp. Retain
  dragging, collapse/expand, orientation, scrolling on narrow panes, tray
  anchoring and its highest application sublayer.
- Make the clock's inner View transparent so its white rectangle cannot cover
  the rounded Zen container. Paint persistent paper behind floating groups so
  page content shows through their gaps; retain native input protection.
- Pass 252,206 JVM assertions in 84 suites, six browser cases and Android
  debug/release lint/build/signature checks. VersionCode 79; physical layout
  confirmation remains pending. Keep the alpha.5 clear-paper rendering and
  existing data/storage format.

## 0.35.0-alpha.5 — Persistent clear Markdown paper (2026-10-31)

- The owner confirmed alpha.4 fixes figure dragging, then reported distorted
  Markdown during scroll/zoom and Zen transitions. Replace the conditional
  foreground paper window with a persistent ordinary View below transparent
  native live ink. Markdown never returns to a native paper bitmap once enabled.
- Retain the firmware pen listener, RGBA8888 format, native Z ordering and AHW
  live trails. Use its transparent-color clear and canonical track bookkeeping;
  no paper work runs per pen MOVE. Keep paper active through navigation, Zen,
  writing, lasso, figure manipulation and surface recreation, including when
  Markdown moves offscreen. Ordinary notes retain their native paper path.
- Draw navigation and lasso scenes directly; clear only native trails once at
  navigation start. Remove native paper/staging bitmaps for these notes. Preserve
  saved ink order, foreground controls, existing blocks, exports and format 8.
- Pass 252,206 JVM assertions in 84 suites, six browser cases and Android
  debug/release lint/build/signature checks. VersionCode 78; physical optical
  and transparent-surface live-writing acceptance remain pending.

## 0.35.0-alpha.4 — Markdown drag continuity (2026-10-31)

- The owner confirmed alpha.3 makes stationary Markdown and the moving preview
  clear, but reported a distorted frame at drag start and distorted other
  blocks during dragging. Keep the complete clear paper scene in the figure
  overlay from idle selection through move, resize, rotation and restoration.
- Preserve the stationary window when entering figure selection. Draw other
  blocks on the same View canvas, replace the selected block exactly once on
  its current page, and retain saved ink above figures. Preserve the native
  live-writing path and the ordinary figure-only preview path.
- Add coverage of the complete multi-block scene, first DOWN invalidation,
  pending-save/cancel restoration, cross-page replacement and retained paper
  during selection. VersionCode 77; physical drag-transition confirmation is
  pending. Pass 252,186 JVM assertions in 82 suites, six browser cases and both
  Android variants’ lint/build/signature checks. Storage format and permanent
  signing identity are unchanged.

## 0.35.0-alpha.3 — Markdown stationary presentation (2026-10-31)

- Address the report that alpha.2 leaves stationary Markdown unchanged. Present
  a complete resting frame through the same regular View composition used by
  the clear drag preview, replacing the final native-bitmap presentation while
  the note is at rest.
- Include paper, figures and saved handwriting in the frame. Keep the intact
  native frame underneath; hide the view before pen/navigation/modal input and
  return only when commits are settled. Preserve touch passthrough, foreground
  controls, other-note regions, existing Markdown data and format 8.
- Add tests of the actual View path, complete paper/ink composition, native input
  gates and safe fallback. Pass 252,167 JVM assertions in 81 suites, six browser
  cases and both Android variants’ lint/build checks. VersionCode 76; tablet
  confirmation remains pending.

## 0.35.0-alpha.2 — Markdown text clarity (2026-10-31)

- Rasterize Markdown with grayscale text antialiasing instead of LCD subpixel
  masks, shared by the normal note, drag preview and thumbnails. The owner
  subsequently reported that the stationary issue persisted; alpha.3 changes
  the final presentation path itself.
- Keep tile/assembled bitmap density independent of the device. Preserve
  transparency, screen-resolution tiles, saved vector appearances and format 8;
  existing blocks pick up the fix without editing their source again.
- Add production raster/assembly contracts and a browser fixture matching the
  reported italic text, inline math and Euler identity. Prepare the permanently
  signed update as versionCode 75. Pass 252,140 JVM assertions in 78 suites, six
  browser cases and debug/release lint/build/signature checks. Optical confirmation
  on the tablet is pending.

## 0.35.0-alpha.1 — PDF reading controls (2026-10-30)

- Add PDF crop Off/Auto/Manual/Semi-auto, exact corner/edge adjustment and
  current/all/odd/even page scopes. Semi-auto detects inside the chosen area.
- Add optional single-page reading with Fit page defaults, adjacent-page
  arrows/swipes, and pinch/pan within the current page. Continuous/Fit width
  remains the default.
- Select a PDF word with a finger hold and automatically open Eudic floating
  lookup. Offer Copy and lookup icons; preserve handwriting and cancel holds
  on scroll, pinch, palm/stylus input and stale writing/navigation state.
- Adjust PDF contrast on the display worker, keeping old tiles until replacement
  pixels are ready. Retain the paused note beneath a transparent dictionary
  activity and release resources on a full stop.
- Keep original PDF bytes, page/ink coordinates, exports, permanent signer and
  format-8 storage. View preferences are local and outside notebook backups.
  New tablet interactions remain unverified; publish as an alpha, versionCode 74.
  Pass 252,121 JVM assertions in 77 suites, five browser cases and both Android
  variants’ lint/build/signature checks. See [release notes](docs/releases/0.35.0-alpha.1.md).

## 0.34.0-alpha.1 — Offline Markdown blocks prerelease (2026-10-30)

- Publish the Markdown implementation from dev.1 as an alpha, versionCode 73,
  with version/documentation changes only and the existing permanent signer.
  Native display/input and e-ink acceptance of this feature remain pending.
- Include offline MathJax formulas, source/render toggles, figure-style controls,
  typing recovery, native vector tiles and vector PDF export. Promotion retains
  dev.1's app code and format-8 storage; older APKs cannot read edited notes or
  new backups. Keep independent backups before updating.
- Pass 250,255 JVM assertions in 71 suites, five browser cases, Android checks
  and clean-checkout CI. See [release notes](docs/releases/0.34.0-alpha.1.md).

## 0.34.0-dev.1 — Editable Markdown blocks (2026-10-30)

- Insert Markdown from the top-left action bar. Edit source inline; use nearby
  code/eye icons for source/rendered views and the existing figure controls for
  move, resize, free rotation, clipboard, deletion and linked cross-page moves.
- Bundle CommonMark/GitHub-style syntax, tables/tasks/footnotes, highlighted
  code, Mermaid/callouts, CJK fonts and MathJax 4 with AMS/physics/chemistry math
  offline. Display at current-zoom native tile resolution and export vectors.
- Retain typing recovery before rendering and until successful page publication.
  Read previous page formats unchanged; edits/new backups write format 8, which
  older APKs cannot read. Keep independent backups before updating. Code 72.
- Host/browser/export checks and signed Android builds are documented in the
  [Markdown record](docs/markdown-blocks.md). Tablet acceptance remains pending.

## 0.33.2 — In-note figures and compact controls (2026-10-29)

- Make the top-left bar compact and interactive: title returns to the bookshelf,
  arrows flank the page counter, the counter opens page management, zoom opens
  its presets, and the three dots expand into function icons in the same bar.
- Move writing-only Undo/Redo beside the right status bar. Add a reversible
  toolbox Zen toggle that hides the left/history controls and shows a tiny
  seconds clock while retaining the note's view and tools.
- Open the figure picker directly and return automatically. Edit figures in
  the note with move/resize/free rotation, nearby Copy/Cut/Delete/Paste icons,
  outside-tap dismissal and linked cross-page moves with edge scrolling.
- Use icon-only lasso actions without Done. Wrap in narrow panes and dismiss
  by tapping outside. Retain tooltips and accessibility names.
- Read existing pages without rewriting them; edits and newly created editable
  backups use format 7. Older APKs, including 0.33.1, cannot open those pages or
  new backups. Preserve independent editable backups before updating.
- Promote dev.6 with version/documentation changes only, versionCode 71 and the
  permanent release signer. Pass 248,470 host assertions in 68 suites and Android
  lint/build checks. The exact APK and recent UI remain physically untested;
  publication follows the owner's explicit authorization to continue without
  the tablet. See [release notes](docs/releases/0.33.2.md).

## 0.33.2-dev.6 — Inline note and lasso action icons (2026-10-29)

- Replace the top-left three-dot dialog with action icons expanding in the
  same bar. Retain page-specific background and figure-paste availability;
  collapse after an action, page interaction or Back, repairing exposed ink.
- Replace the lasso’s text panel with six compact icons and remove Done.
  Tap outside to finish; wrap icons in narrow panes and hide them for empty
  selections. Keep tooltips and accessibility labels. VersionCode 70.
- Pass 248,470 assertions in 68 host suites, debug/release lint and builds,
  permanent-signer verification and icon artwork inspection. Tablet input and
  e-ink checks remain pending. Page format remains 7; see [action icons](docs/icon-actions.md).

## 0.33.2-dev.5 — In-note figure controls (2026-10-29)

- Replace the separate figure editor/footer with a transparent selection overlay
  in the current note. Drag to move/resize, rotate freely with a corner handle,
  use nearby Copy/Cut/Delete/Paste icons, and tap outside to finish.
- Move figures between pages with edge scrolling and one linked undo/redo action.
  Preserve original PNG pixels through rotation, rendering, backups and PDF export.
- Read existing pages without rewriting them; edits now write page format 7.
  Older APKs, including 0.33.1, cannot open those edited notes or their backups.
  Keep independent backups before updating. VersionCode 69.
- Pass 248,443 host assertions in 67 suites, Android lint/builds and permanent
  signature verification. Physical tablet checks remain pending; see
  [inline figures](docs/inline-figures.md).

## 0.33.2-dev.4 — Direct figure picker (2026-10-29)

- Open the system file picker directly for Insert figure and return to the note
  after successful insertion or cancellation. Retain picker/import state across
  recreation and keep explicit retry controls only for failures. VersionCode 68.

## 0.33.2-dev.3 — Zen display mode (2026-10-29)

- Add a reversible fullscreen-corners toggle to the toolbox. Hide the top-left
  bar and history icons; reduce the right bar to a small clock with seconds.
- Keep note layout, zoom and tools intact. Restore normal bars and eligible
  history on exit. Stop seconds callbacks when paused or outside Zen mode;
  retain the existing Retry path on errors. VersionCode 67.
- Host checks (246,381 assertions in 64 suites), lint/builds and permanent
  signing pass; physical tablet acceptance remains pending. See [Zen mode](docs/zen-mode.md).

## 0.33.2-dev.2 — Writing-only history controls (2026-10-29)

- Move Undo/Redo from the toolbox to the top-right device-status bar. Show each
  only when available after writing. Other interactions hide both until Pen
  writing resumes; Undo/Redo taps retain access for repeated history actions.
- Apply visibility changes between strokes, repair newly exposed native ink
  without clearing its framebuffer, and prevent late callbacks from restoring
  dismissed controls. Hidden icons occupy no space. VersionCode 66.
- Host checks (246,356 assertions), lint/builds and permanent signing pass;
  physical tablet checks remain pending. See the
  [history-control record](docs/writing-history-controls.md).

## 0.33.2-dev.1 — Compact note navigation (2026-10-29)

- Remove the fixed blank spacer from the top-left bar. Place previous/next page
  arrows on either side of the page counter; tap the counter for page management,
  the percentage for zoom, or the note name for the bookshelf.
- Remove the corresponding four buttons from the toolbox. Reserve only the
  current notebook's counter digits to keep the native ink boundary steady.
  VersionCode 65; physical tablet validation remains pending.
- Pass 246,339 host assertions in 61 suites, lint/builds and permanent-signature
  verification. See the [navigation record](docs/compact-note-navigation.md).

## 0.33.1 — Floating-note controls and rendering efficiency (2026-10-29)

- Drag floating-note corner controls without a hold delay. A thin resize boundary
  follows the drag while content refits once after release.
- Tap figures directly with a finger, including in inactive notes. Open the notes
  tray beside its toolbox button; restore each minimized note through a page icon.
- Move blank/lined background changes into the top-left three-dot menu.
- Reuse indexed page geometry and exact ink outlines, prepare figures on a worker,
  and share optional cache budgets while retaining visible sharp content.
- Promote dev.9 without application-source changes, using versionCode 64 and the
  permanent release signer. Full host/lint/build checks pass; the latest UI changes
  and this exact APK remain physically untested. The owner authorized publication
  while continuing without the tablet. See the [release notes](docs/releases/0.33.1.md).

## 0.33.1-dev.9 — Move background changes to the note menu (2026-10-29)

- Remove the blank/lined background control from the toolbox. Offer **Use lined
  background** or **Use blank background** in the top-left three-dot menu for
  ordinary pages. PDF pages retain their original backgrounds. VersionCode 63.
- Full host, lint/build and permanent-signature checks pass; physical tablet
  validation remains pending. See the [device record](docs/device-testing.md).

## 0.33.1-dev.8 — Icons for minimized notes (2026-10-29)

- Give every minimized note a page icon in the tray instead of a numbered text
  button. Keep note names in tooltips and accessibility labels, with consistent
  icon sizes and spacing in either orientation. VersionCode 62.

## 0.33.1-dev.7 — Open the notes tray beside its button (2026-10-29)

- Anchor the notes tray to the notes button in horizontal and vertical toolboxes,
  including scrolled strips. Keep the tray within the screen and open it on the
  opposite side when necessary. VersionCode 61.

## 0.33.1-dev.6 — Select figures with a finger tap (2026-10-29)

- Tap a figure directly to open its move/resize/delete controls, including in an
  inactive note. Select the topmost figure and preserve its page identity across
  the editing-focus handoff, zoom and scrolling.
- Keep scrolling, pinching, palm contacts and stylus writing from opening figure
  controls. Figures take precedence over PDF links beneath them.
- Pass 246,324 host assertions in 60 suites and Debug/Release lint/builds. The
  versionCode 60 APK uses the permanent release signer; tablet gesture checks
  remain pending at the owner's request. See the
  [interaction record](docs/window-figure-interactions.md).

## 0.33.1-dev.5 — Immediate floating-note drag and resize (2026-10-29)

- Remove the corner-control hold timer. Movement begins dragging immediately;
  stationary taps retain options/minimize actions, with busy/cancel protection.
- Track resize bounds using four thin untouchable edge panels. Refit the actual
  note once after release, retain its foreground border and pause native input
  through pending layout/save callbacks.
- Host tests and signed Debug/Release validation pass. VersionCode 59; physical
  tablet checks remain pending at the owner's request. See the
  [interaction record](docs/window-figure-interactions.md).

## 0.33.1-dev.4 — Coordinate optional cache memory (2026-10-29)

- Share PDF fallback and outline allowances across visible notes while retaining
  required sharp pixels. Release unused source readers for blank viewports and
  trim optional resources on Android memory callbacks without clearing native
  framebuffer contents or visible figure pixels.
- Cache only currently visible active-page outlines, clear retired handoff
  caches promptly and avoid owned-path allocations for private cached drawing.
- Share identical decoded image content across independent reloads, account for
  cache-entry overhead and retire the figure decoder thread after idle.
- The final signed update passes 58 tablet checks, 245,280 host assertions,
  native rendering comparisons and lint/build/signature checks. A four-pane PDF
  fixture reduced cached pixels from 32 to 20 MiB with all sharp tiles retained.
  VersionCode 58; local candidate, public stable release unchanged.

## 0.33.1-dev.3 — Prepare figure pixels off the UI thread (2026-10-29)

- Decode visible figures on a worker at a resolution sufficient for their screen
  size; retain original resolution for zoom/export. Apply the same preparation
  to inactive readers and the figure editor, with complete-frame readiness.
- Pin prepared visible pixels across shared-cache eviction and share immutable
  duplicate assets safely. Skip stale loads after source, zoom and lifecycle
  changes; preserve recoverable error handling.
- Full host/lint/build checks and 37 tablet assertions pass. Two 2048² sources
  used 2 MiB of fit-width prepared pixels versus 32 MiB as full decodes; zoom
  reacquires original resolution. VersionCode 57, local signed candidate.

## 0.33.1-dev.2 — Reuse exact pressure outlines (2026-10-29)

- Cache a bounded, stable subset of immutable stroke outlines for active previews
  and inactive readers; retain full-quality replay outside the cache budget.
  Preserve caller path ownership and release old view caches on pause/minimize.
- Reuse derived stroke bounds and source-page vectors during viewport composition
  and focus handoff. Remove per-MOVE reader stroke-set reconstruction.
- Native cached/uncached pixels match exactly; handoff threshold geometry is
  unchanged. Full host/native regressions and 36 tablet checks pass. A geometry
  replay microbenchmark improved from 785 ms to 1.6 ms with warm paths; raster
  work and optical/display latency are excluded. VersionCode 56, local candidate.

## 0.33.1-dev.1 — Indexed scrolling geometry (2026-10-29)

- Share immutable page geometry when panning; reuse unchanged viewports and avoid
  copying page sizes on zoom anchor updates. Index visible/hit/anchor/nearest
  searches while preserving page/gap/float boundary behavior.
- Validate against linear reference geometry and the connected-tablet workspace
  suite. The synthetic 600-page geometry workload improved from 713 ms to 11 ms
  median, with identical results; this is not an overall app-speed measurement.
- Retain direct native ink, complete-frame display updates, stored formats and
  permanent signing identity. VersionCode 55; local signed tablet candidate.
  See [optimization record](docs/optimization-0.33.1.md).

## 0.33.0 — Floating notes and M-Pencil shortcut (2026-10-28)

- Promote the verified dev.7 implementation to stable, versionCode 54. Retain
  the permanent signing certificate and in-place update identity.
- Include figures, lasso export, two split panes plus multiple floating notes,
  the notes tray, stylus-tap focus, continuous sharp inactive-note reading,
  retained main-editor rendering, frontmost tools and direct PDF import.
- Include the physically accepted M-Pencil body Pen/Eraser shortcut and brief
  top-center tool hint. Reduce the measured small-pane PDF cache by 64% and
  release hidden native PDF readers/descriptors.
- Connected HMW-W09 checks include landscape system-picker import (two and 600
  pages), recoverable invalid/encrypted PDF errors, real workspace/lasso/tool
  integration, repeated window operations, native ink consistency, backup round
  trips and sleep/wake/Home-return. See the [audit](docs/matepad-audit-0.33.md).
- Page format 6 requires this version or newer after editing; retain editable
  backups before upgrading. Other devices/firmware, overnight battery drain,
  physical cover sensing and optical latency remain unverified.

## 0.33.0-dev.7 — Measured PDF resource reductions (2026-10-28)

- Release native PDF readers/descriptors on the PDF worker when a pane is hidden
  or its source is cleared. Closing a read-only companion no longer discards the
  active editor's link-navigation reader. Blank panes do not start unused PDF
  workers for cleanup; display memory exhaustion follows the existing error path.
- Bound zoom fallback pixels to two visible tile sets, retaining the full-screen
  ceiling and all required sharp tiles. The connected-tablet small-pane fixture
  fell from 5,767,168 to 2,097,152 cached pixels (64% less) without a measured
  rendering-time increase.
- Extend signed-release device checks with multi-note scrolling/pinch/focus,
  split limits, 20-cycle window stress, resource counts, idle timing and lifecycle
  checks. Run native rendering/storage tools against current signed release
  classes instead of stale debug outputs. Correct the PDF comparison fixture's
  page rounding/viewport transform; retain the one-pixel outline tolerance.
- Keep the native live-writing pipeline, saved ink and permanent signer intact.
  VersionCode 53. See [MatePad audit](docs/matepad-audit-0.33.md).

## 0.33.0-dev.6 — M-Pencil body double tap (2026-10-28)

- Listen to the foreground M-Pencil body double-tap action verified on the
  connected MatePad firmware. Pen switches to Eraser; Eraser or Lasso switches
  to Pen. An unfinished native stroke is allowed to finish before switching.
- Show the selected Pen/Eraser vector icon briefly at the top center (650 ms),
  then remove it without animation. The toolbox remains above this hint.
- Ignore duplicate/late/background gestures; clear queued gestures on pause and
  focus handoff. Ordinary pen samples/up events do no shortcut work when idle.
- Keep direct native handwriting, captured ink, document formats and permanent
  signing identity unchanged. VersionCode 52.

## 0.33.0-dev.5 — Frontmost tools and direct PDF import (2026-10-28)

- Keep the toolbox on the higher application subpanel layer so opening notes,
  status islands, and lasso controls cannot cover it; retain its window during
  tool gestures rather than dismissing/reopening it to change stacking order.
- Show editor popups through the live Activity window token while keeping their
  floating-note geometry. Fix the lasso popup's nested-window token failure and
  apply the same host to width controls, zoom badges, figures and other panels.
  A stale token during Activity teardown no longer becomes a native ink error.
- Open the PDF file picker immediately from Import PDF, without a second Choose
  PDF action, then open the imported notebook automatically after publication.
- Retain picker/import/open phases across landscape recreation and guard UI
  handoff against paused, destroyed, finishing or unattached Activity instances.
  Add regressions for duplicate results, cancellation, failure retry and one-time
  opening. PDF staging/publication memory failures report an import error instead
  of escaping the worker; the physical landscape case still needs confirmation.
- VersionCode 51; permanent signer, application ID and notebook formats unchanged.

## 0.33.0-dev.4 — Keep the main note visible during window changes (2026-10-28)

- Stop destroying/recreating the native editor for floating-note move, resize,
  open, close, minimize and restore operations. Retain unrelated readers and
  update only layout/input exclusions when the editor dimensions are unchanged.
- Repost existing painted paper/native tracks after exposing covered areas.
  Recompose resized viewports on the same widget after native geometry is ready.
- Reuse the paused editor during focus handoff. Keep the incoming reader visible
  until native content is ready; retain the outgoing note's complete frame until
  its vector pages and PDF tiles are ready. No blank loading frame is exposed.
- Render paper/ink updates into a staging bitmap before copying complete pixels
  to the bound display bitmap; never clear that bound bitmap while replaying ink.
- Add production-callback regressions for layout/native-size races, retained
  widget ownership, stale stroke rejection, frame retention and bitmap post order.
- VersionCode 50; permanent signing identity and document formats unchanged.
  Physical e-ink refresh and native input acceptance remain pending on the tablet.

## 0.33.0-dev.3 — Multi-note windows and continuous reading (2026-10-28)

- Remove the redundant “Active” prefix from the shared note status island.
- Move note management to a toolbox button. Open the second note directly, then
  use its adjacent tray to add floating notes and restore individual minimized
  notes. Keep at most two split notes while allowing multiple floating notes.
- Switch editing focus by tapping inside a note with the stylus. Keep one native
  writer and preserve every note's position, page, zoom and session undo history.
- Replace inactive-note bars with two small corner icons: options/move on the
  left, minimize/resize on the right. Hold before dragging a floating window.
- Replace single-page bitmap previews with continuous, width-fitted viewports,
  finger scrolling/pinching, vector ink and PDF tiles at the current zoom.
- Persist independent window/read states and migrate earlier two-note layouts.
- VersionCode 49; permanent signing identity and document formats unchanged.
  Host regression and signed-build verification cover the implementation;
  physical stylus, e-ink and window behavior still require tablet acceptance.

## 0.33.0-dev.2 — Full-screen workspace status islands (2026-10-28)

- Remove the reserved 48 dp top strip when a second note is open or collapsed.
  Both note panes use the full screen beneath the existing top-left and
  top-right floating status islands, matching the single-note layout.
- Retain the permanent release signing identity; versionCode 48.

## 0.33.0-dev.1 — Figures, selection export, and second-note workspace (2026-10-28)

- Insert SVG/SVGZ and Android-supported images, stored as bounded PNG figures.
  Move, resize and delete figures with undo/redo; retain them in thumbnails,
  PDF exports, page duplication and editable backups.
- Export lasso-selected handwriting as SVG, PNG, JPEG, WebP or PDF, cropped to
  native pressure outlines. Vector formats retain vector ink; PNG/WebP retain
  transparency.
- Open another note to the left, right, top or bottom, or in a movable/resizable
  floating window. Navigate the inactive note independently, activate either
  note without moving it, share one toolbox and active-note status bar,
  collapse/reopen the second pane, and retain placement across app restarts.
- Introduce page format 6 with embedded figures; older page formats remain
  readable and migrate on edit. Earlier APKs cannot read migrated pages.
- Add pinned AndroidSVG 1.4 and its Apache-2.0 license to both builds.
- VersionCode 47. Host regressions and build/lint checks cover the implementation;
  native touch and handwriting acceptance on hardware remains pending.
  See [figures and workspace](docs/figures-and-workspace.md).

## [0.32.0](https://github.com/xing-phys/Scriflow/releases/tag/v0.32.0) — First stable release (2026-10-27)

- Publish the first stable GitHub release, incorporating all changes through
  the locally tested 0.32.0-dev.4 candidate. Increase versionCode to 46 and
  retain the permanent signing key, app ID and existing data formats.
- Include native handwriting, paper sizes and zoom, sensor rotation, PDF
  import/annotation/export, outlines, editable backups, page management and
  per-page undo/redo from the earlier prereleases.
- Include compact bookshelf/Settings layouts, portrait/landscape thumbnail
  grids, folders and recoverable Trash, flat dialog borders, status-area
  Settings access, current-page insertion and foreground-only Keep screen on.
- Fix folder/Trash taps, replace grid number fields with −/+ controls, match
  the eraser preview width, and keep width sliders open across adjustments.
- Select whole strokes on any lasso overlap and move selections across pages
  with recoverable saves and paired undo/redo. Fix input restoration after
  dropping a selection and remove artificial lasso-completion polling.
- Reduce the finger-navigation quiet period to 200 ms after pen contact/hover.
  Physical support remains limited to the tested MatePad Paper firmware;
  cover-lock/battery and sustained-use validation are still incomplete.

## 0.32.0-dev.4 — Partial-overlap lasso selection (2026-10-27, local test candidate)

- Select the whole stroke when any part of its centreline enters or touches
  the closed lasso region, including sparse segments with both endpoints outside.
- Reduce the finger-navigation quiet period after pen contact/hover from
  600 ms to 200 ms. Active pen contact/hover still blocks finger navigation.
- Keep the application/signing identity and existing data formats; versionCode 45.

## 0.32.0-dev.3 — Resume input after cross-page lasso moves (2026-10-27, local test candidate)

- Fix a paused editor after dropping a lasso selection onto another page. Keep
  viewport restoration pending while the asynchronous page/PDF window loads,
  so its completion reinstalls the viewport and resumes native input.
- Add a regression executing the production Activity callbacks with queued page
  reads, including stale reads, PDF readiness, generation changes and save errors.
- No page/catalog format or handwriting-brush changes.

## 0.32.0-dev.2 — Touch and lasso fixes (2026-10-27, local test candidate)

- Replace bookshelf/page-grid numeric fields with bounded −/+ controls.
- Keep bookshelf cell controls stable during grid relayout and use valid positive
  item IDs. Fix folder opening/management and the first Trash item's menu.
- Match the eraser's grey trail to its constant-width hit-test brush.
- Keep pen/eraser width sliders open across adjustments; outside input closes
  them without deliberately consuming the first writing gesture.
- Move selected ink between pages by dragging, edge scrolling, or Move… . Use a
  recoverable two-page transaction and paired undo/redo; preserve stroke geometry.
- Remove the lasso's artificial 16 × 16 ms completion polling. The separate
  600 ms finger-navigation guard after pen contact/hover remains unchanged.
- Host regressions, Android build/lint and native eraser diagnostics pass.
  Hands-on UI/gesture acceptance is left to the owner; no automation success
  is claimed for the firmware-incompatible UI harness.

## [0.32.0-dev.1](https://github.com/xing-phys/Scriflow/releases/tag/v0.32.0-dev.1) — Compact bookshelf and notebook management (2026-10-27)

- Compact bookshelf text and row spacing, with two list columns in landscape.
  Optional first-page thumbnails have independent portrait/landscape row and
  column counts. Page overview columns are independently configurable too.
- Persistent folders with create, rename, move and remove-folder actions.
  Removing a folder keeps its notebooks at the bookshelf root.
- Deleted notebooks go to Trash, with restore and confirmed permanent deletion.
  Interrupted permanent deletion resumes safely; fully deleted slots can be
  reused. Legacy root deletion preserves the library catalog and other books.
- Compact Settings and a zoom grid with several presets per row. Dialogs and
  popups use flat borders without Material shadows.
- Move the vertical three-dot menu beside the zoom percentage. Put Bookshelf
  last in the tool dock. The time/battery/Wi-Fi area opens Settings and appears
  on the bookshelf, Settings, page overview and transfer screens.
- The add-page tool inserts after the current page and selects the new page.
- Add foreground-only Keep screen on, using Android's window hint. No CPU wake
  lock, wake-up request, or system power-setting changes. Cover/power sleep and
  physical display acceptance still require the MatePad; none is connected.
- Read version-1 catalogs and write version 2 with folders/trash. Earlier APKs
  cannot read the upgraded catalog. Page and editable-backup formats are unchanged.

## [0.31.0-dev.5](https://github.com/xing-phys/Scriflow/releases/tag/v0.31.0-dev.5) — Restore direct native handwriting (2026-10-27)

- Remove dev.4's Java-driven second pen, per-sample surface transforms and
  framebuffer posts, and stroke-end bitmap rendering. Both width modes now use
  Huawei's direct native AHW input, prediction and visible drawing path.
- Restore the point observer, native commit handler, commit matching, pause
  flush and listener attachment verbatim from `0.30.0-dev.3` (`f40ef50`). Keep
  exact capture-width/scale metadata for completed-stroke replay and PDF export.
- Keep page width as the default, using the pre-0.31 native width-fitting rule;
  screen width remains optional. Withdraw the claim that direct native page
  mode has identical pressure response at every zoom. Settings states this limit.
- Keep the rotation-history fix, PDF import/export, existing ink and page format
  5. Increase versionCode to 41 with the same application ID and release key.
  Host/build checks verify the restoration; physical latency remains unmeasured
  because the tablet is not connected.

## [0.31.0-dev.4](https://github.com/xing-phys/Scriflow/releases/tag/v0.31.0-dev.4) — Rotation history and pen width modes (2026-10-27)

Superseded by dev.5 after the owner reported unacceptable writing delay in the
manual page-mode pipeline. The rotation-history fix is retained in dev.5.

- Preserve both previous-view and next-view stacks across screen rotation,
  scoped to the current notebook and stable page identities. Restore logical
  view anchors; recompute fitted views for the new orientation while retaining
  custom zoom percentages. Ordinary scrolling still creates no history entries.
- Add Settings → Pen width when zooming, with **Fixed width on page** as the
  default and **Fixed width on screen** as the alternative. Freeze each stroke's
  width mode and scale at pen-down; changing settings never reshapes existing ink.
- Keep Huawei's original ballpoint and raw pressure/timing. Page mode feeds
  page-space samples to the installed native brush and scales its finished
  framebuffer drawing, avoiding zoom-dependent pressure thresholds. Screen mode
  retains direct native handwriting with a constant native nib width.
- Preserve captured geometry for scrolling, reopening and vector PDF export.
  Save accepted strokes before display cache work; discard partial manual pen
  state during pause, tool changes, and surface recreation.
- Advance versionCode to 40 with the same signing identity and version-5 page
  format. Host suites pass, including rotation history, both width modes,
  native bridge contracts and save/reopen/export. Debug/release lint and builds,
  signed APK verification and native diagnostic compilation pass. The owner
  confirms dev.3 solved the clipping failure. Physical
  confirmation of this new native page-mode bridge remains pending.

## [0.31.0-dev.3](https://github.com/xing-phys/Scriflow/releases/tag/v0.31.0-dev.3) — Handwriting clipping hotfix (2026-10-27)

- Fix “Cannot update notebook ink: Could not clip handwriting to its page,”
  which paused both ordinary and PDF notes after writing or restoring ink.
  Replace the fallible boolean path intersection with a saved Canvas rectangle
  clip. Retain complete pressure geometry and restore the caller's drawing state,
  including when the visible clip is empty.
- Distinguish a drawing pause from a storage failure in the status and error
  dialog. Keep the existing retry and in-memory page retention.
- Add a deterministic host regression that reproduces the exact dev.2 error
  under failed path operations, plus raster clip/state checks and viewport-to-
  storage tests for upgraded notes, new notes, and imported PDF notes. Extend
  the native renderer diagnostic to exercise actual composed viewport clips.
- Advance versionCode to 39 with the same signing identity and page format.
  Host regressions, debug/release lint and APK builds, signed artifact checks,
  and native diagnostic compilation pass. Physical tablet confirmation remains
  pending; no tablet is connected.

## [0.31.0-dev.2](https://github.com/xing-phys/Scriflow/releases/tag/v0.31.0-dev.2) — PDF and ink regression fixes (2026-10-27)

- Fix PDF export failing when PDFBox closed the caller's stream before its final
  flush and file sync, affecting imported PDFs and notes with outlines.
- Replace enlarged fixed-resolution previews with visible PDF tiles rendered
  at the current zoom. Retain the native PDF renderer and current page; bound
  cached pixels and avoid queues of obsolete scroll/zoom renders.
- Retain new strokes' native capture scale and exact native brush width, replay
  their original pressure geometry, and clip completed vectors rather than
  restarting the brush at the visible screen edge. Use the same completed
  outlines for restored writing, scrolling, thumbnails, selection, and export.
- Write version-5 pages with backward reads of versions 1–4. Preserve older
  strokes and their files on open; missing historical capture scale cannot be
  inferred reliably. First edits retain the earlier file as a backup.
- Record previous/next views only for internal link and outline jumps. Scrolling,
  zooming, and ordinary page navigation leave this history alone. Confirm an
  external link's target before opening a browser or another app.
- Import each PDF page once with one durability sync and publish the page index
  once. Use four bounded page writers and wait for all before publication or
  cleanup. Cache compact page geometry/identities and PDF outlines; load links lazily
  with one retained reader. Avoid decoding every saved stroke while opening.
- Advance versionCode to 38 with the same application ID and signing identity.
  31,012 host assertions across 40 suites, both lint/build variants, standalone
  app and native diagnostic compilation pass. Host performance records are separate from pending
  native handwriting, visual sharpness, and timing checks on the tablet.

## [0.31.0-dev.1](https://github.com/xing-phys/Scriflow/releases/tag/v0.31.0-dev.1) — PDF notebooks and outlines (2026-10-26)

- Import a PDF as a separate editable notebook through the system file picker.
  Preserve an immutable private copy of the original PDF and keep handwritten
  strokes separate. Render mixed page sizes and rotated pages as backgrounds.
- Export original PDF content with added vector pressure ink, retaining source
  PDF text, links, destinations, bookmarks, and other catalog data. PDF page
  duplication and ordinary blank page insertion use the same notebook controls.
- Follow PDF links with finger taps, navigate imported or manually edited note
  outlines, and return using Previous view / Next view icons. Outline targets
  follow stable page identities across page reordering.
- Include original PDF bytes and outlines in version-2 editable backups; continue
  reading earlier backups and page formats. New page snapshots use version 4.
- Advance versionCode to 37 with the same application ID and release certificate.
  25,673 host assertions, both Android lint/build variants, and the standalone
  APK build pass; synthetic PDF renders were visually inspected. Publish as a
  development prerelease at the owner's explicit request. Physical
  tablet acceptance and large-PDF performance checks remain pending.

## [0.30.0-dev.3](https://github.com/xing-phys/Scriflow/releases/tag/v0.30.0-dev.3) — Synchronized app orientation (2026-10-26)

- Share the accepted screen direction across the library, editor, Settings,
  backup/restore, and PDF export. Update screens in the back stack when the
  direction changes, so returning to the bookshelf does not reuse its old
  portrait request and then wait for another sensor reading.
- Apply the shared direction before creating screen content; new screens
  inherit the direction beneath them during launch. Remember the last accepted
  direction across process restart and preserve both reverse directions.
- Calibrate sensor directions from real display dimensions, independent of
  a background Activity's potentially stale resource configuration. Keep the
  existing settling interval and pen deferral for actual physical turns.
- Advance versionCode to 36, retaining the application ID, signing key, file
  formats, and existing paper/zoom/palm behavior. Host regressions, Android
  builds/lint, and packaged orientation checks pass. The navigation transition
  still needs confirmation on the tablet.

## [0.30.0-dev.2](https://github.com/xing-phys/Scriflow/releases/tag/v0.30.0-dev.2) — Page edges and touch safeguards (2026-10-26)

- Draw faint page outlines on the white writing background at every zoom,
  including scrolling and selection previews. Guides are screen-only.
- Replace the firmware-managed FULL_SENSOR request with a foreground sensor
  listener and explicit orientation requests. Use stable gravity sectors,
  a 600 ms settling interval, and pen-contact deferral; retain direction when
  flat or ambiguous. Settings reports sensor availability. No new permission
  or system-setting access is needed.
- Give the stylus priority over finger navigation using hover/contact state
  and a 600 ms quiet period. Keep rejected palm contacts suppressed until
  release; leave native writing enabled for an unengaged resting touch.
- Filter broad contacts and more than two fingers. Require two fresh contacts
  and deliberate span change before zoom; discard temporary zoom/pan on
  cancelled gestures. Add a Two-finger zoom switch in Settings.
- Advance versionCode to 35, retaining the application ID, release key, page
  format, and physical PDF dimensions. Automated checks pass; the sensor and
  palm changes still need confirmation on the actual tablet.

## [0.30.0-dev.1](https://github.com/xing-phys/Scriflow/releases/tag/v0.30.0-dev.1) — Paper sizes, zoom, and orientation (2026-10-26)

- Create an A5 notebook in one tap with **Quick A5 note**, or choose A5, A4,
  ISO B5, Letter, other standard paper, or custom width/height when creating
  a named notebook. The fresh-install starter notebook also uses A5.
- Export new pages at their selected physical PDF size. Preserve physical
  dimensions through page addition, blank insertion, duplication, and editable
  backup/restore. Existing notes retain their logical coordinates and PDF scale.
- Add two-finger pinch zoom, percentage feedback, page-fitting choices, fixed
  percentage presets, horizontal panning, and white space outside paper.
  New notes start at Fit width. Map handwriting, erasing, and lasso edits
  through the current page transform.
- Add app-wide Portrait, Landscape, and Follow device sensor settings. Rebuild
  the native writing surface after rotation, keep its position and zoom, and
  defer sensor rotation during a pen contact. Preserve creation/rename drafts
  across activity recreation.
- Advance page snapshots to version 3 with optional physical paper dimensions.
  Continue reading version 1/2 without changing their coordinates or IDs.
  Older APKs cannot read pages saved in version 3; keep editable backups.
- Advance Android versionCode to 34, retaining the application ID and permanent
  public signing certificate. Publish as a development prerelease at the
  owner's explicit request. Automated checks pass; physical tablet acceptance
  of pinch gestures, landscape handwriting, and sensor rotation remains pending.

## [0.29.0-dev.3](https://github.com/xing-phys/Scriflow/releases/tag/v0.29.0-dev.3) — Floating tools and status islands (2026-10-26)

- Replace rounded-square tools with compact 32 dp circular buttons inside a
  pill-shaped dock, retaining horizontal/vertical layouts and grip dragging.
- Tap the six-dot grip to collapse the dock to one circle; tap again to expand.
  Dragging still works when collapsed. Remember position, orientation, and
  collapsed state; Reset tools expands and restores the initial placement.
- Replace the fixed header with separate notebook/page and time/battery/Wi-Fi
  islands at the top corners. Extend the page through the former header area
  and protect all floating controls from native ink, including overlapping bounds.
- Distinguish grip taps from drags using touch slop, cancel toggles for
  multi-pointer/cancelled gestures, and retain idle-only device-status updates.
- Advance Android versionCode to 33, preserving the application ID, permanent
  public signing identity, notebook storage, and file formats.
- Publish as a development prerelease at the owner's explicit request. Host
  tests, Android lint/builds, and signed APK verification pass. No tablet is
  connected; physical validation of the UI and native ink exclusions is pending.

## [0.29.0-dev.2](https://github.com/xing-phys/Scriflow/releases/tag/v0.29.0-dev.2) — Lasso and page management (2026-10-26)

- Release whole-stroke lasso selection and overview page management: reorder,
  duplicate, insert blank pages, delete, and separate page undo/redo. Page order
  uses a version-2 index after the first management edit; earlier APKs cannot
  open managed notebooks. Back up editable notes before updating.

- Complete a lasso from either native or Android stylus lift, without requiring
  a saved-track/edit callback. Retain native dashed drawing during the gesture;
  explicitly close and display the original curve after lift, including empty
  selections with a visible selected-stroke count.
- Add a nonmodal action bar beside the region: Copy, Duplicate, Cut, Delete,
  and Done. Drag inside with a finger or stylus to preview movement; commit one
  undoable edit on release. Cache native pressure paths/background once per drag
  and coalesce display updates to 32 ms without manual waveform overrides.
- Preserve selection through an unsettled native-widget replacement, cancel
  mixed-pointer/unfinished drags, and keep all outlines and preview frames out
  of saved notes and exports. The completion fix adds no schema changes beyond
  the page-order index introduced in dev.1.
- Publish the exact signed versionCode 32 APK accepted by the owner, without
  rebuilding or renaming its internal version. The owner confirmed that the
  updated interaction works well and authorized publication. This is general
  acceptance, without an item-by-item checklist or measured latency claims.
- Pass 22,326 host assertions, Android lint, debug/release builds, and signed
  APK verification. Retain the permanent public signing identity.

## Development — 0.29.0-dev.1

- Manage pages in the overview: move earlier/later or to a final page number,
  duplicate, insert blank before/after, and delete with confirmation. Keep at
  least one page. Separate page undo/redo retains 50 changes in the current process.
- Publish page order through a checksummed version-2 index mapping display
  positions to stable storage slots. Reordering never renames or rewrites ink;
  duplication gives pages and strokes fresh IDs. Existing books remain in their
  original index format until page management is used.
- Bind saved scroll positions to the order generation so a restart after
  reordering/deleting cannot reuse an old page number. Refresh overview and
  editor caches after management; export and backup follow the current order.
- Retain removed/uncommitted page files privately for recovery without exposing
  them in current notebooks or exports. Preserve pending commands for exact retry
  after ambiguous save completion; never overwrite unrelated orphan pages.
- Advance development versionCode to 31. No public release or tablet installation
  is performed; physical acceptance remains pending.

- Add a Lasso tool using Huawei's native dashed pen for the live trail, with no
  application redraw or document edit during stylus movement.
- Select fully enclosed whole strokes on one page. Drag inside the selection
  and lift to move it; open its actions to duplicate, copy, cut, paste, delete,
  deselect, or select all on that page.
- Keep copied vector ink in a private process-local clipboard for pasting
  across pages and notebooks. Preserve pressure, timing, style, and ordering;
  moves retain IDs and copies receive new IDs.
- Save each completed edit as one undoable page action through the existing
  snapshot/retry path. Selection and its temporary trail never enter notes,
  backup, export, or history. File formats remain unchanged.
- Host geometry/storage tests, Android lint and debug/release builds pass.
  Native dashed input and physical e-ink responsiveness still need tablet
  acceptance; no device was connected during implementation.

## [0.28.0-beta.2](https://github.com/xing-phys/Scriflow/releases/tag/v0.28.0-beta.2) — Scriflow identity (2026-10-26)

- Rename the app to **Scriflow**, bringing together scribe, script, and scribble
  with flow. Retain the flowing-S monochrome symbol and the tagline
  **Handwriting for thinking.**
- Update launcher and screen labels, PDF credits, generated APK names,
  documentation, and repository links to the new name.
- Advance Android `versionCode` to 30 while preserving application ID,
  permanent release signing identity, notebook storage, formats, and page IDs.
- Prefer `SCRIFLOW_*` signing variables; accept a complete legacy `SCRIBBLOW_*`
  environment only when no new variables are set, so existing private backups
  remain usable without mixing credentials.
- Keep the published Scribblow 0.28.0-beta.1 artifact and its checksum unchanged.
  Publish the renamed beta with the owner’s authorization.

## [0.28.0-beta.1](https://github.com/xing-phys/Scriflow/releases/tag/v0.28.0-beta.1) — First public beta (2026-10-26)

- Publish the signed APK and checksum after the owner's tablet acceptance.
- License Scribblow's source, documentation, and original artwork under MIT;
  include the MIT notice in APKs and retain the Gradle Wrapper's Apache 2.0
  license and notices separately.
- Adopt three-part prerelease numbering for public testing. Android
  `versionCode` advances to 29 independently of the displayed version.
- Separate public-release signing from development signing; ordinary contributor
  builds can produce an unsigned release without private credentials.
- Restrict diagnostics to development entry points and keep internal screens
  private in release builds.
- Fix the lint indentation error and add automated build/test checks.
- Reorganize user, build, release, privacy, and development documentation.
- Sign local release candidates with the dedicated Scribblow release key,
  verified against its recorded public certificate fingerprint.

## 0.27 — Scribblow identity

- Adopt the Scribblow name, flowing-S monochrome launcher icon, and PDF credits.
- Preserve application ID, notebook storage, page identities, and update
  compatibility with the development signing identity.

## 0.26 — Firmware-managed refresh

- Use Huawei refresh policy 13 and remove manual waveform overrides introduced
  in 0.23–0.25. Physical testing on the target tablet confirmed scrolling and
  immediate writing without transition flashes or freezing. See
  [the refresh record](docs/fast-refresh.md) for scope and limits.

## 0.22 — Durable document foundation

- Add persistent page/stroke IDs, a version-1-to-version-2 page migration,
  editable `.inkbook` backup/restore, and resumable restore publication.
- Add document/device boundaries, coordinate transforms, independent background
  work, and standard Gradle tooling. PDF import, rich text, and AI remain future
  work rather than implemented features.

## 0.20–0.21 — Native eraser and consistent ink

- Move the temporary eraser trail onto native handwriting.
- Match pressure-aware brush outlines across writing, scrolling, thumbnails,
  and vector PDF export.

## 0.14–0.19 — Compact tools and widths

- Add draggable, rotatable icon tools, a compact device-status bar, pen/eraser
  width sliders, and eraser preview.
- Correct slider completion so the selected width is retained on release.

## 0.10–0.13 — Library, scrolling, overview, and PDF

- Add named notebooks, continuous finger scrolling, page thumbnails and jumps,
  and whole-notebook vector PDF export.

## 0.7–0.9 — Editable notebooks

- Add durable native handwriting restoration, whole-stroke erasing, undo/redo,
  multiple pages, and blank/lined paper.
- Preserve the original notebook in place as the app grows.

Earlier ink and display experiments are retained in the
[device test record](docs/device-testing.md) and [diagnostics guide](docs/ink-probe.md).
