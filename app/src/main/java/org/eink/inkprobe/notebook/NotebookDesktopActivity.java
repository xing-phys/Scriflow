package org.eink.inkprobe.notebook;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.role.RoleManager;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Typeface;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import java.util.EnumMap;
import org.eink.inkprobe.R;

/** The system Home task. The Bookshelf shortcut opens the existing library inside it. */
public final class NotebookDesktopActivity extends NotebookLibraryActivity {
    // Keep the saved ordinals from the first launcher alpha.
    private enum Page { HOME, BOOKSHELF, APPS }

    private final EnumMap<Page, View> pages = new EnumMap<>(Page.class);
    private NotebookDesktopUi ui;
    private NotebookDesktopDashboard dashboard;
    private NotebookDesktopApps apps;
    private TextView heading;
    private NotebookIconButton back;
    private NotebookButton homeDot, appsDot;
    private LinearLayout pageIndicator;
    private Page page;
    private boolean foreground, openingNote;
    private int noteRequest;
    private boolean trackingSwipe, consumedSwipe;
    private float touchX, touchY;

    @Override protected boolean isDesktop() { return true; }

    @Override protected View withBookshelf(View bookshelf, Bundle saved) {
        ui = new NotebookDesktopUi(this);
        LinearLayout root = ui.column();
        root.setBackgroundColor(NotebookDesktopUi.PAPER);

        LinearLayout header = ui.row();
        header.setPaddingRelative(ui.dp(22), 0, ui.dp(22), 0);
        back = ui.iconButton(NotebookIconDrawable.Icon.PREVIOUS, R.string.desktop_home, this::onBackPressed);
        header.addView(back, new LinearLayout.LayoutParams(ui.dp(44), ui.dp(44)));
        heading = ui.text(getString(R.string.app_name), 25);
        heading.setTypeface(Typeface.create("serif", Typeface.BOLD));
        heading.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        heading.setAccessibilityHeading(true);
        header.addView(heading, new LinearLayout.LayoutParams(0, ui.dp(57), 1));
        header.addView(ui.action(R.string.desktop_default_home, NotebookIconDrawable.Icon.SETTINGS,
            () -> chooseHome(this)), new LinearLayout.LayoutParams(-2, ui.dp(42)));
        root.addView(header);
        root.addView(ui.rule());

        apps = new NotebookDesktopApps(this);
        dashboard = new NotebookDesktopDashboard(this, apps, () -> showPage(Page.BOOKSHELF),
            this::openWorkspace, this::openRecentNote, saved);
        pages.put(Page.HOME, dashboard);
        pages.put(Page.BOOKSHELF, bookshelf);
        pages.put(Page.APPS, apps);
        FrameLayout content = new FrameLayout(this);
        for (View view : pages.values()) content.addView(view, new FrameLayout.LayoutParams(-1, -1));
        root.addView(content, new LinearLayout.LayoutParams(-1, 0, 1));

        pageIndicator = ui.row();
        pageIndicator.setGravity(Gravity.CENTER);
        homeDot = pageDot(R.string.desktop_home, Page.HOME);
        appsDot = pageDot(R.string.desktop_apps, Page.APPS);
        pageIndicator.addView(homeDot, new LinearLayout.LayoutParams(ui.dp(44), -1));
        pageIndicator.addView(appsDot, new LinearLayout.LayoutParams(ui.dp(44), -1));
        root.addView(pageIndicator, new LinearLayout.LayoutParams(-1, ui.dp(44)));
        showPage(saved == null ? Page.HOME : Page.values()[saved.getInt("desktop-page")]);
        return root;
    }

    private NotebookButton pageDot(int label, Page destination) {
        NotebookButton dot = new NotebookButton(this);
        dot.setBackgroundColor(NotebookDesktopUi.PAPER);
        dot.setTextSize(14);
        dot.setGravity(Gravity.CENTER);
        dot.setContentDescription(getString(R.string.desktop_show_page, getString(label)));
        dot.setOnClickListener(view -> showPage(destination));
        return dot;
    }

    @Override protected void onResume() {
        super.onResume();
        foreground = true;
        refreshPage();
    }

