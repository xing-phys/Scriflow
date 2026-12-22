package org.eink.inkprobe.notebook;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.CheckedTextView;
import android.widget.Spinner;
import android.util.SparseBooleanArray;
import android.widget.ArrayAdapter;
import android.widget.BaseAdapter;
import android.widget.ListAdapter;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.LinearLayout;
import android.widget.FrameLayout;
import android.widget.Space;
import android.view.Gravity;
import android.view.ViewGroup;
import static org.eink.inkprobe.notebook.NotebookIconDrawable.Icon;

/** Shared flat e-ink window styling, including the window's Material shadow. */
final class NotebookUi {
    private static final String COMPACT_CLOSE_TAG = "scriflow-dialog-close";
    private static final String COMPACT_ACTION_TAG = "scriflow-dialog-action";
    private NotebookUi() { }

    static GradientDrawable border(float density) {
        GradientDrawable border = new GradientDrawable();
        border.setColor(Color.WHITE);
        border.setStroke(Math.max(1, Math.round(density)), Color.BLACK);
        return border;
    }

    /** Static monochrome controls share a fine outline and never animate on e-ink. */
    static GradientDrawable rounded(float density, float radius) {
        GradientDrawable shape = border(density);
        shape.setCornerRadius(radius * density);
        return shape;
    }

    static LinearLayout statusIsland(Context context) {
        float density = context.getResources().getDisplayMetrics().density;
        LinearLayout result = new LinearLayout(context); result.setOrientation(LinearLayout.VERTICAL);
        result.setPadding(Math.round(10*density), Math.round(4*density), Math.round(10*density), Math.round(4*density));
        GradientDrawable background = new GradientDrawable(); background.setColor(Color.WHITE);
        background.setStroke(Math.max(1, Math.round(density)), Color.BLACK); background.setCornerRadius(1000*density);
        result.setBackground(background); result.setStateListAnimator(null); result.setElevation(0f);
        return result;
    }

    /** Reserve header space, but place the status at the same screen corner as the editor. */
    static View pinStatus(View content, View island) {
        if (!(island.getParent() instanceof ViewGroup)) return content;
        Context context = content.getContext();
        int margin = Math.round(8 * context.getResources().getDisplayMetrics().density);
        island.measure(View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        ViewGroup parent = (ViewGroup) island.getParent();
        int index = parent.indexOfChild(island);
        ViewGroup.LayoutParams reserved = island.getLayoutParams();
        reserved.width = island.getMeasuredWidth();
        if (reserved instanceof ViewGroup.MarginLayoutParams) {
            ViewGroup.MarginLayoutParams spacing = (ViewGroup.MarginLayoutParams) reserved;
            spacing.setMarginStart(Math.max(spacing.getMarginStart(), margin));
        }
        parent.removeViewAt(index);
        parent.addView(new Space(context), index, reserved);
        FrameLayout frame = new FrameLayout(context);
        frame.addView(content, new FrameLayout.LayoutParams(-1, -1));
        FrameLayout.LayoutParams corner = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.RIGHT);
        corner.topMargin = margin; corner.rightMargin = margin;
        frame.addView(island, corner);
        return frame;
    }

    static void action(NotebookButton button, NotebookIconDrawable.Icon icon) {
        Context context = button.getContext();
        float density = context.getResources().getDisplayMetrics().density;
        button.setBackground(rounded(density, 7));
        button.setPadding(Math.round(10*density), 0, Math.round(10*density), 0);
        button.setGravity(android.view.Gravity.CENTER);
        if (icon != null) {
            NotebookIconDrawable symbol = new NotebookIconDrawable(icon);
            int size = Math.round(17*density); symbol.setBounds(0, 0, size, size);
            button.setCompoundDrawablesRelative(symbol, null, null, null);
            button.setCompoundDrawablePadding(Math.round(6*density));
        }
    }

