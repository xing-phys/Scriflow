package org.eink.inkprobe.notebook;

import android.app.Activity;
import android.os.Bundle;

/** Gives Android a launch source for moving or redrawing an existing floating task. */
public final class NotebookDesktopFloatingLaunchActivity extends Activity {
    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        NotebookDesktopFloatingService service = NotebookDesktopFloatingService.connected();
        if (service != null) service.launchFromWindowHost(this);
        finish();
        overridePendingTransition(0, 0);
    }
}
