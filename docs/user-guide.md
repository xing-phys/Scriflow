# Scriflow user guide

Scriflow is designed for Huawei MatePad Paper HMW-W09 on Android 10/API 29,
firmware `HMW-W09 2.1.0.222(C00E170R1P8)`. Other devices and firmware have not
been verified. See the [README](../README.md) for installation and current limits.

This guide follows alpha prerelease **0.43.0-alpha.2**; the published stable release is
**0.33.2**. This build reads older notes; ordinary edits use page format 8 and
individually sized Markdown uses format 9. Older APKs cannot read formats they
do not support. Physical checks of this exact APK remain pending.

## Reading alphaXiv papers

Tap the **alphaXiv** mark on Home. To create a regular notebook, use **Notebooks → +**.
Tap **Open alphaXiv settings**, sign in and go to **Settings → MCP/API**. Create a key,
copy it and return to Scriflow. Tap **Enter API key**, paste just the key and tap **Connect**.

Once connected, **Explore** opens on **For You**. The left sidebar has icons for Explore,
My library, Researchers, Recent and Settings. Tap the top sidebar icon to show or hide
labels. Hold an icon to see its name.

### Read and annotate offline

- **For You** and **Trending** show up to 30 papers each. Tap a title and choose **Read PDF**,
  or tap the download icon on a card. The book icon reopens a saved PDF.
  Scriflow downloads the public arXiv original once and opens the notebook reader. You can
  write on it, add pages, edit the outline, crop the view and export an annotated PDF.
- **Recent** lists downloaded papers by last opening time, newest first. Tap the clock
  in the sidebar to open it, even if the feed cannot load. Tap a title to resume offline or its information icon for search
  and account actions. Press Back in the reader to return to alphaXiv.
- In the PDF reader, tap **Notes** to create a blank note or reopen a note for this paper.
  If the note tray appears, tap its open-notes icon. Choose the same page sizes and writing
  tools as in Notebooks. Each paper keeps its own floating windows. In **Recent**, tap a note
  name under a paper to open it over the PDF. Swipe the names sideways to see more.
- The bin in **Recent** permanently deletes the local PDF, annotations, position and attached notes after confirmation.
  Your cloud library stays intact. **Read PDF** will download a fresh copy next time.
- New downloads stay separate from **Notebooks** and Home's **Recent Notes**.
  PDFs already imported as notebooks in 0.56.0-alpha.1 remain in place with their annotations.
- **Read text** requests extracted text from alphaXiv when available. For private uploads or
  entries without a public arXiv PDF, you can also use **Open on alphaXiv**.

### Discover and search

- Enter an English question in the **Explore** search bar. The sliders icon opens optional
  keywords and ranking preferences. Tap the magnifying glass to submit. Back returns to the feed.
- In **Researchers**, search by name or use the filter to choose **Topic**. On wide screens,
  Explore also lists authors from this feed. Tap a name to look up that researcher.
  Confirm **Follow** to add someone to your account. Use **Following** to review or unfollow.
- Tap the magnifying glass on a paper card or in its details, or use the search icon in **This page** in the
  alphaXiv reader. Enter one question per line. Tap a match to open the corresponding source
  page, even after local page insertions. A different indexed paper version may have different
  pagination. For papers without a downloadable PDF, tap a match to see its text.

These searches use alphaXiv's service and may count against your account quota.

### Manage your account

Open **My library** to browse shelves and folders. The overview shows each paper once.
Tap the panel icon beside the title to hide or show navigation, or to choose a folder on
narrow screens. The grid fits up to four cards per row. Use the sliders beside the title
to switch to a list or sort by **Date added** (the default), **Title** or **Published**.
Dates run newest first. Entries with no date for that sort follow in the order supplied
by alphaXiv. Scriflow remembers the view and sort across folders. A preview
may show the first version when alphaXiv supplies an unversioned ID. Downloaded papers
use their local first page.