    /** A compact, accessible title row shared by list dialogs. */
    static LinearLayout dialogTitle(Context context, String title) {
        float density = context.getResources().getDisplayMetrics().density;
        int inset = Math.round(12 * density);
        LinearLayout row = new LinearLayout(context); row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(inset, Math.round(6 * density), inset, Math.round(6 * density));
        TextView label = new TextView(context); label.setText(title); label.setTextColor(Color.BLACK);
        label.setTextSize(18); label.setTypeface(null, android.graphics.Typeface.BOLD);
        label.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        label.setSingleLine(true); label.setEllipsize(android.text.TextUtils.TruncateAt.END);
        row.addView(label, new LinearLayout.LayoutParams(0, Math.round(40 * density), 1));
        return row;
    }

    static NotebookIconButton titleAction(LinearLayout title, NotebookIconDrawable.Icon icon, String name, Runnable action) {
        Context context = title.getContext();
        int size = Math.round(40 * context.getResources().getDisplayMetrics().density);
        NotebookIconButton button = new NotebookIconButton(context, icon, name); button.setTooltipText(name);
        button.setOnClickListener(v -> action.run()); title.addView(button, new LinearLayout.LayoutParams(size, size));
        return button;
    }

    static void prepare(Window window) {
        if (window == null) return;
        window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        window.setDimAmount(0f);
        window.setWindowAnimations(0);
        window.setElevation(0f);
        window.setBackgroundDrawable(rounded(window.getContext().getResources().getDisplayMetrics().density, 14));
        View decor = window.getDecorView();
        // Custom list backgrounds can otherwise paint over the window's bottom edge.
        GradientDrawable outline = rounded(window.getContext().getResources().getDisplayMetrics().density, 14);
        outline.setColor(Color.TRANSPARENT); decor.setForeground(outline);
        decor.setElevation(0f); decor.setTranslationZ(0f); decor.setStateListAnimator(null);
    }

    /** Prepare before measuring as well as before showing anchored tool dialogs. */
    static void prepareDialog(AlertDialog dialog) {
        dialog.create();
        Window window = dialog.getWindow();
        prepare(window);
        if (window == null || !(window.getDecorView() instanceof FrameLayout)) return;
        FrameLayout decor = (FrameLayout) window.getDecorView();
        if (decor.findViewWithTag(COMPACT_CLOSE_TAG) != null) return;
        Button negative = dialog.getButton(AlertDialog.BUTTON_NEGATIVE);
        Button positive = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        Button neutral = dialog.getButton(AlertDialog.BUTTON_NEUTRAL);
        Button dismiss = isDismiss(negative) ? negative
            : isDone(positive) ? positive : null;
        boolean otherActions = dismiss != positive && visible(positive) || dismiss != neutral && visible(neutral)
            || dismiss != negative && visible(negative);
        if (dismiss == null || otherActions) {
            for (Button button : new Button[]{negative, positive, neutral}) compactAction(button);
            return;
        }
        if (!(dismiss.getParent() instanceof ViewGroup)) return;
        ViewGroup bar = (ViewGroup) dismiss.getParent();
        float density = dialog.getContext().getResources().getDisplayMetrics().density;
        int size = Math.round(40 * density), margin = Math.round(8 * density);
        String label = dismiss.getText().toString();
        NotebookIconButton close = new NotebookIconButton(dialog.getContext(), NotebookIconDrawable.Icon.CLOSE, label);
        close.setTag(COMPACT_CLOSE_TAG); close.setTooltipText(label);
        // Route through Android's original button to retain its listener and dismiss ordering.
        close.setOnClickListener(v -> dismiss.performClick());
        dismiss.setVisibility(View.GONE);
        int panelId = dialog.getContext().getResources().getIdentifier("buttonPanel", "id", "android");
        View panel = panelId == 0 ? null : dialog.findViewById(panelId);
        if (panel != null) panel.setVisibility(View.GONE); else bar.setVisibility(View.GONE);
        reserveCloseSpace(dialog, size + margin);
        FrameLayout.LayoutParams corner = new FrameLayout.LayoutParams(size, size, Gravity.BOTTOM | Gravity.RIGHT);
        corner.rightMargin = margin; corner.bottomMargin = margin; decor.addView(close, corner);
    }

