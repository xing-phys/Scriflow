package org.eink.inkprobe.notebook;

import android.app.Activity;
import android.app.ActivityManager;
import android.content.ComponentName;
import android.content.Intent;

/** Keeps the system Home task separate from Scriflow's tools. */
final class NotebookDesktopTasks {
    private NotebookDesktopTasks() { }

    static void open(Activity home, Intent intent, boolean reuse) {
        intent.addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION);
        if (reuse) intent.addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
        ActivityManager manager = home.getSystemService(ActivityManager.class);
        if (manager != null) {
            for (ActivityManager.AppTask task : manager.getAppTasks()) {
                try {
                    ActivityManager.RecentTaskInfo info = task.getTaskInfo();
                    if (info == null || info.numActivities == 0 || !workspace(home, info)) continue;
                    task.startActivity(home, reuse ? NotebookDesktopToolLaunchActivity.prepare(home, intent) : intent, null);
                    return;
                } catch (IllegalArgumentException | SecurityException gone) {
                    // Recents can remove the task between the query and the launch.
                }
            }
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (NotebookSettings.hideFromRecents(home)) intent.addFlags(Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS);
        home.startActivity(intent);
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
