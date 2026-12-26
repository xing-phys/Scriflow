package org.eink.inkprobe.notebook;

import android.content.Context;
import android.webkit.WebResourceResponse;
import java.io.ByteArrayInputStream;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.SequenceInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Collections;

/** Fixed, same-origin font aliases for the offline WebViews. No filenames enter CSS or JS. */
final class NotebookMarkdownFonts {
    private NotebookMarkdownFonts() { }

    static WebResourceResponse asset(Context context, NotebookEbookFonts.Target target, String path) throws IOException {
        InputStream stream;
        String mime;
        if (path.equals("/markdown/renderer.css")) {
            String css = ":root{"
                + (NotebookEbookFonts.installed(context, target, false) != null ? "--latin-font:CustomLatin;" : "")
                + (NotebookEbookFonts.installed(context, target, true) != null ? "--han-font:CustomHan;" : "")
                + "}";
            stream = new SequenceInputStream(context.getAssets().open("markdown/renderer.css"),
                new ByteArrayInputStream(css.getBytes(StandardCharsets.UTF_8)));
            mime = "text/css";
        } else if (path.equals("/markdown/fonts/CustomLatin") || path.equals("/markdown/fonts/CustomHan")) {
            NotebookEbookFonts.Installed font = NotebookEbookFonts.installed(context, target, path.endsWith("Han"));
            if (font == null) throw new IOException("Font unavailable");
            stream = new FileInputStream(font.file);
            mime = "application/octet-stream";
        } else return null;
        WebResourceResponse response = new WebResourceResponse(mime, mime.equals("text/css") ? "UTF-8" : null, stream);
        response.setResponseHeaders(Collections.singletonMap("Cache-Control", "no-store"));
        return response;
    }
}
