package org.eink.inkprobe.notebook;

import android.app.Activity;
import android.app.ActivityManager;
import android.content.ComponentName;
import android.content.Intent;
import android.net.Uri;

/** Keeps the system Home task separate from Scriflow's tools. */
final class NotebookDesktopTasks {
    private static final String FROM_HOME = "desktopTool";
    static final String SHELF_PARENT = "scriflowShelfParent";
    private NotebookDesktopTasks() { }

    static void open(Activity home, Intent intent, boolean reuseTool) {
        intent.putExtra(FROM_HOME, true);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_DOCUMENT);
        if (reuseTool) {
            // The data key separates these roots from tasks left by older versions.
            intent.setData(Uri.fromParts("scriflow", intent.getComponent().getClassName(), null));
        } else {
            // Document identity lets an existing reader reopen without matching a different book.
            String identity = intent.getStringExtra("book");
            if (identity != null) intent.setData(Uri.fromParts("scriflow", identity, null));
            else intent.addFlags(Intent.FLAG_ACTIVITY_MULTIPLE_TASK);
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_TASK_ON_HOME | Intent.FLAG_ACTIVITY_NO_ANIMATION);
        if (NotebookSettings.hideFromRecents(home)) intent.addFlags(Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS);
        home.startActivity(intent);
    }

    static boolean fromHome(Activity activity) { return activity.getIntent().getBooleanExtra(FROM_HOME, false); }

    static void returnHome(Activity activity) {
        Intent home = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            .setClass(activity, NotebookDesktopActivity.class)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION);
        activity.startActivity(home);
    }

    static void backToShelf(Activity activity, Class<? extends Activity> shelf) {
        if (activity.isFinishing()) return;
        if (activity.isTaskRoot() || !shelf.getName().equals(activity.getIntent().getStringExtra(SHELF_PARENT))) {
            open(activity, new Intent(activity, shelf), true);
        }
        activity.finish();
        activity.overridePendingTransition(0, 0);
    }

    static void updateRecents(Activity activity, boolean allTasks) {
        ActivityManager manager = activity.getSystemService(ActivityManager.class);
        if (manager == null) return;
        boolean hide = NotebookSettings.hideFromRecents(activity);
        for (ActivityManager.AppTask task : manager.getAppTasks()) {
            try {
                ActivityManager.RecentTaskInfo info = task.getTaskInfo();
                if (info == null || (!allTasks && info.taskId != activity.getTaskId()) || !workspace(activity, info)) continue;
                boolean excluded = (info.baseIntent.getFlags() & Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS) != 0;
                if (excluded != hide) task.setExcludeFromRecents(hide);
            } catch (IllegalArgumentException | SecurityException gone) {
                // A task may have closed while the user was changing the setting.
            }
        }
    }

    private static boolean workspace(Activity activity, ActivityManager.RecentTaskInfo info) {
        if (info.baseIntent == null) return false;
        ComponentName base = info.baseIntent.getComponent();
        if (base == null) base = info.baseActivity;
        if (base == null || !activity.getPackageName().equals(base.getPackageName())) return false;
        String name = base.getClassName();
        return !NotebookDesktopActivity.class.getName().equals(name)
            && !NotebookDesktopFloatingLaunchActivity.class.getName().equals(name);
    }
}
