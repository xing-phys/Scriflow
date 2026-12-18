package org.eink.inkprobe.notebook;

import android.app.AlertDialog;
import android.text.InputFilter;
import android.widget.EditText;
import android.widget.LinearLayout;
import java.util.ArrayList;
import java.util.List;
import static org.eink.inkprobe.notebook.NotebookAlphaXiv.*;
import static org.eink.inkprobe.notebook.NotebookBrowserUi.*;

/** Cloud actions only. Local paper storage is never touched by these operations. */
final class NotebookAlphaXivLibrary {
    private final NotebookAlphaXivActivity host;

    NotebookAlphaXivLibrary(NotebookAlphaXivActivity host) { this.host = host; }

    private static boolean editable(Folder folder) {
        if (folder == null || folder.id.isEmpty()) return false;
        String type = folder.type.replace('_', '-');
        return !type.equalsIgnoreCase("publications") && !type.equalsIgnoreCase("private-papers");
    }

    void buttons(LinearLayout row, Folder folder, Page page) {
        if (folder == null) {
            row.addView(button(host, "New folder", () -> name(null, false)), beside(host, -2, 42));
        } else if (editable(folder)) {
            row.addView(button(host, "Subfolder", () -> name(folder, false)), beside(host, -2, 42));
            if ("custom".equalsIgnoreCase(folder.type)) {
                row.addView(button(host, "Rename", () -> name(folder, true)), beside(host, -2, 42));
                row.addView(button(host, "Delete", () -> host.confirm("Delete folder on alphaXiv?",
                    "“" + page.path(folder) + "”, its subfolders and their memberships will be deleted from your account. Papers and downloads will stay intact.",
                    "Delete folder", () -> host.write((api, key) -> api.deleteFolder(key, folder), host::libraryChanged))), beside(host, -2, 42));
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

    void paperActions(LinearLayout row, Paper paper, Folder folder, Page library) {
        row.addView(button(host, "Save to folder", () -> {
            if (library != null) choose(paper, null, library);
            else host.query("Loading folders…", (api, key) -> api.load(key, Tab.LIBRARY),
                page -> choose(paper, null, page));
        }), host.cell(true));
        if (editable(folder)) {
            row.addView(button(host, "Move", () -> choose(paper, folder, library)), host.cell(true));
            row.addView(button(host, "Remove", () -> change(paper, folder, null, library)), host.cell(true));
        }
    }

    private void choose(Paper paper, Folder from, Page library) {
        if (host.locked()) return;
        List<Folder> choices = new ArrayList<>();
        List<String> names = new ArrayList<>();
        for (Folder folder : library.folders) if (editable(folder) && folder != from) {
            choices.add(folder);
            names.add(library.path(folder));
        }
        if (choices.isEmpty()) { host.status("Create a destination folder in My library first."); return; }
        host.status("");
        NotebookUi.show(new AlertDialog.Builder(host).setTitle(from == null ? "Save to folder" : "Move to folder")
            .setItems(names.toArray(new String[0]), (dialog, at) -> change(paper, from, choices.get(at), library))
            .setNegativeButton("Cancel", null).create());
    }

    private void change(Paper paper, Folder from, Folder to, Page library) {
        String action = from == null ? "Save" : to == null ? "Remove" : "Move";
        String message = action + " “" + paper.label() + "”"
            + (from == null ? "" : " from “" + library.path(from) + "”")
            + (to == null ? "" : " to “" + library.path(to) + "”")
            + "? This changes your alphaXiv library. Local PDFs and annotations stay on this device.";
        host.confirm(action + " on alphaXiv?", message, action, () ->
            host.write((api, key) -> api.membership(key, paper, from, to), host::libraryChanged));
    }
}
