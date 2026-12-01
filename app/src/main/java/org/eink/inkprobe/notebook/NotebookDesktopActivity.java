package org.eink.inkprobe.notebook;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.role.RoleManager;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.util.EnumMap;
import org.eink.inkprobe.R;

/** The system Home task. Its Bookshelf uses the same views, actions and storage as the app. */
public final class NotebookDesktopActivity extends NotebookLibraryActivity {
    private enum Page {
        HOME(R.string.desktop_home, NotebookIconDrawable.Icon.HOME),
        BOOKSHELF(R.string.desktop_bookshelf, NotebookIconDrawable.Icon.LIBRARY),
        APPS(R.string.desktop_apps, NotebookIconDrawable.Icon.OVERVIEW);

        final int label;
        final NotebookIconDrawable.Icon icon;

        Page(int label, NotebookIconDrawable.Icon icon) {
            this.label = label;
            this.icon = icon;
        }
    }

    private final EnumMap<Page, View> pages = new EnumMap<>(Page.class);
    private final EnumMap<Page, NotebookButton> tabs = new EnumMap<>(Page.class);
    private Page page;
    private NotebookDesktopApps apps;
    private SharedPreferences stickers;
    private boolean foreground;

    @Override protected boolean isDesktop() { return true; }

    @Override protected View withBookshelf(View bookshelf, Bundle saved) {
        stickers = getSharedPreferences("desktop-stickers", MODE_PRIVATE);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.WHITE);

        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(24), dp(6), dp(24), 0);
        TextView brand = label(R.string.app_name, 26);
        brand.setTypeface(Typeface.create("serif", Typeface.BOLD));
        header.addView(brand, new LinearLayout.LayoutParams(0, dp(54), 1));
        header.addView(button(R.string.desktop_default_home, NotebookIconDrawable.Icon.SETTINGS, () -> chooseHome(this)),
            new LinearLayout.LayoutParams(-2, dp(40)));
        header.addView(deviceSettingsIsland(), new LinearLayout.LayoutParams(-2, dp(32)));
        root.addView(header);

        LinearLayout navigation = new LinearLayout(this);
        navigation.setPadding(dp(24), dp(8), dp(24), dp(10));
        for (Page destination : Page.values()) {
            NotebookButton tab = button(destination.label, destination.icon, () -> showPage(destination));
            tabs.put(destination, tab);
            addColumn(navigation, tab, dp(44));
        }
        root.addView(navigation);

        View divider = new View(this);
        divider.setBackgroundColor(0xffcccccc);
        root.addView(divider, new LinearLayout.LayoutParams(-1, dp(1)));

        apps = new NotebookDesktopApps(this);
        pages.put(Page.HOME, homePage());
        pages.put(Page.BOOKSHELF, bookshelf);
        pages.put(Page.APPS, apps);
        FrameLayout content = new FrameLayout(this);
        for (View view : pages.values()) content.addView(view, new FrameLayout.LayoutParams(-1, -1));
        root.addView(content, new LinearLayout.LayoutParams(-1, 0, 1));
        showPage(saved == null ? Page.HOME : Page.values()[saved.getInt("desktop-page")]);
        return root;
    }

    private View homePage() {
        ScrollView scroll = new ScrollView(this);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(24), dp(28), dp(24), dp(24));
        scroll.addView(body, new ScrollView.LayoutParams(-1, -2));

        LinearLayout notes = new LinearLayout(this);
        addColumn(notes, new Sticker("today", R.string.desktop_sticky_today), dp(156));
        addColumn(notes, new Sticker("ideas", R.string.desktop_sticky_ideas), dp(156));
        body.addView(notes);

        LinearLayout first = new LinearLayout(this);
        first.setPadding(0, dp(26), 0, 0);
        addColumn(first, button(R.string.desktop_bookshelf, NotebookIconDrawable.Icon.LIBRARY,
            () -> showPage(Page.BOOKSHELF)), dp(60));
        addColumn(first, button(R.string.desktop_browser, NotebookIconDrawable.Icon.BROWSER,
            () -> openWorkspace(new Intent(this, NotebookBrowserActivity.class))), dp(60));
        body.addView(first);

        LinearLayout second = new LinearLayout(this);
        second.setPadding(0, dp(12), 0, 0);
        addColumn(second, button(R.string.desktop_files, NotebookIconDrawable.Icon.FOLDER,
            () -> openWorkspace(new Intent(this, NotebookFilesActivity.class))), dp(60));
        addColumn(second, button(R.string.desktop_websites, NotebookIconDrawable.Icon.BOOKMARK,
            () -> openWorkspace(new Intent(this, NotebookWebsitesActivity.class))), dp(60));
        body.addView(second);
        return scroll;
    }

    @Override protected void onResume() {
        super.onResume();
        foreground = true;
        if (page == Page.APPS) apps.refresh();
    }

    @Override protected void onPause() {
        foreground = false;
        super.onPause();
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putInt("desktop-page", page.ordinal());
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (Intent.ACTION_MAIN.equals(intent.getAction()) && intent.hasCategory(Intent.CATEGORY_HOME))
            showPage(Page.HOME);
    }

    @Override public void onBackPressed() {
        if (page == Page.BOOKSHELF) super.onBackPressed();
        else showPage(Page.HOME);
    }

    @Override protected void leaveBookshelf() { showPage(Page.HOME); }

    @Override protected void openAppSettings() {
        openWorkspace(new Intent(this, NotebookSettingsActivity.class));
    }

    private void showPage(Page destination) {
        if (page == destination) return;
        page = destination;
        for (Page item : Page.values()) {
            boolean selected = item == page;
            pages.get(item).setVisibility(selected ? View.VISIBLE : View.GONE);
            NotebookButton tab = tabs.get(item);
            tab.setSelected(selected);
            tab.setTypeface(Typeface.DEFAULT, selected ? Typeface.BOLD : Typeface.NORMAL);
            tab.setBackground(surface(selected ? 0xffeeeeee : Color.WHITE, selected ? Color.BLACK : 0xffaaaaaa));
        }
        setBookshelfVisible(page == Page.BOOKSHELF);
        if (page == Page.APPS && foreground) apps.refresh();
    }

    static void chooseHome(Activity activity) {
        RoleManager roles = activity.getSystemService(RoleManager.class);
        Intent home = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
        ResolveInfo resolved = activity.getPackageManager().resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY);
        boolean opensScriflow = resolved != null && resolved.activityInfo != null
            && activity.getPackageName().equals(resolved.activityInfo.packageName)
            && NotebookDesktopActivity.class.getName().equals(resolved.activityInfo.name);
        if (roles != null && roles.isRoleHeld(RoleManager.ROLE_HOME) && !opensScriflow) {
            AlertDialog recovery = new AlertDialog.Builder(activity).setTitle(R.string.desktop_default_home)
                .setMessage(R.string.desktop_home_restore).setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.desktop_home_settings, (dialog, which) -> openHomePicker(activity)).create();
            NotebookUi.show(recovery);
        } else openHomePicker(activity);
    }

    private static void openHomePicker(Activity activity) {
        try {
            activity.startActivity(new Intent(Settings.ACTION_HOME_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            activity.overridePendingTransition(0, 0);
        } catch (ActivityNotFoundException | SecurityException unavailable) {
            Toast.makeText(activity, R.string.desktop_home_unavailable, Toast.LENGTH_SHORT).show();
        }
    }

    private final class Sticker extends LinearLayout {
        private final String key;
        private final int title;
        private final TextView preview;

        Sticker(String key, int title) {
            super(NotebookDesktopActivity.this);
            this.key = key;
            this.title = title;
            setOrientation(VERTICAL);
            setPadding(dp(16), dp(14), dp(16), dp(12));
            setBackground(surface(0xfff7f7f7, 0xff777777));
            setFocusable(true);
            setOnClickListener(view -> edit());
            View tape = new View(getContext());
            tape.setBackgroundColor(0xffaaaaaa);
            addView(tape, new LinearLayout.LayoutParams(dp(28), dp(3)));
            TextView heading = label(title, 18);
            heading.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            addView(heading, new LinearLayout.LayoutParams(-1, dp(35)));
            preview = label(R.string.desktop_sticky_empty, 16);
            preview.setMaxLines(4);
            preview.setEllipsize(TextUtils.TruncateAt.END);
            addView(preview, new LinearLayout.LayoutParams(-1, -2));
            update();
        }

        private void update() {
            String text = stickers.getString(key, "");
            boolean empty = text.trim().isEmpty();
            preview.setText(empty ? getString(R.string.desktop_sticky_empty) : text);
            preview.setTextColor(empty ? 0xff555555 : Color.BLACK);
            setContentDescription(getString(R.string.desktop_sticky_edit, getString(title), preview.getText()));
        }

        private void edit() {
            EditText input = new EditText(getContext());
            input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
            input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(500)});
            input.setText(stickers.getString(key, ""));
            input.setSelection(input.length());
            input.setTextColor(Color.BLACK);
            input.setMinLines(4);
            input.setMaxLines(7);
            input.setGravity(Gravity.TOP | Gravity.START);

            LinearLayout form = new LinearLayout(getContext());
            form.setOrientation(VERTICAL);
            form.setPadding(dp(16), dp(12), dp(16), dp(12));
            AlertDialog dialog = new AlertDialog.Builder(getContext()).setView(form).create();
            LinearLayout actions = new LinearLayout(getContext());
            actions.setGravity(Gravity.CENTER_VERTICAL);
            TextView heading = label(title, 18);
            heading.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            actions.addView(heading, new LinearLayout.LayoutParams(0, -2, 1));
            actions.addView(button(android.R.string.cancel, NotebookIconDrawable.Icon.CLOSE, dialog::dismiss),
                new LinearLayout.LayoutParams(-2, dp(44)));
            NotebookButton save = button(R.string.desktop_sticky_save, NotebookIconDrawable.Icon.CHECK, () -> {
                String text = input.getText().toString();
                SharedPreferences.Editor change = stickers.edit();
                if (text.trim().isEmpty()) change.remove(key);
                else change.putString(key, text);
                change.apply();
                update();
                dialog.dismiss();
            });
            LinearLayout.LayoutParams saveSpace = new LinearLayout.LayoutParams(-2, dp(44));
            saveSpace.setMarginStart(dp(8));
            actions.addView(save, saveSpace);
            form.addView(actions, new LinearLayout.LayoutParams(-1, -2));
            form.addView(input, new LinearLayout.LayoutParams(-1, -2));
            input.requestFocus();
            if (dialog.getWindow() != null) {
                dialog.getWindow().setGravity(Gravity.TOP | Gravity.CENTER_HORIZONTAL);
                WindowManager.LayoutParams position = dialog.getWindow().getAttributes();
                position.y = dp(32);
                dialog.getWindow().setAttributes(position);
                dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE
                    | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
            }
            NotebookUi.show(dialog);
        }
    }

    private void addColumn(LinearLayout row, View view, int height) {
        LinearLayout.LayoutParams column = new LinearLayout.LayoutParams(0, height, 1);
        if (row.getChildCount() != 0) column.setMarginStart(dp(12));
        row.addView(view, column);
    }

    private TextView label(int text, int size) {
        TextView label = new TextView(this);
        label.setText(text);
        label.setTextSize(size);
        label.setTextColor(Color.BLACK);
        label.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        return label;
    }

    private NotebookButton button(int text, NotebookIconDrawable.Icon symbol, Runnable action) {
        NotebookButton button = new NotebookButton(this);
        button.setText(text);
        button.setTextSize(15);
        button.setOnClickListener(view -> action.run());
        NotebookUi.action(button, symbol);
        button.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        return button;
    }

    private GradientDrawable surface(int color, int outline) {
        GradientDrawable background = new GradientDrawable();
        background.setColor(color);
        background.setCornerRadius(dp(9));
        background.setStroke(dp(1), outline);
        return background;
    }

    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }
}
