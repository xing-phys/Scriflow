package org.eink.inkprobe.notebook;

import android.app.AlertDialog;
import android.text.InputFilter;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.view.View;
import android.widget.TextView;
import java.util.function.Consumer;
import static org.eink.inkprobe.notebook.NotebookAlphaXiv.*;
import static org.eink.inkprobe.notebook.NotebookBrowserUi.*;
import static org.eink.inkprobe.notebook.NotebookIconDrawable.Icon;

/** Cloud actions only. Local paper storage is never touched by these operations. */
final class NotebookAlphaXivLibrary {
    private final NotebookAlphaXivActivity host;
    private NotebookAlphaXivMenu menu;

    NotebookAlphaXivLibrary(NotebookAlphaXivActivity host) { this.host = host; }

    interface Tools { void add(Icon icon, String label, Runnable action); }

    void buttons(Tools tools, Folder folder, Page page) {
        if (folder == null) {
            tools.add(Icon.NEW_FOLDER, "New folder", () -> name(null, false));
        } else if (folder.editable()) {
            tools.add(Icon.NEW_FOLDER, "New subfolder", () -> name(folder, false));
            if ("custom".equalsIgnoreCase(folder.type)) {
                tools.add(Icon.PEN, "Rename folder", () -> name(folder, true));
                tools.add(Icon.DELETE, "Delete folder", () -> host.confirm("Delete folder on alphaXiv?",
                    "“" + page.path(folder) + "”, its subfolders and their memberships will be deleted from your account. Papers and downloads will stay intact.",
                    "Delete folder", () -> host.write((api, key) -> api.deleteFolder(key, folder), host::libraryChanged)));
            }
        }
    }

    private void name(Folder folder, boolean rename) {
        if (host.locked()) return;
        LinearLayout form = column(host);
        int gap = dp(host, 18);
        form.setPadding(gap, gap, gap, gap);
        EditText field = input(host, "Folder name", rename ? folder.name : "");
        field.setFilters(new InputFilter[]{new InputFilter.LengthFilter(100)});
        field(field);
        form.addView(field);
        String title = rename ? "Rename on alphaXiv" : folder == null ? "New folder on alphaXiv" : "New subfolder in " + folder.name;
        AlertDialog dialog = new AlertDialog.Builder(host).setTitle(title).setView(form)
            .setNegativeButton("Cancel", null).setPositiveButton(rename ? "Rename" : "Create", null).create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String name = field.getText().toString().trim();
            if (name.isEmpty()) { field.setError("Enter a folder name"); return; }
            NotebookFloatingKeyboard.hide(field);
            dialog.dismiss();
            host.write((api, key) -> {
                if (rename) api.renameFolder(key, folder, name);
                else api.createFolder(key, name, folder);
            }, host::libraryChanged);
        }));
        NotebookUi.show(dialog);
    }

    void dismiss() {
        if (menu != null) menu.dismiss();
        menu = null;
    }

    void bookmark(LinearLayout row, Paper paper) {
        View button = host.ui.round(Icon.RIBBON, "Manage folders", null);
        bindBookmark(button, paper, page -> {});
        row.addView(button);
    }

    private void bindBookmark(View button, Paper paper, Consumer<Page> update) {
        button.setOnClickListener(anchor -> {
            if (host.locked()) return;
            if (!host.connected()) { host.connection(); return; }
            dismiss();
            NotebookAlphaXivMenu chooser = menu = new NotebookAlphaXivMenu(host.ui, anchor, 264);
            chooser.heading("Loading folders…");
            chooser.show();
            host.loadFolders(page -> {
                update.accept(page);
                if (chooser.visible()) folders(chooser, paper, page, update);
            }, message -> {
                chooser.dismiss();
                host.status(message);
            });
        });
    }

    private void folders(NotebookAlphaXivMenu chooser, Paper paper, Page page, Consumer<Page> update) {
        chooser.clear();
        boolean partial = false;
        for (Folder folder : page.folders) if (folder.editable()) {
            Paper saved = folder.membership(paper);
            String name = page.path(folder);
            if (saved == null && folder.truncated) {
                partial = true;
                name += "  ?";
            }
            TextView row = chooser.item(NotebookAlphaXivShelf.icon(folder), name, saved != null);
            row.setContentDescription((saved == null ? "Add to " : "Remove from ") + name);
            row.setOnClickListener(v -> {
                if (host.locked()) return;
                row.setText(saved == null ? "Adding…" : "Removing…");
                host.write((api, key) -> {
                    if (saved == null) api.membership(key, paper, null, folder);
                    else api.membership(key, saved, folder, null);
                }, () -> {
                    folder.setMember(paper, saved == null);
                    update.accept(page);
                    if (chooser.visible()) folders(chooser, paper, page, update);
                }, message -> {
                    chooser.dismiss();
                    host.status(message);
                });
            });
        }
        chooser.option(Icon.NEW_FOLDER, "New folder", false, () -> name(null, false));
        if (partial) {
            chooser.heading("?  Partial folder. Older entries may be missing.");
            chooser.option(Icon.OPEN_FILE, "Full library", false, () -> host.browse(SITE + "/bookmarks"));
        }
        chooser.show();
    }

    void paperActions(LinearLayout row, Paper paper, Folder folder, Page library) {
        NotebookButton bookmark = new NotebookButton(host);
        row.addView(bookmark, new LinearLayout.LayoutParams(-2, host.ui.dp(48)));
        View move = folder != null && folder.editable() ? moveButton(paper, folder, library) : null;
        if (move != null) row.addView(move);
        Consumer<Page> update = page -> {
            host.ui.bookmarkState(bookmark, page == null ? "" : page.bookmarkLabel(paper));
            if (move != null) move.setVisibility(folder.membership(paper) == null ? View.GONE : View.VISIBLE);
        };
        update.accept(library);
        bindBookmark(bookmark, paper, update);
        // Explore and Recent can open a paper before the first visit to My library.
        if (library == null && host.connected()) host.loadFolders(update, ignored -> {
            bookmark.setTooltipText("Couldn’t load folders. Tap to retry.");
        });
    }

    private View moveButton(Paper paper, Folder folder, Page library) {
        View button = host.ui.round(Icon.MOVE_PAGE, "Move to folder", null);
        button.setOnClickListener(anchor -> {
            if (host.locked()) return;
            if (folder.membership(paper) == null) { host.status("This paper is no longer in this folder."); return; }
            dismiss();
            NotebookAlphaXivMenu chooser = menu = new NotebookAlphaXivMenu(host.ui, anchor, 264);
            chooser.heading("Move from " + library.path(folder));
            for (Folder to : library.folders) if (to.editable() && to != folder) {
                chooser.option(NotebookAlphaXivShelf.icon(to), library.path(to), to.membership(paper) != null, () ->
                    host.confirm("Move on alphaXiv?", "Move “" + paper.label() + "” from “" + library.path(folder)
                        + "” to “" + library.path(to) + "”?", "Move", () ->
                        host.write((api, key) -> api.membership(key, paper, folder, to), host::libraryChanged)));
            }
            chooser.option(Icon.NEW_FOLDER, "New folder", false, () -> name(null, false));
            chooser.show();
        });
        return button;
    }
}
