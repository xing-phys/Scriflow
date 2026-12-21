package org.eink.inkprobe.notebook;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.view.View;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** Explicit shortcuts and launch destinations shared with the chat start page. */
final class NotebookAiLaunchMenu {
    private final Activity host;
    private AlertDialog chooser;
    private NotebookAiHistoryDialog history;

    NotebookAiLaunchMenu(Activity host) { this.host = host; }

    static Intent newChat(Activity host) {
        return new Intent(host, NotebookAiActivity.class).putExtra("aiLaunch", "new");
    }

    static Intent selected(Activity host, NotebookAiConfig config, String id, boolean rebind) {
        return new Intent(host, NotebookAiActivity.class)
            .putExtra("aiLaunch", "selected").putExtra("aiSession", id).putExtra("aiRebind", rebind)
            .putExtra("aiProvider", config.provider.name()).putExtra("aiProviderId", config.providerId)
            .putExtra("aiBaseUrl", config.baseUrl).putExtra("aiModel", config.model);
    }

    void show(View anchor, BooleanSupplier available, Consumer<Intent> open) {
        if (!available.getAsBoolean() || chooser != null || history != null) return;
        chooser = new AlertDialog.Builder(host).setTitle("AI chat")
            .setItems(new String[]{"New chat", "Open chat history"}, (dialog, which) -> {
                if (!available.getAsBoolean()) return;
                if (which == 0) open.accept(newChat(host));
                else showHistory(anchor, available, open);
            }).setNegativeButton(android.R.string.cancel, null).create();
        chooser.setOnDismissListener(dialog -> { if (chooser == dialog) chooser = null; });
        NotebookUi.show(chooser);
    }

    private void showHistory(View anchor, BooleanSupplier available, Consumer<Intent> open) {
        history = new NotebookAiHistoryDialog(host, anchor, NotebookAiSettings.publicConfigs(host),
            new NotebookAiHistoryDialog.Listener() {
                public void open(NotebookAiConfig config, String id, boolean rebind) {
                    if (!available.getAsBoolean()) return;
                    open.accept(selected(host, config, id, rebind));
                }
                public void deleted(String id) { }
                public void closed() { history = null; }
            });
        history.show();
    }

    void close() {
        if (chooser != null) {
            chooser.dismiss();
            chooser = null;
        }
        if (history != null) history.close();
    }
}
