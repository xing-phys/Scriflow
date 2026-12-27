package org.eink.inkprobe.notebook;

import android.app.Activity;
import android.app.AlertDialog;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** Compile a reply locally and preview the actual page snapshots before allowing a write. */
final class NotebookAiNoteDialog {
    private final Activity activity;
    private final FrameLayout root;
    private final NotebookSession session;
    private final NotebookPage page;
    private final int number;
    private final Consumer<NotebookAiNoteLayout> complete;
    private final AlertDialog dialog;
    private final TextView status;
    private final NotebookPageThumbnail thumbnail;
    private final NotebookIconButton previous, next;
    private final List<NotebookMarkdown> blocks = new ArrayList<>();
    private List<String> sections;
    private NotebookMarkdownRenderer renderer;
    private NotebookSession.PreviewRequest preview;
    private NotebookAiNoteLayout layout;
    private boolean closed, accepted, warning;
    private int index;
    private long bytes;

    NotebookAiNoteDialog(Activity activity, FrameLayout root, NotebookSession session, NotebookPage page,
                         int number, Consumer<NotebookAiNoteLayout> complete) {
        this.activity = activity;
        this.root = root;
        this.session = session;
        this.page = page;
        this.number = number;
        this.complete = complete;
        NotebookDesktopUi ui = new NotebookDesktopUi(activity);
        LinearLayout body = ui.column();
        body.setPadding(ui.dp(20), ui.dp(8), ui.dp(20), 0);
        body.addView(ui.text(session.notebookName(), 16));
        status = ui.text("", 14);
        status.setPadding(0, ui.dp(8), 0, ui.dp(12));
        body.addView(status);
        LinearLayout row = ui.row();
        previous = new NotebookIconButton(activity, NotebookIconDrawable.Icon.PREVIOUS, "Previous preview page");
        previous.setOnClickListener(v -> showPage(index - 1));
        next = new NotebookIconButton(activity, NotebookIconDrawable.Icon.NEXT, "Next preview page");
        next.setOnClickListener(v -> showPage(index + 1));
        thumbnail = new NotebookPageThumbnail(activity);
        row.addView(previous, new LinearLayout.LayoutParams(ui.dp(44), ui.dp(44)));
        row.addView(thumbnail, new LinearLayout.LayoutParams(0, -1, 1));
        row.addView(next, new LinearLayout.LayoutParams(ui.dp(44), ui.dp(44)));
        int height = Math.min(420, activity.getResources().getConfiguration().screenHeightDp / 2);
        body.addView(row, new LinearLayout.LayoutParams(-1, ui.dp(height)));
        previous.setVisibility(View.INVISIBLE);
        next.setVisibility(View.INVISIBLE);
        thumbnail.showLoading(number, false);
        dialog = new AlertDialog.Builder(activity).setTitle("Add Markdown to note")
            .setView(body).setNegativeButton("Cancel", null)
            .setPositiveButton("Add to note", (d, which) -> accepted = layout != null).create();
        dialog.setOnDismissListener(d -> {
            if (closed) return;
            close();
            complete.accept(accepted ? layout : null);
        });
    }

    void show(String reply) {
        NotebookUi.show(dialog);
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setVisibility(View.INVISIBLE);
        try {
            sections = NotebookAiNoteLayout.split(reply);
            compile();
        } catch (IllegalArgumentException error) {
            fail(error.getMessage());
        }
    }

    private void compile() {
        if (closed) return;
        if (blocks.size() == sections.size()) {
            try {
                layout = NotebookAiNoteLayout.arrange(page, blocks);
                if (layout.insert && layout.pages.size() > NotebookIndex.MAX_PAGES - session.pageCount()) {
                    fail("There is not enough room in this notebook for the new pages.");
                    return;
                }
                showPage(0);
            } catch (IllegalArgumentException error) {
                fail(error.getMessage());
            }
            return;
        }
        status.setText("Rendering box " + (blocks.size() + 1) + " of " + sections.size() + "…");
        try {
            renderer = new NotebookMarkdownRenderer(activity, root, sections.get(blocks.size()), false,
                NotebookAiNoteLayout.layoutWidth(page), (block, error) -> {
                    if (closed) return;
                    warning |= !renderer.warning().isEmpty();
                    renderer = null;
                    if (error != null) { fail(error.getMessage()); return; }
                    bytes += block.byteCount();
                    if (bytes > NotebookFigure.MAX_PAGE_BYTES) {
                        fail("This reply needs too much memory. Ask for a shorter derivation.");
                        return;
                    }
                    blocks.add(block);
                    compile();
                });
        } catch (RuntimeException failure) {
            fail("Could not start the Markdown renderer.");
        }
    }

    private void showPage(int position) {
        if (closed || position < 0 || position >= layout.pages.size()) return;
        if (preview != null) preview.cancel();
        index = position;
        previous.setVisibility(index > 0 ? View.VISIBLE : View.INVISIBLE);
        next.setVisibility(index + 1 < layout.pages.size() ? View.VISIBLE : View.INVISIBLE);
        int destination = number + (layout.insert ? 1 : 0) + index;
        String placement = layout.insert ? layout.pages.size() == 1 ? "a new page after page " + number
            : layout.pages.size() + " new pages after page " + number : "page " + number;
        status.setText(layout.boxes + (layout.boxes == 1 ? " editable box on " : " editable boxes on ") + placement
            + (warning ? "\nCheck the preview for formula or diagram errors." : ""));
        thumbnail.showLoading(destination, false);
        preview = session.previewAiNote(layout.pages.get(index), (bitmap, error) -> {
            if (error != null) {
                thumbnail.showError(destination, false);
                status.setText("Could not preview this layout. Try again.");
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).setVisibility(View.INVISIBLE);
                return;
            }
            thumbnail.bind(destination, bitmap, false);
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setVisibility(View.VISIBLE);
        });
    }

    private void fail(String message) {
        status.setText(message);
        thumbnail.setVisibility(View.GONE);
    }

    void close() {
        closed = true;
        if (renderer != null) renderer.close();
        if (preview != null) preview.cancel();
        thumbnail.clear();
        dialog.dismiss();
    }
}
