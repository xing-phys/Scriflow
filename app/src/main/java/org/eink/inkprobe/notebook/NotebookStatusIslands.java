package org.eink.inkprobe.notebook;

import android.app.Activity;
import android.graphics.Rect;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.TextView;
import java.util.EnumMap;

/** Two quiet windows above native ink, without reserving a header in the page. */
final class NotebookStatusIslands {
    enum Action { INSERT_FIGURE, INSERT_MARKDOWN, READING, INFORMATION, BACKGROUND, PASTE_FIGURE }
    interface ActionListener { void onAction(Action action); }
    interface Listener { void onBoundsChanged(Rect left, Rect right); }

    private final Activity activity;
    private final Listener listener;
    private final LinearLayout notebook, device, leftContent, rightContent;
    private final int homeSpace;
    private final PopupWindow leftWindow, rightWindow;
    private final Rect leftBounds = new Rect(), rightBounds = new Rect();
    private final NotebookIconButton undo, redo;
    private final NotebookDeviceStatus clock;
    private final NotebookButton more;
    private final LinearLayout actions;
    private final EnumMap<Action, NotebookIconButton> actionButtons = new EnumMap<>(Action.class);
    private int actionColumns, actionMask = -1;
    boolean hideDeviceWithoutNote, showHomeWithoutNote;
    private boolean zenMode, noteVisible = true;
    private View anchor;
    private final View.OnLayoutChangeListener layoutListener =
            (view, l, t, r, b, oldL, oldT, oldR, oldB) -> position();

    NotebookStatusIslands(Activity activity, NotebookButton noteName, NotebookIconButton previous,
                          NotebookButton pageLabel, NotebookIconButton next, NotebookButton zoom,
                          TextView saveState,
                          NotebookButton more, NotebookDeviceStatus deviceStatus,
                          NotebookIconButton undo, NotebookIconButton redo, ActionListener actionListener, Listener listener) {
        this.activity = activity;
        this.listener = listener;
        this.undo = undo; this.redo = redo;
        this.clock = deviceStatus;
        this.more = more;
        notebook = island();
        leftContent = new LinearLayout(activity); leftContent.setGravity(Gravity.TOP);
        rightContent = new LinearLayout(activity); rightContent.setGravity(Gravity.CENTER_VERTICAL);
        int homeWidth = dp(NotebookDesktopArtwork.HOME_WIDTH);
        LinearLayout.LayoutParams mark = new LinearLayout.LayoutParams(homeWidth, dp(NotebookDesktopArtwork.HEADER_ART_HEIGHT));
        mark.leftMargin = dp(NotebookDesktopArtwork.HEADER_INSET) - dp(8);
        mark.topMargin = dp(NotebookDesktopArtwork.HEADER_TOP) - dp(8);
        homeSpace = homeWidth + mark.leftMargin;
        leftContent.addView(NotebookDesktopArtwork.homeMark(activity, () -> NotebookDesktopTasks.returnHome(activity)), mark);
        LinearLayout top = new LinearLayout(activity); top.setGravity(Gravity.CENTER_VERTICAL);
        // Only the title shrinks on constrained screens; the other tap targets stay distinct.
        int height = dp(24);
        top.addView(noteName, new LinearLayout.LayoutParams(0, height, 1));
        top.addView(previous, new LinearLayout.LayoutParams(dp(28), height));
        top.addView(pageLabel, new LinearLayout.LayoutParams(-2, height));
        top.addView(next, new LinearLayout.LayoutParams(dp(28), height));
        top.addView(zoom, new LinearLayout.LayoutParams(-2, height));
        top.addView(more, new LinearLayout.LayoutParams(dp(28), height));
        for(View text:new View[]{noteName,pageLabel,zoom,more})text.setBackground(null);
        actions = new LinearLayout(activity); actions.setOrientation(LinearLayout.VERTICAL);
        addAction(Action.INSERT_FIGURE, NotebookIconDrawable.Icon.INSERT_FIGURE, "Insert figure", actionListener);
        addAction(Action.INSERT_MARKDOWN, NotebookIconDrawable.Icon.MARKDOWN, "Insert Markdown block", actionListener);
        addAction(Action.READING, NotebookIconDrawable.Icon.READING, "Reading view, PDF crop and contrast", actionListener);
        addAction(Action.INFORMATION, NotebookIconDrawable.Icon.INFORMATION, "Page information and PDF export", actionListener);
        addAction(Action.BACKGROUND, NotebookIconDrawable.Icon.PAPER_LINED, "Use lined background", actionListener);
        addAction(Action.PASTE_FIGURE, NotebookIconDrawable.Icon.PASTE, "Paste figure", actionListener);
        actions.setVisibility(View.GONE);
        notebook.addView(top, new LinearLayout.LayoutParams(-1, -2));
        notebook.addView(saveState, new LinearLayout.LayoutParams(-1, dp(24)));
        leftContent.addView(notebook,new LinearLayout.LayoutParams(-2,-2));
        LinearLayout.LayoutParams actionSpace=new LinearLayout.LayoutParams(-2,-2);
        actionSpace.leftMargin=dp(8);actionSpace.topMargin=dp(4);
        leftContent.addView(actions,actionSpace);
        device = island();
        for (NotebookIconButton button : new NotebookIconButton[]{redo, undo}) {
            button.setVisibility(View.GONE);
            LinearLayout.LayoutParams item = new LinearLayout.LayoutParams(dp(28), dp(28));
            item.rightMargin = dp(8); rightContent.addView(button, item);
        }
        device.addView(deviceStatus, new LinearLayout.LayoutParams(-2, height));
        rightContent.addView(device,new LinearLayout.LayoutParams(-2,-2));
        leftWindow = window(leftContent);
        rightWindow = window(rightContent);
    }

