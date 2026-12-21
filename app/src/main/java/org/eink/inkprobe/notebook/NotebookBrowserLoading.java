package org.eink.inkprobe.notebook;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;

/** The active document's loading status stays readable on a white e-ink page. */
final class NotebookBrowserLoading extends LinearLayout {
    private final TextView percentage;
    private final NotebookProgressLine meter;

    NotebookBrowserLoading(Context context) {
        super(context);
        setOrientation(VERTICAL);
        setPadding(dp(22), dp(15), dp(22), dp(17));
        setBackground(NotebookUi.rounded(getResources().getDisplayMetrics().density, 14));
        LinearLayout line = new LinearLayout(context);
        line.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = new TextView(context);
        title.setText("Loading page");
        title.setTextColor(Color.BLACK);
        title.setTextSize(15);
        title.setTypeface(null, Typeface.BOLD);
        line.addView(title, new LayoutParams(0, -2, 1));
        percentage = new TextView(context);
        percentage.setTextColor(Color.DKGRAY);
        percentage.setTextSize(13);
        percentage.setFontFeatureSettings("tnum");
        line.addView(percentage, new LayoutParams(-2, -2));
        addView(line, new LayoutParams(-1, -2));
        meter = new NotebookProgressLine(context, true);
        LayoutParams progress = new LayoutParams(-1, dp(6));
        progress.topMargin = dp(11);
        addView(meter, progress);
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        // Keep the progress track inside a compact card, including in narrow split panes.
        int width = resolveSize(dp(256), widthSpec);
        super.onMeasure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY), heightSpec);
    }

    void setProgress(int value) {
        meter.setProgress(value);
        String text = value + "%";
        if (!text.contentEquals(percentage.getText())) percentage.setText(text);
    }

    private int dp(int value) {
        return NotebookBrowserUi.dp(getContext(), value);
    }
}
