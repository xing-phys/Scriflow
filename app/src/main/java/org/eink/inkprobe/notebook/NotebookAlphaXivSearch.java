package org.eink.inkprobe.notebook;

import android.app.Activity;
import android.app.AlertDialog;
import android.text.TextUtils;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import java.io.IOException;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.IntConsumer;
import org.eink.inkprobe.R;
import static org.eink.inkprobe.notebook.NotebookAlphaXivResults.*;
import static org.eink.inkprobe.notebook.NotebookBrowserUi.*;

/** The remote index sees only a paper identifier and questions. Page numbers refer to the source PDF. */
final class NotebookAlphaXivSearch {
    static void show(Activity host, NotebookAlphaXivClient client, Callable<NotebookAlphaXiv.Paper> paper,
                     IntConsumer open, Runnable closed) {
        NotebookAlphaXivMath math = new NotebookAlphaXivMath(host);
        LinearLayout body = column(host);
        int gap = dp(host, 16);
        body.setPadding(gap, gap, gap, gap);
        EditText input = input(host, "Describe what you want to find, one question per line", "");
        input.setSingleLine(false);
        input.setMaxLines(4);
        field(input);
        body.addView(input);
        space(body, gap);
        LinearLayout bar = row(host);
        TextView status = label(host, "alphaXiv searches its indexed PDF. Only the paper ID and questions are sent.", 14);
        bar.addView(status, new LinearLayout.LayoutParams(0, -2, 1));
        NotebookAlphaXivUi ui = new NotebookAlphaXivUi(host);
        android.widget.ImageButton search = ui.round(NotebookIconDrawable.Icon.SEARCH, "Search", () -> {});
        bar.addView(search);
        body.addView(bar);
        space(body, gap);
        ListView results = new ListView(host);
        results.setDivider(null);
        body.addView(results, new LinearLayout.LayoutParams(-1, 0, 1));
        AlertDialog dialog = new AlertDialog.Builder(host).setTitle("Search PDF with alphaXiv")
            .setView(body).setNegativeButton("Close", null).create();
        ExecutorService worker = Executors.newSingleThreadExecutor();
        int[] selected = {0};
        View owner = host.getWindow().getDecorView();
        View.OnAttachStateChangeListener lifecycle = new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View view) {}
            @Override public void onViewDetachedFromWindow(View view) { dialog.dismiss(); }
        };
        owner.addOnAttachStateChangeListener(lifecycle);
        dialog.setOnDismissListener(ignored -> {
            owner.removeOnAttachStateChangeListener(lifecycle);
            math.close();
            worker.shutdownNow();
            client.disconnect();
            if (host.isFinishing() || host.isDestroyed()) return;
            if (selected[0] > 0 && open != null) open.accept(selected[0]);
            else closed.run();
        });
        search.setOnClickListener(v -> {
            String question = input.getText().toString().trim();
            if (question.isEmpty()) { input.setError("Enter a question first"); return; }
            ui.hideKeyboard(input);
            search.setEnabled(false);
            results.setAdapter(null);
            status.setText(R.string.alphaxiv_pdf_searching);
            worker.execute(() -> {
                try {
                    Matches matches = client.searchPdf(NotebookAlphaXivActivity.accountKey(host), paper.call(), question);
                    host.runOnUiThread(() -> {
                        if (!dialog.isShowing()) return;
                        search.setEnabled(true);
                        status.setText(matches.pages.isEmpty() ? R.string.alphaxiv_pdf_empty
                            : open == null ? R.string.alphaxiv_pdf_open_text : R.string.alphaxiv_pdf_open_page);
                        if (!matches.notice.isEmpty()) status.setText(TextUtils.concat(matches.notice, "\n", status.getText()));
                        results.setAdapter(new BaseAdapter() {
                            public int getCount() { return matches.pages.size(); }
                            public Object getItem(int at) { return matches.pages.get(at); }
                            public long getItemId(int at) { return at; }
                            public View getView(int at, View old, ViewGroup parent) {
                                Match match = matches.pages.get(at);
                                LinearLayout line = column(host);
                                NotebookUi.buttonFrame(line);
                                line.setPadding(gap, gap, gap, gap);
                                TextView page = label(host, "Page " + match.page + "   ›", 15);
                                page.setTypeface(null, android.graphics.Typeface.BOLD);
                                line.addView(page);
                                TextView preview = label(host, match.text, 14);
                                preview.setMaxLines(5);
                                preview.setEllipsize(TextUtils.TruncateAt.END);
                                math.typeset(preview);
                                line.addView(preview);
                                return line;
                            }
                        });
                        results.setOnItemClickListener((parent, view, at, id) -> {
                            Match match = matches.pages.get(at);
                            if (open == null) NotebookUi.show(new AlertDialog.Builder(host).setTitle("Page " + match.page)
                                .setMessage(match.text).setNegativeButton("Close", null).create());
                            else { selected[0] = match.page; dialog.dismiss(); }
                        });
                    });
                } catch (Exception | OutOfMemoryError failure) {
                    host.runOnUiThread(() -> {
                        if (!dialog.isShowing()) return;
                        search.setEnabled(true);
                        status.setText(failure.getClass() == IOException.class ? failure.getMessage()
                            : "Search failed. Check your connection and alphaXiv key.");
                    });
                }
            });
        });
        NotebookUi.show(dialog);
        android.util.DisplayMetrics size = host.getResources().getDisplayMetrics();
        dialog.getWindow().setLayout(Math.min(dp(host, 680), size.widthPixels - gap * 2), size.heightPixels * 4 / 5);
    }
}
