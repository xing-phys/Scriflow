package org.eink.inkprobe.notebook;

import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.Bitmap;
import android.graphics.drawable.ColorDrawable;
import android.view.ViewGroup;
import android.widget.GridView;
import android.widget.BaseAdapter;
import android.widget.AbsListView;
import java.util.ArrayList;
import java.util.List;
import java.util.HashSet;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.BooleanSupplier;
import android.os.Bundle;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.ArrayAdapter;
import android.widget.AdapterView;
import android.widget.TextView;
import android.widget.CheckBox;
import android.widget.Toast;
import java.io.IOException;
import org.eink.inkprobe.R;

/** Notebook home. All file/catalog work goes through the process-wide serialized writer. */
public class NotebookLibraryActivity extends NotebookDisplayActivity {
    private enum ShelfFolder { SAVED_WEBSITES }
    private final List<NotebookEbookStore.Book> ebooks=new ArrayList<>();
    private NotebookEbookStore ebookStore;
    private NotebookSession session;
    private GridView rows;
    private TextView path;
    private NotebookButton trashButton, folderButton;
    private int currentFolder, thumbnailHeight, shelfRevision;
    private boolean inTrash, thumbnails;
    private final List<Object> items = new ArrayList<>();
    private final ShelfAdapter adapter = new ShelfAdapter();
    private final NotebookShelfSelection selection = new NotebookShelfSelection();
    private LinearLayout selectionBar, shortcutBar;
    private TextView selectionCount;
    private NotebookButton selectionActions;
    private final Set<Integer> checkedPreviews = new HashSet<>(), unavailable = new HashSet<>();
    private NotebookSession.PreviewRequest previewRequest;
    private final Runnable loadVisible = this::loadNextPreview;
    private TextView status;
    private AlertDialog shownDialog;
    private NotebookAiHistoryDialog shelfHistory;
    private android.widget.PopupWindow actionBar;
    private boolean active, busy;
    private boolean bookshelfVisible = true, resumed;
    private int generation;
    private Bundle dialogDraft;
    private String draftKind;
    private int draftNotebookId;
    private EditText draftName, draftWidth, draftHeight;
    private Spinner draftSizes;
    private static final int PICK_RESTORE = 2412, PICK_BACKUP = 2413;
    private NotebookTransfer transfer;
    private int transferPicker;

    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        Object retained = getLastNonConfigurationInstance();
        if (retained instanceof NotebookTransfer) transfer = (NotebookTransfer) retained;
        if (saved != null) transferPicker = saved.getInt("transferPicker");
        NotebookTransfer.cleanAbandonedBackups(this);
        dialogDraft = saved == null ? null : saved.getBundle("notebookDialog");
        currentFolder = saved == null ? 0 : saved.getInt("folder", 0);
        inTrash = saved != null && saved.getBoolean("trash", false);
        if (saved != null && saved.getBoolean("selecting", false)) selection.restore(saved.getIntArray("selectedNotebooks"));
        session = NotebookSession.get(this);
        ebookStore=new NotebookEbookStore(getFilesDir());
        if(saved!=null&&saved.getBoolean("selecting",false))selection.restoreBooks(saved.getStringArray("selectedEbooks"));
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        getWindow().setWindowAnimations(0);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL); root.setBackgroundColor(Color.WHITE);
        root.setPadding(dp(18), dp(10), dp(18), dp(10));
        if (!isDesktop()) {
            LinearLayout header = new LinearLayout(this); header.setGravity(Gravity.CENTER_VERTICAL);
            TextView brand = label(getString(R.string.app_name), 21); brand.setTypeface(null, Typeface.BOLD);
            header.addView(brand, new LinearLayout.LayoutParams(0, dp(42), 1));
            NotebookButton desktop = button(getString(R.string.desktop_open), () -> NotebookDesktopActivity.chooseHome(this));
            NotebookUi.action(desktop, NotebookIconDrawable.Icon.HOME);
            header.addView(desktop, new LinearLayout.LayoutParams(-2, dp(36)));
            header.addView(deviceSettingsIsland(), new LinearLayout.LayoutParams(-2, dp(32)));
            root.addView(header);
        }
        shortcutBar = new LinearLayout(this); shortcutBar.setGravity(Gravity.CENTER_VERTICAL);
        shortcutBar.setPadding(0, dp(4), 0, dp(6));
        addShortcut(shortcutBar, "Bookshelf", NotebookIconDrawable.Icon.LIBRARY, () -> navigate(0, false));
        path = label("", 13); path.setSingleLine(true); path.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        path.setTextColor(Color.BLACK); path.setPadding(dp(8), 0, dp(8), 0);
        path.setBackground(NotebookUi.rounded(getResources().getDisplayMetrics().density, 7));
        path.setOnClickListener(v -> { if (inTrash) navigate(0, false); else {
            NotebookCatalog.Folder folder = NotebookFolders.find(session.folders(), currentFolder);
            if (folder != null) navigate(folder.parentId, false);
        }});
        LinearLayout.LayoutParams pathSpace = new LinearLayout.LayoutParams(0, dp(34), 1);
        pathSpace.leftMargin = dp(4); pathSpace.rightMargin = dp(4); shortcutBar.addView(path, pathSpace);
        LinearLayout shortcuts = new LinearLayout(this); shortcuts.setGravity(Gravity.CENTER_VERTICAL);
        addShortcut(shortcuts, "Notebook", NotebookIconDrawable.Icon.PLUS, this::createNotebook);
        addShortcut(shortcuts, "Quick A5 note", NotebookIconDrawable.Icon.ADD_PAGE, () -> createNotebook(NotebookDefaultName.now(), NotebookPaperSize.A5));
        addShortcut(shortcuts, "Restore backup", NotebookIconDrawable.Icon.RETRY, this::restoreBackup);
        addShortcut(shortcuts, "AI chat", NotebookIconDrawable.Icon.AI_CHAT, this::openAiChat);
        addShortcut(shortcuts, "Browser", NotebookIconDrawable.Icon.BROWSER, this::openBrowser);
        addShortcut(shortcuts, "Files", NotebookIconDrawable.Icon.FOLDER, () -> {
            if (!canAct()) return;
            openWorkspace(new Intent(this, NotebookFilesActivity.class));
        });
        folderButton = new NotebookBrowserIconButton(this, NotebookIconDrawable.Icon.NEW_FOLDER, "+ Folder", this::createFolder);
        LinearLayout.LayoutParams folderSpace = new LinearLayout.LayoutParams(dp(34), dp(34)); folderSpace.leftMargin = dp(2);
        shortcuts.addView(folderButton, folderSpace);
        trashButton = new NotebookBrowserIconButton(this, NotebookIconDrawable.Icon.DELETE, "Trash", () -> navigate(0, true));
        LinearLayout.LayoutParams trashSpace = new LinearLayout.LayoutParams(dp(34), dp(34)); trashSpace.leftMargin = dp(2);
        shortcuts.addView(trashButton, trashSpace);
        android.widget.HorizontalScrollView shortcutScroll = new android.widget.HorizontalScrollView(this);
        shortcutScroll.setHorizontalScrollBarEnabled(false); shortcutScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        shortcutScroll.addView(shortcuts); shortcutBar.addView(shortcutScroll, new LinearLayout.LayoutParams(-2, -2));
        android.widget.FrameLayout toolbar = new android.widget.FrameLayout(this);
        toolbar.addView(shortcutBar, new android.widget.FrameLayout.LayoutParams(-1, -1));
        root.addView(toolbar, new LinearLayout.LayoutParams(-1, dp(44)));
        selectionBar = new LinearLayout(this); selectionBar.setGravity(Gravity.CENTER_VERTICAL);
        selectionCount = label("", 13); selectionCount.setTypeface(null, Typeface.BOLD);
        selectionBar.addView(selectionCount, new LinearLayout.LayoutParams(0, dp(38), 1));
        NotebookButton selectAll = new NotebookBrowserIconButton(this, NotebookIconDrawable.Icon.CHECK, "Select all", () -> { selection.selectAll(items); selectionChanged(); });
        selectionBar.addView(selectAll, new LinearLayout.LayoutParams(dp(44), dp(44)));
        selectionActions = new NotebookBrowserIconButton(this, NotebookIconDrawable.Icon.MORE, "Actions", this::selectionActions);
        LinearLayout.LayoutParams actionsSpace = new LinearLayout.LayoutParams(dp(44), dp(44)); actionsSpace.leftMargin = dp(6);
        selectionBar.addView(selectionActions, actionsSpace);
        NotebookButton cancelSelection = new NotebookBrowserIconButton(this, NotebookIconDrawable.Icon.CLOSE, "Cancel", this::cancelSelection);
        LinearLayout.LayoutParams cancelSpace = new LinearLayout.LayoutParams(dp(44), dp(44)); cancelSpace.leftMargin = dp(6);
        selectionBar.addView(cancelSelection, cancelSpace); selectionBar.setVisibility(View.GONE);
        toolbar.addView(selectionBar, new android.widget.FrameLayout.LayoutParams(-1, -1));
        LinearLayout location = new LinearLayout(this); location.setGravity(Gravity.CENTER_VERTICAL);
        status = label("Opening bookshelf…", 12); location.addView(status, new LinearLayout.LayoutParams(0, dp(26), 1));
        root.addView(location);
        rows = new GridView(this); rows.setBackgroundColor(Color.WHITE);
        rows.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
        rows.setSelector(new ColorDrawable(Color.TRANSPARENT)); rows.setDrawSelectorOnTop(false);
        rows.setHorizontalSpacing(dp(6)); rows.setVerticalSpacing(dp(2));
        rows.setOverScrollMode(View.OVER_SCROLL_NEVER); rows.setScrollingCacheEnabled(false);
        rows.setDefaultFocusHighlightEnabled(false);
        rows.setOnItemClickListener((parent, view, position, id) -> {
            if (position >= 0 && position < items.size()) openShelfItem(items.get(position));
        });
        rows.setOnItemLongClickListener((parent, view, position, id) -> {
            if (position >= 0 && position < items.size()) beginSelection(items.get(position));
            return true;
        });
        rows.setOnScrollListener(new AbsListView.OnScrollListener() {
            @Override public void onScrollStateChanged(AbsListView view, int state) { schedulePreviews(); }
            @Override public void onScroll(AbsListView view, int first, int visible, int total) { schedulePreviews(); }
        });
        rows.addOnLayoutChangeListener((view, l, t, r, b, ol, ot, or, ob) -> {
            int height = Math.max(1, (rows.getHeight() - dp(4) * (NotebookSettings.bookshelfRows(this, NotebookSettings.landscape(this)) - 1))
                / NotebookSettings.bookshelfRows(this, NotebookSettings.landscape(this)));
            if (height != thumbnailHeight) {
                thumbnailHeight = height;
                if (thumbnails) adapter.notifyDataSetChanged();
            }
            schedulePreviews();
        });
        rows.setAdapter(adapter);
        root.addView(rows, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(withBookshelf(root, saved));
    }

    protected boolean isDesktop() { return false; }

    protected View withBookshelf(View bookshelf, Bundle saved) { return bookshelf; }

    protected final void setBookshelfVisible(boolean visible) {
        bookshelfVisible = visible;
        syncBookshelfActivity();
    }

    @Override protected void onResume() {
        super.onResume();
        resumed = true;
        syncBookshelfActivity();
    }
    @Override protected void onPause() {
        resumed = false;
        if (!bookshelfVisible) closeShelfDialogs();
        syncBookshelfActivity();
        super.onPause();
    }

    private void syncBookshelfActivity() {
        boolean shouldBeActive = resumed && bookshelfVisible;
        if (active == shouldBeActive) return;
        if (shouldBeActive) {
            active = true;
            refresh();
            if (transfer != null) { transfer.observe(this::transferChanged); transferChanged(); }
            return;
        }
        captureDialogDraft();
        active = false; ++generation; clearPreviews();
        if (transfer != null) transfer.detach();
        closeShelfDialogs();
        clearDraftFields();
    }

    private void closeShelfDialogs() {
        if (shownDialog != null) { shownDialog.dismiss(); shownDialog = null; }
        if (shelfHistory != null) { shelfHistory.close(); shelfHistory = null; }
        if (actionBar != null) { actionBar.dismiss(); actionBar = null; }
    }

    @Override protected void onStop() {
        super.onStop();
        if (!isChangingConfigurations() && transferPicker == 0 && transfer != null && transfer.notebookId > 0 && transfer.canCancel())
            discardTransfer();
    }

    @Override protected void onDestroy() {
        if (!isChangingConfigurations() && transfer != null && transfer.canCancel()) discardTransfer();
        super.onDestroy();
    }

    @Override public Object onRetainNonConfigurationInstance() { return transfer; }

    @Override protected void onSaveInstanceState(Bundle saved) {
        captureDialogDraft();
        saved.putInt("folder", currentFolder); saved.putBoolean("trash", inTrash);
        saved.putBoolean("selecting", selection.active());
        saved.putInt("transferPicker", transferPicker);
        if (selection.active()){saved.putIntArray("selectedNotebooks", selection.snapshot());saved.putStringArray("selectedEbooks",selection.bookSnapshot());}
        if (dialogDraft != null) saved.putBundle("notebookDialog", dialogDraft);
        super.onSaveInstanceState(saved);
    }

    private void refresh() {
        busy = true;
        final int request = ++generation;
        session.list((page, error) -> {
            if (!active || request != generation) return;
            Set<Integer> folders=new HashSet<>();for(NotebookCatalog.Folder folder:session.folders())folders.add(folder.id);
            NotebookEbookTasks.run(()->{
                List<NotebookEbookStore.Book> books=ebookStore.list();
                for(NotebookEbookStore.Book book:books)if(book.folderId!=0&&!folders.contains(book.folderId))ebookStore.move(book.id,0);
                return ebookStore.list();
            },(books,bookError)->{
                if(!active||request!=generation)return;
                ebooks.clear();if(books!=null)ebooks.addAll(books);
                busy=false;render();
                if(error!=null)showProblem(error);else if(bookError!=null)showProblem(bookError);else restoreDialogDraft();
            });
        });
    }

    private void render() {
        clearPreviews(); items.clear(); ++shelfRevision;
        if (currentFolder != 0 && !hasFolder(currentFolder)) currentFolder = 0;
        thumbnails = !inTrash && NotebookSettings.bookshelfView(this) == NotebookSettings.BookshelfView.THUMBNAILS;
        int columns = thumbnails ? NotebookSettings.bookshelfColumns(this, NotebookSettings.landscape(this))
            : NotebookSettings.landscape(this) ? 2 : 1;
        rows.setNumColumns(columns); rows.setVerticalSpacing(dp(thumbnails ? 4 : 6));
        if (!inTrash) {
            if (currentFolder == 0) items.add(ShelfFolder.SAVED_WEBSITES);
            for (NotebookCatalog.Folder folder : session.folders()) if (folder.parentId == currentFolder) items.add(folder);
        }
        int trashed = 0, count = 0;
        for (NotebookCatalog.Entry entry : session.entries()) {
            if (entry.status == NotebookCatalog.TRASH || entry.status == NotebookCatalog.PURGING) trashed++;
            if (inTrash ? entry.status == NotebookCatalog.TRASH || entry.status == NotebookCatalog.PURGING
                : entry.status == NotebookCatalog.ACTIVE && entry.folderId == currentFolder) { items.add(entry); count++; }
        }
        int bookCount=0;
        for(NotebookEbookStore.Book book:ebooks){
            if(book.trashed)trashed++;
            int folder=hasFolder(book.folderId)?book.folderId:0;
            if(inTrash?book.trashed:!book.trashed&&folder==currentFolder){items.add(book);bookCount++;}
        }
        selection.retain(items); updateSelectionBar();
        path.setText(inTrash ? "Trash ›" : currentFolder == 0 ? "Bookshelf" : "‹ " + NotebookFolders.path(session.folders(), currentFolder));
        path.setEnabled(inTrash || currentFolder != 0);
        String trashLabel = "Trash (" + trashed + ")";
        trashButton.setContentDescription(trashLabel); trashButton.setTooltipText(trashLabel);
        trashButton.setVisibility(inTrash ? View.GONE : View.VISIBLE);
        folderButton.setVisibility(inTrash ? View.GONE : View.VISIBLE);
        status.setOnClickListener(null);
        status.setText(inTrash ? (count+bookCount) + " deleted items · Restore or delete permanently from ⋮"
            : count + " notebooks · "+bookCount+" ebooks" + (items.isEmpty() ? " · Create a notebook or import a book."
                : thumbnails ? " · Tap name or date for actions · Hold to select" : " · ⋮ for actions · Hold to select"));
        if (transfer != null && transfer.notebookId == 0) status.setText(transfer.message);
        adapter.notifyDataSetChanged(); schedulePreviews();
    }

    private boolean hasFolder(int id) {
        for (NotebookCatalog.Folder folder : session.folders()) if (folder.id == id) return true;
        return false;
    }
    private void navigate(int folder, boolean trash) {
        if (!canAct()) return;
        selection.clear(); currentFolder = folder; inTrash = trash; render(); rows.setSelection(0);
    }

    private void beginSelection(Object item) {
        if (!canAct()) return;
        if (item instanceof ShelfFolder) return;
        selection.start();
        if (NotebookShelfSelection.selectable(item)) selection.toggle(item);
        else Toast.makeText(this, "Select notebooks; use ⋮ for folder options", Toast.LENGTH_SHORT).show();
        selectionChanged();
    }
    private void selectionChanged() { updateSelectionBar(); rebindVisibleCells(); }
    private void rebindVisibleCells() {
        ++shelfRevision;
        for (int i = 0; i < rows.getChildCount(); i++) {
            View child = rows.getChildAt(i);
            if (child instanceof ShelfCell) ((ShelfCell) child).bind(child.getTag());
        }
    }
    private void updateSelectionBar() {
        if (selectionBar == null) return;
        selectionBar.setVisibility(selection.active() ? View.VISIBLE : View.GONE);
        shortcutBar.setVisibility(selection.active() ? View.INVISIBLE : View.VISIBLE);
        selectionCount.setText(selection.size() + " selected");
        selectionActions.setAvailable(selection.size() > 0 && !busy);
    }
    private void cancelSelection() { selection.clear(); selectionChanged(); }
    private void showActions(View anchor, NotebookActionBar.Action... actions) {
        if (actionBar != null) actionBar.dismiss();
        actionBar = NotebookActionBar.show(anchor, actions);
    }
    private void selectionActions() {
        if (!canAct() || selection.size() == 0) return;
        if (inTrash) showActions(selectionActions,
            NotebookActionBar.action(NotebookIconDrawable.Icon.RETRY, "Restore selected items", () -> performSelection(NotebookLibrary.BulkAction.RESTORE, 0)),
            NotebookActionBar.action(NotebookIconDrawable.Icon.DELETE, "Delete selected permanently", this::confirmPermanentSelection));
        else showActions(selectionActions,
            NotebookActionBar.action(NotebookIconDrawable.Icon.FOLDER, "Move to folder…", this::moveSelection),
            NotebookActionBar.action(NotebookIconDrawable.Icon.DELETE, "Move to Trash", () -> performSelection(NotebookLibrary.BulkAction.TRASH, 0)));
    }
    private void confirmPermanentSelection() {
        if (!canAct() || selection.size() == 0 || !inTrash) return;
        final List<Integer> ids=selection.notebooks();final List<String> books=selection.ebooks();
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Permanently delete "+selection.size()+" selected items?")
            .setMessage("Delete selected notebooks and ebook reading data permanently? The original tablet ebook files and linked handwritten notebooks are kept unless those notebooks are also selected. This cannot be undone.")
            .setNegativeButton("Cancel",null).setPositiveButton("Delete permanently",(choice,which)->manageSelection(ids,books,null,0)).create();showStaticDialog(dialog);
    }
    private void moveSelection() {
        if (!canAct() || selection.size() == 0) return;
        List<NotebookCatalog.Folder> folders = session.folders();
        String[] names = new String[folders.size() + 1]; names[0] = "Bookshelf (no folder)";
        for (int i = 0; i < folders.size(); i++) names[i + 1] = NotebookFolders.path(folders, folders.get(i).id);
        AlertDialog menu = new AlertDialog.Builder(this).setTitle("Move selected items")
            .setItems(names, (dialog, which) -> performSelection(NotebookLibrary.BulkAction.MOVE, which == 0 ? 0 : folders.get(which - 1).id))
            .setNegativeButton("Cancel", null).create(); showStaticDialog(menu);
    }
    private void performSelection(NotebookLibrary.BulkAction action, int folder) {
        if (!canAct() || selection.size() == 0) return;
        manageSelection(selection.notebooks(),selection.ebooks(),action,folder);
    }
    private void manageSelection(List<Integer> ids,List<String> books,NotebookLibrary.BulkAction action,int folder){
        if(!canAct())return;busy=true;clearPreviews();updateSelectionBar();final int request=generation;
        Consumer<Exception> afterNotes=error->{
            if(error!=null){if(active&&request==generation){busy=false;render();showProblem(error);}return;}
            NotebookEbookTasks.run(()->{
                for(String id:books){if(action==null)ebookStore.purge(id);else if(action==NotebookLibrary.BulkAction.MOVE)ebookStore.move(id,folder);else ebookStore.trash(id,action==NotebookLibrary.BulkAction.TRASH);}
                return null;
            },(ignored,failure)->{if(active&&request==generation){busy=false;if(failure==null)selection.clear();refresh();if(failure!=null)message("Some items could not be changed",failure.getMessage());}});
        };
        if(ids.isEmpty())afterNotes.accept(null);
        else if(action==null)session.permanentlyDeleteNotebooks(ids,(page,error)->afterNotes.accept(error));
        else session.manageNotebooks(ids,action,folder,(page,error)->afterNotes.accept(error));
    }

    private void change(Consumer<NotebookSession.Callback> operation) {
        if (!canAct()) return;
        busy = true; clearPreviews(); final int request = generation;
        operation.accept((page, error) -> {
            if (!active || request != generation) return;
            busy = false; if(error==null)refresh();else{render();showProblem(error);}
        });
    }
    private void notebookActions(NotebookCatalog.Entry entry, View anchor) {
        if (!canAct()) return;
        if (entry.status == NotebookCatalog.PURGING) {
            message("Deleting notebook", "Deletion was interrupted. Tap Retry to finish deleting this notebook."); return;
        }
        if (entry.status == NotebookCatalog.TRASH) showActions(anchor,
            NotebookActionBar.action(NotebookIconDrawable.Icon.RETRY, "Restore notebook", () -> change(callback -> session.restoreNotebook(entry.id, callback))),
            NotebookActionBar.action(NotebookIconDrawable.Icon.DELETE, "Delete permanently", () -> confirmPermanentDelete(entry)));
        else showActions(anchor,
            NotebookActionBar.action(NotebookIconDrawable.Icon.PEN, "Rename", () -> renameNotebook(entry)),
            NotebookActionBar.action(NotebookIconDrawable.Icon.FOLDER, "Move to folder", () -> moveNotebook(entry)),
            NotebookActionBar.action(NotebookIconDrawable.Icon.EXPORT, "Backup", () -> backup(entry)),
            NotebookActionBar.action(NotebookIconDrawable.Icon.DELETE, "Move to Trash", () -> change(callback -> session.trashNotebook(entry.id, callback))));
    }
    private interface BookEdit{void run()throws IOException;}
    private void changeBook(BookEdit edit){
        if(!canAct())return;busy=true;final int request=generation;
        NotebookEbookTasks.run(()->{edit.run();return null;},(ignored,error)->{
            if(!active||request!=generation)return;busy=false;refresh();
            if(error!=null)message("Could not change ebook",error.getMessage());
        });
    }
    private void ebookActions(NotebookEbookStore.Book book, View anchor) {
        if (!canAct()) return;
        if (book.trashed) showActions(anchor,
            NotebookActionBar.action(NotebookIconDrawable.Icon.RETRY, "Restore ebook", () -> performEbookAction(book, 0)),
            NotebookActionBar.action(NotebookIconDrawable.Icon.DELETE, "Delete permanently", () -> performEbookAction(book, 1)));
        else showActions(anchor,
            NotebookActionBar.action(NotebookIconDrawable.Icon.PEN, "Rename", () -> performEbookAction(book, 0)),
            NotebookActionBar.action(NotebookIconDrawable.Icon.FOLDER, "Move to folder", () -> performEbookAction(book, 1)),
            NotebookActionBar.action(NotebookIconDrawable.Icon.DELETE, "Move to Trash", () -> performEbookAction(book, 2)));
    }
    private void performEbookAction(NotebookEbookStore.Book book, int which) {
            if(book.trashed){
                if(which==0)changeBook(()->ebookStore.trash(book.id,false));
                else{AlertDialog confirm=new AlertDialog.Builder(this).setTitle("Permanently delete “"+book.title+"”?")
                    .setMessage("The private ebook and its reading data will be deleted. The original tablet file and linked handwritten notebooks are kept.")
                    .setNegativeButton("Cancel",null).setPositiveButton("Delete permanently",(d,n)->changeBook(()->ebookStore.purge(book.id))).create();showStaticDialog(confirm);}
            }else if(which==0){
                EditText input=new EditText(this);input.setSingleLine(true);input.setText(book.title);input.selectAll();
                AlertDialog rename=new AlertDialog.Builder(this).setTitle("Rename ebook").setView(input).setNegativeButton("Cancel",null)
                    .setPositiveButton("Rename",(d,n)->{String label=input.getText().toString();changeBook(()->ebookStore.rename(book.id,label));}).create();showStaticDialog(rename);
            }else if(which==1){
                List<NotebookCatalog.Folder> folders=session.folders();String[] names=new String[folders.size()+1];names[0]="Bookshelf (no folder)";
                for(int i=0;i<folders.size();i++)names[i+1]=NotebookFolders.path(folders,folders.get(i).id);
                AlertDialog move=new AlertDialog.Builder(this).setTitle("Move ebook").setItems(names,(d,n)->changeBook(()->ebookStore.move(book.id,n==0?0:folders.get(n-1).id))).setNegativeButton("Cancel",null).create();showStaticDialog(move);
            }else changeBook(()->ebookStore.trash(book.id,true));
    }
    private void confirmPermanentDelete(NotebookCatalog.Entry entry) {
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("Permanently delete “" + entry.name + "”?")
            .setMessage("All pages and the notebook's imported PDF will be removed from this tablet. This cannot be undone.")
            .setNegativeButton("Cancel", null).setPositiveButton("Delete permanently",
                (choice, which) -> change(callback -> session.permanentlyDeleteNotebook(entry.id, callback))).create();
        showStaticDialog(dialog);
    }
    private void moveNotebook(NotebookCatalog.Entry entry) {
        List<NotebookCatalog.Folder> folders = session.folders();
        String[] names = new String[folders.size() + 1]; names[0] = "Bookshelf (no folder)";
        for (int i = 0; i < folders.size(); i++) names[i + 1] = NotebookFolders.path(folders, folders.get(i).id);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("Move “" + entry.name + "”")
            .setItems(names, (choice, which) -> change(callback -> session.moveNotebook(entry.id,
                which == 0 ? 0 : folders.get(which - 1).id, callback))).setNegativeButton("Cancel", null).create();
        showStaticDialog(dialog);
    }
    private void createFolder() {
        if (!canAct()) return;
        nameDialog("New folder", "", 0, name -> change(callback -> session.createFolder(name, currentFolder, callback)));
    }
    private void folderActions(NotebookCatalog.Folder folder, View anchor) {
        if (!canAct()) return;
        showActions(anchor,
            NotebookActionBar.action(NotebookIconDrawable.Icon.PEN, "Rename folder", () -> nameDialog("Rename folder", folder.name, folder.id,
                name -> change(callback -> session.renameFolder(folder.id, name, callback)))),
            NotebookActionBar.action(NotebookIconDrawable.Icon.DELETE, "Remove folder (keep items)", () -> removeFolder(folder)));
    }

    private void removeFolder(NotebookCatalog.Folder folder) {
        if (!canAct()) return;
        busy = true; clearPreviews(); final int request = generation;
        session.deleteFolder(folder.id, (page, error) -> {
            if (error != null) {
                if (active && request == generation) { busy = false; render(); showProblem(error); }
                return;
            }
            // Catalog and ebook metadata are independent. Move ebook references before
            // reloading the shelf; an interrupted move leaves each ebook recoverable at root.
            NotebookEbookTasks.run(() -> {
                for (NotebookEbookStore.Book book : ebookStore.list())
                    if (book.folderId == folder.id) ebookStore.move(book.id, folder.parentId);
                return null;
            }, (ignored, failure) -> {
                if (active && request == generation) {
                    busy = false; refresh(); if (failure != null) showProblem(failure);
                }
            });
        });
    }

    private void clearPreviews() {
        if (previewRequest != null) { previewRequest.cancel(); previewRequest = null; }
        if (rows != null) rows.removeCallbacks(loadVisible);
        checkedPreviews.clear(); unavailable.clear();
    }
    private void schedulePreviews() {
        if (!active || busy || !thumbnails || rows == null) return;
        rows.removeCallbacks(loadVisible); rows.post(loadVisible);
    }
    private void loadNextPreview() {
        if (!active || busy || !thumbnails || previewRequest != null) return;
        for (int i = 0; i < rows.getChildCount(); i++) {
            View cell = rows.getChildAt(i);
            if (!(cell.getTag() instanceof NotebookCatalog.Entry)) continue;
            NotebookCatalog.Entry entry = (NotebookCatalog.Entry) cell.getTag();
            NotebookPageThumbnail thumbnail = (NotebookPageThumbnail) ((LinearLayout) cell).getChildAt(0);
            if (unavailable.contains(entry.id) || checkedPreviews.contains(entry.id)
                    && (thumbnail.hasPreview(entry.id) || session.shelfPreview(entry.id) != null)) continue;
            final int request = generation;
            previewRequest = session.previewNotebook(entry.id, (bitmap, error) -> {
                previewRequest = null;
                if (!active || request != generation || !thumbnails) return;
                if (error != null || bitmap == null) unavailable.add(entry.id);
                else checkedPreviews.add(entry.id);
                for (int j = 0; j < rows.getChildCount(); j++) {
                    View visible = rows.getChildAt(j);
                    if (visible.getTag() instanceof NotebookCatalog.Entry && ((NotebookCatalog.Entry) visible.getTag()).id == entry.id)
                        bindPreview((NotebookPageThumbnail) ((LinearLayout) visible).getChildAt(0), entry);
                }
                schedulePreviews();
            });
            return;
        }
    }
    private void bindPreview(NotebookPageThumbnail thumbnail, NotebookCatalog.Entry entry) {
        Bitmap bitmap = session.shelfPreview(entry.id);
        if (bitmap != null) thumbnail.bind(entry.id, bitmap, false);
        else if (unavailable.contains(entry.id)) thumbnail.showError(entry.id, false);
        else thumbnail.showLoading(entry.id, false);
        thumbnail.setContentDescription("Open notebook " + entry.name);
    }

    private void openShelfItem(Object item) {
        if (!canAct()) return;
        if (selection.active()) {
            if (NotebookShelfSelection.selectable(item)) { selection.toggle(item); selectionChanged(); }
            else Toast.makeText(this, "Select notebooks; use ⋮ for folder options", Toast.LENGTH_SHORT).show();
            return;
        }
        if (item == ShelfFolder.SAVED_WEBSITES) {
            openWorkspace(new Intent(this, NotebookWebsitesActivity.class));
        } else if(item instanceof NotebookEbookStore.Book){
            NotebookEbookStore.Book book=(NotebookEbookStore.Book)item;
            if (book.trashed) ebookActions(book, shelfAnchor(item));
            else openWorkspace(new Intent(this, NotebookEbookActivity.class).putExtra("book", book.id));
        } else if (item instanceof NotebookCatalog.Folder) navigate(((NotebookCatalog.Folder) item).id, false);
        else if (item instanceof NotebookCatalog.Entry) {
            NotebookCatalog.Entry entry = (NotebookCatalog.Entry) item;
            if (entry.status == NotebookCatalog.ACTIVE) openNotebook(entry.id); else notebookActions(entry, shelfAnchor(item));
        }
    }

    private View shelfAnchor(Object item) {
        for (int i = 0; i < rows.getChildCount(); i++) {
            View child = rows.getChildAt(i);
            if (child instanceof ShelfCell && child.getTag() == item) return ((ShelfCell) child).menu;
        }
        return rows;
    }
    private void manageShelfItem(Object item, View anchor) {
        if (!canAct()) return;
        if (item instanceof NotebookCatalog.Folder) folderActions((NotebookCatalog.Folder) item, anchor);
        else if(item instanceof NotebookEbookStore.Book)ebookActions((NotebookEbookStore.Book)item, anchor);
        else if (item instanceof NotebookCatalog.Entry) notebookActions((NotebookCatalog.Entry) item, anchor);
    }

    private void tapShelfMetadata(Object item, View anchor) {
        if (selection.active() || item == ShelfFolder.SAVED_WEBSITES) openShelfItem(item);
        else manageShelfItem(item, anchor);
    }

    /** Rebind data without replacing pressed children when GridView relays out its first cell. */
    private final class ShelfCell extends LinearLayout {
        final int type;
        private final LinearLayout title;
        private final NotebookButton nameButton, transferBadge;
        private final NotebookIconButton menu;
        private final TextView opened;
        private final CheckBox selected;
        private final View preview;
        private int boundRevision = -1;

        ShelfCell(int type) {
            super(NotebookLibraryActivity.this);
            this.type = type;
            setOrientation(LinearLayout.VERTICAL);
            if (type == 0) setBackgroundColor(Color.WHITE);
            else { setBackground(NotebookUi.rounded(getResources().getDisplayMetrics().density, 8));
                setPadding(dp(3), dp(3), dp(3), dp(3)); setClipToOutline(true); }
            setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
            if (type == 1 || type == 3) {
                TextView image = label("", 13); image.setGravity(Gravity.CENTER);
                image.setBackground(NotebookUi.rounded(getResources().getDisplayMetrics().density, 5)); preview = image;
            } else if (type == 2) {
                NotebookPageThumbnail image = new NotebookPageThumbnail(NotebookLibraryActivity.this);
                image.setLabelVisible(false); preview = image;
            } else preview = null;
            if (preview != null) {
                preview.setOnClickListener(v -> openShelfItem(getTag()));
                preview.setOnLongClickListener(v -> { beginSelection(getTag()); return true; });
                addView(preview, new LinearLayout.LayoutParams(-1, 0, 1));
            }
            title = new LinearLayout(NotebookLibraryActivity.this); title.setGravity(Gravity.CENTER_VERTICAL);
            if (type == 0) {
                title.setPadding(dp(10), 0, dp(4), 0);
                title.setBackground(NotebookUi.rounded(getResources().getDisplayMetrics().density, 7));
            }
            selected = new CheckBox(NotebookLibraryActivity.this); selected.setClickable(false); selected.setFocusable(false);
            selected.setButtonTintList(android.content.res.ColorStateList.valueOf(Color.BLACK));
            selected.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            title.addView(selected, new LinearLayout.LayoutParams(dp(32), -1));
            nameButton = button("", () -> openShelfItem(getTag()));
            nameButton.setOnClickListener(v -> { if (type == 0) openShelfItem(getTag()); else tapShelfMetadata(getTag(), v); });
            nameButton.setBackground(null);
            nameButton.setSingleLine(true); nameButton.setEllipsize(TextUtils.TruncateAt.END);
            nameButton.setGravity(Gravity.START | Gravity.CENTER_VERTICAL); nameButton.setTextSize(type == 0 ? 14 : 12);
            nameButton.setOnLongClickListener(v -> { beginSelection(getTag()); return true; });
            title.addView(nameButton, new LinearLayout.LayoutParams(0, -1, 1));
            transferBadge = button("", () -> { if (transfer != null && transfer.canCancel()) cancelTransfer(); });
            transferBadge.setTextSize(11); transferBadge.setSingleLine(true);
            title.addView(transferBadge, new LinearLayout.LayoutParams(-2, -1));
            transferBadge.setVisibility(View.GONE);
            menu = new NotebookIconButton(NotebookLibraryActivity.this, NotebookIconDrawable.Icon.MORE_VERTICAL, "Manage item");
            if (type == 0) menu.setCircleVisible(false);
            menu.setOnClickListener(v -> manageShelfItem(getTag(), v));
            title.addView(menu, new LinearLayout.LayoutParams(dp(40), -1));
            addView(title, new LinearLayout.LayoutParams(-1, type == 0 ? 0 : dp(38), type == 0 ? 1 : 0));
            opened = label("", 10); opened.setSingleLine(true); opened.setEllipsize(TextUtils.TruncateAt.END);
            opened.setPadding(dp(4), 0, dp(4), 0);
            opened.setOnClickListener(v -> tapShelfMetadata(getTag(), v));
            opened.setOnLongClickListener(v -> { beginSelection(getTag()); return true; });
            if (type != 0) addView(opened, new LinearLayout.LayoutParams(-1, dp(20)));
        }

        void bind(Object item) {
            int height = type == 0 ? dp(48) : thumbnailHeight > 0 ? thumbnailHeight : dp(96);
            ViewGroup.LayoutParams parameters = getLayoutParams();
            if (getTag() == item && boundRevision == shelfRevision && parameters != null && parameters.height == height) return;
            setTag(item); boundRevision = shelfRevision;
            if (parameters == null) setLayoutParams(new AbsListView.LayoutParams(-1, height));
            else if (parameters.height != height) { parameters.height = height; setLayoutParams(parameters); }
            boolean websites = item == ShelfFolder.SAVED_WEBSITES;
            boolean book=item instanceof NotebookEbookStore.Book;
            boolean folder = websites || item instanceof NotebookCatalog.Folder;
            selected.setVisibility(selection.active() && NotebookShelfSelection.selectable(item) ? View.VISIBLE : View.GONE);
            selected.setChecked(selection.contains(item));
            boolean transferring = item instanceof NotebookCatalog.Entry && transfer != null
                && transfer.notebookId == ((NotebookCatalog.Entry) item).id;
            transferBadge.setVisibility(transferring ? View.VISIBLE : View.GONE);
            if (transferring) {
                boolean cancelable = transfer.canCancel();
                transferBadge.setText(transfer.phase == NotebookTransfer.Phase.SAVING ? "Saving…" : "Preparing…");
                transferBadge.setContentDescription(cancelable ? "Cancel backup preparation" : "Saving backup");
                transferBadge.setTooltipText(transferBadge.getContentDescription());
                transferBadge.setCompoundDrawablesRelative(null, null, null, null);
                NotebookUi.action(transferBadge, cancelable ? NotebookIconDrawable.Icon.CLOSE : null);
                transferBadge.setAvailable(cancelable);
            }
            menu.setVisibility(type != 0 || selection.active() || websites || transferring ? View.GONE : View.VISIBLE);
            String name = websites ? "Saved websites" :book?((NotebookEbookStore.Book)item).title: folder ? ((NotebookCatalog.Folder) item).name : ((NotebookCatalog.Entry) item).name;
            String shown = name;
            if (!shown.contentEquals(nameButton.getText())) nameButton.setText(shown);
            if (type == 0) {
                NotebookIconDrawable icon = new NotebookIconDrawable(folder ? NotebookIconDrawable.Icon.FOLDER :book?NotebookIconDrawable.Icon.READING: NotebookIconDrawable.Icon.NOTEBOOK);
                int size = dp(18); icon.setBounds(0, 0, size, size);
                nameButton.setCompoundDrawablesRelative(icon, null, null, null); nameButton.setCompoundDrawablePadding(dp(9));
            }
            nameButton.setContentDescription(selection.active() && !folder
                ? (selection.contains(item) ? "Selected " : "Not selected ") + name
                : type != 0 && !websites && !selection.active()
                    ? "Manage " + (folder ? "folder " : book ? "ebook " : "notebook ") + name
                : (folder ? "Open folder " :inTrash?"Manage deleted item ":book?"Open ebook ": "Open notebook ") + name);
            menu.setContentDescription("Manage " + (folder ? "folder " :book?"ebook ": "notebook ") + name);
            if (type != 0) {
                LinearLayout.LayoutParams titleLayout = (LinearLayout.LayoutParams) title.getLayoutParams();
                int titleHeight = Math.min(dp(28), Math.max(dp(18), height / 6));
                if (titleLayout.height != titleHeight) { titleLayout.height = titleHeight; title.setLayoutParams(titleLayout); }
                ViewGroup.LayoutParams openedSize = opened.getLayoutParams();
                int openedHeight = Math.min(dp(16), Math.max(dp(12), height / 10));
                if (openedSize.height != openedHeight) { openedSize.height = openedHeight; opened.setLayoutParams(openedSize); }
                opened.setVisibility(folder ? View.GONE : View.VISIBLE);
                if (!folder) {
                    long when = book ? ((NotebookEbookStore.Book)item).opened : session.lastOpened(((NotebookCatalog.Entry)item).id);
                    String date = when > 0 ? java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT).format(new java.util.Date(when)) : "—";
                    opened.setText(date);
                    opened.setContentDescription((selection.active()
                        ? (selection.contains(item) ? "Selected " : "Not selected ")
                        : "Manage " + (book ? "ebook " : "notebook ")) + name + ", last opened " + date);
                }
                if(book){
                    NotebookEbookStore.Book entry=(NotebookEbookStore.Book)item;
                    TextView image=(TextView)preview;image.setText(entry.format.toUpperCase(java.util.Locale.ROOT)+"\n"+entry.title);
                    image.setContentDescription("Open ebook "+entry.title);
                }else if (folder) {
                    int count = 0;
                    if (!websites) for (NotebookCatalog.Entry entry : session.entries())
                        if (entry.folderId == ((NotebookCatalog.Folder) item).id && entry.status == NotebookCatalog.ACTIVE) count++;
                    TextView image = (TextView) preview;
                    int books=0;if(!websites)for(NotebookEbookStore.Book entry:ebooks)if(!entry.trashed&&entry.folderId==((NotebookCatalog.Folder)item).id)books++;
                    String summary = websites ? "Websites\nRead offline" : "Folder\n" + count + " notebooks · "+books+" ebooks";
                    if (!summary.contentEquals(image.getText())) image.setText(summary);
                    image.setContentDescription("Open folder " + name);
                } else bindPreview((NotebookPageThumbnail) preview, (NotebookCatalog.Entry) item);
            }
        }
    }

    private final class ShelfAdapter extends BaseAdapter {
        @Override public int getCount() { return items.size(); }
        @Override public Object getItem(int position) { return items.get(position); }
        @Override public boolean hasStableIds() { return true; }
        @Override public long getItemId(int position) {
            Object item = items.get(position);
            if (item == ShelfFolder.SAVED_WEBSITES) return 1L; // Catalog item IDs start at 2; avoid AdapterView's invalid-ID sentinel.
            if(item instanceof NotebookEbookStore.Book)return -2L-Long.parseLong(((NotebookEbookStore.Book)item).id.substring(0,15),16);
            return item instanceof NotebookCatalog.Folder ? 2L * ((NotebookCatalog.Folder) item).id + 1
                : 2L * ((NotebookCatalog.Entry) item).id;
        }
        @Override public int getViewTypeCount() { return 4; }
        @Override public int getItemViewType(int position) {
            if(thumbnails&&items.get(position) instanceof NotebookEbookStore.Book)return 3;
            return !thumbnails ? 0 : items.get(position) instanceof NotebookCatalog.Folder
                || items.get(position) instanceof ShelfFolder ? 1 : 2;
        }
        @Override public View getView(int position, View recycled, ViewGroup parent) {
            int type = getItemViewType(position);
            ShelfCell cell = recycled instanceof ShelfCell && ((ShelfCell) recycled).type == type
                ? (ShelfCell) recycled : new ShelfCell(type);
            cell.bind(items.get(position)); schedulePreviews(); return cell;
        }
    }

    private boolean canAct() { return active && !busy; }

    private void openNotebook(int id) {
        if (!canAct()) return;
        busy = true;
        final int request = generation;
        session.openNotebook(id, (page, error) -> {
            if (!active || request != generation) return;
            busy = false;
            if (error != null) { render(); showProblem(error); return; }
            showEditor();
        });
    }

    private void restoreBackup() {
        if (canAct() && transfer == null && transferPicker == 0)
            chooseTransfer(NotebookFilePicker.open(this, "backup"), PICK_RESTORE);
    }

    private void backup(NotebookCatalog.Entry entry) {
        if (!canAct() || transfer != null || transferPicker != 0) return;
        transfer = new NotebookTransfer(this, entry.id, entry.name);
        transfer.observe(this::transferChanged);
        transfer.prepare();
    }

    private void chooseTransfer(Intent intent, int request) {
        try {
            transferPicker = request;
            startActivityForResult(intent, request);
            overridePendingTransition(0, 0);
        } catch (android.content.ActivityNotFoundException error) {
            transferPicker = 0;
            discardTransfer();
            Toast.makeText(this, "Could not open Files.", Toast.LENGTH_LONG).show();
        }
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != PICK_RESTORE && request != PICK_BACKUP) return;
        transferPicker = 0;
        android.net.Uri uri = result == RESULT_OK && data != null ? data.getData() : null;
        if (request == PICK_RESTORE && uri != null) {
            transfer = new NotebookTransfer(this, 0, "notebook");
            if (active) transfer.observe(this::transferChanged);
            transfer.restore(uri);
        } else if (request == PICK_BACKUP) {
            if (uri == null) discardTransfer();
            else if (transfer != null && transfer.phase == NotebookTransfer.Phase.READY) transfer.save(uri);
            else {
                NotebookTransferProvider.discardReservation(this, uri);
                Toast.makeText(this, "Backup preparation was interrupted. Start it again.", Toast.LENGTH_LONG).show();
            }
        }
    }

    private void transferChanged() {
        if (!active || transfer == null) return;
        NotebookTransfer job = transfer;
        if (job.phase == NotebookTransfer.Phase.DONE || job.phase == NotebookTransfer.Phase.FAILED) {
            discardTransfer();
            Toast.makeText(this, job.message, Toast.LENGTH_LONG).show();
            if (job.notebookId == 0) refresh();
            return;
        }
        if (job.notebookId == 0) status.setText(job.message);
        rebindVisibleCells();
        if (job.phase == NotebookTransfer.Phase.READY && transferPicker == 0)
            chooseTransfer(NotebookFilePicker.save(this, job.filename), PICK_BACKUP);
    }

    private void discardTransfer() {
        if (transfer == null) return;
        transfer.detach(); transfer.cancel(); transfer = null;
        if (active) rebindVisibleCells();
    }

    private void cancelTransfer() {
        boolean restoring = transfer.notebookId == 0;
        discardTransfer();
        if (restoring) render();
        Toast.makeText(this, restoring ? "Restore canceled." : "Backup canceled.", Toast.LENGTH_SHORT).show();
    }

    private void showEditor() {
        busy = true;
        openWorkspace(new Intent(this, NotebookActivity.class));
    }

    private void openAiChat() {
        chooseAiChat(rows, this::canAct);
    }

    protected final void chooseAiChat(View anchor, BooleanSupplier available) {
        if (!available.getAsBoolean()) return;
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("AI chat")
            .setItems(new String[]{"New chat", "Open chat history"}, (choice, which) -> {
                if (!available.getAsBoolean()) return;
                if (which == 1) { showShelfChatHistory(anchor, available); return; }
                if (active) busy = true;
                openWorkspace(new Intent(this, NotebookAiActivity.class).putExtra("aiLaunch", "new"));
            }).setNegativeButton("Cancel", null).create();
        showStaticDialog(dialog);
    }

    private void showShelfChatHistory(View anchor, BooleanSupplier available) {
        if (!available.getAsBoolean() || shelfHistory != null) return;
        shelfHistory = new NotebookAiHistoryDialog(this, anchor, NotebookAiSettings.publicConfigs(this), new NotebookAiHistoryDialog.Listener() {
            public void open(NotebookAiConfig config, String id, boolean rebind) {
                if (!available.getAsBoolean()) return;
                if (active) busy = true;
                Intent intent = new Intent(NotebookLibraryActivity.this, NotebookAiActivity.class)
                    .putExtra("aiLaunch", "selected").putExtra("aiSession", id).putExtra("aiRebind", rebind)
                    .putExtra("aiProvider", config.provider.name()).putExtra("aiProviderId", config.providerId)
                    .putExtra("aiBaseUrl", config.baseUrl).putExtra("aiModel", config.model);
                openWorkspace(intent);
            }
            public void deleted(String id) { }
            public void closed() { shelfHistory = null; }
        });
        shelfHistory.show();
    }

    private void openBrowser() {
        if (!canAct()) return;
        openWorkspace(new Intent(this, NotebookBrowserActivity.class));
    }

    protected final void openWorkspace(Intent intent) {
        // Home stays at the root of its own task while users work in Scriflow.
        if (isDesktop()) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        startActivity(intent);
        overridePendingTransition(0, 0);
    }

    private void createNotebook() {
        if (!canAct()) return;
        if (session.availableNotebookId() == 0) {
            message("Notebook limit", "This library supports up to " + NotebookCatalog.MAX_NOTEBOOKS + " notebooks.");
            return;
        }
        createDialog();
    }

    private void createNotebook(String name, NotebookPaperSize size) {
        if (!canAct()) return;
        if (session.availableNotebookId() == 0) {
            message("Notebook limit", "This library supports up to " + NotebookCatalog.MAX_NOTEBOOKS + " notebooks.");
            return;
        }
        busy = true;
        final int request = generation;
        session.createNotebook(name, size, inTrash ? 0 : currentFolder, (page, error) -> {
            if (!active || request != generation) return;
            busy = false;
            if (error != null) { render(); showProblem(error); return; }
            showEditor();
        });
    }

    private void createDialog() {
        createDialog(null);
    }

    private void createDialog(Bundle restored) {
        busy = true;
        final int request = generation;
        final boolean[] submitted = {false};
        LinearLayout content = new LinearLayout(this); content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(24), dp(8), dp(24), dp(8));
        EditText name = textField("Notebook name", restored == null ? "" : restored.getString("name", ""));
        content.addView(name, new LinearLayout.LayoutParams(-1, dp(38)));
        content.addView(label("Page size", 13));
        Spinner sizes = new Spinner(this); sizes.setBackgroundColor(Color.WHITE);
        String[] labels = new String[NotebookPaperSize.PRESETS.size() + 1];
        for (int i = 0; i < NotebookPaperSize.PRESETS.size(); i++) {
            NotebookPaperSize size = NotebookPaperSize.PRESETS.get(i);
            labels[i] = size.name + " · " + dimension(size.widthMm) + " × " + dimension(size.heightMm) + " mm";
        }
        labels[labels.length - 1] = "Custom size";
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, labels);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item); sizes.setAdapter(adapter);
        sizes.setContentDescription("Page size");
        content.addView(sizes, new LinearLayout.LayoutParams(-1, dp(38)));
        LinearLayout dimensions = new LinearLayout(this);
        LinearLayout widthColumn = new LinearLayout(this); widthColumn.setOrientation(LinearLayout.VERTICAL);
        LinearLayout heightColumn = new LinearLayout(this); heightColumn.setOrientation(LinearLayout.VERTICAL);
        widthColumn.addView(label("Width (mm)", 13)); heightColumn.addView(label("Height (mm)", 13));
        EditText width = textField("Width in millimetres", restored == null ? "148" : restored.getString("width", "148"));
        EditText height = textField("Height in millimetres", restored == null ? "210" : restored.getString("height", "210"));
        width.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        height.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        widthColumn.addView(width, new LinearLayout.LayoutParams(-1, dp(38)));
        heightColumn.addView(height, new LinearLayout.LayoutParams(-1, dp(38)));
        dimensions.addView(widthColumn, new LinearLayout.LayoutParams(0, -2, 1));
        dimensions.addView(heightColumn, new LinearLayout.LayoutParams(0, -2, 1));
        content.addView(dimensions);
        TextView hint = label("Custom sizes: 20–1000 mm per side. Paper size also sets the PDF page size.", 14);
        hint.setPadding(0, dp(8), 0, 0); content.addView(hint);
        sizes.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                boolean custom = position == NotebookPaperSize.PRESETS.size();
                if (!custom) {
                    NotebookPaperSize size = NotebookPaperSize.PRESETS.get(position);
                    width.setText(dimension(size.widthMm)); height.setText(dimension(size.heightMm));
                }
                width.setEnabled(custom); height.setEnabled(custom);
            }
            @Override public void onNothingSelected(AdapterView<?> parent) { }
        });
        if (restored != null) sizes.setSelection(Math.max(0, Math.min(labels.length - 1, restored.getInt("size", 0))));
        draftKind = "create"; draftName = name; draftSizes = sizes; draftWidth = width; draftHeight = height;
        ScrollView scroll = new ScrollView(this); scroll.setBackgroundColor(Color.WHITE); scroll.addView(content);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("New notebook").setView(scroll)
            .setNegativeButton("Cancel", null).setPositiveButton("Create", null).create();
        dialog.setOnDismissListener(ignored -> {
            if (!submitted[0] && active && request == generation) busy = false;
            if (active) { dialogDraft = null; clearDraftFields(); }
        });
        showStaticDialog(dialog);
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            final String normalized;
            try {
                String value = name.getText().toString();
                normalized = NotebookDefaultName.blank(value) ? NotebookDefaultName.now() : NotebookCatalog.normalizedName(value);
            }
            catch (IllegalArgumentException error) { name.setError(error.getMessage()); return; }
            NotebookPaperSize paper;
            if (sizes.getSelectedItemPosition() < NotebookPaperSize.PRESETS.size()) {
                paper = NotebookPaperSize.PRESETS.get(sizes.getSelectedItemPosition());
            } else {
                final double w, h;
                try { w = Double.parseDouble(width.getText().toString().replace(',', '.')); }
                catch (NumberFormatException error) { width.setError("Enter a width from 20 to 1000 mm."); return; }
                try { h = Double.parseDouble(height.getText().toString().replace(',', '.')); }
                catch (NumberFormatException error) { height.setError("Enter a height from 20 to 1000 mm."); return; }
                try { paper = NotebookPaperSize.custom(w, h); }
                catch (IllegalArgumentException error) {
                    EditText invalid = !Double.isNaN(w) && !Double.isInfinite(w)
                        && w >= NotebookPaperSize.MIN_MM && w <= NotebookPaperSize.MAX_MM ? height : width;
                    invalid.setError(error.getMessage()); return;
                }
            }
            submitted[0] = true; dialogDraft = null; dialog.dismiss();
            if (active && request == generation) { busy = false; createNotebook(normalized, paper); }
        });
    }

    private EditText textField(String hint, String value) {
        EditText field = new EditText(this);
        field.setTextColor(Color.BLACK); field.setBackgroundColor(Color.WHITE);
        field.setSingleLine(true); field.setTextSize(14);
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        field.setHint(hint); field.setContentDescription(hint); field.setText(value);
        return field;
    }

    private static String dimension(double value) {
        return java.math.BigDecimal.valueOf(value).stripTrailingZeros().toPlainString();
    }

    private void renameNotebook(NotebookCatalog.Entry entry) {
        renameNotebook(entry, entry.name);
    }

    private void renameNotebook(NotebookCatalog.Entry entry, String existing) {
        if (!canAct()) return;
        nameDialog("Rename notebook", existing, entry.id, name -> {
            busy = true;
            final int request = generation;
            session.renameNotebook(entry.id, name, (page, error) -> {
                if (!active || request != generation) return;
                busy = false; render();
                if (error != null) showProblem(error);
            });
        });
    }

    private interface NameAction { void run(String name); }
    private void nameDialog(String title, String existing, int notebookId, NameAction action) {
        busy = true;
        final int request = generation;
        final boolean[] submitted = {false};
        EditText field = new EditText(this);
        field.setTextColor(Color.BLACK); field.setBackgroundColor(Color.WHITE);
        field.setSingleLine(true); field.setTextSize(14);
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        field.setHint(title.toLowerCase(java.util.Locale.ROOT).contains("folder") ? "Folder name" : "Notebook name"); field.setText(existing); field.selectAll();
        draftKind = title.toLowerCase(java.util.Locale.ROOT).contains("folder") ? notebookId == 0 ? "folderCreate" : "folderRename" : "rename"; draftNotebookId = notebookId; draftName = field;
        LinearLayout content = new LinearLayout(this);
        content.setPadding(dp(24), dp(12), dp(24), 0);
        content.addView(field, new LinearLayout.LayoutParams(-1, dp(38)));
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle(title).setView(content)
            .setNegativeButton("Cancel", null).setPositiveButton("Save", null).create();
        dialog.setOnDismissListener(ignored -> {
            if (!submitted[0] && active && request == generation) busy = false;
            if (active) { dialogDraft = null; clearDraftFields(); }
        });
        showStaticDialog(dialog);
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            final String name;
            try { name = NotebookCatalog.normalizedName(field.getText().toString()); }
            catch (IllegalArgumentException error) { field.setError(error.getMessage()); return; }
            if (title.toLowerCase(java.util.Locale.ROOT).contains("folder")) {
                int parent = currentFolder;
                if (notebookId != 0) { NotebookCatalog.Folder existingFolder = NotebookFolders.find(session.folders(), notebookId);
                    if (existingFolder != null) parent = existingFolder.parentId; }
                for (NotebookCatalog.Folder folder : session.folders()) if (folder.id != notebookId && folder.parentId == parent && folder.name.equalsIgnoreCase(name)) {
                    field.setError("A folder with this name already exists"); return;
                }
            }
            submitted[0] = true; dialogDraft = null;
            dialog.dismiss();
            if (active && request == generation) { busy = false; action.run(name); }
        });
    }

    private void captureDialogDraft() {
        if (draftKind == null || draftName == null) return;
        Bundle state = new Bundle(); state.putString("kind", draftKind);
        state.putString("name", draftName.getText().toString()); state.putInt("notebookId", draftNotebookId);
        if (draftSizes != null) {
            state.putInt("size", draftSizes.getSelectedItemPosition());
            state.putString("width", draftWidth.getText().toString());
            state.putString("height", draftHeight.getText().toString());
        }
        dialogDraft = state;
    }

    private void restoreDialogDraft() {
        if (dialogDraft == null || !canAct()) return;
        Bundle restored = dialogDraft; dialogDraft = null;
        if ("create".equals(restored.getString("kind"))) createDialog(restored);
        else if ("folderCreate".equals(restored.getString("kind"))) {
            nameDialog("New folder", restored.getString("name", ""), 0, name -> change(callback -> session.createFolder(name, currentFolder, callback)));
        } else if ("folderRename".equals(restored.getString("kind"))) {
            int id = restored.getInt("notebookId");
            if (hasFolder(id)) nameDialog("Rename folder", restored.getString("name", ""), id,
                name -> change(callback -> session.renameFolder(id, name, callback)));
        } else if ("rename".equals(restored.getString("kind"))) {
            for (NotebookCatalog.Entry entry : session.entries()) if (entry.id == restored.getInt("notebookId")) {
                renameNotebook(entry, restored.getString("name", entry.name)); break;
            }
        }
    }

    private void clearDraftFields() {
        draftKind = null; draftName = draftWidth = draftHeight = null; draftSizes = null; draftNotebookId = 0;
    }

    private void showProblem(Exception error) {
        status.setText("Couldn’t complete the last action · tap to retry");
        status.setOnClickListener(v -> {
            if (!canAct()) return;
            busy = true;
            final int request = generation;
            session.retry((page, failure) -> {
                if (!active || request != generation) return;
                busy = false;if(failure==null)refresh();else render();
                if (failure != null) {
                    showProblem(failure);
                    message("Couldn’t complete the action", failure.getMessage());
                }
            });
        });
        message("Couldn’t complete the action", error.getMessage());
    }

    private void message(String title, String message) {
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle(title)
            .setMessage(message == null ? "Please retry." : message).setPositiveButton("Done", null).create();
        showStaticDialog(dialog);
    }

    private void showStaticDialog(AlertDialog dialog) {
        shownDialog = dialog;
        NotebookUi.show(dialog);
    }

    private NotebookButton button(String text, Runnable action) {
        NotebookButton button = new NotebookButton(this);
        button.setText(text); button.setTextSize(13);
        button.setOnClickListener(v -> action.run());
        return button;
    }
    private void addShortcut(LinearLayout row, String text, NotebookIconDrawable.Icon icon, Runnable action) {
        NotebookIconButton control=new NotebookIconButton(this,icon,text);control.setTooltipText(text);control.setOnClickListener(v->action.run());
        LinearLayout.LayoutParams item = new LinearLayout.LayoutParams(dp(34), dp(34));
        if (row.getChildCount() > 0) item.leftMargin = dp(2);
        row.addView(control, item);
    }
    private TextView label(String text, int size) {
        TextView view = new TextView(this);
        view.setText(text); view.setTextColor(Color.BLACK); view.setTextSize(size);
        view.setGravity(Gravity.CENTER_VERTICAL); return view;
    }
    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }
    @Override public void onBackPressed() {
        if (transfer != null && transfer.canCancel()) { cancelTransfer(); return; }
        if (selection.active()) { cancelSelection(); return; }
        if (inTrash) { navigate(0, false); return; }
        if (currentFolder != 0) {
            NotebookCatalog.Folder folder = NotebookFolders.find(session.folders(), currentFolder);
            navigate(folder == null ? 0 : folder.parentId, false); return;
        }
        leaveBookshelf();
    }

    protected void leaveBookshelf() {
        super.onBackPressed(); overridePendingTransition(0, 0);
    }
}
