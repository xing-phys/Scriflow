package org.eink.inkprobe.notebook;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Intent;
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
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.eink.inkprobe.R;

/** Current-user launcher activities and the system Settings entry. */
final class NotebookDesktopApps extends GridView {
    private final Activity host;
    private final PackageManager packages;
    private final List<Entry> apps = new ArrayList<>();
    private final AppAdapter entries = new AppAdapter();
    private final ColorMatrixColorFilter grayIcons;

    NotebookDesktopApps(Activity host) {
        super(host);
        this.host = host;
        packages = host.getPackageManager();
        ColorMatrix matrix = new ColorMatrix();
        matrix.setSaturation(0);
        grayIcons = new ColorMatrixColorFilter(matrix);
        setNumColumns(AUTO_FIT);
        setColumnWidth(dp(134));
        setStretchMode(STRETCH_COLUMN_WIDTH);
        setHorizontalSpacing(dp(10));
        setVerticalSpacing(dp(10));
        setPadding(dp(24), dp(20), dp(24), dp(20));
        setOverScrollMode(OVER_SCROLL_NEVER);
        setAdapter(entries);
        setOnItemClickListener((parent, view, position, id) -> open(entries.getItem(position)));
    }

    void refresh() {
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
        apps.clear();
        apps.addAll(current);
        entries.notifyDataSetChanged();
    }

    private void open(Entry app) {
        try {
            host.startActivity(new Intent(app.intent)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED));
            host.overridePendingTransition(0, 0);
        } catch (ActivityNotFoundException | SecurityException unavailable) {
            Toast.makeText(host, R.string.desktop_app_unavailable, Toast.LENGTH_SHORT).show();
            refresh();
        }
    }

    private static final class Entry {
        final Intent intent;
        final String title;
        final ResolveInfo source;
        Drawable icon;

        Entry(Intent intent, String title, ResolveInfo source) {
            this.intent = intent;
            this.title = title;
            this.source = source;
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
            setBackground(NotebookUi.rounded(getResources().getDisplayMetrics().density, 8));
            icon = new ImageView(host);
            icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
            icon.setColorFilter(grayIcons);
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
            if (entry.icon == null) entry.icon = entry.source.loadIcon(packages);
            icon.setImageDrawable(entry.icon);
            title.setText(entry.title);
        }
    }

    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }
}
