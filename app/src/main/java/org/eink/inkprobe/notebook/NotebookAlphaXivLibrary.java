package org.eink.inkprobe.notebook;

import android.app.AlertDialog;
import android.text.InputFilter;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.view.View;
import android.widget.TextView;
import static org.eink.inkprobe.notebook.NotebookAlphaXiv.*;
import static org.eink.inkprobe.notebook.NotebookBrowserUi.*;
import static org.eink.inkprobe.notebook.NotebookIconDrawable.Icon;

/** Cloud actions only. Local paper storage is never touched by these operations. */
final class NotebookAlphaXivLibrary {
    private final NotebookAlphaXivActivity host;
    private NotebookAlphaXivMenu menu;

    NotebookAlphaXivLibrary(NotebookAlphaXivActivity host) { this.host = host; }

    private static boolean editable(Folder folder) {
        if (folder == null || folder.id.isEmpty()) return false;
        String type = folder.type.replace('_', '-');
        return !type.equalsIgnoreCase("publications") && !type.equalsIgnoreCase("private-papers");
    }

    interface Tools { void add(Icon icon, String label, Runnable action); }

    void buttons(Tools tools, Folder folder, Page page) {
        if (folder == null) {
            tools.add(Icon.NEW_FOLDER, "New folder", () -> name(null, false));
        } else if (editable(folder)) {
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
        button.setOnClickListener(anchor -> {
            if (host.locked()) return;
            if (!host.connected()) { host.connection(); return; }
            dismiss();
            NotebookAlphaXivMenu chooser = menu = new NotebookAlphaXivMenu(host.ui, anchor, 264);
            chooser.heading("Loading folders…");
            chooser.show();
            host.loadFolders(page -> {
                if (chooser.visible()) folders(chooser, paper, page);
            }, message -> {
                chooser.dismiss();
                host.status(message);
            });
        });
        row.addView(button);
    }

    private void folders(NotebookAlphaXivMenu chooser, Paper paper, Page page) {
        chooser.clear();
        boolean partial = false;
        for (Folder folder : page.folders) if (editable(folder)) {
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
                    if (chooser.visible()) folders(chooser, paper, page);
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
        bookmark(row, paper);
        if (!editable(folder)) return;
        View button = host.ui.round(Icon.MOVE_PAGE, "Move to folder", null);
        button.setOnClickListener(anchor -> {
            if (host.locked()) return;
            if (folder.membership(paper) == null) { host.status("This paper is no longer in this folder."); return; }
            dismiss();
            NotebookAlphaXivMenu chooser = menu = new NotebookAlphaXivMenu(host.ui, anchor, 264);
            chooser.heading("Move from " + library.path(folder));
            for (Folder to : library.folders) if (editable(to) && to != folder) {
                chooser.option(NotebookAlphaXivShelf.icon(to), library.path(to), to.membership(paper) != null, () ->
                    host.confirm("Move on alphaXiv?", "Move “" + paper.label() + "” from “" + library.path(folder)
                        + "” to “" + library.path(to) + "”?", "Move", () ->
                        host.write((api, key) -> api.membership(key, paper, folder, to), host::libraryChanged)));
            }
            chooser.option(Icon.NEW_FOLDER, "New folder", false, () -> name(null, false));
            chooser.show();
        });
        row.addView(button);
    }
}
