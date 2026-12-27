# Books and adjustable text

Open **Ebooks** from Home to browse your library in a list or as thumbnails.
You can also open a supported file from **Files** or use Android's **Open with**
or **Share** menu.

Import copies the original into private storage. Moving or deleting the tablet
file does not break the imported book. Identical imports reuse its reading data.
The item's **⋮** menu renames it, moves it to an ebook folder, or moves it to
**Trash**. Hold to select several ebooks. Restore from Trash or confirm permanent
deletion. Removing a folder moves its items to its parent. Ebooks has its own
folder tree. On upgrade, ebook folders and their ancestors carry over wherever
they contain existing books.

| Files | Reading behavior |
| --- | --- |
| EPUB | Reflowable text, or fixed pages when specified by the book |
| MOBI, AZW, PRC, AZW3 | DRM-free MOBI and KF8 text |
| FB2, FBZ, FB2.ZIP | Adjustable FictionBook text |
| TXT, HTML, HTM | Adjustable local text; UTF-8, UTF-16 BOM, GB18030 fallback |
| CBZ | Fixed comic pages |
| DJVU, DJV | Read bundled DjVu pages on demand and optionally convert to a PDF notebook |
| PDF | Open in **Files** to create a notebook with direct handwriting |

The reader does not bypass DRM. Encrypted MOBI/PalmDoc and EPUB encryption other
than supported font obfuscation produce an error asking for a DRM-free copy.
KFX, AZW4, CBR/RAR, DOC/DOCX, CHM and indirect DjVu component sets are outside
this alpha. This is a first group of common KOReader-style features, not full
KOReader compatibility.

## Reading controls

Reading fills the screen. The same floating corner islands and movable icon
toolbox used by notebooks sit above the page, without reserving header/footer rows.

- The **top-left bar** holds the book title, previous/next page icons, the reading
  percentage and the more icon. Tap the title to return to Scriflow Home, or the
  percentage to jump through the book.
- The **top-right bar** shows the 24-hour clock, battery level and Wi-Fi. Tap it
  to return to Ebooks, or swipe down for system Quick Settings. Link history icons
  appear there when a return/forward destination exists.
- Tap the **toolbox grip** to expand/collapse its icons, or drag the grip to move
  it. The layout icon switches between a horizontal and vertical toolbox.
  Position and collapsed state are remembered. A new reader starts collapsed.
- The **text/layout icon** opens book/serif/sans/monospace or imported TTF/OTF
  fonts, size, weight, spacing, margins, alignment, columns and page/scroll mode.
  Two columns are a paginated spread; choosing continuous scrolling returns to
  one column. Fixed books offer fit and zoom. Settings are remembered per book.
- **Settings → Text & fonts → Ebook typography** sets the default font and size for English
  and Chinese text blocks. The reader’s per-book controls can override those defaults.
- Add `.ttf` or `.otf` files to **Internal storage → Fonts**, or use **Choose
  Fonts folder…** to give Scriflow access to another folder. Open **English
  font** or **Chinese font** to pick a family. The picker groups styles across
  subfolders by the family name inside each font. Tap a family with several
  styles to choose a face such as **Semi Bold** or **Italic**. Regular appears
  first when available. Scriflow keeps a local copy of the selected face for
  offline reading. Each font can be up to 48 MiB.
- Use the **contents**, **search**, **bookmark** and **notes** icons for navigation,
  highlights and text notes. Scans need an existing text
  layer for search; Scriflow does not perform OCR. Contents opens around the
  current heading, with disclosure arrows for expanding and collapsing branches.
- Selecting text reveals contextual **highlight**, **text note**, **copy**,
  **dictionary** and **clear selection** icons in the toolbox.
- Use the dedicated **Notes**, **AI chat**, **Browser** and **Ebooks** buttons
  to open a companion window while you read.
- The **focus icon** hides controls. Android Back or the small clock restores
  them; Back also dismisses a selection or panel before leaving the book.
- Tap the left two fifths of the reading area to go back or the right three
  fifths to advance in either page-turn or continuous mode. Links and text selections keep
  their normal behavior. Swipes and arrow keys remain available. Use page buttons
  while panning a zoomed fixed page. Icons have accessible names and explanatory labels
  in their menus; text labels remain for chapter titles and settings choices.

Progress and annotations use text locations, so adjusting the font or rotating
the tablet does not depend on a screen page number. Book images and MathML are
rendered by the bundled browser engine. Fonts and book quality still determine
which glyphs and layouts are available.

## Storage, export and limits

**More → Export reading notes** saves JSON annotations/settings or Markdown
notes through Scriflow's Files browser. JSON includes book identity, text
anchors, highlights, bookmarks and text notes. Previously created handwriting
and fixed copies are ordinary notebooks and can be backed up as `.inkbook`
files from Notebooks. Keep original books and exported annotations outside
private app storage before uninstalling or clearing data.

Moving an ebook to Trash retains its private original, custom font and reading
data. Confirmed permanent deletion removes those private files. The tablet's
original file stays in place. Custom shelf names remain after reopening a book.

Imports are limited to 2 GiB, custom fonts to 16 MiB, saved reading state to
2 MiB and annotations to 2,000 per book. ZIP entries are limited to 32 MiB before
decompression; individual buffered resources are limited to 64 MiB. Split very
large text chapters or images if a limit is reached.

Open a bundled DjVu from **Files** or import it into **Ebooks**. Scriflow copies
the original and renders pages as you read. **Reading tools → Export DjVu as a
PDF notebook** renders up to 1,000 pages into a separate image-based PDF notebook.
Smaller DjVu books can expose a bundled text layer in the reader.

Book rendering is offline. Book scripts, embedded browsing frames, forms and
network content are blocked. External HTTPS links offer an explicit opening in
the separate Browser. Ebook documents do not receive the native file-reading
bridge. The engine shares the app's Gecko runtime but uses a separate trusted
extension and a separate book-storage executor.

## Implementation and validation

The MIT-licensed [foliate-js](https://github.com/johnfactotum/foliate-js) engine
handles the ebook formats; the MIT-licensed [djvu-rs](https://github.com/matyushkin/djvu-rs)
scalar WebAssembly decoder handles DjVu. Versions, dependency hashes, licences
and local patches are pinned in `renderer/ebooks/upstream.json`. All runtime
assets are bundled; opening a book downloads no code or fonts. The existing PDF
engine and notebook storage formats are retained.

Original books are hashed and stored immutably. Reading data uses CRC-framed
snapshots with recoverable previous/interrupted copies. A book has no access to arbitrary
native paths; bounded range reads serve only its original and custom font.

Run `./scripts/test.sh` for host regressions, `node scripts/test-ebooks.cjs` for
real format parsing/layout/security checks in Chromium, and
`python3 scripts/check-ebooks.py` with the debug APK on an Android emulator for
the real Gecko reader, reflow, reopening, custom fonts and legacy annotations.
`python3 scripts/check-ebook-controls.py` verifies full-screen reading, floating
controls, toolbox movement and actual font/size selection.
`python3 scripts/check-ebook-home.py` checks direct opening, rename, selection,
folders and Trash through the Android UI while preserving original/state bytes.
Binary fixtures are downloaded from pinned upstream commits and checksum
verified; they are excluded from the APK. Physical Huawei stylus, e-ink refresh,
large personal libraries and representative owner books still need acceptance.
