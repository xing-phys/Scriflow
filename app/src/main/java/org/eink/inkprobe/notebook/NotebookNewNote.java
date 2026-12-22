package org.eink.inkprobe.notebook;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Color;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import java.util.function.BiConsumer;

import static org.eink.inkprobe.notebook.NotebookBrowserUi.label;

/** Shared blank page creation form for the bookshelf and a paper's floating notes. */
final class NotebookNewNote {
    final EditText name, width, height;
    final Spinner sizes;
    final AlertDialog dialog;
    private final Context context;

    NotebookNewNote(Context context, String title, Bundle restored) {
        this.context = context;
        LinearLayout content = new LinearLayout(context); content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(24), dp(8), dp(24), dp(8));
        name = textField("Notebook name", restored == null ? "" : restored.getString("name", ""));
        content.addView(name, new LinearLayout.LayoutParams(-1, dp(38)));
        content.addView(label(context, "Page size", 13));
        sizes = new Spinner(context); sizes.setBackgroundColor(Color.WHITE);
        String[] labels = new String[NotebookPaperSize.PRESETS.size() + 1];
        for (int i = 0; i < NotebookPaperSize.PRESETS.size(); i++) {
            NotebookPaperSize size = NotebookPaperSize.PRESETS.get(i);
            labels[i] = size.name + " · " + dimension(size.widthMm) + " × " + dimension(size.heightMm) + " mm";
        }
        labels[labels.length - 1] = "Custom size";
        ArrayAdapter<String> adapter = new ArrayAdapter<>(context, android.R.layout.simple_spinner_item, labels);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item); sizes.setAdapter(adapter);
        sizes.setContentDescription("Page size");
        content.addView(sizes, new LinearLayout.LayoutParams(-1, dp(38)));
        LinearLayout dimensions = new LinearLayout(context);
        LinearLayout widthColumn = new LinearLayout(context); widthColumn.setOrientation(LinearLayout.VERTICAL);
        LinearLayout heightColumn = new LinearLayout(context); heightColumn.setOrientation(LinearLayout.VERTICAL);
        widthColumn.addView(label(context, "Width (mm)", 13)); heightColumn.addView(label(context, "Height (mm)", 13));
        width = textField("Width in millimetres", restored == null ? "148" : restored.getString("width", "148"));
        height = textField("Height in millimetres", restored == null ? "210" : restored.getString("height", "210"));
        width.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        height.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        widthColumn.addView(width, new LinearLayout.LayoutParams(-1, dp(38)));
        heightColumn.addView(height, new LinearLayout.LayoutParams(-1, dp(38)));
        dimensions.addView(widthColumn, new LinearLayout.LayoutParams(0, -2, 1));
        dimensions.addView(heightColumn, new LinearLayout.LayoutParams(0, -2, 1));
        content.addView(dimensions);
        TextView hint = label(context, "Custom sizes range from 20 to 1000 mm per side. Paper size also sets the PDF page size.", 14);
        hint.setPadding(0, dp(8), 0, 0); content.addView(hint);
        sizes.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                boolean custom = position == NotebookPaperSize.PRESETS.size();
                if (!custom) {
                    NotebookPaperSize size = NotebookPaperSize.PRESETS.get(position);
                    width.setText(dimension(size.widthMm)); height.setText(dimension(size.heightMm));
                }
                width.setEnabled(custom); height.setEnabled(custom);
            }
            @Override public void onNothingSelected(AdapterView<?> parent) { }
        });
        if (restored != null) sizes.setSelection(Math.max(0, Math.min(labels.length - 1, restored.getInt("size", 0))));
        ScrollView scroll = new ScrollView(context);
        scroll.setBackgroundColor(Color.WHITE);
        scroll.addView(content);
        dialog = new AlertDialog.Builder(context).setTitle(title).setView(scroll)
            .setNegativeButton("Cancel", null).setPositiveButton("Create", null).create();
    }

    void onCreate(BiConsumer<String, NotebookPaperSize> submit) {
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            final String normalized;
            try {
                String value = name.getText().toString();
                normalized = NotebookDefaultName.blank(value) ? NotebookDefaultName.now() : NotebookCatalog.normalizedName(value);
            }
            catch (IllegalArgumentException error) { name.setError(error.getMessage()); return; }
            NotebookPaperSize paper;
            if (sizes.getSelectedItemPosition() < NotebookPaperSize.PRESETS.size()) {
                paper = NotebookPaperSize.PRESETS.get(sizes.getSelectedItemPosition());
            } else {
                final double w, h;
                try { w = Double.parseDouble(width.getText().toString().replace(',', '.')); }
                catch (NumberFormatException error) { width.setError("Enter a width from 20 to 1000 mm."); return; }
                try { h = Double.parseDouble(height.getText().toString().replace(',', '.')); }
                catch (NumberFormatException error) { height.setError("Enter a height from 20 to 1000 mm."); return; }
                try { paper = NotebookPaperSize.custom(w, h); }
                catch (IllegalArgumentException error) {
                    EditText invalid = !Double.isNaN(w) && !Double.isInfinite(w)
                        && w >= NotebookPaperSize.MIN_MM && w <= NotebookPaperSize.MAX_MM ? height : width;
                    invalid.setError(error.getMessage()); return;
                }
            }
            submit.accept(normalized, paper);
        });
    }

    private int dp(int value) { return NotebookBrowserUi.dp(context, value); }

    private EditText textField(String hint, String value) {
        EditText field = new NotebookEditText(context);
        field.setTextColor(Color.BLACK); field.setBackgroundColor(Color.WHITE);
        field.setSingleLine(true); field.setTextSize(14);
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        field.setHint(hint); field.setContentDescription(hint); field.setText(value);
        return field;
    }

    private static String dimension(double value) {
        return java.math.BigDecimal.valueOf(value).stripTrailingZeros().toPlainString();
    }

}
