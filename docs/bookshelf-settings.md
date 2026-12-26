# Bookshelf and screen settings — 0.32

Open Settings from the desktop shortcut rail or the note zoom menu.
Settings opens on **About** with the installed version and update controls.
Choose a category on the left. In narrow windows, tap the category name at
the top to open the same list. Each category remembers its scroll position
while Settings is open.

- **Desktop** includes the Home app, lunar lettering and completed task retention.
- **Screen & pen** includes orientation, screen timeout, gestures and pen width.
- **Bookshelf** controls the shelf layout and page overview columns.
- **Text & fonts** includes keyboard shortcuts, Markdown and ebook typography.
- **AI providers** includes connections, models and chat display preferences.
- **Sharing & privacy** includes Wi-Fi Sharing, screen casting and microphone access.

Display and writing settings save immediately. Tap **Save** in a provider
editor to keep connection and model changes. See [AI chat](ai-chat.md).
Tap the time, battery and Wi-Fi indicator for
Back. Tap the bookshelf's Scriflow S to go to the desktop.
Row and column counts use **− / +**
buttons beside the current value; no keyboard or editable number field is needed.

## Dense lists and thumbnail grids

The default bookshelf list uses 14 sp notebook names and 48 dp rows, with one
column in portrait and two in landscape. Tap a notebook to open it; **⋮** opens
its actions. Hold a notebook to start selection, then tap more notebooks or
**Select all**. The selection menu can move notebooks to a folder or Trash;
in Trash it can restore or, after confirmation, permanently delete the selected
notebooks. Folder actions remain in **⋮**.
Titles truncate within their column.

Settings → Bookshelf switches between **List** and **Thumbnails**. The thumbnail
grid fits the selected number of rows in the available bookshelf height and
continues by scrolling for more notebooks. Each rounded card contains its preview,
name and last-opened time. Tap the preview to open the item; tap its name or
time for the action bar. A folder's name opens its actions and its preview opens
the folder. Notebook opening times are recorded from
this version onward; an em dash means an earlier opening time is unavailable.
Rows and columns are independent:

| Setting | Portrait default | Landscape default | Range |
| --- | --- | --- | --- |
| Bookshelf thumbnail rows | 4 | 3 | 1–12 |
| Bookshelf thumbnail columns | 3 | 5 | 1–12 |
| Page overview columns | 5 | 8 | 2–12 |

Use the **− / +** controls in each orientation's row to change these counts.
A control stops at its minimum or maximum. Portrait and landscape values remain
independent when rotating or returning from Settings.

First-page previews read the notebook's displayed first page, including its PDF
background. They do not open/select that notebook or change its saved position.
Only one visible preview is requested at a time. A failed preview does not
prevent opening/editing healthy notebooks. A folder occupies one grid cell.

## Folders and Trash

**+ Folder** creates a folder at the bookshelf root. Tap it to browse its notes;
**Bookshelf** or Back returns to the root. New named/quick notes created inside
a folder stay there. Imports/restored backups start at the root and can be moved.

Notebook **⋮** actions: Rename, Move to folder, Backup, Move to Trash. Folder
**⋮** actions: Rename folder, Remove folder (keep notebooks). Removing a folder
returns its active and trashed notebooks to the root. Folder names are unique
ignoring case; notebook names may repeat. Empty folders persist across restarts.

**Trash** lists deleted notebooks. **Restore notebook** returns one to its
original folder, or the root if that folder was removed. **Delete permanently**
asks for confirmation and removes its page files, retained removed pages,
outlines and original PDF. This cannot be undone. Files outside app storage,
such as exported PDFs and editable backups, are independent copies.

An interrupted permanent deletion remains unavailable for restoration and is
completed on retry/restart. Fully purged slots can be reused. Trash counts
toward the 200-notebook limit until permanently deleted. Folders have a separate
200-folder limit. Notebook/page mutations remain on the serialized writer.

The legacy first notebook shares a directory with the catalog and other books.
Its purge removes only its owned assets; a reused first slot lives separately
under `notebooks/1`. Catalogs written by this version use format 2 with folder
and trash metadata. Format-1 catalogs remain readable; the next catalog change
upgrades them. **Earlier APKs cannot open the upgraded catalog.** Preserve
editable backups before updating. Page and `.inkbook` backup formats are unchanged;
individual backups do not contain library folders or Trash.

The bookshelf also has a permanent **Saved websites** folder and a **Browser**
shortcut. The folder opens locally saved page snapshots in a network-blocked
reader. It appears in list and thumbnail views, stays separate from notebook
selection and Trash, and does not count toward the notebook/folder limits.
See [Browser and offline websites](browser.md).

## Editor and screen behavior

The vertical **⋮** menu follows the zoom percentage at the top left. It contains
page information, help, Reset tools, and Export PDF. The bookshelf icon is last
in the dock. Zoom presets share rows in a compact grid. Dialogs and dropdowns
have white backgrounds, explicit borders, and zero window elevation.

The add-page tool inserts immediately after the current page, then selects it.
It inherits paper size/template and preserves the identities of existing pages.
Middle insertion uses the existing managed-page order and its undo/redo history.

Pen and Eraser width bars stay open after releasing an adjustment. Release saves
the value; adjust again, touch outside, press Back, or begin writing outside to
close the bar while keeping the last applied width.

A Lasso selection starts on one page, then can be dragged to another page. Hold
near the top or bottom edge to scroll, or choose **Move…** to target any page.
The complete group must fit; ink is not clipped or shrunk to fit a smaller page.
See [lasso movement and recovery](lasso.md).

Finger scrolling/zoom is blocked while the pen is down or hovering nearby, and
for **200 ms (0.2 seconds)** after its last contact/hover event. Lift the pen
away before using fingers. This palm-rejection interval is
separate from closing the lasso outline on stylus lift.

**Keep screen on** defaults to Off. [Desk Clock](user-guide.md#desk-clock-and-system-sleep)
keeps its own window awake even with this setting Off. With the setting On,
other activities also set Android's `FLAG_KEEP_SCREEN_ON` while resumed.
Pausing clears it immediately. This uses no
CPU wake lock, wake-up request, polling service, lock-screen bypass, or change to
the tablet's global power settings. Cover/power-button system sleep can take
over. Android describes the foreground behavior in its
[screen-on guide](https://developer.android.com/develop/background-work/background-tasks/awake/screen-on).
MatePad cover locking and physical power consumption still need tablet checks.

## Verification

The host suite includes real-file folder/trash/restore checks, safe legacy and
nested-slot purges, interruption/restart recovery, capacity reclamation, backup
restore into purged slots, preview isolation, and middle-page insertion.
Control checks also target first-row folder/Trash actions, keyboard-free
steppers and repeated width adjustments. Android builds and lint check
compilation/API use. These do not establish
physical e-ink appearance, stylus latency, cover locking, or battery behavior.