    private void addAction(Action action, NotebookIconDrawable.Icon icon, String label, ActionListener listener) {
        NotebookIconButton button = new NotebookIconButton(activity, icon, label);
        button.setTooltipText(label); button.setOnClickListener(v -> listener.onAction(action));
        actionButtons.put(action, button);
    }

    void showActions(boolean paper, boolean lined, boolean paste) {
        if (zenMode) return;
        NotebookIconButton background = actionButtons.get(Action.BACKGROUND);
        background.setIcon(lined ? NotebookIconDrawable.Icon.PAPER_BLANK : NotebookIconDrawable.Icon.PAPER_LINED);
        String label = lined ? "Use blank background" : "Use lined background";
        background.setContentDescription(label); background.setTooltipText(label);
        background.setVisibility(paper ? View.VISIBLE : View.GONE);
        actionButtons.get(Action.PASTE_FIGURE).setVisibility(paste ? View.VISIBLE : View.GONE);
        more.setVisibility(View.GONE);actions.setVisibility(View.VISIBLE); position();
    }

    boolean actionsShowing() { return actions.getVisibility() == View.VISIBLE; }

    boolean collapseActions() {
        if (!actionsShowing()) return false;
        actions.setVisibility(View.GONE);more.setVisibility(View.VISIBLE);position(); return true;
    }

    private int visibleActionCount() {
        int count = 0;
        for (NotebookIconButton button : actionButtons.values()) if (button.getVisibility() == View.VISIBLE) count++;
        return count;
    }

