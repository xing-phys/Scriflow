package org.eink.inkprobe.notebook;

import android.app.AlertDialog;
import android.graphics.Rect;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.PopupWindow;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;

/** Browser and ebook companions surround the existing note/chat workspace. */
final class NotebookDocumentWindows {
    interface Document {
        View view();
        String title();
        void active(boolean active);
        void close();
        void save(Bundle state);
    }

    private final NotebookActivity host;
    private final FrameLayout root, background;
    private final NotebookWorkspace geometry = new NotebookWorkspace();
    private final LinkedHashMap<Integer, Window> windows = new LinkedHashMap<>();
    private boolean resumed;
    private NotebookMicrophone microphone;
    private int nextId = 1;
    private Window front;
    private final Runnable clearBrowserWindows = () -> {
        for (Window window : new ArrayList<>(windows.values())) if (!window.state.containsKey("book")) window.remove();
    };

    NotebookDocumentWindows(NotebookActivity host, FrameLayout background, Bundle saved) {
        this.host = host;
        this.background = background;
        NotebookBrowserData.owner(clearBrowserWindows);
        root = new FrameLayout(host);
        root.addView(background, new FrameLayout.LayoutParams(-1, -1));
        geometry.setExternalBase(true);
        if (saved != null) {
            geometry.restore(saved.getString("layout"));
            for (NotebookWorkspace.Pane pane : new ArrayList<>(geometry.panes())) {
                Bundle state = saved.getBundle(Integer.toString(pane.notebookId));
                if (state == null || state.getString("book") == null &&
                        saved.getLong("browserRevision") != NotebookBrowserData.revision(host)) {
                    geometry.close(pane);
                    continue;
                }
                windows.put(pane.notebookId, new Window(pane, state));
                nextId = Math.max(nextId, pane.notebookId + 1);
            }
        }
        root.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob) -> layout());
    }

    FrameLayout root() { return root; }
    boolean hasWindows() { return !windows.isEmpty(); }

    void chooser() {
        List<String> names = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();
        names.add("Note"); actions.add(host::chooseWindowNote);
        names.add("Ebook"); actions.add(this::books);
        names.add("AI chat"); actions.add(host::chooseWindowChat);
        names.add("Browser"); actions.add(() -> address(null, this::openWeb));
        host.addMinimizedWindowChoices(names,actions);
        for (Window window : windows.values()) {
            names.add((window.pane.collapsed ? "Restore · " : "Show · ") + window.title());
            actions.add(() -> {
                window.pane.collapsed = false;
                geometry.place(window.pane, window.pane.position);
                window.raise();
                layout();
            });
        }
        NotebookUi.show(new AlertDialog.Builder(host).setTitle("Open workspace window")
            .setItems(names.toArray(new String[0]), (d,i) -> actions.get(i).run())
            .setNegativeButton("Cancel",null).create());
    }

    void address(String current, java.util.function.Consumer<String> opened) {
        android.widget.EditText field = new android.widget.EditText(host);
        field.setSingleLine(); field.setSelectAllOnFocus(true); field.setHint("Search or enter a website");
        field.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_URI);
        field.setText(current);
        AlertDialog dialog = new AlertDialog.Builder(host).setTitle("Website address").setView(field)
            .setPositiveButton("Open", null).setNegativeButton("Cancel",null).create();
        NotebookUi.show(dialog);
        Runnable go = () -> {
            try {
                String url = NotebookBrowserAddress.destination(field.getText().toString(),
                    host.getSharedPreferences("browser-data", 0).getInt("search",0));
                dialog.dismiss(); opened.accept(url);
            } catch (IllegalArgumentException error) { field.setError(error.getMessage()); }
        };
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> go.run());
        field.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_GO);
        field.setOnEditorActionListener((v,id,event) -> { if (id != android.view.inputmethod.EditorInfo.IME_ACTION_GO) return false; go.run(); return true; });
    }

    private void books() {
        NotebookEbookStore store = new NotebookEbookStore(host.getFilesDir());
        NotebookEbookTasks.run(store::list, (entries, error) -> {
            if (!resumed || host.isFinishing()) return;
            if (error != null) { notice(error.getMessage()); return; }
            List<NotebookEbookStore.Book> choices = new ArrayList<>();
            List<String> names = new ArrayList<>();
            for (NotebookEbookStore.Book book : entries) {
                if (book.trashed || book.id.equals(host.baseBook())) continue;
                boolean open = false;
                for (Window window : windows.values()) if (book.id.equals(window.state.getString("book"))) open = true;
                if (!open) { choices.add(book); names.add(book.title); }
            }
            if (choices.isEmpty()) { notice("No other ebooks available. Import a book in Ebooks."); return; }
            NotebookUi.show(new AlertDialog.Builder(host).setTitle("Open ebook")
                .setItems(names.toArray(new String[0]), (d,i) -> {
                    NotebookEbookStore.Book book = choices.get(i);
                    Bundle state = new Bundle(); state.putString("book", book.id); state.putString("title", book.title);
                    add(state);
                }).setNegativeButton("Cancel",null).create());
        });
    }

    void openWeb(String url) {
        if (NotebookBrowserData.clearing()) { notice("Browser data is being cleared. Try again in a moment."); return; }
        Bundle state = new Bundle(); state.putString("url",url); add(state);
    }

    private void add(Bundle state) {
        NotebookWorkspace.Pane pane = geometry.add(nextId++, NotebookWorkspace.Position.FLOATING);
        // Stagger companions clear of the corner status and the first floating note.
        pane.x = .35f + (windows.size() % 4) * .12f;
        pane.y = .25f + (windows.size() % 5) * .09f;
        windows.put(pane.notebookId, new Window(pane,state));
        layout();
    }

    NotebookMicrophone microphone() {
        if (microphone == null) {
            microphone = new NotebookMicrophone(host);
            microphone.resumed(resumed);
        }
        return microphone;
    }
    boolean permissionResult(int code) { return microphone != null && microphone.permissionResult(code); }
    void active(boolean value) {
        resumed = value;
        if (microphone != null) microphone.resumed(value);
        if (value) root.post(this::layout);
        else for (Window window : windows.values()) window.hide();
    }
    void close() {
        NotebookBrowserData.removeOwner(clearBrowserWindows);
        if (microphone != null) microphone.close();
        resumed = false;
        for (Window window : new ArrayList<>(windows.values())) window.remove();
    }
    Bundle save() {
        Bundle saved = new Bundle();
        saved.putLong("browserRevision", NotebookBrowserData.revision(host));
        saved.putString("layout",geometry.encode());
        for (Window window : windows.values()) {
            if (window.document != null) window.document.save(window.state);
            saved.putBundle(Integer.toString(window.pane.notebookId),new Bundle(window.state));
        }
        return saved;
    }
    void appendDebug(org.json.JSONObject result) throws org.json.JSONException {
        org.json.JSONArray items = new org.json.JSONArray();
        for (Window window : windows.values()) {
            Rect box = window.bounds;
            items.put(new org.json.JSONObject().put("title",window.title()).put("kind",window.state.containsKey("book") ? "ebook" : "browser")
                .put("visible",window.popup.isShowing()).put("position",window.pane.position.name())
                .put("x",box.left).put("y",box.top).put("width",box.width()).put("height",box.height()));
        }
        result.put("documentWindows",items).put("workspaceWidth",background.getWidth()).put("workspaceHeight",background.getHeight());
    }

    void anotherWindowRaised() { front = null; }

    void exclusions(List<Rect> bounds) {
        for (Window window : windows.values()) if (window.popup.isShowing() && window.order >= host.editorWindowOrder()) bounds.add(new Rect(window.bounds));
    }

    private void layout() {
        if (!resumed || !root.isAttachedToWindow() || root.getWidth() == 0 || root.getHeight() == 0) return;
        NotebookWorkspace.Box box = geometry.backgroundBox(root.getWidth(), root.getHeight());
        FrameLayout.LayoutParams old = (FrameLayout.LayoutParams)background.getLayoutParams();
        int width = box.width == root.getWidth() ? -1 : box.width;
        int height = box.height == root.getHeight() ? -1 : box.height;
        if (old.width != width || old.height != height || old.leftMargin != box.x || old.topMargin != box.y) {
            FrameLayout.LayoutParams size = new FrameLayout.LayoutParams(width,height);
            size.leftMargin = box.x; size.topMargin = box.y; background.setLayoutParams(size);
        }
        for (Window window : new ArrayList<>(windows.values())) window.position();
        host.documentBoundsChanged();
    }
    private void notice(String text) { Toast.makeText(host,text,Toast.LENGTH_LONG).show(); }

    private final class Window implements NotebookWindowControls.Listener {
        final NotebookWorkspace.Pane pane;
        final Bundle state;
        final Rect bounds = new Rect();
        long order;
        final FrameLayout frame = new FrameLayout(host) {
            @Override public boolean dispatchTouchEvent(android.view.MotionEvent event) {
                boolean handled = super.dispatchTouchEvent(event);
                if (event.getActionMasked() == android.view.MotionEvent.ACTION_UP && front != Window.this && ready()) {
                    post(() -> {
                        if (ready() && popup.isShowing() && frame.hasWindowFocus() && front != Window.this) {
                            raise(); position();
                        }
                    });
                }
                return handled;
            }
        };
        final PopupWindow popup = new PopupWindow(frame, 1, 1, true);
        final NotebookWindowControls controls;
        Document document;
        boolean hiding, visible;

        Window(NotebookWorkspace.Pane pane, Bundle state) {
            this.pane = pane; this.state = state;
            int border = Math.round(host.getResources().getDisplayMetrics().density);
            frame.setPadding(border,border,border,border);
            frame.setBackground(NotebookUi.rounded(host.getResources().getDisplayMetrics().density, 5));
            frame.setClipToOutline(true);
            popup.setWindowLayoutType(WindowManager.LayoutParams.TYPE_APPLICATION_SUB_PANEL);
            popup.setTouchModal(false); popup.setOutsideTouchable(false);
            popup.setIsLaidOutInScreen(true); popup.setAnimationStyle(0);
            popup.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING);
            popup.setOnDismissListener(() -> {
                if (!hiding && resumed && windows.containsKey(pane.notebookId)) minimize();
            });
            controls = new NotebookWindowControls(host, root, frame, geometry, pane, this, state.containsKey("book") ? "Ebook" : "Browser");
            frame.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob) -> controls.presented());
        }
        String title() { return document == null ? state.getString("title",state.getString("url","Browser")) : document.title(); }
        public void position() {
            if (!ready()) { hide(); return; }
            if (document == null) {
                try {
                    document = state.containsKey("book") ? new NotebookBookWindow(host, state, NotebookDocumentWindows.this::openWeb)
                        : new NotebookWebWindow(host, state, NotebookDocumentWindows.this::address, this::remove);
                } catch (RuntimeException error) { notice("Could not open this window."); remove(); return; }
                FrameLayout.LayoutParams fill = new FrameLayout.LayoutParams(-1,-1);
                fill.bottomMargin = Math.round(32 * host.getResources().getDisplayMetrics().density);
                frame.addView(document.view(),0,fill);
            }
            NotebookWorkspace.Box box = geometry.box(pane,root.getWidth(),root.getHeight());
            int[] origin = new int[2]; root.getLocationOnScreen(origin);
            int x = origin[0]+box.x, y = origin[1]+box.y;
            bounds.set(x,y,x+box.width,y+box.height);
            if (popup.isShowing()) popup.update(x,y,box.width,box.height);
            else {
                popup.setWidth(box.width); popup.setHeight(box.height);
                if (!NotebookPopupHost.show(popup,root,Gravity.TOP|Gravity.LEFT,x,y)) return;
                front = this;
                order = host.documentWindowRaised();
            }
            if (!visible) { visible = true; document.active(true); }
            host.documentBoundsChanged();
        }
        void hide() {
            if (visible) { visible = false; document.active(false); }
            hiding = true; popup.dismiss(); hiding = false; bounds.setEmpty(); controls.cancel();
        }
        void raise() { hiding = true; popup.dismiss(); hiding = false; }
        void remove() {
            if (windows.remove(pane.notebookId) == null) return;
            geometry.close(pane); hide();
            if (document != null) document.close();
            layout();
        }
        public boolean ready() { return resumed && !pane.collapsed && root.isAttachedToWindow(); }
        public boolean beginMove(boolean resize) { return ready(); }
        public void endMove() { layout(); }
        public void save() { layout(); }
        public void minimize() { geometry.minimize(pane); layout(); }
        public void menu() {
            NotebookUi.show(new AlertDialog.Builder(host).setTitle(title())
                .setItems(NotebookWindowControls.options("window"), (d,i) -> {
                    if (i == 0) choosePosition();
                    else if (i == 1) minimize();
                    else if (i == 2) remove();
                    else { geometry.resize(pane,i == 3 ? -.1f : .1f,i == 4); layout(); }
                }).setNegativeButton("Cancel",null).create());
        }
        private void choosePosition() {
            NotebookUi.show(new AlertDialog.Builder(host).setTitle("Position window")
                .setItems(NotebookWindowControls.POSITIONS,(d,i) -> {
                    geometry.place(pane,NotebookWorkspace.Position.values()[i]); layout();
                }).setNegativeButton("Cancel",null).create());
        }
    }
}
