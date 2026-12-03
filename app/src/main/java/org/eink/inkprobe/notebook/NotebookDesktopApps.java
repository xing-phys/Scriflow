package org.eink.inkprobe.notebook;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.drawable.Drawable;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import java.text.Collator;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.eink.inkprobe.R;

/** Current-user launcher activities and the system Settings entry. */
final class NotebookDesktopApps extends GridView {
    private static final ExecutorService CATALOG = Executors.newSingleThreadExecutor(r -> new Thread(r, "desktop-apps"));
    private final Activity host;
    private final PackageManager packages;
    private final List<Entry> apps = new ArrayList<>();
    private final AppAdapter entries = new AppAdapter();
    private final ColorMatrixColorFilter grayIcons;
    private final NotebookDesktopUi ui;
    private final SharedPreferences history;
    private final Runnable beforeOpen, catalogChanged;
    private boolean dirty = true, loading;

    NotebookDesktopApps(Activity host, Runnable beforeOpen, Runnable catalogChanged) {
        super(host);
        this.host = host;
        this.beforeOpen = beforeOpen;
        this.catalogChanged = catalogChanged;
        packages = host.getPackageManager();
        ui = new NotebookDesktopUi(host);
        history = host.getSharedPreferences("desktop-apps", Activity.MODE_PRIVATE);
        ColorMatrix matrix = new ColorMatrix();
        matrix.setSaturation(0);
        grayIcons = new ColorMatrixColorFilter(matrix);
        setNumColumns(AUTO_FIT);
        setColumnWidth(dp(134));
        setStretchMode(STRETCH_COLUMN_WIDTH);
        setHorizontalSpacing(dp(10));
        setVerticalSpacing(dp(10));
        setPadding(dp(16), dp(4), dp(16), dp(12));
        setOverScrollMode(OVER_SCROLL_NEVER);
        setAdapter(entries);
        setOnItemClickListener((parent, view, position, id) -> open(entries.getItem(position)));
        if (NotebookDesktopFloatingService.supported(host)) {
            setOnItemLongClickListener((parent, view, position, id) -> {
                openFloating(entries.getItem(position));
                return true;
            });
        }
    }

    void refresh() {
        if (!dirty || loading) return;
        dirty = false;
        loading = true;
        CATALOG.execute(() -> {
            List<Entry> current = installedApps();
            host.runOnUiThread(() -> {
                loading = false;
                if (host.isDestroyed()) return;
                if (dirty) { catalogChanged.run(); if (isShown() && host.hasWindowFocus()) refresh(); return; }
                apps.clear();
                apps.addAll(current);
                entries.notifyDataSetChanged();
                catalogChanged.run();
            });
        });
    }

    void invalidateCatalog() { dirty = true; }

    private List<Entry> installedApps() {
        Intent launcher = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        Intent settings = new Intent(Settings.ACTION_SETTINGS);
        ResolveInfo systemSettings = packages.resolveActivity(settings, PackageManager.MATCH_DEFAULT_ONLY);
        String settingsPackage = systemSettings == null || systemSettings.activityInfo == null
            ? "" : systemSettings.activityInfo.packageName;
        Set<ComponentName> found = new HashSet<>();
        List<Entry> current = new ArrayList<>();
        for (ResolveInfo resolved : packages.queryIntentActivities(launcher, 0)) {
            ActivityInfo activity = resolved.activityInfo;
            if (activity == null || !activity.exported || host.getPackageName().equals(activity.packageName)
                || settingsPackage.equals(activity.packageName)) continue;
            ComponentName component = new ComponentName(activity.packageName, activity.name);
            if (!found.add(component)) continue;
            CharSequence label = resolved.loadLabel(packages);
            String title = TextUtils.isEmpty(label) ? activity.packageName : label.toString();
            current.add(new Entry(Intent.makeMainActivity(component), title, resolved));
        }
        Collator alphabet = Collator.getInstance();
        current.sort((first, second) -> {
            int order = alphabet.compare(first.title, second.title);
            return order == 0 ? first.intent.getComponent().compareTo(second.intent.getComponent()) : order;
        });
        if (systemSettings != null)
            current.add(0, new Entry(settings, host.getString(R.string.desktop_system_settings), systemSettings));
        return current;
    }

    List<Entry> recent() {
        List<String> keys = recentKeys();
        List<Entry> result = new ArrayList<>();
        if (keys.isEmpty()) return result;
        refresh();
        for (String key : keys) {
            for (Entry app : apps) {
                if (key.equals(app.key())) { result.add(app); break; }
            }
        }
        return result;
    }

    private List<String> recentKeys() {
        String saved = history.getString("recent", "");
        return saved.isEmpty() ? new ArrayList<>() : new ArrayList<>(Arrays.asList(saved.split("\n")));
    }