Use the folder controls to create folders and subfolders, rename custom folders or delete them with
their nested folders and memberships. On a paper's overview, a checked bookmark shows the
folder name or the number of folders. Tap the bookmark to see the full folder paths.
Tap a row to add the paper or a checked row to remove it. Each tap updates your account.
You can change several folders before tapping outside to close the menu. A **?** means
the folder listing is incomplete. Open a paper from a folder to move it. Cloud changes leave
downloads alone. The [alphaXiv MCP service](https://www.alphaxiv.org/docs/mcp) lists the 50 most
recently published papers in each folder. **Full library** opens the website for older entries.

Tap refresh to reload a list. The gear opens **Connection settings** to replace or remove
your key. Downloads stay on the device. See [privacy and local storage](privacy.md#alphaxiv).

## Desk Clock and system sleep

Tap the **clock on Scriflow Home** to fill the screen with the dial, digital
time and lunar calendar. Tap anywhere on that screen or press Back to return
to Home. The clock follows the tablet’s 12- or 24-hour format and the lunar
lettering selected in **Settings → Desktop**.

By default, Desk Clock stays awake when plugged in and allows the normal
screen timeout on battery, even if you unplug it with the clock open.
When the tablet sleeps, the system lock screen takes over and clock updates
stop. The clock catches up when you return.

For continuous display, enable **Settings → Desktop → Keep Desk Clock on
while on battery**. This keeps the tablet awake and unlocked and can drain
the battery overnight. Desk Clock has its own setting independent of
**Screen & pen → Keep screen on**.

Desk Clock leaves the frontlight under system control, pauses Home’s seconds
display and updates once a minute. At local midnight the date, lunar
information and highlighted day change together.

Press Power or close the cover to use Huawei’s lock screen. Scriflow no
longer draws over it or schedules clock alarms during sleep.

If you previously enabled **Allow minute updates**, Android may retain the
battery exception after updating. To restore normal battery management,
search Android Settings for **Battery optimization**, select **All apps**
and allow optimization for **Scriflow**. This setting affects the whole app.
The separate floating app controls can stay enabled.

## Agenda and To-do

On Home, today's Agenda scrolls to the current time. A thick border marks
all lines of each active task together, with its start and end times outside
the border. A task with only a start time stays
outlined for one minute. Between tasks, a thick line marks the current time.
Tap **Today** to return to that position after scrolling. All-day entries
stay above the timed tasks.

In the Agenda editor, write a start time or a same-day range in the blank bar
above the writing lines. For example, write `11:50 AM – 13:05 PM` or
`11:50 – 13:05`. After a pause, Scriflow reads the ink on the device and shows the
recognized time. Tap the bar with a finger to adjust the time on the clock or the
number wheels. Leave it blank for an all-day entry.

Completed To-do entries use gray lettering or ink with a black wavy line.

## Floating keyboard

Tap a text field to open the Scriflow keyboard. Drag the move icon at the top
to place it anywhere in the app window. Scriflow remembers where you leave it.
Tap **×** or press **Back** to hide it. Tap the field again to bring it back.

Press and hold a word, then drag the handles to adjust the selection. Tap
**Backspace** to delete the selection, or use **Copy** or **Cut** in the
keyboard’s top row. These actions stay hidden for passwords. With just a
cursor, hold **Backspace** to delete faster as you go.

Tap the **clipboard** icon to paste text at the cursor or replace a selection.
It can also paste a copied image into the AI chat draft or a website message
field that accepts images. For handwriting, lasso the strokes, tap **Copy**,
and wait for **Copied as image** before pasting.

Tap the **clock** beside Paste to see up to 12 recent text snippets and image
previews. Tap one to paste it, use the back arrow to return to typing, or tap
the trash icon to clear the list. Clearing this list leaves the Android
clipboard and editable note copy alone. The list lives in memory while
Scriflow runs. It includes copies made in Scriflow and items you paste from
other apps. Scriflow skips Android-marked sensitive clips and hides the list
in password fields and secure windows.

Tap **EN** to switch to Simplified Chinese. Type Pinyin such as `nihao`, then tap
**你好** in the candidate row or press **Space** to accept the first candidate.
Swipe the candidate row for more choices. Tap the spelling at the left to insert
the letters as typed. Tap **中文** to return to English, or tap **123** for
numbers and punctuation. Both languages work offline.
Scriflow remembers the Chinese candidates you choose and moves frequent and
recent choices up for the same spelling. The history stays on the device.

Type a whole sentence in one go, such as `woxiangqubeijing` for **我想去北京**.
Use initials such as `zg` for **中国**, or mix full syllables and initials, as in
`zhonggr` for **中国人**.

In English, tap a word in the suggestion row to finish it. To reuse a phrase,
email address, or snippet, open **Settings → Text & fonts → Keyboard → Text shortcuts**. Save
a trigger made of English letters, type it in either keyboard language, then
tap its expansion in the suggestion row.

Tap the **pen** on the keyboard to handwrite Chinese. Write one character or a
short line from left to right with the stylus. Pause briefly, then tap a
candidate to insert it into the current field. Use **Undo** to remove the
last stroke, **Clear** to erase the pad, or **ABC** to return to the keys.
The pad uses the native Huawei pen surface from blank notes. Recognition runs
on the device from completed strokes after a pause.

## Cast to your Mac or another browser

Connect the tablet and viewer to the same trusted Wi-Fi. Open **Settings → Sharing & privacy →
Screen cast → Screen cast to a browser…**, set or generate a password, and tap
**Start casting**. Approve Android's capture prompt. Open the complete
**http://IP:port/** address shown on the tablet in the other device's browser,
then enter the password. Return to a note or reading page on the tablet to share.

Multiple browsers can watch independently. The viewer is read-only. Settings
and cast controls stay private; leaving Scriflow pauses the feed. Use **Stop
casting** in the panel or notification to end all sessions. Turning the screen
off pauses casting until you return; losing Wi-Fi stops the session. HTTP is not
encrypted; use trusted Wi-Fi.
See [Screen cast](screen-cast.md) for connection help and limits.

## Exchange files and links over Wi-Fi

Open **Settings → Sharing & privacy → Wi-Fi Sharing → Share files and links…** and tap **Start
sharing**. On a device using the same Wi-Fi, open the tablet’s full HTTP address
in a browser and enter the pairing code. Drop files or a web link on the
browser page, or use **Choose files** and **Send link**. On the tablet, choose
files or paste a link to make them available in the connected browser. Tap
**Open link** for a received URL to open it in Scriflow.

Received files are saved under **Downloads → Scriflow Wi-Fi Sharing**.
Use the **Stop sharing** button when finished. The local HTTP connection uses
unencrypted traffic. [Wi-Fi Sharing guide](wifi-sharing.md)

## Notebooks and pages

Open **Scriflow** to see the library. Tap **My Notebook** to open existing
pages, or **+ Notebook** to create and open a named notebook. Tap **⋮** beside
a notebook in list view for Rename, Move to folder, Backup, or Move to Trash.
In thumbnail view, tap the preview to open it or tap the name or opening time
for its actions. **Rename** changes
its title without moving its files. Names may contain up to 80 Unicode
characters and the library supports up to 200 notebooks. Tap the **notebook name**
in the editor's top-left bar to close it and return to the screen that opened it.
Each notebook remembers its own reading position. The **Notebooks** button and current folder path are at the
left of the shortcut row; the other actions are at the right. **+ Folder**
creates a folder in the current location. Use a folder's **⋮** icon bar to
rename or remove it. Removing a folder keeps its notebooks.

**Trash** holds deleted notebooks. Its **⋮** menu restores a notebook to its
folder, or permanently deletes its pages and imported PDF after confirmation.
Permanent deletion frees a notebook slot. See [bookshelf settings](bookshelf-settings.md)
for configurable list/thumbnail layouts and storage compatibility. Settings
uses **− / +** buttons to change portrait/landscape row and column counts;
there is no number field or keyboard to open.

Hold a notebook on the bookshelf or in Trash to enter selection mode. Tap more
notebooks or **Select all**, then use **Actions** to move selected notebooks,
move them to Trash, restore them, or permanently delete selected Trash items
after confirmation. Individual permanent deletion remains available from the
notebook's **⋮** menu.

Tap **Quick A5 note** to create and open an A5 notebook immediately with an
automatic name. **+ Notebook** opens the named creation form.
New notebooks default to **A5 (148 × 210 mm)**. The creation form offers
standard paper sizes, including A4, ISO B5, and Letter, and a **Custom** choice
with width and height in millimetres. Newly added or inserted blank pages
inherit the source page's dimensions. PDF export uses the chosen physical size;
changing screen orientation or zoom does not change the paper. Existing notes
keep their original coordinates and PDF printing scale.

## Ebooks and adjustable text

Open a DRM-free EPUB, MOBI/AZW3, FB2, zipped FB2, CBZ, HTML or TXT file
from **Files**, or from Android's Open with / Share menus. Browse your books in
**Ebooks**, with its own folders, selection and Trash.
The movable icon toolbox provides text/layout settings, contents, search,
bookmarks and notes. Floating corner bars provide page navigation and status.
Select text to highlight, add a text note, copy or use Eudic. Progress follows
text locations.
Set English and Chinese defaults under **Settings → Text & fonts → Ebook typography**.
DjVu files open in Ebooks and can be exported as PDF notebooks. Handwritten
notebooks and fixed copies from earlier releases are in Notebooks.
[Ebook and DjVu guide](ebook-reading.md)

## Browser and saved websites

Web links in Scriflow open in **Browser**. Android can also offer Scriflow when you open
an HTTP or HTTPS link from another app. To use it automatically, choose Scriflow as the
browser in Android's default apps settings. Use **Open in another browser** in the
Browser menu to send a page elsewhere. ChatGPT sign-in opens Scriflow Browser without an external fallback.

On first entering the online Browser, Scriflow asks Android for microphone permission.
A secure website also asks before using the microphone; your Allow or Block
choice is remembered for that website. Change it under **Settings → Sharing & privacy → Website
microphone permissions**, or use Android app settings to revoke app access.
Website voice input is supported; notes and native AI chat do not yet have
their own voice input.
Pen thickness, eraser size and eraser mode are shared across all note workspaces.
Their popups and the note tray appear near the button you tapped.

Fresh bookshelf entries open the pinned start page; use Tabs to resume an
existing website. Rotation resizes live pages without reloading forms or tabs.
Saved offline copies reopen at their last reading position. Closing tabs leaves
the tab picker open for more closures. The browser has one movable toolbox
above notes and floating AI chats. Opening
a note adds its writing buttons to this same panel; minimizing or closing all
notes hides the writing row. Browser buttons stay in place, and one compact
dotted grip collapses every tool. Time, battery and Wi-Fi sit at the top right
on the start page and beside the toolbox title while a website is open.
The toolbox has dedicated Notes, AI chat, Browser and Ebooks buttons. Use a
window's corner menu → Position to dock it. Browser windows have the same start
page, tabs, pinned websites and offline copies as the main Browser, with one
row of controls along the bottom. Online and saved pages share
these open notes, their positions and minimized state, including across app
restarts. Both split and floating editors keep their corner controls; width
settings appear above notes. Eudic's floating lookup keeps browser notes visible. Closing or minimizing a
browser chat keeps the browser and notes open. Copy ink or a figure,
wait for **Copied as image**, tap a website message field, then tap **Paste**
on the keyboard. The website must support pasted image attachments. Check the
preview before using the website’s Send button.


Tap **Browser** on the bookshelf. A new tab shows pinned websites and a search
field. Hold a shortcut to edit, reorder or unpin it; **Add shortcut** creates one.
Use the **house** icon to return here, **stacked squares** to create/switch/close tabs, and the **star**
to manage saved links in named collections. Bookmarks open online; Save creates
a separate offline copy. **History** can find and reopen recent websites.

The grid/list switches in Pinned websites, Bookmarks and Tabs choose a thumbnail
or list view and remember each choice. Thumbnails come from visited pages; an
unvisited website has a placeholder. Browser data clearing resets the previews.
Smaller symbols and a compact panel fit the tablet's 10.3-inch 4:3 screen.

**Browser data** controls the search provider and cookie policy. Clear cache,
cookies/site storage or history independently, or select an individual host.
Clearing closes open website pages and may sign you out when cookies are selected;
bookmarks, pins, offline copies and notebooks are preserved.

Tap **Browser** on the bookshelf. Tap the **dotted button** to expand or collapse
all browser controls, and drag it to move them. Enter an HTTPS website address
and tap the **right arrow**. Use Back, Forward, Reload and pinch zoom while browsing. After
loading, tap the **floppy disk** (Save) and wait for **Saved to Saved websites · available offline**.
Readable pages can be saved while remaining resources are still loading. Floating
dictionary windows keep the webpage visible behind them.
Controls have consistent gaps and wrap on narrower screens. Hold an icon for its
name. The tab picker marks the current tab and separates titles from close buttons.
Tap the time, battery and Wi-Fi indicators or press Android Back to return to
the previous web page. Use the toolbox menu's **Return to Scriflow Home** action
to go to the desktop.

Open **Saved websites** from Scriflow Home or Browser.
Tap a saved page to read it without Wi-Fi. **Open online** opens its original
address in the live browser. Android Back returns to Saved websites. The toolbox
arrows follow section links within the offline page and retain history across
rotation. Each save keeps the current page and captured
resources; linked pages need their own saves. Scroll to load wanted images
before saving. Forms, live video and other interactive services need the online
page. Use the trash icon beside a saved page to remove its local copy after
confirmation. The browser bundles the current Firefox engine for modern websites and math.
New saves include rendered formulas, fonts, styles and images in a local HTML
copy; older saved copies remain readable. See [Browser and offline websites](browser.md) for details.

## Markdown blocks

Use the top-left **⋮ → Markdown M↓ icon** to insert a block. Type Markdown,
then tap the small eye for rendered content, or tap outside to keep code visible.
Select a block with a finger; its code/eye icon switches views and its pen icon
in code mode reopens editing. The **A with arrows** sets this block's preview
font size; Settings provides the default for new rendered and raw blocks. Move, resize, rotate, copy/cut/delete and drag
between pages just like a figure. Tap outside to finish.

Tables, lists, task checkboxes, highlighted code, footnotes, Mermaid/callouts
and mathematical LaTeX render offline. Use `$…$` for inline math and `$$…$$`
for display math; aligned equations, matrices, physics and chemistry notation
are supported. Original source stays editable. See [Markdown blocks](markdown-blocks.md)
for syntax, recovery, size limits and compatibility.

## AI chat

Open **Settings → AI providers** and choose a provider or tap **Add provider**.
For **ChatGPT**, tap **Continue with ChatGPT** and allow plan usage in your
system browser. Return to Scriflow and tap **Fetch models**, select your models
and tap **Save**. Tap the chat title and choose **Manage usage** to check limits. See
[ChatGPT setup and sign-out](ai-chat.md#connect-a-chatgpt-plan).
**OpenAI (API key)** uses separate API billing.

For API-key profiles, enter your key, check the API base URL and tap **Fetch
models** or **Add model**. Tap **Save** after choosing models. Removing a model
from the picker keeps its history.

Tap an API model and choose **Model settings** for its context/input limits, output
maximum, reply budget, image support and thinking settings. Manual edits are
optional. Tap **Apply**, then **Save** to keep the changes. **Use fetched
defaults** resets the form to its latest fetched values. Fetching again keeps
your overrides. Thinking defaults to Automatic; unavailable specifications use
provider defaults. The connection can also be saved before choosing a model.

When a model supports reasoning levels, the composer shows its name and
level together. Tap this label to open **Intelligence**. A checkmark shows
the current level. Tap a level to change it or **Auto** to reset it.
Scriflow remembers the choice for that model and provider profile.

Tap **AI chats** on Home to see saved conversations. Search by title, provider
or model. Use **Drafts** for unfinished messages. Tap **…** on a card to pin,
unpin or delete it. Pinned chats appear first. Tap the settings gear below
the search field to manage providers.

Tap a card to resume a conversation or **New chat** to start one. Both open
an independent workspace. Tap the toolbox notes button to open a floating note.
Only notes you minimize appear in the notes tray. Closing the only chat
returns to the chat homepage when no other windows are open.
From a note, tap the chat-bubble sparkle
in the toolbox to toggle its tray. **+** opens a
new floating chat, **History** opens saved sessions, and bubble icons restore
minimized chats. The tray works even with no windows open. Every new window
has a separate session and draft.

With a notebook open, ask the AI to add a derivation to your notes, or tap
**Add to note** under a reply. Review the layout and tap **Add to note** to
insert editable Markdown boxes with equations. See
[Add a derivation to a note](ai-chat.md#add-a-derivation-to-a-note).

Tap the chat title to open the window controls or drag it to move a floating
chat. The icon bar offers position, three size presets, minimize and close.
Drag the bottom-right corner to resize. A thin outline follows your finger
and the top-left corner stays fixed. Content refits on release.
Position choices are Left, Right, Top, Bottom and
Floating window, plus **Main window** for chats. A docked chat reserves the
remaining space for notes; a main chat puts notes in floating windows. Minimize
every note to use only chat; the note-specific top-left bar disappears. Use the
notes tray to restore a note.
Restore minimized chats from the toolbox tray. Minimizing preserves an active
reply; closing stops its request and keeps history. Other windows remain open.

Send a question, then ask follow-ups; streamed replies render Markdown, math, code and
tables using the existing local engine. The **send up-arrow** is beside the
message field in the same row; **Ctrl+Enter** also sends. It changes to a stop
square during generation, a retry arrow after interruption, or a save icon
after a storage error. Stopping or interrupting a stream saves its visible partial
reply. Copy the last reply from the options menu. Chats and text/image
drafts save automatically. Tap **History in the toolbox tray** to find saved
sessions, newest first. Tap a row to reopen it with its
original model and follow-up context; an already-open session is raised instead.
Use its trash icon to confirm deletion. History is shared across notebooks;
empty untouched sessions are not saved. Older chats are imported automatically.
All window placements, minimized states and sessions restore across rotation,
Settings and app reopen. Returning from Settings retains each window's original
model. To switch models, tap the **model name in the message bar** and
choose **Model** if shown. Your choice applies to the next reply in this
window and becomes the default for new chats. Other open windows keep
their models. AI settings remain in app Settings.

Sending shares this chat's text and history with the configured provider;
provider usage may incur charges. Notebook pages and PDFs are not automatically
included. Paste text, or tap the chat icon beside a lasso/image/Markdown selection
to append that content to the last active chat (restoring it if minimized).
Tap a chat before selecting content to choose the target. Markdown appends as source; ink/images append as local
image drafts. Remove unwanted image chips with ×, add a question, then tap the send arrow.
Use an image-capable model for ink/images. Keys are encrypted on the tablet. See
[AI chat](ai-chat.md) for provider setup, recovery, limits and privacy.

Chat history has a circular **×** in its title row. The note/PDF contents
heading also has icon buttons for editing, adding a heading, and closing the
list. Other rounded dialogs and panels use circular close controls.

## Figures and multiple notes

Use **⋮ → Insert figure…** for SVG or Android-supported images. The file picker
opens directly; choosing an image inserts it and returns to the note automatically.
Tap an inserted figure with one finger to select it, including in an inactive note.
Drag the body to move, the lower-right handle to resize, or the upper-right
rotation handle to turn it to any angle. Drag across page boundaries; holding
near the top or bottom scrolls to further pages. Nearby icons offer Copy, Cut,
Delete, and Paste when a copied figure is available. Tap **Paste** beside
**Magic Select** in the toolbox, then tap the destination with a finger or pen.
This places the most recently copied or cut ink, snapshot, figure, or Markdown
block. Press **Back** or tap **Paste** again to cancel. The note’s **⋮** menu
also offers **Paste figure**. Tap outside to finish. Each gesture saves an undoable edit
without a separate editor or Apply button. **⋮ → Figures…** remains available.
SVG is rasterized into the stored PNG figure.
Lasso actions now include **Export…** for SVG, PNG, JPEG, WebP, or PDF.

Use the **notebook-plus button in the toolbox** for a left/right/top/bottom
split or floating window. Browse bookshelf folders in the compact note picker.
With several notes open, the button opens a tray for adding or restoring notes. Tap inside a note with the stylus to edit it.
The notes share one toolbox; the top-left status island shows the active note’s
title, page and zoom. Fingers independently scroll and pinch every note.
For notes, browser windows and ebooks, tap the **lower-left dots** to open
the icon bar. Use the four-way arrow to choose a position, the inward and
outward arrows to resize, or the split rectangle to reset the size. Tap the
horizontal line to minimize or the X to close. Tap outside to dismiss the bar.
Drag the dots to move a floating window. Drag its **bottom-right corner**
to resize. The outline follows your finger and the content refits on release.
See [figures and workspace](figures-and-workspace.md) for controls, limits,
storage compatibility, and remaining hardware checks.

## PDF crop, page views, contrast and dictionary

Open **⋮ → Reading view** (the page-with-lines icon) in the top-left bar.
Changes appear immediately; make as many choices as needed, then tap outside
the panel to close it.
Choose **Continuous** or **Page turns**, independently choose **Single page**
or **Double page**, and choose **Vertical** or **Horizontal** for continuous
scrolling. Tap the left two fifths to move back or the right three fifths to
move forward by a screenful. Use the page arrows to jump between pages or spreads.
In Page turns mode at whole-page size, you can also swipe horizontally. Pinch and pan
remain available. Links, figures, text selection and stylus writing keep their
normal actions.

PDF pages offer crop Off, Auto, Semi-auto and Manual. Auto finds the content;
Manual uses your exact area; Semi-auto finds content inside your area. Tap two
opposite corners, or drag edges/corners and the inside of the box. Choose the
current page, all pages, odd pages or even pages with the scope control, then
apply with the check icon. Use X to cancel. Increase PDF contrast for darker
text and images; Reset contrast restores the original tones. These settings
are remembered for each notebook and do not alter ink or exported PDFs.

Hold a finger on a PDF word, then drag to select more words on that page.
Drag either black handle to adjust the range. Lift your finger to use Copy
or tap the dictionary icon to open Eudic. Tap elsewhere to dismiss.
Move the stylus away first so palm rejection allows finger input.
Install Eudic and allow its floating-window permission in the tablet's system
settings. If it is absent, selection and Copy still work. Image-only scans need
an existing text layer; Scriflow does not OCR them. See [PDF reading](pdf-reading.md)
for behavior, storage and validation limits.

## Zoom and screen orientation

For PDFs, open a PDF in **Files**. Each PDF becomes a separate
notebook with editable handwriting and its own retained source file. Finger
taps follow PDF links; the stylus writes over them. Open **Outline** to navigate
imported bookmarks or add, edit, and remove your own headings. Use the arrows
beside parent headings to collapse or expand their descendants. **Previous view**
and **Next view** appear only when available at the lower right of the note, or
beside the minimize control inside a floating note. They restore zoom and
position after link, outline, and page-overview jumps. Scrolling, zooming, and
page arrows do not enter that history.
Web links show their target and ask before opening the browser.
See [PDF notebooks](pdf-import.md) for export preservation, backups, and limits.

New notes open at **Fit width**. Pinch with **two fingers** to zoom in or out;
a percentage indicator appears during zoom. The zoom controls offer **Fit width**,
**Fit height**, **Fit page**, and fixed percentages. Drag with a finger to pan
across enlarged pages and scroll through the notebook. Space outside the paper
is white. Ink stays attached to the page when you zoom or rotate.
Thin black lines mark the page edges on screen. They stay out of exported ink and PDFs.

Tap the **zoom percentage** in the top-left island to open the zoom
controls and **App settings**.

Tap the **time/battery/Wi-Fi area** to open Settings, or use **App settings** in the editor zoom menu. Choose **Portrait**,
**Landscape**, or **Follow device sensor**. The choice is saved for the whole
app. Sensor mode listens to the tablet directly, including when system rotation
is locked. Hold the tablet tilted rather than flat; it turns after a short,
stable hold. While writing, rotation waits until you lift the pen. Settings
shows whether a sensor was detected. No additional permission is required.
**Settings → Screen & pen → Keep screen on** prevents the normal timeout while Scriflow
is visible, except in Desk Clock. It releases when the app pauses; the cover, Power button, and system
sleep remain in control. Cover behavior still needs verification on the MatePad.
All screens share the accepted direction. The bookshelf, note, Settings, and
transfer screens keep the same orientation when you move between them;
navigation does not wait for another sensor reading. The settling interval
applies when physically turning the tablet. Standalone note editors rebuild
the writing surface on rotation; the browser resizes its existing page and note
surfaces to keep live documents and forms. Stored page dimensions are unchanged.

Finger navigation is ignored while the pen hovers nearby, during writing,
and for **200 ms (0.2 seconds)** after the last pen contact/hover event, including
hover exit. Continuing to hold the pen near the screen keeps finger navigation
blocked. Lift it away before using your fingers. This palm-rejection delay
does not delay closing a lasso outline on lift. A rejected resting
hand must lift before it can start navigation. Broad contacts and gestures with more than two fingers are
also rejected when the device reports them.

For pinch zoom, place both fingers within 0.35 seconds, then deliberately
change their separation. Small contact jitter does not zoom. If an accepted
navigation gesture is cancelled as a palm/mixed-input gesture, its temporary
zoom and pan are discarded. In **Settings → Screen & pen → Touch gestures**, turn **Two-finger
zoom** off to use the percentage menu for zoom while keeping one-finger
scrolling available.

## Writing and saving

Write with the stylus. Completed strokes save automatically in the background;
there is no manual save button. The three-dot menu shows the page's save state.
If a save fails, writing pauses and **Not saved · Retry** appears. Retry before
leaving or stopping the app so unsaved work has a chance to be written.

Open the top-left **⋮** menu and choose **Page background** to change
the pattern or line color without clearing your writing. PDF pages keep
their original backgrounds.
**Drag vertically with one finger** to scroll,
then lift it to stop anywhere, including between pages. Write with the stylus
on either visible page. Scrolling has no page snapping or inertial fling.

The **left/right arrows beside the page counter in the top-left bar** jump to
page tops. Writing on the last sheet of note paper adds one blank sheet
with the same size, pattern and line color. Your writing position stays
in place. This also works on a note sheet added after a PDF. Annotating
a PDF page does not add a sheet. The **page-plus icon** inserts an
empty page immediately after the current page and selects it, using that page's paper. Each page keeps its own writing and
paper choice. The page limit is 1,000; page management is available from 0.29.
These limits are not demonstrated large-notebook performance guarantees.

The top-left floating island reads **Notebook name · X / Y**. Its page is the
most recently written page, or the page nearest the viewport center after scrolling. Eraser,
Undo/Redo, and paper choice use that context. Fractional scroll position is
saved per notebook. Existing pages keep their contents when their order changes.

## Overview and jumps

Tap the **x/y page counter in the top-left bar** to manage pages and browse
whole-page thumbnails. The current page has a
black border and a **Current** label. Tap a thumbnail to jump to its page top,
or enter a number beside **Go to page** and tap **Go**. **Close** or Android
Back returns to the exact previous scroll position when the page order is
unchanged. Thumbnails load as you browse; opening the overview does not edit pages.
Settings → Bookshelf → Page overview columns sets portrait and landscape columns separately (defaults:
5 and 8). Use **− / +** beside each count. The bookshelf has separate
row/column preferences.

Choose **Manage**, then tap a page for its actions. You can also hold a thumbnail
to open the same actions while browsing:

- **Move earlier/later** shifts the page by one position. **Move to page…** accepts
  its final page number, from 1 to the notebook's current page count.
- **Duplicate** places an independent copy immediately after the original,
  preserving its paper and handwriting appearance.
- **Insert blank before/after** adds a page with the chosen page's paper and size.
- **Delete…** asks for confirmation, then removes the page from the notebook.
  The notebook always keeps at least one page.

Changes save automatically. **Undo page change** and **Redo page change** appear
at the bottom of the overview; they are separate from the toolbar's ink history.
They retain up to 50 page changes per notebook until the app restarts. A new
page change clears page redo; writing on an existing page keeps that history.
Restoring a page brings back its writing and its available ink undo history.

After managing pages, Close returns to the selected page's top. New thumbnails,
navigation, PDF exports, and editable backups follow the new order. Removed
pages are excluded from exports and backups. Their private files remain for
recovery; page deletion does not immediately reclaim storage.

The first page-management edit upgrades that notebook's order index. Earlier
APKs cannot read the managed notebook; preserve an editable backup before updating.

## Floating tools

The controls form a single row or column of separate 32 dp circular buttons,
with 6 dp gaps and no enclosing bar. Tap the **direction icon beside the grip** to switch
orientation. Drag the **six-dot grip** with a finger or stylus to move the dock;
it stops where released. **Tap the grip once** to collapse all tools into that
one circle; tap again to expand. The collapsed grip can still be dragged.
Position, orientation, and collapsed state are remembered. Only the grip moves
the tools.

**Pen** uses a pencil symbol; **Eraser** uses a tilted eraser. A thick border
marks the selected tool. **Lasso** uses a dashed loop (available in development
builds after 0.28.0-beta.2). Undo/Redo appear beside the top-right device status
while writing, each only when available. Page management,
page-turn arrows and the bookshelf action are in the top-left bar. The vertical
**⋮** beside the zoom percentage opens separate circular actions to the right
of the note bar: Insert figure, Insert Markdown, Reading view/PDF crop/contrast,
Page information/PDF export, the page’s blank/lined background action, and Paste
figure when available. The three dots disappear and the note bar shortens while
the actions are open. The circles have small gaps; on narrow panes, additional
rows stay in the lane to the right of the bar. Select an action, tap the page,
or press Back to close the actions and restore the three dots. Tap a figure
directly to move, resize, rotate or delete it; there is no figure-chooser action.
Hold an icon for its tooltip. Page information has **Export PDF**, **Reset tools**,
and **Close** icons beside its title.
Reset expands the dock and returns it to its initial horizontal
position near the top center, below the status islands. Touching controls has
no ripple or pressed inversion; the page stays writable outside the tools.

## Zen mode (0.33.2-dev.3)

Tap the **fullscreen-corners icon in the toolbox** to enter Zen mode. The
top-left bar and Undo/Redo disappear; the top-right bar becomes a small clock
showing hours, minutes and seconds. The clock view has a transparent background
inside its rounded container, so there is no square white patch over the edges.
Tap the icon again to restore the normal
bars and eligible Undo/Redo controls. The toolbox, notes, zoom and writing tools
keep their current state. If writing pauses because of an error, the normal
Retry bar returns so recovery stays accessible.

Zen mode survives rotation of the open editor. A newly opened editor starts in
normal mode.

## Pen thickness

Tap the **already-selected Pen icon** to open a small width slider beside it.
Drag left for thinner or right for thicker strokes. A sample line and number
preview the width. **Release to apply; the slider stays open.** Adjust it again
as needed, then touch outside or press Back to close while keeping the last
applied value. Cancelling an unfinished adjustment restores that last value.
Beginning a stroke outside the bar closes it and accepts the first stroke.
Tapping the track selects a width directly.

Widths run from **1.0 to 10.0**, in 0.1 steps; the original default is **4.0**.
The setting is remembered across sessions and notebooks. A line beneath the
pencil previews it. Width changes affect new strokes. Saved writing, undo/redo,
scroll previews, thumbnails, and PDFs preserve each stroke's own style and
recorded pressure shape.

On the supported MatePad firmware, **double tap the M-Pencil body** to switch
from Pen to Eraser. From Eraser or Lasso, double tap to select Pen. A small icon
appears at the top center for 650 ms and disappears. The shortcut works while
a note is open in the foreground, including the active floating note; lift the
tip before tapping. It leaves an unfinished stroke intact and switches after
it finishes. It does not change tools while a menu/editor dialog is open.

## Erasing and undo/redo

Choose **Eraser**, move the stylus across writing, then lift it to remove every
touched stroke. A temporary **grey trail** follows the erasing path through
the native handwriting engine at the selected constant diameter. Its width
stays the same at light and heavy pressure. After the erase completes, the
touched ink and trail disappear together. Erasing removes whole strokes rather
than portions, so the rest of a touched stroke can disappear beyond the trail.

Tap the **already-selected Eraser icon** to choose **Stroke eraser** or
**Region eraser**. Stroke mode shows its width slider: **4–240** in
steps of 1, with **36** as the default diameter. Like the Pen bar, it remains
open after applying a value. It is independent of pen width and remembered
across sessions. A wide eraser can reach page edges from the
gap between pages. A no-hit gesture clears only the trail; cancelling leaves
the ink intact. Very fast passes at the maximum width can show visible lag.
Native offscreen checks verify the corrected constant-width brush geometry;
the current build's optical latency and physical pen feel still need tablet
acceptance. Choose **Pen** to resume writing.

From **0.35.0-alpha.8**, choose the **dashed-loop eraser icon** for Region mode.
Draw a loop with the stylus and lift to erase immediately; the loop closes
itself, using the same selection rule as Lasso. Entire strokes inside or
intersecting the region are removed, including any portions outside the loop.
Figures, Markdown blocks and original PDF content are not erased. A loop can
span visible pages; crop margins and wholly offscreen strokes are protected.
Each affected page receives one undo step, as with the normal eraser. A
cancelled or empty/no-hit loop changes no ink or history.

Region mode hides the width slider. Choose the ordinary eraser icon to restore
Stroke mode and its previous width. The mode is remembered across sessions;
M-Pencil body double-tap from Pen selects the remembered eraser mode. Finger
scrolling, pinch zoom and ordinary Lasso selection keep their existing behavior.
The region preview reuses the native dashed brush; physical preview and pen
interaction still need tablet confirmation for this update.

In **0.33.2-dev.2**, Undo/Redo are beside the top-right clock/battery/Wi-Fi bar,
outside the toolbox. From **0.35.0-alpha.6**, these are separate circular buttons
outside the right status pill, with spacing between them. Each appears only when its action is available. Scrolling,
zooming, navigation, window changes, reading another pane and opening controls
hide both until another Pen writing contact. Availability updates between strokes.
Tapping Undo/Redo keeps the controls available so repeated Undo and subsequent
Redo remain possible. Hidden actions take no space or touch target.

**Undo/Redo** retains up to 100 writing or erase actions **per page** within
the current app process. It survives leaving and returning while the process
stays alive, but process restart begins a new history. Erasing, undo, and redo
autosave. New writing or a successful erase clears Redo; a no-hit erase
preserves it. Changing paper leaves stroke history available.

## Selecting and moving ink

Choose **Lasso** and circle the strokes you want. A native dashed line follows
the stylus. **Lift to visibly close the curve**, including a final edge back to
its start when you leave a gap. A whole stroke is selected when any part of its
centreline enters or touches the closed region, including crossing its boundary. Selection
works on one page at a time; it does not cut strokes into pieces.

The outline closes on the next input-queue turn after stylus lift, without the
former wait of up to 256 ms for a native saved-track notification. Selection
calculation and page restoration may still take processing time; this is not
a guarantee of zero optical delay.

A small strip of action icons appears beside a nonempty region.
**Drag anywhere inside the curve with a finger or the stylus** to move the ink.
The floating group follows your pointer across page edges. Hold near the top or
bottom screen edge to scroll through more pages, then lift over the destination.
The strokes stay together at their original logical size. On release the group
is fitted wholly inside the destination page. A page too small for the complete
group rejects the move; ink is not clipped or reduced to fit.
The nearby icons are:

- **Move…** targets any page by number and places the group near its centre,
  including pages too far away to drag to conveniently.
- **Duplicate** makes an offset copy and selects it.
- **Copy** keeps the selected ink on Scriflow's private clipboard.
- **Cut** copies, then removes the selection; **Delete** removes it directly.
- **Export** saves the selected ink in a chosen image/vector format.

Tap outside the curve to finish; there is no Done button. Then tap the
already-selected Lasso icon for these additional actions:

- **Paste ink…** lets you tap a destination on any visible page. Drag the new
  selection to adjust its position. The editable copy works across pages and
  notebooks while Scriflow stays running. The Android clipboard gets a PNG
  of the same strokes for use in other apps.
- **Select all on this page** selects its ink and shows the action bar.

If the region touches no strokes, its outline stays visible without an action
strip. Tap outside it, then draw a region that overlaps the desired ink.
While a region is active, a finger inside moves it. A tap outside clears
it for ordinary scrolling; a two-finger navigation gesture also clears it.
Change tools, navigate to another page, or press Back to clear the selection.
Back or cancellation during a drag discards the unfinished move. Undo/Redo also
clears the region. Selecting, copying, and deselecting do not change history or
saved notes. Existing pressure, thickness, colour, stroke identity and sample
timing are retained by a move; duplicate/paste creates independent stroke IDs.

A cross-page move is one linked **Undo/Redo** action on both pages. Undoing it
from either page restores both sides together. If either page has later edits,
undo those first. A completed same-page move, duplicate, cut, paste or delete
uses ordinary per-page history. These histories remain process-local.

Cross-page saves use a recovery journal so an interrupted save is completed on
retry or restart without losing the moved group. This recovery survives process
death; the Undo/Redo history itself does not. Source selection still begins on
one page: drawing a polygon across page boundaries does not select several
pages at once.

Earlier lasso interaction was accepted in 0.29.0-dev.2. That feedback does not
establish physical acceptance of these new cross-page controls or closure timing.
See the [device record](device-testing.md) for current testing and limits.

## Status and display refresh

Two small floating islands show the notebook/page at the top left and time,
battery percentage, and Wi-Fi state at the top right. Time uses a 24-hour clock.
The battery shows a lightning bolt while charging. Wi-Fi shows signal strength,
metered connections, and the network generation when Android reports it.
Tap the device status for Back to Notebooks or Ebooks. Tap the file name to go
to Scriflow Home. Swipe down with a finger from the status bar for system Quick
Settings, or from an existing Scriflow mark to open notifications. The paper
fills the screen behind the bars. Updates wait for handwriting to settle.

Huawei's firmware manages handwriting and scrolling through the app's refresh
policy. On the tested firmware, physical acceptance of version 0.26 confirmed
scrolling followed by immediate writing without transition flashes, inversion,
or freezing. This is a user observation, not a measured optical-latency claim;
each new release still needs acceptance. See [refresh investigation](fast-refresh.md).

Use the tablet's **Refresh now** action to clear residual images. No global
refresh setting or extra permission is needed. Unrelated background display
activity can interfere with this firmware: during development, Clash Meta's
**Show Traffic** notification caused one-second updates that disrupted writing.
Disabling that feature while retaining the VPN improved the original probe.
See the [device record](device-testing.md) for the evidence and limits.

## Saving and safe updates

Saving runs after firmware completion of each stroke. Stored pages retain vector
points, pressure, timestamps, and pen styles; reopening restores editable native
tracks rather than a screenshot. Background work and idle status changes wait
until the pen is idle.

After lifting the pen, pause briefly for the background writer before
force-stopping the app. Check the menu's save state if uncertain. An unfinished
stroke is discarded when leaving the app. A save error can leave accepted edits
only in memory until a successful retry.

Notes live in the app's private storage. **Uninstalling or clearing storage
deletes them.** Back up each notebook outside that storage before updating.
An ordinary update requires the same application ID and signing certificate.
If an APK is rejected for a signature mismatch, follow the
[signing migration procedure](releasing.md#moving-from-a-development-key).

The alpha can read page formats 1–7 without changing them on open. Their
first edit atomically upgrades them to format 8 and retains the predecessor
as a backup. Older APKs cannot read upgraded pages. Do not downgrade by
installing an old APK over current notes, or move raw legacy page files as a
substitute for editable backup/restore.

## Editable backups and restore

On the Bookshelf, choose **Backup** from a notebook’s actions. Preparation
shows beside the notebook. Tap **Preparing…** or press Back to cancel.
Files opens as soon as the editable `.inkbook` archive is ready. Canceling
the destination picker discards the temporary archive. Interrupted
preparation files are cleaned up the next time you open the Bookshelf.

**Restore backup** above the library list opens Files directly. Choose an
archive to validate it and add a
**new notebook**, preserving existing notebooks. Writing, pressure, pen styles,
page/stroke IDs, names, and page order survive. The restored book starts at
Page 1. Undo history and device settings are excluded.

Backups are **unencrypted** and limited to 2 GiB uncompressed per archive
(64 MiB per page). After saving a backup, restore it as a
separate notebook and open representative pages to confirm it is usable before
depending on it for migration. See [privacy](privacy.md) for storage details.

## PDF export

In an open notebook, choose **three-dot menu → Page information → Export PDF**.
All pages prepare in order, including writing and blank/lined backgrounds, then
Scriflow's Files picker asks for a filename and location. Wait for **PDF saved**. Cancelling the
location picker lets you choose again without preparing the PDF again.

PDFs contain sharp vector outlines from the native pressure brush, preserve
page proportions, and use a standard A4-width scale. Export leaves the notebook
editable. Export again to replace PDFs produced by older fixed-width rendering.
**A PDF is a sharing copy, not a restorable editable backup.** Use `.inkbook`
for backup and migration.
