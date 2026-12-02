package org.eink.inkprobe.notebook;

import android.app.Activity;
import android.os.Bundle;

/** Supplies an Android launch source when reflowing a task after display rotation. */
public final class NotebookDesktopFloatingLaunchActivity extends Activity {
    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        NotebookDesktopFloatingService service = NotebookDesktopFloatingService.connected();
        if (service != null) service.launchAfterRotation(this);
        finish();
    }
}
