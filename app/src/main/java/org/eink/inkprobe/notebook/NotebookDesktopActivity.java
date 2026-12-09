package org.eink.inkprobe.notebook;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.role.RoleManager;
import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.Configuration;
import android.graphics.Color;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.Toast;
import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;
import org.eink.inkprobe.R;

/** The system Home task. Scriflow tools open in the regular app task. */
public final class NotebookDesktopActivity extends NotebookDisplayActivity {
    private enum Page { HOME, APPS }

    private final NotebookAiLaunchMenu chats = new NotebookAiLaunchMenu(this);
    private NotebookDesktopUi ui;
    private NotebookDesktopDashboard dashboard;
    private NotebookDesktopApps apps;
    private NotebookButton homeDot, appsDot;
    private NotebookIconButton floatingBubble;
    private Page page;
    private boolean foreground, openingNote;
    private int noteRequest;
    private boolean trackingSwipe, consumedSwipe, swipeOpensApps;
    private float touchX, touchY;
    private final BroadcastReceiver packageChanges = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            apps.invalidateCatalog();
            if (!foreground) return;
            if (page == Page.APPS) apps.refresh();
            else dashboard.refreshRecentApps();
        }
    };

    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        getWindow().setWindowAnimations(0);
        ui = new NotebookDesktopUi(this);
        LinearLayout root = ui.column();
        root.setBackgroundColor(NotebookDesktopUi.PAPER);
        LinearLayout pageIndicator = ui.row();
        homeDot = pageDot(R.string.desktop_home, Page.HOME);
        appsDot = pageDot(R.string.desktop_apps, Page.APPS);
        pageIndicator.addView(homeDot, new LinearLayout.LayoutParams(ui.dp(38), -1));
        pageIndicator.addView(appsDot, new LinearLayout.LayoutParams(ui.dp(38), -1));
        addWorkspaceHeader(root, pageIndicator);

        apps = new NotebookDesktopApps(this, () -> { }, this::refreshRecentApps);
        dashboard = new NotebookDesktopDashboard(this, apps, saved);
        IntentFilter filter = new IntentFilter(Intent.ACTION_PACKAGE_ADDED);
        filter.addAction(Intent.ACTION_PACKAGE_REMOVED);
        filter.addAction(Intent.ACTION_PACKAGE_CHANGED);
        filter.addDataScheme("package");
        registerReceiver(packageChanges, filter);
        FrameLayout content = new FrameLayout(this);
        content.addView(dashboard, new FrameLayout.LayoutParams(-1, -1));
        content.addView(apps, new FrameLayout.LayoutParams(-1, -1));
        root.addView(content, new LinearLayout.LayoutParams(-1, 0, 1));

        if (NotebookDesktopFloatingService.supported(this)) {
            int size = ui.dp(38);
            floatingBubble = ui.iconButton(NotebookIconDrawable.Icon.TABS,
                R.string.desktop_float_minimized, this::showMinimizedApps);
            floatingBubble.setVisibility(View.GONE);
            if (getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE) {
                LinearLayout.LayoutParams bubble = new LinearLayout.LayoutParams(size, size);
                bubble.gravity = Gravity.CENTER_VERTICAL;
                pageIndicator.addView(floatingBubble, bubble);
                setContentView(root);
            } else {
                FrameLayout desktop = new FrameLayout(this);
                desktop.addView(root, new FrameLayout.LayoutParams(-1, -1));
                FrameLayout.LayoutParams dock = new FrameLayout.LayoutParams(size, size, Gravity.END | Gravity.CENTER_VERTICAL);
                dock.setMarginEnd(ui.dp(5));
                desktop.addView(floatingBubble, dock);
                setContentView(desktop);
            }
            NotebookDesktopFloatingService.attachDesktop(this);
        } else setContentView(root);
        boolean showApps = saved != null && saved.getBoolean("desktop-apps", saved.getInt("desktop-page") == 2);
        showPage(showApps ? Page.APPS : Page.HOME);
    }

    private NotebookButton pageDot(int label, Page destination) {
        NotebookButton dot = new NotebookButton(this);
        dot.setBackgroundColor(NotebookDesktopUi.PAPER);
        dot.setTextSize(14);
        dot.setGravity(Gravity.CENTER);
        dot.setContentDescription(getString(R.string.desktop_show_page, getString(label)));
        dot.setOnClickListener(view -> {
            if (destination == Page.APPS) openApps();
            else showPage(destination);
        });
        return dot;
    }

    @Override protected void onResume() {
        super.onResume();
        foreground = true;
        refreshPage();
        refreshFloatingBubble();
    }

    @Override protected void onPause() {
        foreground = false;
        cancelOpeningNote();
        dashboard.hide();
        chats.close();
        super.onPause();
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putBoolean("desktop-apps", page == Page.APPS);
        dashboard.save(state);
    }

    @Override protected void onDestroy() {
        unregisterReceiver(packageChanges);
        NotebookDesktopFloatingService.detachDesktop(this);
        super.onDestroy();
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (Intent.ACTION_MAIN.equals(intent.getAction()) && intent.hasCategory(Intent.CATEGORY_HOME)) {
            NotebookDesktopFloatingService service = NotebookDesktopFloatingService.connected();
            if (service != null) service.homeShown();
            if (page != Page.HOME) showPage(Page.HOME);
            else if (foreground) dashboard.show();
        }
    }

    @Override public void onBackPressed() { showPage(Page.HOME); }

    @Override protected void openAppSettings() { openTool(NotebookSettingsActivity.class); }

    @Override public boolean dispatchTouchEvent(MotionEvent event) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            consumedSwipe = false;
            int tool = event.getToolType(0);
            trackingSwipe = tool == MotionEvent.TOOL_TYPE_FINGER
                || tool == MotionEvent.TOOL_TYPE_UNKNOWN && event.isFromSource(InputDevice.SOURCE_TOUCHSCREEN);
            if (trackingSwipe && page == Page.HOME && dashboard.scrollsRecentAppsAt(event.getRawX(), event.getRawY()))
                trackingSwipe = false;
            touchX = event.getX();
            touchY = event.getY();
            NotebookDesktopFloatingService service = NotebookDesktopFloatingService.connected();
            swipeOpensApps = page == Page.HOME || service != null && service.hasFloatingWindows();
        } else if (action == MotionEvent.ACTION_POINTER_DOWN || action == MotionEvent.ACTION_CANCEL) {
            trackingSwipe = false;
        }
        float dx = event.getX() - touchX;
        if (trackingSwipe && !consumedSwipe && action == MotionEvent.ACTION_MOVE) {
            float dy = Math.abs(event.getY() - touchY);
            float slop = Math.max(ui.dp(14), ViewConfiguration.get(this).getScaledTouchSlop());
            if (Math.abs(dx) > slop && Math.abs(dx) > 1.35f * dy) {
                boolean towardOtherPage = dx < 0 ? swipeOpensApps : page == Page.APPS;
                if (towardOtherPage) {
                    MotionEvent cancel = MotionEvent.obtain(event);
                    cancel.setAction(MotionEvent.ACTION_CANCEL);
                    super.dispatchTouchEvent(cancel);
                    cancel.recycle();
                    consumedSwipe = true;
                } else trackingSwipe = false;
            } else if (dy > slop && dy >= Math.abs(dx)) {
                trackingSwipe = false;
            }
        }
        if (!consumedSwipe) return super.dispatchTouchEvent(event);
        if (action == MotionEvent.ACTION_UP) {
            if (trackingSwipe && Math.abs(dx) >= ui.dp(52)) {
                if (swipeOpensApps && dx < 0) openApps();
                else if (page == Page.APPS && dx > 0) showPage(Page.HOME);
            }
            trackingSwipe = false;
            consumedSwipe = false;
        } else if (action == MotionEvent.ACTION_CANCEL) consumedSwipe = false;
        return true;
    }

    private void openApps() {
        showPage(Page.APPS);
        NotebookDesktopFloatingService service = NotebookDesktopFloatingService.connected();
        if (service != null) service.showApps(this);
    }

    private void showPage(Page destination) {
        if (page == destination) return;
        if (page == Page.HOME) {
            cancelOpeningNote();
            dashboard.hide();
        }
        page = destination;
        dashboard.setVisibility(page == Page.HOME ? View.VISIBLE : View.GONE);
        apps.setVisibility(page == Page.APPS ? View.VISIBLE : View.GONE);
        homeDot.setSelected(page == Page.HOME);
        homeDot.setText(page == Page.HOME ? "●" : "○");
        appsDot.setSelected(page == Page.APPS);
        appsDot.setText(page == Page.APPS ? "●" : "○");
        if (foreground) refreshPage();
    }

    private void refreshPage() {
        if (page == Page.HOME) dashboard.show();
        if (page == Page.APPS) apps.refresh();
    }

    private void refreshRecentApps() {
        if (foreground && page == Page.HOME) dashboard.refreshRecentApps();
    }

    void refreshFloatingBubble() {
        if (floatingBubble == null) return;
        NotebookDesktopFloatingService service = NotebookDesktopFloatingService.connected();
        List<NotebookDesktopFloatingService.App> minimized = service == null ? Collections.emptyList() : service.minimizedApps();
        floatingBubble.setVisibility(minimized.isEmpty() ? View.GONE : View.VISIBLE);
        if (minimized.isEmpty()) return;
        NotebookDesktopFloatingService.App top = minimized.get(minimized.size() - 1);
        floatingBubble.setContentDescription(minimized.size() == 1
            ? getString(R.string.desktop_float_restore, top.title) : getString(R.string.desktop_float_minimized));
    }

    private void showMinimizedApps() {
        NotebookDesktopFloatingService service = NotebookDesktopFloatingService.connected();
        if (service == null) return;
        List<NotebookDesktopFloatingService.App> minimized = service.minimizedApps();
        if (minimized.size() == 1) {
            NotebookDesktopFloatingService.App app = minimized.get(0);
            service.open(app.intent, app.title);
        } else if (minimized.size() > 1) {
            String[] titles = minimized.stream().map(app -> app.title).toArray(String[]::new);
            AlertDialog picker = new AlertDialog.Builder(this).setTitle(R.string.desktop_float_minimized)
                .setItems(titles, (ignored, index) -> {
                    NotebookDesktopFloatingService.App app = minimized.get(index);
                    service.open(app.intent, app.title);
                }).setNegativeButton(android.R.string.cancel, null).create();
            NotebookUi.show(picker);
        }
    }

    void openRecentNote(int id) {
        openNote(callback -> NotebookSession.get(this).openNotebook(id, callback), R.string.desktop_note_unavailable);
    }

    void newNote() {
        openNote(callback -> NotebookSession.get(this).createNotebook(NotebookDefaultName.now(), callback),
            R.string.desktop_note_create_failed);
    }

    private void openNote(Consumer<NotebookSession.Callback> requestNote, int failureMessage) {
        if (!foreground || page != Page.HOME || openingNote) return;
        openingNote = true;
        int request = ++noteRequest;
        requestNote.accept((note, error) -> {
            if (request != noteRequest) return;
            openingNote = false;
            if (error == null) openTool(NotebookActivity.class);
            else {
                Toast.makeText(this, failureMessage, Toast.LENGTH_SHORT).show();
                dashboard.refreshRecentNotes();
            }
        });
    }

    private void cancelOpeningNote() {
        ++noteRequest;
        openingNote = false;
    }

    void openTool(Class<? extends Activity> tool) {
        NotebookDesktopTasks.open(this, new Intent(this, tool), true);
    }

    void openWorkspace(Intent intent) {
        NotebookDesktopTasks.open(this, intent, false);
    }

    void openAiChat() {
        NotebookDesktopTasks.open(this, new Intent(this, NotebookAiActivity.class).putExtra("aiLaunch", "new"), true);
    }

    void openChatChooser(View anchor) {
        chats.show(anchor, () -> foreground && page == Page.HOME, this::openWorkspace);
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
}