    private static void compactAction(Button button) {
        if (!visible(button) || COMPACT_ACTION_TAG.equals(button.getTag())) return;
        String label = button.getText().toString();
        Icon icon = actionIcon(label);
        float density = button.getResources().getDisplayMetrics().density;
        int target = Math.round(44 * density), glyph = Math.round(21 * density);
        NotebookButton.makeStatic(button);
        button.setTag(COMPACT_ACTION_TAG);
        button.setContentDescription(label);
        button.setTooltipText(label);
        button.setMinimumWidth(target); button.setMinWidth(target);
        button.setMinimumHeight(target); button.setMinHeight(target);
        ViewGroup.LayoutParams size = button.getLayoutParams();
        if (icon != null) {
            button.setText("");
            button.setPadding(0, 0, 0, 0);
            button.setBackground(rounded(density, 7));
            button.setForeground(new InsetDrawable(new NotebookIconDrawable(icon), (target - glyph) / 2));
            size.width = target; size.height = target;
        } else {
            // Specific and localized actions keep their wording, including in narrow dialogs.
            button.setAllCaps(false);
            button.setTextSize(13);
            button.setSingleLine(false);
            button.setGravity(Gravity.CENTER);
            button.setBackground(rounded(density, 7));
            int inset = Math.round(10 * density);
            button.setPaddingRelative(inset, 0, inset, 0);
            labelIcon(button, optionIcon(label));
            size.width = size.height = ViewGroup.LayoutParams.WRAP_CONTENT;
        }
        if (size instanceof ViewGroup.MarginLayoutParams)
            ((ViewGroup.MarginLayoutParams) size).setMarginStart(Math.round(6 * density));
        button.setLayoutParams(size);
    }

    private static void labelIcon(TextView view, Icon icon) {
        float density = view.getResources().getDisplayMetrics().density;
        NotebookIconDrawable glyph = icon == null ? null : new NotebookIconDrawable(icon);
        int side = Math.round(18 * density);
        if (glyph != null) glyph.setBounds(0, 0, side, side);
        view.setCompoundDrawablesRelative(glyph, null, null, null);
        view.setCompoundDrawablePadding(Math.round(7 * density));
    }

    private static Icon optionIcon(String label) {
        switch (label.toLowerCase(java.util.Locale.ROOT)) {
            case "connect": case "open website": case "open in another browser": return Icon.BROWSER;
            case "follow": return Icon.FOLLOW;
            case "unfollow": return Icon.FOLLOWING;
            case "fetch models": case "downloads": return Icon.DOWNLOAD;
            case "remove key": case "remove collection": return Icon.DELETE;
            case "ai providers": case "new chat": return Icon.AI_CHAT;
            case "add shortcut": case "add selected": case "add sources": return Icon.PLUS;
            case "open home settings": case "open accessibility settings": case "browser data settings": return Icon.SETTINGS;
            case "bookmarks": case "bookmark this page": case "pin this page": return Icon.BOOKMARK;
            case "browsing history": case "open chat history": return Icon.HISTORY;
            case "copy page address": return Icon.COPY;
            case "share page address": case "send link over wi-fi…": return Icon.SHARE;
            case "return to scriflow home": return Icon.HOME;
            case "minimize": return Icon.MINIMIZE;
            case "close note": case "close window": case "close chat": return Icon.CLOSE;
            case "position…": case "move up": case "move down": return Icon.MOVE;
            case "smaller pane": case "larger pane": case "equal split / reset size": return Icon.RESIZE;
            case "edit heading": case "edit bookmark": case "rename collection": return Icon.PEN;
            default: return actionIcon(label);
        }
    }

