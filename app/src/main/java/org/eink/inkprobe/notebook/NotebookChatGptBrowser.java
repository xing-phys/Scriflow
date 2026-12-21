package org.eink.inkprobe.notebook;

import android.app.Activity;
import android.content.*;
import android.net.Uri;
import android.os.Bundle;
import android.widget.Toast;
import java.io.IOException;

/** Use an external browser, never the notebook WebView or the app's embedded browser. */
final class NotebookChatGptBrowser {
    private NotebookChatGptBrowser() { }
    static void open(Activity activity, String url) throws IOException {
        Intent intent = new Intent(Intent.ACTION_VIEW,Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE);
        // Request a Custom Tab on supporting browsers. Other browsers handle a normal VIEW.
        Bundle options = new Bundle();
        options.putBinder("android.support.customtabs.extra.SESSION",null);
        intent.putExtras(options);
        try { activity.startActivity(intent); }
        catch (ActivityNotFoundException | SecurityException failure) {
            throw new IOException("Install or enable a system browser to open ChatGPT.");
        }
    }

    static void usage(Activity activity) {
        try { open(activity, "https://chatgpt.com/settings/usage"); }
        catch (IOException e) { Toast.makeText(activity,e.getMessage(),Toast.LENGTH_LONG).show(); }
    }
}