    void open(Entry app) {
        beforeOpen.run();
        try {
            host.startActivity(new Intent(app.intent)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED));
            host.overridePendingTransition(0, 0);
            remember(app);
        } catch (ActivityNotFoundException | SecurityException unavailable) {
            Toast.makeText(host, R.string.desktop_app_unavailable, Toast.LENGTH_SHORT).show();
            invalidateCatalog();
            refresh();
        }
    }

    private static boolean supportsFloating(Entry app) {
        ActivityInfo info = app.source.activityInfo;
        // Android Files launches a separate document task and discards the
        // floating window options. Huawei Files has a separate launcher entry.
        if (info.packageName.equals("com.android.documentsui") || info.packageName.equals("com.google.android.documentsui"))
            return false;
        int orientation = info.screenOrientation;
        return orientation != ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
            && orientation != ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            && orientation != ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE
            && orientation != ActivityInfo.SCREEN_ORIENTATION_USER_LANDSCAPE;
    }

    private void openFloating(Entry app) {
        if (!supportsFloating(app)) {
            Toast.makeText(host, R.string.desktop_float_portrait_unavailable, Toast.LENGTH_SHORT).show();
            return;
        }
        Intent destination = new Intent(app.intent);
        if (destination.getComponent() == null) {
            ActivityInfo info = app.source.activityInfo;
            if (!info.exported) {
                Toast.makeText(host, R.string.desktop_float_unavailable, Toast.LENGTH_SHORT).show();
                return;
            }
            destination.setClassName(info.packageName, info.name);
        }
        NotebookDesktopFloatingService service = NotebookDesktopFloatingService.connected();
        if (service == null) {
            AlertDialog setup = new AlertDialog.Builder(host).setTitle(R.string.desktop_float_service_title)
                .setMessage(R.string.desktop_float_setup).setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.desktop_float_open_settings, (ignored, which) -> {
                    try { host.startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)); }
                    catch (ActivityNotFoundException unavailable) { }
                }).create();
            NotebookUi.show(setup);
        } else if (service.open(destination, app.title)) {
            beforeOpen.run();
            remember(app);
        }
    }

    private void remember(Entry app) {
        List<String> keys = recentKeys();
        keys.remove(app.key());
        keys.add(0, app.key());
        if (keys.size() > 8) keys.subList(8, keys.size()).clear();
        history.edit().putString("recent", String.join("\n", keys)).apply();
    }

    void bindIcon(ImageView view, Entry app) {
        if (app.icon == null) app.icon = app.source.loadIcon(packages);
        Drawable.ConstantState state = app.icon.getConstantState();
        view.setImageDrawable(state == null ? app.source.loadIcon(packages) : state.newDrawable().mutate());
        view.setColorFilter(grayIcons);
    }

    static final class Entry {
        final Intent intent;
        final String title;
        final ResolveInfo source;
        Drawable icon;

        Entry(Intent intent, String title, ResolveInfo source) {
            this.intent = intent;
            this.title = title;
            this.source = source;
        }

        String key() {
            ComponentName component = intent.getComponent();
            return component == null ? intent.getAction() : component.flattenToShortString();
        }
    }

    private final class AppAdapter extends BaseAdapter {
        @Override public int getCount() { return apps.size(); }
        @Override public Entry getItem(int position) { return apps.get(position); }
        @Override public long getItemId(int position) { return position; }

        @Override public View getView(int position, View recycled, ViewGroup parent) {
            AppTile cell = recycled instanceof AppTile ? (AppTile) recycled : new AppTile();
            cell.bind(getItem(position));
            return cell;
        }
    }

    private final class AppTile extends LinearLayout {
        private final ImageView icon;
        private final TextView title;

        AppTile() {
            super(host);
            setOrientation(VERTICAL);
            setGravity(Gravity.CENTER);
            setPadding(dp(6), dp(8), dp(6), dp(8));
            setLayoutParams(new GridView.LayoutParams(-1, dp(104)));
            setBackground(ui.surface(Color.WHITE, NotebookDesktopUi.RULE, 12));
            icon = new ImageView(host);
            icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
            icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            addView(icon, new LinearLayout.LayoutParams(dp(42), dp(42)));
            title = new TextView(host);
            title.setTextColor(Color.BLACK);
            title.setTextSize(14);
            title.setMaxLines(2);
            title.setEllipsize(TextUtils.TruncateAt.END);
            title.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams label = new LinearLayout.LayoutParams(-1, -2);
            label.topMargin = dp(6);
            addView(title, label);
        }

        void bind(Entry entry) {
            bindIcon(icon, entry);
            title.setText(entry.title);
        }
    }

    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }
}