    static void choice(TextView button, boolean selected) {
        float density = button.getResources().getDisplayMetrics().density;
        int gap = Math.round(2 * density);
        GradientDrawable outline = rounded(density, 7);
        if (selected) outline.setStroke(Math.max(2, Math.round(2 * density)), Color.BLACK);
        button.setBackground(new InsetDrawable(outline, gap));
        if (button instanceof Button) button.setGravity(Gravity.CENTER);
        button.setSelected(selected);
    }

    /** Keep the entire row tappable, including the space between adjacent outlines. */
    static void buttonFrame(View view) {
        float density = view.getResources().getDisplayMetrics().density;
        int gap = Math.round(2 * density);
        view.setBackground(new InsetDrawable(rounded(density, 7), gap));
    }

    static void optionRow(TextView row) {
        float density = row.getResources().getDisplayMetrics().density;
        int inset = Math.round(10 * density);
        buttonFrame(row);
        row.setTextColor(Color.BLACK);
        row.setTextSize(14);
        row.setMinimumHeight(Math.round(46 * density));
        row.setPaddingRelative(inset, inset / 2, inset, inset / 2);
        if (row instanceof CheckedTextView)
            ((CheckedTextView) row).setCheckMarkTintList(android.content.res.ColorStateList.valueOf(Color.BLACK));
    }

    /** Decorate the native checkable rows without taking clicks away from ListView. */
    private static void styleOptions(ListView list) {
        list.setSelector(new ColorDrawable(Color.TRANSPARENT));
        ListAdapter source = list.getAdapter();
        if (source == null) return;
        float density = list.getResources().getDisplayMetrics().density;
        int inset = Math.round(10 * density);
        list.setPaddingRelative(list.getPaddingStart() + inset, list.getPaddingTop(),
            list.getPaddingEnd() + inset, list.getPaddingBottom() + inset);
        list.setVerticalFadingEdgeEnabled(false);
        list.setDivider(null);
        // setAdapter clears Android's initially checked radio/checkbox positions.
        SparseBooleanArray checked = list.getCheckedItemPositions();
        SparseBooleanArray initial = checked == null ? null : checked.clone();
        list.setAdapter(new BaseAdapter() {
            public int getCount() { return source.getCount(); }
            public Object getItem(int at) { return source.getItem(at); }
            public long getItemId(int at) { return source.getItemId(at); }
            public boolean hasStableIds() { return source.hasStableIds(); }
            public boolean areAllItemsEnabled() { return source.areAllItemsEnabled(); }
            public boolean isEnabled(int at) { return source.isEnabled(at); }
            public View getView(int at, View recycled, ViewGroup parent) {
                if (list.getChoiceMode() == ListView.CHOICE_MODE_NONE && getItem(at) instanceof CharSequence) {
                    NotebookButton row = recycled instanceof NotebookButton
                        ? (NotebookButton) recycled : new NotebookButton(parent.getContext());
                    // ListView handles taps and keyboard selection for the dialog listener.
                    row.setFocusable(false);
                    row.setClickable(false);
                    row.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
                    row.setText((CharSequence) getItem(at));
                    optionRow(row);
                    labelIcon(row, optionIcon(row.getText().toString()));
                    return row;
                }
                View view = source.getView(at, recycled, parent);
                if (view instanceof TextView) optionRow((TextView) view);
                else buttonFrame(view);
                return view;
            }
        });
        if (initial != null) for (int i = 0; i < initial.size(); i++) {
            if (!initial.valueAt(i)) continue;
            int at = initial.keyAt(i);
            list.setItemChecked(at, true);
            if (list.getChoiceMode() == ListView.CHOICE_MODE_SINGLE) list.setSelection(at);
        }
    }

