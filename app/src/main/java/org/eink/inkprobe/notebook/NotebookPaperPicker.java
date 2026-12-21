package org.eink.inkprobe.notebook;

import android.app.AlertDialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import org.eink.inkprobe.notebook.NotebookPage.Template;

final class NotebookPaperPicker {
    static AlertDialog create(Context context, NotebookPage current, Consumer<Template> apply) {
        int inset = dp(context, 16), gap = dp(context, 4);
        LinearLayout choices = new LinearLayout(context);
        choices.setOrientation(LinearLayout.VERTICAL);
        choices.setPaddingRelative(inset, 0, inset, dp(context, 12));

        TextView colorLabel = new TextView(context);
        colorLabel.setText("Line color");
        colorLabel.setTextColor(Color.BLACK);
        choices.addView(colorLabel);
        RadioGroup colors = new RadioGroup(context);
        colors.setOrientation(RadioGroup.HORIZONTAL);
        RadioButton gray = radio(context, "Gray"), red = radio(context, "Light red");
        colors.addView(gray, new RadioGroup.LayoutParams(-2, dp(context, 44)));
        colors.addView(red, new RadioGroup.LayoutParams(-2, dp(context, 44)));
        colors.check(current.template.lightRed ? red.getId() : gray.getId());
        choices.addView(colors);

        int columns = context.getResources().getConfiguration().screenWidthDp >= 440 ? 3 : 2;
        List<Tile> tiles = new ArrayList<>();
        for (Template pattern : Template.values()) {
            if (pattern == pattern.pattern) tiles.add(new Tile(context, pattern, current.width, current.height));
        }
        Template[] selected = {current.template.pattern};
        Runnable update = () -> {
            boolean lightRed = colors.getCheckedRadioButtonId() == red.getId();
            for (Tile tile : tiles) {
                tile.setSelected(tile.pattern == selected[0]);
                tile.preview.setTemplate(tile.pattern.withLineColor(lightRed));
            }
            apply.accept(selected[0].withLineColor(lightRed));
        };
        for (int start = 0; start < tiles.size(); start += columns) {
            LinearLayout row = new LinearLayout(context);
            for (int column = 0; column < columns; column++) {
                int index = start + column;
                View cell;
                if (index < tiles.size()) {
                    Tile tile = tiles.get(index);
                    tile.setSelected(tile.pattern == selected[0]);
                    tile.preview.setTemplate(tile.pattern.withLineColor(current.template.lightRed));
                    tile.setOnClickListener(view -> { selected[0] = tile.pattern; update.run(); });
                    cell = tile;
                } else cell = new View(context);
                LinearLayout.LayoutParams position = new LinearLayout.LayoutParams(0, -2, 1);
                position.setMargins(gap, gap, gap, gap);
                row.addView(cell, position);
            }
            choices.addView(row, new LinearLayout.LayoutParams(-1, -2));
        }
        colors.setOnCheckedChangeListener((group, id) -> update.run());

        ScrollView scroll = new ScrollView(context);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        scroll.addView(choices);
        LinearLayout title = NotebookUi.dialogTitle(context, "Page background");
        AlertDialog dialog = new AlertDialog.Builder(context).setCustomTitle(title).setView(scroll).create();
        NotebookUi.titleAction(title, NotebookIconDrawable.Icon.CLOSE, "Close", dialog::dismiss);
        dialog.setOnShowListener(ignored -> {
            int available = context.getResources().getDisplayMetrics().widthPixels - dp(context, 32);
            dialog.getWindow().setLayout(Math.min(dp(context, 456), Math.max(1, available)), -2);
        });
        return dialog;
    }

    private static final class Tile extends LinearLayout {
        final Template pattern;
        final Preview preview;

        Tile(Context context, Template pattern, int width, int height) {
            super(context);
            this.pattern = pattern;
            setOrientation(VERTICAL);
            setGravity(Gravity.CENTER_HORIZONTAL);
            setPadding(dp(context, 4), dp(context, 8), dp(context, 4), 0);
            setFocusable(true);
            setContentDescription(pattern.label);
            StateListDrawable border = new StateListDrawable();
            border.addState(new int[]{android.R.attr.state_selected}, outline(context, Color.BLACK, 2));
            border.addState(new int[]{android.R.attr.state_focused}, outline(context, Color.BLACK, 1));
            border.addState(new int[0], outline(context, 0xffcccccc, 1));
            setBackground(border);
            preview = new Preview(context, pattern, width, height);
            addView(preview, new LayoutParams(-1, dp(context, 76)));
            TextView label = new TextView(context);
            label.setText(pattern.label);
            label.setTextColor(Color.BLACK);
            label.setTextSize(13);
            label.setGravity(Gravity.CENTER);
            label.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            label.setPadding(0, dp(context, 4), 0, dp(context, 4));
            label.setMinLines(2);
            addView(label, new LayoutParams(-1, -2));
        }
    }

    private static final class Preview extends View {
        private final int width, height;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private Template template;

        Preview(Context context, Template template, int width, int height) {
            super(context);
            this.template = template;
            this.width = width;
            this.height = height;
            setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        void setTemplate(Template value) {
            if (value == template) return;
            template = value;
            invalidate();
        }

        @Override protected void onDraw(Canvas canvas) {
            float scale = Math.min((getWidth() - 2f) / width, (getHeight() - 2f) / height);
            if (scale <= 0) return;
            float left = (getWidth() - width * scale) / 2, top = (getHeight() - height * scale) / 2;
            float right = getWidth() - left, bottom = getHeight() - top;
            int save = canvas.save();
            canvas.clipRect(left, top, right, bottom);
            canvas.translate(left, top);
            canvas.scale(scale, scale);
            paint.setColor(template.color);
            template.draw(width, height, .75f / scale, (l, t, r, b) -> canvas.drawRect(l, t, r, b, paint));
            canvas.restoreToCount(save);
            paint.setColor(0xff888888);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(1);
            canvas.drawRect(left, top, right, bottom, paint);
            paint.setStyle(Paint.Style.FILL);
        }
    }

    private static GradientDrawable outline(Context context, int color, int stroke) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(Color.WHITE);
        shape.setCornerRadius(dp(context, 8));
        shape.setStroke(dp(context, stroke), color);
        return shape;
    }

    private static int dp(Context context, int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }

    private static RadioButton radio(Context context, String label) {
        RadioButton button = new RadioButton(context);
        button.setId(View.generateViewId());
        button.setText(label);
        button.setTextColor(Color.BLACK);
        button.setPaddingRelative(dp(context, 4), 0, dp(context, 12), 0);
        button.setButtonTintList(ColorStateList.valueOf(Color.BLACK));
        return button;
    }

    private NotebookPaperPicker() { }
}
