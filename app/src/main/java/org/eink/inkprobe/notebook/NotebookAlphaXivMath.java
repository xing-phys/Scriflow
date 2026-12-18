package org.eink.inkprobe.notebook;

import android.app.Activity;
import android.graphics.*;
import android.text.SpannableString;
import android.text.style.ReplacementSpan;
import android.util.Base64;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.*;
import android.widget.TextView;
import java.util.ArrayDeque;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** A single local MathJax worker per screen. Only visible text with math starts the worker. */
final class NotebookAlphaXivMath {
    private static final String PAGE = "https://appassets.androidplatform.net/markdown/alphaxiv.html";
    private static final Pattern MATH = Pattern.compile(
        "(?s)(?<!\\\\)(?:\\$\\$(.{1,4096}?)\\$\\$|\\\\\\[(.{1,4096}?)\\\\\\]|\\\\\\((.{1,4096}?)\\\\\\)|\\$([^$\\n]{1,4096}?)\\$)");
    private final Activity host;
    private final ArrayDeque<Runnable> queue = new ArrayDeque<>();
    private WebView worker;
    private boolean busy, closed;

    NotebookAlphaXivMath(Activity host) { this.host = host; }

    void typeset(TextView view) {
        String text = view.getText().toString();
        if (!MATH.matcher(text).find()) return;
        view.post(() -> {
            if (closed || !view.isAttachedToWindow()) return;
            SpannableString output = new SpannableString(text);
            Matcher match = MATH.matcher(text);
            int width = Math.max(1, view.getWidth() - view.getPaddingLeft() - view.getPaddingRight());
            int end = view.getLayout() == null || view.getLineCount() == 0 ? text.length() : view.getLayout().getLineEnd(view.getLineCount() - 1);
            // Bound work for unusually long extracted papers. Leave excess source intact.
            int remaining = 512;
            while (remaining-- > 0 && match.find() && match.start() < end) {
                int group = 1;
                while (match.group(group) == null) group++;
                String tex = match.group(group);
                boolean display = group <= 2;
                int start = match.start(), stop = match.end();
                queue.add(() -> {
                    if (!view.isAttachedToWindow()) { worker.post(this::next); return; }
                    String call = "window.result=null;window.equation(" + JSONObject.quote(tex) + "," + display
                        + "," + view.getTextSize() + "," + width + ");void 0";
                    worker.evaluateJavascript(call, ignored -> poll(view, output, start, stop, 0));
                });
            }
            if (worker == null) start();
            else if (!busy) next();
        });
    }

    @android.annotation.SuppressLint("SetJavaScriptEnabled")
    private void start() {
        busy = true;
        worker = new WebView(host);
        worker.setVisibility(View.INVISIBLE);
        worker.setFocusable(false);
        host.addContentView(worker, new ViewGroup.LayoutParams(1, 1));
        WebSettings settings = worker.getSettings();
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setBlockNetworkLoads(true);
        settings.setJavaScriptEnabled(true);
        worker.setWebViewClient(new WebViewClient() {
            @Override public WebResourceResponse shouldInterceptRequest(WebView web, WebResourceRequest request) {
                return NotebookMarkdownRenderer.asset(host, request.getUrl());
            }
            @Override public boolean shouldOverrideUrlLoading(WebView web, WebResourceRequest request) { return true; }
            @Override public void onPageFinished(WebView web, String url) { if (PAGE.equals(url)) next(); }
            @Override public boolean onRenderProcessGone(WebView web, RenderProcessGoneDetail detail) {
                close();
                return true;
            }
        });
        worker.loadUrl(PAGE);
    }

    private void next() {
        if (closed) return;
        busy = !queue.isEmpty();
        if (busy) queue.remove().run();
    }

    private void poll(TextView view, SpannableString output, int start, int stop, int attempt) {
        if (closed) return;
        worker.evaluateJavascript("window.result", value -> {
            if (closed) return;
            if ("null".equals(value)) {
                if (attempt > 200) { close(); return; }
                worker.postDelayed(() -> poll(view, output, start, stop, attempt + 1), 30);
                return;
            }
            try {
                JSONArray result = new JSONArray(value);
                if (result.length() == 2 && view.isAttachedToWindow()) {
                    byte[] png = Base64.decode(result.getString(1), Base64.DEFAULT);
                    Bitmap image = BitmapFactory.decodeByteArray(png, 0, png.length);
                    if (image != null) {
                        output.setSpan(new Formula(image, result.getInt(0)), start, stop, SpannableString.SPAN_EXCLUSIVE_EXCLUSIVE);
                        view.setText(output);
                    }
                }
            } catch (JSONException | IllegalArgumentException invalid) { /* Keep the original TeX. */ }
            next();
        });
    }

    void close() {
        closed = true;
        queue.clear();
        if (worker != null) {
            if (worker.getParent() instanceof ViewGroup) ((ViewGroup) worker.getParent()).removeView(worker);
            worker.destroy();
            worker = null;
        }
    }

    private static final class Formula extends ReplacementSpan {
        final Bitmap image;
        final int baseline;
        Formula(Bitmap image, int baseline) { this.image = image; this.baseline = baseline; }

        @Override public int getSize(Paint paint, CharSequence text, int start, int end, Paint.FontMetricsInt metrics) {
            if (metrics != null) {
                paint.getFontMetricsInt(metrics);
                metrics.top = metrics.ascent = Math.min(metrics.ascent, -baseline - 2);
                metrics.bottom = metrics.descent = Math.max(metrics.descent, image.getHeight() - baseline + 2);
            }
            return image.getWidth() + 4;
        }
        @Override public void draw(Canvas canvas, CharSequence text, int start, int end, float x, int top,
                                   int y, int bottom, Paint paint) {
            canvas.drawBitmap(image, x + 2, y - baseline, null);
        }
    }
}
