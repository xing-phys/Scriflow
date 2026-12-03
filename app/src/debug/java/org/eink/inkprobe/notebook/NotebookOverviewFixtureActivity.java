package org.eink.inkprobe.notebook;

import android.app.Activity;
import android.os.Bundle;
import android.widget.TextView;

/** Runs the real page overview on Android where Huawei's native ink surface is unavailable. */
public final class NotebookOverviewFixtureActivity extends Activity {
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        TextView status = new TextView(this);
        status.setText("Preparing overview fixture…");
        setContentView(status);
        NotebookSession session = NotebookSession.get(this);
        session.createNotebook("Page overview fixture", (page, error) -> {
            if (isDestroyed() || isFinishing()) return;
            if (error != null) { status.setText(error.getMessage()); return; }
            addPages(session, status, 3);
        });
    }

    private void addPages(NotebookSession session, TextView status, int remaining) {
        if (remaining == 0) {
            new NotebookPageOverview(this, session, 1).show();
            return;
        }
        session.addPage((page, error) -> {
            if (isDestroyed() || isFinishing()) return;
            if (error != null) status.setText(error.getMessage());
            else addPages(session, status, remaining - 1);
        });
    }
}