    @Override protected void onPause() {
        foreground = false;
        cancelOpeningNote();
        dashboard.hide();
        super.onPause();
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putInt("desktop-page", page.ordinal());
        dashboard.save(state);
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (Intent.ACTION_MAIN.equals(intent.getAction()) && intent.hasCategory(Intent.CATEGORY_HOME)) {
            if (page != Page.HOME) showPage(Page.HOME);
            else if (foreground) dashboard.refresh();
        }
    }

    @Override public void onBackPressed() {
        if (page == Page.BOOKSHELF) super.onBackPressed();
        else showPage(Page.HOME);
    }

    @Override protected void leaveBookshelf() { showPage(Page.HOME); }

    @Override public boolean dispatchTouchEvent(MotionEvent event) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            consumedSwipe = false;
            int tool = event.getToolType(0);
            trackingSwipe = page != Page.BOOKSHELF && (tool == MotionEvent.TOOL_TYPE_FINGER
                || tool == MotionEvent.TOOL_TYPE_UNKNOWN && event.isFromSource(InputDevice.SOURCE_TOUCHSCREEN));
            touchX = event.getX();
            touchY = event.getY();
        } else if (action == MotionEvent.ACTION_POINTER_DOWN || action == MotionEvent.ACTION_CANCEL) {
            trackingSwipe = false;
        }
        float dx = event.getX() - touchX;
        if (trackingSwipe && !consumedSwipe && action == MotionEvent.ACTION_MOVE) {
            float dy = Math.abs(event.getY() - touchY);
            float slop = Math.max(ui.dp(14), ViewConfiguration.get(this).getScaledTouchSlop());
            if (Math.abs(dx) > slop && Math.abs(dx) > 1.35f * dy) {
                boolean towardOtherPage = page == Page.HOME ? dx < 0 : dx > 0;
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
                if (page == Page.HOME && dx < 0) showPage(Page.APPS);
                else if (page == Page.APPS && dx > 0) showPage(Page.HOME);
            }
            trackingSwipe = false;
            consumedSwipe = false;
        } else if (action == MotionEvent.ACTION_CANCEL) consumedSwipe = false;
        return true;
    }

    private void showPage(Page destination) {
        if (page == destination) return;
        if (page == Page.HOME) {
            cancelOpeningNote();
            dashboard.hide();
        }
        page = destination;
        for (Page item : Page.values()) pages.get(item).setVisibility(item == page ? View.VISIBLE : View.GONE);
        back.setVisibility(page == Page.BOOKSHELF ? View.VISIBLE : View.GONE);
        pageIndicator.setVisibility(page == Page.BOOKSHELF ? View.GONE : View.VISIBLE);
        heading.setText(page == Page.APPS ? R.string.desktop_apps
            : page == Page.BOOKSHELF ? R.string.desktop_bookshelf : R.string.app_name);
        homeDot.setSelected(page == Page.HOME);
        homeDot.setText(page == Page.HOME ? "●" : "○");
        appsDot.setSelected(page == Page.APPS);
        appsDot.setText(page == Page.APPS ? "●" : "○");
        setBookshelfVisible(page == Page.BOOKSHELF);
        if (foreground) refreshPage();
    }

    private void refreshPage() {
        if (page == Page.HOME) dashboard.refresh();
        if (page == Page.APPS) apps.refresh();
    }

    private void openRecentNote(int id) {
        if (!foreground || page != Page.HOME || openingNote) return;
        openingNote = true;
        int request = ++noteRequest;
        NotebookSession.get(this).openNotebook(id, (note, error) -> {
            if (request != noteRequest) return;
            openingNote = false;
            if (error == null) openWorkspace(new Intent(this, NotebookActivity.class));
            else {
                Toast.makeText(this, R.string.desktop_note_unavailable, Toast.LENGTH_SHORT).show();
                dashboard.refresh();
            }
        });
    }

    private void cancelOpeningNote() {
        ++noteRequest;
        openingNote = false;
    }

    void openChatChooser(View anchor) {
        chooseAiChat(anchor, () -> foreground && page == Page.HOME);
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