    /** Reserve a right-side lane for the circles; only the title can shrink. */
    private void layoutActions(int width){
        notebook.getLayoutParams().width=-2;
        if(!actionsShowing())return;
        int size=dp(28),gap=dp(6),space=dp(8),count=visibleActionCount();
        int desired=count*size+Math.max(0,count-1)*gap;
        int minimumBar=Math.min(dp(196),Math.max(1,width-space-size));
        int limit=Math.max(minimumBar,width-space-desired);
        notebook.measure(View.MeasureSpec.makeMeasureSpec(limit,View.MeasureSpec.AT_MOST),
            View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));
        int barWidth=Math.max(1,notebook.getMeasuredWidth());
        notebook.getLayoutParams().width=barWidth;
        wrapActions(Math.max(1,width-space-barWidth));
    }

    /** On narrow panes, additional rows stay in the lane to the right of the bar. */
    private void wrapActions(int width){
        if(!actionsShowing())return;
        int size=dp(28),gap=dp(6),mask=0;
        for(Action action:Action.values())if(actionButtons.get(action).getVisibility()==View.VISIBLE)mask|=1<<action.ordinal();
        int columns=Math.max(1,Math.min(visibleActionCount(),(width+gap)/(size+gap)));
        if(columns==actionColumns&&mask==actionMask)return;
        actionColumns=columns;actionMask=mask;
        for(NotebookIconButton button:actionButtons.values())if(button.getParent() instanceof LinearLayout)
            ((LinearLayout)button.getParent()).removeView(button);
        actions.removeAllViews();LinearLayout row=null;int index=0;
        for(NotebookIconButton button:actionButtons.values())if(button.getVisibility()==View.VISIBLE){
            if(index%columns==0){
                row=new LinearLayout(activity);row.setGravity(Gravity.CENTER_VERTICAL);
                LinearLayout.LayoutParams line=new LinearLayout.LayoutParams(-2,size);if(index>0)line.topMargin=gap;
                actions.addView(row,line);
            }
            LinearLayout.LayoutParams item=new LinearLayout.LayoutParams(size,size);if(index%columns!=0)item.leftMargin=gap;
            row.addView(button,item);index++;
        }
    }

    private LinearLayout island() {
        return NotebookUi.statusIsland(activity);
    }

    private PopupWindow window(View content) {
        PopupWindow result = new PopupWindow(content, 0, 0, false);
        // Keep both islands above split chat panels, but below floating chats.
        result.setWindowLayoutType(WindowManager.LayoutParams.TYPE_APPLICATION_SUB_PANEL);
        result.setTouchable(true);
        result.setOutsideTouchable(false);
        result.setFocusable(false);
        result.setInputMethodMode(PopupWindow.INPUT_METHOD_NEEDED);
        result.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING);
        result.setClippingEnabled(false);
        result.setIsLaidOutInScreen(true);
        result.setAnimationStyle(0);
        result.setEnterTransition(null);
        result.setExitTransition(null);
        result.setElevation(0f);
        return result;
    }

    void show(View value) {
        if (anchor != value) {
            if (anchor != null) anchor.removeOnLayoutChangeListener(layoutListener);
            anchor = value;
            anchor.addOnLayoutChangeListener(layoutListener);
        }
        position();
    }

    /** Newly shown note popups must stay below the shared app-level status. Keep existing ink holes intact. */
    void raise() {
        if (anchor == null) return;
        leftWindow.dismiss(); rightWindow.dismiss(); position();
    }

    /** Save failures can add a Retry line while native input is already stopped. */
    void refresh() { position(); }

    void setZenMode(boolean value) {
        zenMode = value;
        if (value) collapseActions();
        device.setPadding(dp(value ? 4 : 10), dp(value ? 2 : 4), dp(value ? 4 : 10), dp(value ? 2 : 4));
        clock.getLayoutParams().height = dp(value ? 18 : 24);
        clock.requestLayout();
        if (value) {
            undo.setVisibility(View.GONE); redo.setVisibility(View.GONE);
        }
        position();
    }

    /** Keep the device island while no notebook window is visible. */
    void setNoteVisible(boolean value) {
        if (noteVisible == value) return;
        noteVisible = value;
        notebook.setVisibility(value ? View.VISIBLE : View.GONE);
        if (!value) {
            actions.setVisibility(View.GONE); more.setVisibility(View.VISIBLE);
            undo.setVisibility(View.GONE); redo.setVisibility(View.GONE);
        }
        position();
    }

    void placeDeviceStatus(LinearLayout slot) {
        LinearLayout destination = slot == null ? device : slot;
        if (clock.getParent() == destination) return;
        if (clock.getParent() instanceof ViewGroup) ((ViewGroup) clock.getParent()).removeView(clock);
        destination.addView(clock, new LinearLayout.LayoutParams(-2, dp(24)));
        device.setVisibility(slot == null ? View.VISIBLE : View.GONE);
        position();
    }

    boolean historyMatches(boolean canUndo, boolean canRedo) {
        if (zenMode || !noteVisible) canUndo = canRedo = false;
        return (undo.getVisibility() == View.VISIBLE) == canUndo && (redo.getVisibility() == View.VISIBLE) == canRedo;
    }

    /** Called between native strokes; hidden actions occupy no space or touch target. */
    void history(boolean canUndo, boolean canRedo) {
        if (zenMode || !noteVisible) canUndo = canRedo = false;
        undo.setAvailable(canUndo); redo.setAvailable(canRedo);
        undo.setVisibility(canUndo ? View.VISIBLE : View.GONE);
        redo.setVisibility(canRedo ? View.VISIBLE : View.GONE);
        position();
    }

    private void position() {
        if (anchor == null || !anchor.isAttachedToWindow() || anchor.getWidth() < 1
                || anchor.getHeight() < 1) return;
        if (hideDeviceWithoutNote && !noteVisible) {
            leftWindow.dismiss(); rightWindow.dismiss();
            if (!leftBounds.isEmpty() || !rightBounds.isEmpty()) {
                leftBounds.setEmpty(); rightBounds.setEmpty(); listener.onBoundsChanged(new Rect(),new Rect());
            }
            return;
        }
        Rect available = new Rect();
        anchor.getWindowVisibleDisplayFrame(available);
        int[] origin = new int[2];
        anchor.getLocationOnScreen(origin);
        Rect page = new Rect(origin[0], origin[1], origin[0] + anchor.getWidth(), origin[1] + anchor.getHeight());
        if (!available.intersect(page)) available.set(page);
        int margin = Math.min(dp(8), Math.max(0, (available.width() - 1) / 2));
        available.inset(margin, Math.min(margin, Math.max(0, (available.height() - 1) / 2)));
        int unspecified = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED);
        rightContent.measure(View.MeasureSpec.makeMeasureSpec(available.width(), View.MeasureSpec.AT_MOST), unspecified);
        int rightWidth = rightContent.getMeasuredWidth();
        // On narrow windows keep the device island at the corner and move the notebook bar below it.
        int minimumLeftWidth = dp(224) + homeSpace;
        boolean hideLeft = zenMode || !noteVisible && !showHomeWithoutNote;
        boolean stacked = !hideLeft && available.width() < rightWidth + minimumLeftWidth + dp(8);
        int maximumLeftWidth = Math.max(1, stacked ? available.width() : available.width() - rightWidth - dp(8));
        if (hideLeft) leftBounds.setEmpty();
        else {
            layoutActions(Math.max(1, maximumLeftWidth - homeSpace));
            leftContent.measure(View.MeasureSpec.makeMeasureSpec(maximumLeftWidth, View.MeasureSpec.AT_MOST), unspecified);
            int leftWidth = Math.max(1, leftContent.getMeasuredWidth());
            leftBounds.set(available.left, available.top, available.left + leftWidth,
                available.top + leftContent.getMeasuredHeight());
        }
        if (stacked) leftBounds.offset(0, rightContent.getMeasuredHeight() + dp(8));
        int rightTop = available.top;
        if (rightWidth == 0) rightBounds.setEmpty();
        else rightBounds.set(available.right - rightWidth, rightTop, available.right,
            rightTop + rightContent.getMeasuredHeight());
        // Install both holes before either window becomes visible.
        listener.onBoundsChanged(new Rect(leftBounds), new Rect(rightBounds));
        if (hideLeft) leftWindow.dismiss();
        if (rightBounds.isEmpty()) rightWindow.dismiss();
        boolean leftShown = hideLeft || place(leftWindow, leftBounds);
        boolean rightShown = rightBounds.isEmpty() || place(rightWindow, rightBounds);
        if (!leftShown || !rightShown) {
            if (!leftShown) leftBounds.setEmpty();
            if (!rightShown) rightBounds.setEmpty();
            listener.onBoundsChanged(new Rect(leftBounds), new Rect(rightBounds));
        }
    }

    private boolean place(PopupWindow window, Rect bounds) {
        if (window.isShowing()) {
            window.update(bounds.left, bounds.top, bounds.width(), bounds.height());
            return true;
        }
        window.setWidth(bounds.width()); window.setHeight(bounds.height());
        return NotebookPopupHost.show(window, anchor, Gravity.TOP | Gravity.LEFT, bounds.left, bounds.top);
    }

    void hide() {
        if (anchor != null) anchor.removeOnLayoutChangeListener(layoutListener);
        anchor = null;
        collapseActions();
        leftWindow.dismiss(); rightWindow.dismiss();
        leftBounds.setEmpty(); rightBounds.setEmpty();
        listener.onBoundsChanged(new Rect(), new Rect());
    }

    private int dp(int value) {
        return Math.round(value * activity.getResources().getDisplayMetrics().density);
    }
}