    /** The spinner owns the click. Its collapsed value and every popup option have a frame. */
    static void spinnerOptions(Spinner spinner, java.util.List<String> labels) {
        Context context = spinner.getContext();
        float density = context.getResources().getDisplayMetrics().density;
        spinner.setBackground(rounded(density, 7));
        spinner.setMinimumHeight(Math.round(40 * density));
        spinner.setPopupBackgroundDrawable(border(density));
        ArrayAdapter<String> adapter = new ArrayAdapter<String>(context, android.R.layout.simple_spinner_item, labels) {
            @Override public View getView(int at, View recycled, ViewGroup parent) {
                TextView row = (TextView) super.getView(at, recycled, parent);
                row.setTextColor(Color.BLACK);
                row.setTextSize(14);
                int side = Math.round(16 * density);
                NotebookIconDrawable arrow = new NotebookIconDrawable(Icon.CHEVRON_DOWN);
                arrow.setBounds(0, 0, side, side);
                row.setCompoundDrawablesRelative(null, null, arrow, null);
                row.setCompoundDrawablePadding(Math.round(6 * density));
                return row;
            }
            @Override public View getDropDownView(int at, View recycled, ViewGroup parent) {
                TextView row = (TextView) super.getDropDownView(at, recycled, parent);
                optionRow(row);
                return row;
            }
        };
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinner.setAdapter(adapter);
    }

    private static NotebookIconDrawable.Icon actionIcon(String label) {
        String action = label.toLowerCase(java.util.Locale.ROOT);
        if (action.startsWith("delete") || action.startsWith("clear") || action.equals("remove"))
            return NotebookIconDrawable.Icon.DELETE;
        switch (action) {
            case "cancel": case "close": case "done": case "don't allow": case "stay offline": case "keep open":
                return NotebookIconDrawable.Icon.CLOSE;
            case "apply": case "allow": case "ok": case "use current view": return NotebookIconDrawable.Icon.CHECK;
            case "continue": return NotebookIconDrawable.Icon.NEXT;
            case "add": case "create": return NotebookIconDrawable.Icon.PLUS;
            case "rename": return NotebookIconDrawable.Icon.PEN;
            case "save": return NotebookIconDrawable.Icon.SAVE;
            case "open": return NotebookIconDrawable.Icon.OPEN_FILE;
            case "open online": return NotebookIconDrawable.Icon.BROWSER;
            case "app settings": case "open settings": return NotebookIconDrawable.Icon.SETTINGS;
            case "move": return NotebookIconDrawable.Icon.MOVE;
            case "retry": case "use fetched defaults": return NotebookIconDrawable.Icon.RETRY;
            default: return null;
        }
    }

    private static boolean visible(Button button) {
        return button != null && button.getVisibility() == View.VISIBLE;
    }
    private static boolean isDismiss(Button button) {
        if (!visible(button)) return false;
        String text = button.getText().toString();
        return "Cancel".equalsIgnoreCase(text) || "Close".equalsIgnoreCase(text) || "Done".equalsIgnoreCase(text);
    }
    private static boolean isDone(Button button) {
        return visible(button) && "Done".equalsIgnoreCase(button.getText().toString());
    }
    private static void reserveCloseSpace(AlertDialog dialog, int space) {
        View custom = dialog.findViewById(android.R.id.custom);
        View content = custom instanceof ViewGroup && ((ViewGroup) custom).getChildCount() > 0
            ? custom : dialog.getListView() != null ? dialog.getListView() : dialog.findViewById(android.R.id.message);
        if (content != null) content.setPaddingRelative(content.getPaddingStart(), content.getPaddingTop(),
            content.getPaddingEnd() + space, content.getPaddingBottom());
    }

    static void show(AlertDialog dialog) {
        prepareDialog(dialog);
        if (dialog.getListView() != null) styleOptions(dialog.getListView());
        dialog.show();
        // Some Android themes finish creating their buttons only after show().
        prepareDialog(dialog);
        TextView title = dialog.findViewById(dialog.getContext().getResources()
            .getIdentifier("alertTitle", "id", "android"));
        if (title != null) { title.setTextSize(18); title.setTypeface(null, android.graphics.Typeface.BOLD); }
        TextView message = dialog.findViewById(android.R.id.message);
        if (message != null) message.setTextSize(13);
    }
}
