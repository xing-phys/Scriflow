package org.eink.inkprobe.notebook;

import android.app.AlertDialog;
import android.content.Intent;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.net.Uri;
import android.content.pm.ApplicationInfo;
import android.graphics.Color;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.DashPathEffect;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.PopupWindow;
import android.widget.TextView;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.BaseAdapter;
import android.widget.ListView;
import android.widget.Toast;
import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.HashSet;
import java.util.UUID;
import java.util.Collections;

/** Durable notebook pages, native pen ink, and document-level editing. */
public class NotebookActivity extends NotebookDisplayActivity implements NotebookWritingGate.Owner {
    private final Handler main = new Handler(Looper.getMainLooper());
    private NotebookSession session;
    private boolean independentAi, openingIndependentNote;
    private int independentEditorId, pendingIndependentNoteId;
    private String restoredIndependentNotes;
    private static NotebookBrowserNotes browserNotes;
    private final Object browserNotesOwner = new Object();
    private long browserNotesRevision;
    private boolean parkBrowserNotesOnLaunch;
    private NotebookInkBackend ink;
    private boolean handwritingPadOpen;
    private final NotebookWritingGate writingGate = new NotebookWritingGate(SystemClock::uptimeMillis,
        new NotebookWritingGate.Scheduler() {
            public void postDelayed(Runnable task, long delay) { main.postDelayed(task, delay); }
            public void removeCallbacks(Runnable task) { main.removeCallbacks(task); }
        }, () -> ink != null && ink.hasPendingInput() || NotebookFloatingKeyboard.hasPendingHandwriting(this));
    private final Runnable writingUi = this::finishWritingUi;
    private final Runnable paperAfterWriting = this::refreshRestingPaper;
    private final Runnable showExtraPaper = this::showExtraPaper;
    @Override public NotebookWritingGate writingGate() { return writingGate; }
    private NotebookRestingPaper restingPaper;
    private FrameLayout canvas, workspaceRoot, workspaceArea;
    private View workspaceBackground;
    private NotebookDocumentWindows documentWindows;
    private final NotebookWorkspace workspace = new NotebookWorkspace();
    private String workspaceKey = "noteWindows";
    private final Map<NotebookWorkspace.Pane, NotebookCompanion> noteWindows = new LinkedHashMap<>();
    private NotebookWorkspace.Pane frontNote;
    private long windowStackRevision;
    private NotebookNoteTray noteTray;
    private NotebookStylusGesture stylusGesture;
    private final NotebookStylusShortcut stylusShortcut = new NotebookStylusShortcut();
    private NotebookToolHint toolHint;
    private final Rect toolHintBounds = new Rect();
    private final Runnable applyStylusShortcut = this::applyStylusShortcut;
    private NotebookCompanion.ReadingView pendingReadingView;
    private int pendingReadingPage;
    private Runnable whenReady;
    private NotebookMarkdownSourceEditor markdownEditor;
    private NotebookAiNoteDialog aiNoteDialog;
    private String pendingAiNote;
    private NotebookMarkdownRenderer markdownResizeRenderer;
    private AlertDialog markdownFontDialog, paperMenu;
    private NotebookMarkdownDraft pendingMarkdownDraft;
    private boolean markdownRecoveryChecked, markdownRecovering;
    private final Map<UUID,NotebookPdfReading.Request> cropRequests=new LinkedHashMap<>();
    private final HashSet<UUID> cropFailures=new HashSet<>();
    private boolean readingFlowKnown;
    private NotebookReadingMenu readingMenu;
    private NotebookReadingSettings readingPreviewSettings;
    private NotebookReadingSettings cropCancellationSettings;
    private NotebookCropEditor cropEditor;
    private NotebookPdfReading.Request cropPreviewRequest;
    private boolean changingWorkspace, workspaceLayoutPending, layingOutWorkspace, noteStackRaised;
    private int inkGeneration;
    private final Map<Integer, byte[]> workspaceHistories = new LinkedHashMap<>();
    private TextView saveState;
    private NotebookButton noteNameButton, pageLabel, zoomValue;
    private int statusPageCount;
    private boolean statusPageSpread;
    private NotebookDeviceStatus deviceStatus;
    private NotebookStatusIslands statusIslands;
    private final Rect notebookStatusBounds = new Rect(), deviceStatusBounds = new Rect();
    private NotebookIconButton penButton, eraserButton, lassoButton, magicButton, undoButton, redoButton;
    private NotebookLasso.Selection selection;
    private NotebookFigure snapshotSelection;
    private List<NotebookPage.Point> selectionOutline;
    private int selectionPage;
    private NotebookLasso.Clipboard pasteInk;
    private NotebookFigure pasteImage;
    private final NotebookLinkTapGesture pasteTap = new NotebookLinkTapGesture();
    private AlertDialog lassoMenu;
    private NotebookSelectionTools selectionTools;
    private final NotebookSelectionDrag selectionDrag = new NotebookSelectionDrag();
    private Bitmap selectionBase;
    private boolean selectionViewPreview;
    private final Map<Integer, Bitmap> selectionTiles = new LinkedHashMap<>();
    private final Map<Integer, NotebookPage> selectionTilePages = new LinkedHashMap<>();
    private final List<Path> selectionPaths = new ArrayList<>();
    private float selectionPreviewDx, selectionPreviewDy;
    private float selectionPointerX, selectionPointerY, selectionGrabX, selectionGrabY, selectionStartScroll, selectionStartPan;
    private float selectionBaseScroll = Float.NaN;
    private boolean selectionBackgroundDirty;
    private final Runnable selectionEdgeScroll = this::scrollSelectionAtEdge;
    private int selectionPointer = -1;
    private final Runnable selectionFrame = this::drawSelectionFrame;
    private NotebookIconButton previousButton, nextButton, addButton;
    private NotebookFloatingTools floatingTools;
    private NotebookViewNavigation viewNavigation;
    private final Rect viewNavigationBounds = new Rect();
    private NotebookAiWindows aiWindows;
    private List<Rect> aiExclusions=new ArrayList<>();
    private String restoredAiWindows,legacyAiId,legacyAiProfile,pendingAiLaunch;
    private boolean pendingHideNotes;
    private boolean legacyAiOpen;
    private final Runnable refreshAiDock=()->applyChatDock();
    private final Rect floatingKeyboardBounds = new Rect();
    private boolean aiContact, aiMoved;
    private boolean chatOverlaysPending;
    private final Runnable restoreChatOverlays = this::restoreChatOverlays;
    private final Runnable reflowBrowserTools = this::reflowBrowserTools;
    private float toolsX = 0.5f, toolsY;
    private boolean placeToolsBelowStatus;
    private final Rect toolsBounds = new Rect();
    private boolean toolsContact, toolsMoved;
    private long lastInputAt;
    private NotebookFloatingTools.Action pendingToolAction;
    private NotebookPage page;
    private IOException shownError;
    private boolean active, penDown, geometryPending, editing;
    private NotebookInk.Tool tool = NotebookInk.Tool.PEN;
    private float penWidth = NotebookPenConfig.DEFAULT_WIDTH;
    private NotebookPenConfig.WidthMode penWidthMode = NotebookPenConfig.WidthMode.PAGE;
    private float eraserWidth = NotebookWidthRange.ERASER.defaultWidth;
    private boolean regionEraser;
    private NotebookWidthPopup widthPopup;
    private final Rect widthPopupBounds = new Rect();
    private boolean widthContact;
    private boolean verifyOnReady;
    private volatile int generation;
    private NotebookViewport viewport;
    private final Map<Integer, NotebookPage> pages = new LinkedHashMap<>();
    private final NotebookViewportBuffer viewportBuffer = new NotebookViewportBuffer();
    private final Map<Integer, Bitmap> tiles = new LinkedHashMap<>();
    private NotebookPdfPress pdfPress;
    private NotebookPdfTextTools pdfTextTools;
    private NotebookPdfReading.Request pdfTextRequest;
    private boolean dictionaryPending,dictionaryRetained;
    private int fingerWritingRevision;
    private Bitmap preview;
    private final NotebookStrokeRenderer.Cache strokePaths = new NotebookStrokeRenderer.Cache(65536);
    private float scrollY, fingerX, fingerY, fingerOriginX, fingerOrigin;
    private float pinchDistance, pinchX, pinchY;
    private boolean pinching;
    private boolean pageTurnEligible;
    private final NotebookPinchGesture pinchIntent = new NotebookPinchGesture();
    private boolean pinchAllowed, gestureEngaged;
    private NotebookScrollMotion scrollMotion;
    private boolean flinging;
    private boolean stylusHovering;
    private int castStylusPointer = -1;
    private NotebookViewport gestureStartViewport;
    private float gestureStartScroll, gestureStartZoom;
    private NotebookViewport.Fit gestureStartFit;
    private boolean selectionViewportGesture, selectionMixed;
    private NotebookViewport.Fit zoomFit = NotebookViewport.Fit.WIDTH;
    private float zoom = 1;
    private int viewNotebookId;
    private boolean restoreCenter;
    private int restoreCenterPage;
    private float restoreCenterX, restoreCenterY;
    private PopupWindow zoomBadge;
    private TextView zoomBadgeText;
    private AlertDialog viewMenu;
    private NotebookPaneBar noteBar;
    private int activePage = 1, fingerId = -1;
    private boolean scrolling, dragging, moved, fetching, firstViewport, savePosition, cleanupInk;
    private boolean settleRead, figureNavigationPreview;
    private long viewportRevision;
    private NotebookScrollStore.State reopenPosition;
    private NotebookPageOverview overview;
    private AlertDialog outlineMenu, outlineChild, externalLinkMenu, aiNotebookPicker;
    private final NotebookViewHistory viewHistory = new NotebookViewHistory();
    private final NotebookLinkTapGesture linkTap = new NotebookLinkTapGesture();
    private int writingRevision;
    private boolean writingHistory, updatingHistory, zenMode;
    private NotebookPdfBackgrounds pdfBackgrounds;
    private NotebookFigureLayer figureImages;
    private final Runnable previewFrame = this::drawPreview;
    private final Runnable flingFrame = this::advanceFling;
    private final Runnable updateSaveState = this::showSaveState;

    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        if(saved!=null){aiFileSession=saved.getString("aiFileSession");aiFileProfile=saved.getString("aiFileProfile");aiFileUri=saved.getParcelable("aiFileUri");}
        independentAi = isIndependentAiWorkspace() || isBrowserWorkspace() || isEbookWorkspace();
        parkBrowserNotesOnLaunch = isBrowserWorkspace() && saved == null && NotebookDesktopTasks.fromHome(this);
        workspace.setExternalBase(independentAi);
        independentEditorId = independentAi && saved != null ? saved.getInt("independentEditorId", 0) : 0;
        pendingIndependentNoteId = independentAi && saved != null ? saved.getInt("pendingIndependentNoteId", 0) : 0;
        restoredIndependentNotes = independentAi && saved != null ? saved.getString("independentNotes") : null;
        if (isBrowserWorkspace()) {
            if (browserNotes == null) {
                android.content.SharedPreferences notes = getSharedPreferences("browser-note-workspace", MODE_PRIVATE);
                browserNotes = new NotebookBrowserNotes(notes.getString("layout", restoredIndependentNotes),
                    notes.getInt("editor", independentEditorId), notes.getLong("revision", 0));
            }
            NotebookBrowserNotes.Snapshot shared = browserNotes.current();
            restoredIndependentNotes = shared.layout; independentEditorId = shared.editor;
            pendingIndependentNoteId = 0; browserNotesRevision = shared.revision;
        }
        boolean restoreNoteView = !isBrowserWorkspace() || saved == null
            || saved.getLong("browserNotesRevision", 0) == browserNotesRevision;
        session = this instanceof NotebookAlphaXivReaderActivity ? NotebookSession.papers(this) : NotebookSession.get(this);
        // Cold-start word extraction also needs the bundled PDF fonts/CMaps, even
        // when only an inactive PDF is visible and no PDF link reader has run.
        NotebookPdfEngine.initialize(this);
        pdfBackgrounds = new NotebookPdfBackgrounds(this, new NotebookPdfBackgrounds.Listener() {
            @Override public void changed() {
                backgroundsChanged();
            }
            @Override public void failed(IOException error) { if (active) showError(error); }
        });
        figureImages = new NotebookFigureLayer(new NotebookFigureLayer.Listener() {
            @Override public void changed() { backgroundsChanged(); }
            @Override public void failed(IOException error) { if (active) showError(error); }
        });
        viewNotebookId = independentAi ? independentEditorId : session.notebookId();
        if (restoreNoteView && saved != null && viewNotebookId == saved.getInt("viewNotebookId", -1)) {
            viewHistory.restore(viewNotebookId, saved.getByteArray("viewHistory"));
            zoom = saved.getFloat("zoom", 1);
            if (!NotebookPage.finite(zoom) || zoom <= 0) zoom = 1;
            try { zoomFit = NotebookViewport.Fit.valueOf(saved.getString("zoomFit", "WIDTH")); }
            catch (IllegalArgumentException ignored) { zoomFit = NotebookViewport.Fit.WIDTH; }
            restoreCenter = saved.getBoolean("viewCenter", false);
            restoreCenterPage = saved.getInt("viewCenterPage", 1);
            restoreCenterX = saved.getFloat("viewCenterX", 0);
            restoreCenterY = saved.getFloat("viewCenterY", 0);
        }
        if (restoreNoteView && saved != null) {
            Bundle histories = saved.getBundle("workspaceViewHistories");
            if (histories != null) for (String key : histories.keySet()) {
                try { workspaceHistories.put(Integer.parseInt(key), histories.getByteArray(key)); }
                catch (NumberFormatException ignored) { }
            }
        }
        penWidth = NotebookToolSettings.penWidth(this);
        eraserWidth = NotebookToolSettings.eraserWidth(this);
        regionEraser = NotebookToolSettings.regionEraser(this);
        if (saved != null && saved.getBoolean("eraser", false)) tool = NotebookInk.Tool.ERASER;
        if (saved != null && saved.getBoolean("magicSelect", false)) tool = NotebookInk.Tool.MAGIC_SELECT;
        if (saved != null && saved.getBoolean("lasso", false)) tool = NotebookInk.Tool.LASSO;
        Bundle browserTools = isBrowserWorkspace() && saved != null ? saved.getBundle("browserTools") : null;
        zenMode = !isBrowserWorkspace() && saved != null && saved.getBoolean("zenMode", false);
        if(saved!=null){restoredAiWindows=saved.getString("aiWindows");legacyAiOpen=restoredAiWindows==null&&saved.getBoolean("aiChatOpen",false);legacyAiId=saved.getString("aiSessionId");legacyAiProfile=saved.getString("aiSettingsProfile");}
        if (saved != null && saved.getByteArray("markdownDraft") != null) {
            try { pendingMarkdownDraft = NotebookMarkdownDraft.fromSnapshot(saved.getByteArray("markdownDraft")); }
            catch (IOException ignored) { /* The independently saved typing draft remains recoverable. */ }
        }
        verifyOnReady = (getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0
            && getIntent().getBooleanExtra("verifyRestore", false);
        getIntent().removeExtra("verifyRestore");
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE
            | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING);
        FrameLayout root = new FrameLayout(this); workspaceRoot = root;
        root.setBackgroundColor(Color.WHITE);
        workspaceArea = new FrameLayout(this);
        root.addView(workspaceArea, new FrameLayout.LayoutParams(-1, -1));
        canvas = new FrameLayout(this); canvas.setBackgroundColor(Color.WHITE);
        workspaceArea.addView(canvas, new FrameLayout.LayoutParams(-1, -1));
        documentWindows = new NotebookDocumentWindows(this, root, saved == null ? null : saved.getBundle("documentWindows"));
        setContentView(documentWindows.root());
        scrollMotion = new NotebookScrollMotion(this);
        pdfTextTools=new NotebookPdfTextTools(canvas,this::lookupPdfText,this::updateOverlayBounds,this::redrawPdfSelection);
        float readingDpi=getResources().getDisplayMetrics().xdpi;
        if(readingDpi<80||readingDpi>1000)readingDpi=getResources().getDisplayMetrics().density*160;
        pdfPress=new NotebookPdfPress(new NotebookPdfPress.Listener(){
            public boolean eligible(float x,float y){return pdfWordEligible(x,y);}
            public int revision(){return writingRevision;}
            public boolean penDown(){return ink==null||ink.isPenDown();}
            public void held(float x,float y){dragging=false;fingerId=-1;pageTurnEligible=false;scrollMotion.cancelDrag();linkTap.cancel();selectPdfWord(x,y);}
        },dp(4),readingDpi/25.4f);
        noteNameButton = statusButton(session.notebookName(), getString(org.eink.inkprobe.R.string.desktop_return_home), this::returnToDesktop);
        noteNameButton.setMaxWidth(dp(160));
        noteNameButton.setEllipsize(TextUtils.TruncateAt.END);
        pageLabel = statusButton("1 / 1", "Manage notebook pages", this::pageOverview);
        pageLabel.setFontFeatureSettings("tnum");
        zoomValue = statusButton("100%", "Zoom and page fit", this::chooseView);
        zoomValue.setPaddingRelative(dp(4), 0, dp(2), 0);
        zoomValue.setFontFeatureSettings("tnum");
        previousButton = new NotebookIconButton(this, NotebookIconDrawable.Icon.PREVIOUS, "Previous page");
        previousButton.setCircleVisible(false);
        previousButton.setOnClickListener(v -> switchPage(-1));
        nextButton = new NotebookIconButton(this, NotebookIconDrawable.Icon.NEXT, "Next page");
        nextButton.setCircleVisible(false);
        nextButton.setOnClickListener(v -> switchPage(1));
        undoButton = new NotebookIconButton(this, NotebookIconDrawable.Icon.UNDO, "Undo");
        undoButton.setOnClickListener(v -> changeHistory(false));
        redoButton = new NotebookIconButton(this, NotebookIconDrawable.Icon.REDO, "Redo");
        redoButton.setOnClickListener(v -> changeHistory(true));
        zoomBadgeText = new TextView(this);
        zoomBadgeText.setTextSize(18); zoomBadgeText.setTextColor(Color.BLACK);
        zoomBadgeText.setGravity(Gravity.CENTER);
        zoomBadgeText.setPadding(dp(14), dp(7), dp(14), dp(7));
        GradientDrawable badgeBackground = new GradientDrawable();
        badgeBackground.setColor(Color.WHITE); badgeBackground.setStroke(dp(1), Color.BLACK);
        badgeBackground.setCornerRadius(dp(6)); zoomBadgeText.setBackground(badgeBackground);
        zoomBadge = new PopupWindow(zoomBadgeText, -2, -2, false);
        zoomBadge.setTouchable(false); zoomBadge.setAnimationStyle(0);
        zoomBadge.setEnterTransition(null); zoomBadge.setExitTransition(null);
        zoomBadge.setElevation(0f);
        saveState = new TextView(this);
        saveState.setSingleLine(true); saveState.setIncludeFontPadding(false);
        saveState.setText("Writing paused · Retry"); saveState.setTextSize(12); saveState.setTextColor(Color.BLACK);
        saveState.setGravity(Gravity.CENTER_VERTICAL);
        saveState.setEllipsize(TextUtils.TruncateAt.END);
        saveState.setVisibility(View.GONE);
        deviceStatus = new NotebookDeviceStatus(this,
            () -> workspaceInteractive() && writingGate.isQuiet());
        NotebookIconButton more = new NotebookIconButton(this, NotebookIconDrawable.Icon.MORE_VERTICAL,
            "Expand note action icons: background, figures and export");
        more.setCircleVisible(false);
        more.setSymbolHorizontalPadding(8);
        more.setOnClickListener(v -> noteActions());
        statusIslands = new NotebookStatusIslands(this, noteNameButton, previousButton, pageLabel, nextButton,
            zoomValue, saveState, more, deviceStatus, undoButton, redoButton, this::performNoteAction, (left, right) -> {
            if (notebookStatusBounds.equals(left) && deviceStatusBounds.equals(right)) return;
            notebookStatusBounds.set(left); deviceStatusBounds.set(right);
            if(aiWindows!=null)aiWindows.chromeChanged();
            updateOverlayBounds();
        });
        statusIslands.compactNoteMenu();
        toolsX = getPreferences(MODE_PRIVATE).getFloat("toolsX", 0.5f);
        toolsY = getPreferences(MODE_PRIVATE).getFloat("toolsY", 0f);
        placeToolsBelowStatus = !getPreferences(MODE_PRIVATE).getBoolean("floatingStatusLayout", false);
        android.content.SharedPreferences browserUi = getSharedPreferences("browser-ui", MODE_PRIVATE);
        if (isBrowserWorkspace()) {
            toolsX = browserTools == null ? browserUi.getFloat("horizontal", 0) : browserTools.getFloat("horizontal");
            toolsY = browserTools == null ? browserUi.getFloat("vertical", 0) : browserTools.getFloat("vertical");
            placeToolsBelowStatus = true;
        }
        floatingTools = new NotebookFloatingTools(this, new NotebookFloatingTools.Listener() {
            @Override public void onAction(NotebookFloatingTools.Action action) {
                if (toolsContact) pendingToolAction = action;
                else performToolAction(action); // Accessibility actions have no touch stream.
            }
            @Override public boolean onContactStart() {
                if (!workspaceInteractive()) return false;
                lastInputAt = SystemClock.uptimeMillis();
                toolsContact = true; toolsMoved = false; pendingToolAction = null;
                if (!independentWithoutEditor()) pauseForEdit(figureEditor == null || floatingTools.isZenContact());
                if (shownError != null) toolsContact = false;
                return shownError == null;
            }
            @Override public void onContactEnd() { finishToolsContact(); }
            @Override public boolean onMoveStart() {
                if (noteTray != null) noteTray.hide();
                if(aiWindows!=null)aiWindows.hideTray();
                if (widthPopup != null) widthPopup.dismiss();
                return toolsContact && shownError == null;
            }
            @Override public void onMoveEnd() { /* Resume only after all toolbar contacts lift. */ }
            @Override public void onBoundsChanged(Rect bounds) {
                if (toolsBounds.equals(bounds)) return;
                if (toolsContact) toolsMoved = true;
                toolsBounds.set(bounds);
                updateOverlayBounds();
                if(aiWindows!=null)aiWindows.chromeChanged();
            }
            @Override public void onPositionChanged(float x, float y) {
                toolsX = x; toolsY = y;
                if (isBrowserWorkspace()) browserUi.edit().putFloat("horizontal", x).putFloat("vertical", y).apply();
                else getPreferences(MODE_PRIVATE).edit().putFloat("toolsX", x).putFloat("toolsY", y).apply();
            }
            @Override public void onBrowserDismissed() {
                rememberToolsCollapsed(); workspaceRoot.post(NotebookActivity.this::showFloatingTools);
            }
            @Override public void onBrowserContentSizeChanged() { writingGate.defer(reflowBrowserTools); }
        });
        floatingTools.setVertical(!isBrowserWorkspace() && getPreferences(MODE_PRIVATE).getBoolean("toolsVertical", false));
        floatingTools.setCollapsed(isBrowserWorkspace()
            ? browserTools == null ? browserUi.getBoolean("collapsed", getIntent().hasExtra("savedWebsiteId")) : browserTools.getBoolean("collapsed")
            : getPreferences(MODE_PRIVATE).getBoolean("toolsCollapsed", false));
        addButton = floatingTools.button(NotebookFloatingTools.Action.ADD_PAGE);
        viewNavigation = new NotebookViewNavigation(this, this::changeViewHistory, bounds -> {
            viewNavigationBounds.set(bounds); updateOverlayBounds();
        });
        penButton = floatingTools.button(NotebookFloatingTools.Action.PEN);
        eraserButton = floatingTools.button(NotebookFloatingTools.Action.ERASER);
        lassoButton = floatingTools.button(NotebookFloatingTools.Action.LASSO);
        magicButton = floatingTools.button(NotebookFloatingTools.Action.MAGIC_SELECT);
        selectionTools = new NotebookSelectionTools(this, this::performSelectionAction, this::updateOverlayBounds);
        pendingAiLaunch=saved==null?getIntent().getStringExtra("aiLaunch"):saved.getString("pendingAiLaunch");
        pendingHideNotes=saved!=null&&saved.getBoolean("pendingHideNotes",false);getIntent().removeExtra("aiLaunch");
        statusIslands.hideDeviceWithoutNote = isEbookWorkspace();
        initializeAiWindows();initializeWorkspace();
        // Popup coordinates are screen-relative. An equal split can change sides
        // without changing a descendant's measured width or height.
        View.OnLayoutChangeListener movedWorkspace = (v,l,t,r,b,oldL,oldT,oldR,oldB) -> {
            if (active && (l != oldL || t != oldT)) {
                layoutWorkspace();
                onWorkspaceOriginChanged();
            }
        };
        workspaceRoot.addOnLayoutChangeListener(movedWorkspace);
        workspaceArea.addOnLayoutChangeListener(movedWorkspace);
        toolHint = new NotebookToolHint(this, bounds -> { toolHintBounds.set(bounds); updateOverlayBounds(); });
        stylusGesture = new NotebookStylusGesture(this, this::stylusDoubleTap);
        deviceStatus.setZenMode(zenMode); statusIslands.setZenMode(zenMode); updateZenButton();
        updateControls();
    }

    /** The standalone AI activity has its own lifecycle and starts with no notes. */
    protected boolean isIndependentAiWorkspace() { return false; }
    protected boolean isEbookWorkspace() { return false; }
    String baseBook() { return null; }
    protected void ebookEditorVisible(boolean visible) { }
    protected final boolean hasWindowEditor() { return independentEditorId != 0; }
    final void workspaceWindowTool(NotebookFloatingTools.Action action, View anchor, Rect tools, boolean vertical) {
        if (!workspaceInteractive()) return;
        if (action != NotebookFloatingTools.Action.AI_CHAT) aiWindows.hideTray();
        if (action != NotebookFloatingTools.Action.NOTES && noteTray != null) noteTray.hide();
        switch (action) {
            case NOTES: toggleNotes(anchor, tools, vertical); break;
            case AI_CHAT: aiWindows.toggle(anchor, tools, vertical); break;
            case OPEN_BROWSER: documentWindows.browsers(); break;
            case OPEN_EBOOK: documentWindows.books(); break;
            default: break;
        }
    }
    private static final int PICK_AI_DOCUMENT=6815;
    private String aiFileSession,aiFileProfile;
    private android.net.Uri aiFileUri;
    void pickAiDocument(String session,String profile){
        Intent intent=NotebookFilePicker.open(this,"all");
        try{aiFileSession=session;aiFileProfile=profile;aiFileUri=null;startActivityForResult(intent,PICK_AI_DOCUMENT);}
        catch(android.content.ActivityNotFoundException e){aiFileSession=null;aiFileProfile=null;Toast.makeText(this,"File picker unavailable.",Toast.LENGTH_LONG).show();}
    }
    private String dictateSession,dictateProfile;
    void requestAiDictation(String session,String profile){
        windowMicrophone().request(allowed->{
            if(!allowed){Toast.makeText(this,"Microphone permission is required for dictation.",Toast.LENGTH_LONG).show();return;}
            if(isFinishing()||isDestroyed())return;
            dictateSession=session;dictateProfile=profile;
            if(aiWindows!=null)aiWindows.deliverTools(session);
        });
    }
    void deliverAiTools(NotebookAiChat chat){
        if(chat.readyForFile()&&chat.sessionId().equals(dictateSession)){
            String profile=dictateProfile;dictateSession=null;dictateProfile=null;chat.beginRecording(profile);
        }
        if(aiFileUri==null||!chat.readyForFile()||!chat.sessionId().equals(aiFileSession))return;
        android.net.Uri uri=aiFileUri;String profile=aiFileProfile;aiFileSession=null;aiFileProfile=null;aiFileUri=null;
        chat.documentResult(profile,uri);
    }
    NotebookMicrophone windowMicrophone() { return documentWindows.microphone(); }
    @Override public void onRequestPermissionsResult(int request, String[] permissions, int[] results) {
        if (!documentWindows.permissionResult(request)) super.onRequestPermissionsResult(request,permissions,results);
    }
    @Override protected void onActivityResult(int request, int result, Intent data) {
        if (request == NotebookBrowserFont.PICK || request == NotebookBrowserFont.PICK_CHINESE) {
            if (result == RESULT_OK && data != null) NotebookBrowserFont.picked(this, data.getData(),request==NotebookBrowserFont.PICK_CHINESE);
            return;
        }
        if(request==PICK_AI_DOCUMENT){
            aiFileUri=result==RESULT_OK&&data!=null?data.getData():null;
            if(aiFileUri==null||!"content".equals(aiFileUri.getScheme())){aiFileUri=null;aiFileSession=null;aiFileProfile=null;return;}
            if(aiWindows!=null)aiWindows.deliverTools(aiFileSession);
            return;
        }
        if (!documentWindows.pickerResult(request, result, data)) super.onActivityResult(request, result, data);
    }
    long documentWindowRaised() {
        frontNote = null;
        if (aiWindows != null) aiWindows.noteRaised();
        if (floatingTools.isShowing()) floatingTools.raise();
        if (isEbookWorkspace() && !hasWindowEditor()) raiseEbookTools();
        return ++windowStackRevision;
    }
    protected void raiseEbookTools() { }
    protected void onWorkspaceOriginChanged() { }
    long editorWindowOrder() {
        NotebookWorkspace.Pane editor = workspace.find(session.notebookId());
        if (editor == null || !workspace.floatingBase() || !workspace.floating(editor)) return 0;
        NotebookCompanion window = noteWindows.get(editor);
        return window == null ? 0 : window.stackOrder;
    }
    private final List<Rect> documentExclusions = new ArrayList<>();
    void documentBoundsChanged() {
        List<Rect> current = new ArrayList<>();
        documentWindows.exclusions(current);
        if (current.equals(documentExclusions)) return;
        documentExclusions.clear(); documentExclusions.addAll(current);
        boolean resume = canEdit();
        if (resume) ink.pauseForEdit();
        updateOverlayBounds();
        if (resume) { ink.redrawAfterOverlayChange(); ink.start(); }
    }

    protected boolean isBrowserWorkspace() { return false; }

    /** Share the real note editor, status islands and popup windows with the browser. */
    protected final void attachWorkspaceBackground(View background) {
        workspaceBackground = background;
        workspaceArea.addView(background, 0, new FrameLayout.LayoutParams(-1, -1));
        canvas.setVisibility(View.GONE);
        workspaceArea.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob) -> positionWorkspaceBackground());
        positionWorkspaceBackground();
    }
    protected final NotebookIconButton workspaceToolButton(NotebookFloatingTools.Action action) { return floatingTools.button(action); }
    protected final View workspaceToolsView() { return floatingTools.controlsView(); }
    protected final void attachBrowserTools(LinearLayout controls, LinearLayout header, View writing) {
        floatingTools.browserControls(controls, header, writing);
        workspaceRoot.post(this::showFloatingTools);
    }
    protected final void placeWorkspaceStatus(LinearLayout slot) { statusIslands.placeDeviceStatus(slot); }
    protected final boolean workspaceToolsCollapsed() { return floatingTools.isCollapsed(); }
    protected final void browserToolTextInput(View editor, boolean enabled) { floatingTools.browserTextInput(editor, enabled); }
    protected final void browserWorkspaceResized() {
        // Transient controls hold geometry/scale from before the turn; documents and editors stay attached.
        if (widthPopup != null) widthPopup.dismiss();
        if (noteTray != null) noteTray.hide();
        if (aiWindows != null) aiWindows.hideTray();
        if (viewMenu != null) viewMenu.dismiss();
        if (noteBar != null) noteBar.dismiss();
    }
    protected final void collapseWorkspaceTools(boolean value) {
        boolean resume = canEdit();
        if (ink != null) ink.pauseForEdit();
        if (value && widthPopup != null) widthPopup.dismiss();
        floatingTools.setCollapsed(value); rememberToolsCollapsed();
        if (resume && shownError == null) { ink.redrawAfterOverlayChange(); ink.start(); }
    }
    protected final void revealWorkspaceTools() { collapseWorkspaceTools(false); showFloatingTools(); }
    private void rememberToolsCollapsed() {
        if (isBrowserWorkspace()) getSharedPreferences("browser-ui", MODE_PRIVATE).edit().putBoolean("collapsed", floatingTools.isCollapsed()).apply();
        else getPreferences(MODE_PRIVATE).edit().putBoolean("toolsCollapsed", floatingTools.isCollapsed()).apply();
    }
    protected final void appendWorkspaceDebug(org.json.JSONObject result) throws org.json.JSONException {
        if ((getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) == 0) return;
        floatingTools.appendDebug(result);
        aiWindows.appendDebug(result);
        documentWindows.appendDebug(result);
        result.put("workspaceZen", zenMode).put("noteEditorReady", canEdit())
            .put("noteSurface", ink == null ? 0 : System.identityHashCode(ink))
            .put("penWidth", penWidth).put("eraserWidth", eraserWidth);
        org.json.JSONArray notes = new org.json.JSONArray();
        for (NotebookWorkspace.Pane pane : workspace.panes()) {
            NotebookWorkspace.Box box = workspace.box(pane,workspaceArea.getWidth(),workspaceArea.getHeight());
            notes.put(new org.json.JSONObject().put("id",pane.notebookId).put("position",pane.position.name())
                .put("collapsed",pane.collapsed).put("x",box.x).put("y",box.y).put("width",box.width).put("height",box.height));
        }
        result.put("notes",notes);
    }
    private void positionWorkspaceBackground() {
        if (workspaceBackground == null || workspaceRoot.getWidth() < 1 || workspaceRoot.getHeight() < 1) return;
        NotebookWorkspace.Box box = workspace.backgroundBox(workspaceArea.getWidth(), workspaceArea.getHeight());
        FrameLayout.LayoutParams old = (FrameLayout.LayoutParams) workspaceBackground.getLayoutParams();
        if (old.width != box.width || old.height != box.height || old.leftMargin != box.x || old.topMargin != box.y) {
            FrameLayout.LayoutParams size = new FrameLayout.LayoutParams(box.width, box.height);
            size.leftMargin = box.x; size.topMargin = box.y; workspaceBackground.setLayoutParams(size);
        }
        boolean visible = false;
        for (NotebookWorkspace.Pane pane : workspace.panes()) if (!pane.collapsed) visible = true;
        canvas.setVisibility(visible && independentEditorId != 0 ? View.VISIBLE : View.GONE);
        if (floatingTools != null) floatingTools.browserWritingVisible(visible);
    }

    private NotebookButton statusButton(String text, String description, Runnable action) {
        NotebookButton button = new NotebookButton(this);
        button.setBackground(null); button.setText(text); button.setTextSize(12);
        button.setSingleLine(true); button.setIncludeFontPadding(false);
        button.setPadding(dp(4), 0, dp(4), 0); button.setGravity(Gravity.CENTER);
        button.setContentDescription(description); button.setTooltipText(description);
        button.setOnClickListener(v -> action.run());
        return button;
    }

    @Override protected void onResume() {
        super.onResume();
        documentWindows.active(true);
        resumeBrowserNotes();
        if (discardReplacedPanes().contains(viewNotebookId)) viewNotebookId = 0;
        resumeToolSettings();
        if (!independentAi && session.notebookId() != viewNotebookId) {
            viewNotebookId = session.notebookId();
            zoom = 1; zoomFit = NotebookViewport.Fit.WIDTH; restoreCenter = false; viewport = null;
            viewHistory.clear();
            readingFlowKnown=false;
            ensureWorkspace(); restoreWorkspaceView();
        }
        active = true;
        writingGate.resume();
        stylusGesture.start();
        deviceStatus.start();
        if(resumeDictionaryEditor())return;
        workspaceRoot.post(() -> {
            if (!active) return;
            if (independentAi) {
                statusIslands.setNoteVisible(false); statusIslands.show(workspaceRoot);
                if (independentEditorId == 0) startIndependentAi(); else restoreIndependentEditor();
            } else { layoutWorkspace(); statusIslands.show(workspaceRoot); loadPage(); }
        });
    }

    @Override public boolean dispatchTouchEvent(MotionEvent event) {
        int action = event.getActionMasked();
        if (active && ink != null && tool != NotebookInk.Tool.PEN
                && (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_POINTER_DOWN)) {
            int index = event.getActionIndex(), type = event.getToolType(index);
            if (type == MotionEvent.TOOL_TYPE_STYLUS || type == MotionEvent.TOOL_TYPE_ERASER) {
                castStylusPointer = event.getPointerId(index);
                updateCastProximity();
            }
        }
        try {
            return super.dispatchTouchEvent(event);
        } finally {
            if (castStylusPointer != -1 && (action == MotionEvent.ACTION_CANCEL
                    || (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_POINTER_UP)
                    && event.getPointerId(event.getActionIndex()) == castStylusPointer)) {
                castStylusPointer = -1;
                updateCastProximity();
            }
        }
    }

    private void updateCastProximity() {
        castStylusNearby(tool != NotebookInk.Tool.PEN && (stylusHovering || castStylusPointer != -1));
    }

    private void resetCastProximity() {
        stylusHovering = false;
        castStylusPointer = -1;
        castStylusNearby(false);
    }

    private void resumeToolSettings() {
        penWidth = NotebookToolSettings.penWidth(this);
        eraserWidth = NotebookToolSettings.eraserWidth(this);
        regionEraser = NotebookToolSettings.regionEraser(this);
        penWidthMode = NotebookSettings.penWidthMode(this);
        // Dictionary bubbles and covered browser windows can retain a paused ink
        // surface. Apply the latest shared choices before handwriting resumes.
        if (ink != null) {
            if (tool != NotebookInk.Tool.PEN) castPrepareTool();
            if (handwritingPadOpen && ink instanceof NotebookInk) ((NotebookInk) ink).holdForHandwritingPad(true);
            ink.setTool(inputTool());
            ink.setPenWidth(fittedPenWidth());
            ink.setEraserWidth(fittedEraserWidth());
        }
    }

    private void startIndependentAi() {
        if (!active || !independentAi || independentEditorId != 0) return;
        layoutWorkspace(); updateControls(); showFloatingTools(); aiWindows.resume();
        if (pendingAiLaunch != null) {
            String launch=pendingAiLaunch;pendingAiLaunch=null;
            if (launch.equals("history")) aiWindows.historyFromShelf(); else if (launch.equals("selected")) openSelectedChatFromShelf(); else aiWindows.newMainFromShelf();
        }
        if (pendingIndependentNoteId > 0 && workspaceInteractive()) openIndependentNote(pendingIndependentNoteId);
    }

    private void openSelectedChatFromShelf() {
        Intent intent = getIntent();
        try {
            String id = intent.getStringExtra("aiSession"); NotebookAiHistory.validateId(id);
            NotebookAiConfig config = new NotebookAiConfig(NotebookAiConfig.Provider.valueOf(intent.getStringExtra("aiProvider")),
                intent.getStringExtra("aiProviderId"), intent.getStringExtra("aiBaseUrl"), intent.getStringExtra("aiModel"), "", null);
            aiWindows.selectedMainFromShelf(config, id, intent.getBooleanExtra("aiRebind", false));
        } catch (IllegalArgumentException | NullPointerException error) {
            Toast.makeText(this, "Could not open the saved chat", Toast.LENGTH_LONG).show(); finish();
        }
    }

    private boolean resumeDictionaryEditor(){
        if(!dictionaryRetained||ink==null){dictionaryRetained=false;return false;}
        dictionaryRetained=false;editing=false;dragging=false;fingerId=-1;
        statusIslands.history(false,false);ink.start();updateControls();showFloatingTools();return true;
    }
    private boolean retainDictionaryEditor(){
        // A webpage's PROCESS_TEXT menu launches Eudic outside lookupPdfText().
        // Browser notes stay visible on any pause; a full stop releases them below.
        if((!dictionaryPending&&!isBrowserWorkspace())||ink==null)return false;
        dictionaryPending=false;dictionaryRetained=true;
        stopFling();scrollMotion.cancelDrag();resetCastProximity();
        ink.pauseForEdit();captureViewCenter();rememberEditor();persistPosition();saveWorkspace();
        active=false;dragging=false;fingerId=-1;whenReady=null;
        if(pdfPress!=null)pdfPress.cancel();
        if(stylusGesture!=null)stylusGesture.stop();stylusShortcut.reset();main.removeCallbacks(applyStylusShortcut);
        deviceStatus.stop();statusIslands.history(false,false);setWritingContact(false);
        if(toolHint!=null)toolHint.hide();main.removeCallbacks(updateSaveState);main.removeCallbacks(previewFrame);
        return true;
    }
    private void stopDictionaryEditor(){
        if(!dictionaryRetained)return;
        dictionaryRetained=false;++generation;
        for(NotebookCompanion window:noteWindows.values())window.hide();
        statusIslands.hide();if(floatingTools!=null)floatingTools.hide();disposeCanvas();
    }

    private void loadPage() {
        editing = false;
        updateControls();
        final int request = ++generation;
        session.load((loaded, error) -> {
            if (!active || request != generation) return;
            page = loaded;
            if (loaded == null) {
                if (error instanceof NotebookLibrary.NotebookUnavailableException) {
                    Toast.makeText(this, error.getMessage(), Toast.LENGTH_LONG).show();
                    finish(); overridePendingTransition(0, 0);
                } else showError(error);
                return;
            }
            session.markOpened(session.notebookId());
            openCanvas(loaded);
            if (error != null) showError(error);
        });
    }

    private void openCanvas(NotebookPage loaded) {
        if (this instanceof NotebookAlphaXivReaderActivity) restorePaperWindows();
        ensureWorkspace();
        if (this instanceof NotebookAlphaXivReaderActivity && getIntent().hasExtra(NotebookAlphaXivReaderActivity.PDF_PAGE)) {
            int source = getIntent().getIntExtra(NotebookAlphaXivReaderActivity.PDF_PAGE, 0);
            getIntent().removeExtra(NotebookAlphaXivReaderActivity.PDF_PAGE);
            int target = session.pageForPdf(source);
            if (target > 0) {
                pendingReadingView = null;
                pendingReadingPage = 0;
                restoreCenter = false;
                reopenPosition = new NotebookScrollStore.State(target, 0);
            } else Toast.makeText(this, "That source page isn’t in the saved PDF.", Toast.LENGTH_LONG).show();
        }
        if (viewNotebookId != session.notebookId()) { viewNotebookId = session.notebookId(); viewHistory.clear(); }
        if (ink != null && viewport != null && !retainEditorFrame()) return;
        ++generation;
        if (!restoreCenter) captureViewCenter();
        disposeCanvas(independentAi);
        shownError = null;
        saveState.setOnClickListener(null);
        saveState.setVisibility(View.GONE);
        statusIslands.refresh();
        editing = false;
        page = loaded; geometryPending = false;
        layoutWorkspace();
        viewport = null; pages.clear(); viewportBuffer.clear(); tiles.clear(); preview = null;
        fetching = dragging = false; scrolling = true; firstViewport = true;
        settleRead = true; ++viewportRevision;
        activePage = session.pageNumber();
        updatePageLabel();
        updateControls();
        try {
            final int surfaceOwner = inkGeneration;
            restingPaper=new NotebookRestingPaper(this,canvas,new NotebookRestingPaper.Listener(){
                public boolean ready(){return restingPaperReady();}
                public void draw(Canvas drawing){drawRestingPaper(drawing);}
                public void failed(Throwable error){showError(new IOException("Could not render the notebook paper",error));}
                public List<Rect> exclusions(){return restingPaperExclusions();}
            });
            ink = createWritingSurface(NotebookPage.empty(), new NotebookInkBackend.Listener() {
                @Override public void onGeometryReady(int width, int height) {
                    if (!active || surfaceOwner != inkGeneration) return;
                    if (geometryPending) {
                        if (workspaceLayoutPending) canvas.post(NotebookActivity.this::finishWorkspaceLayout);
                        else if (!editing && viewport != null && (viewport.width != width || viewport.height != height)) {
                            ink.pauseForEdit(); captureViewCenter(); scrolling = true; settleRead = true;
                            configureViewport(width, height);
                        }
                        return;
                    }
                    geometryPending = true;
                    ink.pauseForEdit();
                    if (page.isInitialized()) { configureViewport(width, height); return; }
                    final int geometryRequest = generation;
                    session.initializeSize(width, height, (sized, error) -> {
                        if (!active || surfaceOwner != inkGeneration || geometryRequest != generation) return;
                        if (error != null) { showError(error); return; }
                        page = sized;
                        configureViewport(width, height);
                    });
                }
                @Override public void onStrokeComplete(NotebookPage.Stroke stroke) {
                    if (active && surfaceOwner == inkGeneration) acceptStroke(stroke, generation);
                }
                @Override public void onPenProximityChanged(boolean nearby) {
                    if (!active || surfaceOwner != inkGeneration) return;
                    stylusHovering = nearby;
                    updateCastProximity();
                }
                @Override public void onPenStateChanged(boolean down) {
                    if (!active || surfaceOwner != inkGeneration) return;
                    penDown = down;
                    setWritingContact(down, tool==NotebookInk.Tool.LASSO || tool==NotebookInk.Tool.MAGIC_SELECT || tool==NotebookInk.Tool.ERASER);
                    writingGate.contact(down);
                    if (down) {
                        deviceStatus.setWriting(true);
                        writingHistory = true;
                        ++writingRevision; linkTap.cancel(); clearPdfText();
                        if (widthPopup != null && !widthContact) widthPopup.dismiss();
                    }
                    lastInputAt = SystemClock.uptimeMillis();
                    main.removeCallbacks(updateSaveState);
                    if (!down) {
                        writingGate.defer(writingUi);
                        scheduleSaveState(); if (stylusShortcut.hasPending()) main.post(applyStylusShortcut);
                    }
                }
                @Override public void onReady() {
                    if (!active || surfaceOwner != inkGeneration || changingWorkspace) return;
                    if (session.error() != null) { showError(session.error()); return; }
                    if (figureEditor != null) { figureEditor.update(viewport, pages, scrollY); figureEditor.nativeReady(); }
                    updateControls();
                    NotebookCompanion window = noteWindows.get(workspace.find(session.notebookId()));
                    if (window != null) window.editorReady();
                    statusIslands.show(workspaceRoot);
                    showFloatingTools();
                    if (pendingToolAction != null && !toolsContact && canEdit()) {
                        NotebookFloatingTools.Action action = pendingToolAction;
                        pendingToolAction = null;
                        performToolAction(action);
                    }
                    if (!toolsContact && canEdit()) showSelectionTools();
                    if(aiWindows!=null&&canEdit()){
                        aiWindows.resume();main.removeCallbacks(refreshAiDock);main.post(refreshAiDock);
                        if(pendingHideNotes&&aiWindows.mainChat()){
                            pendingHideNotes=false;changeWorkspace(()->{for(NotebookWorkspace.Pane pane:workspace.panes())pane.collapsed=true;});return;
                        }
                        if(pendingAiLaunch!=null){String launch=pendingAiLaunch;pendingAiLaunch=null;
                            if(launch.equals("history"))aiWindows.historyFromShelf();else if(launch.equals("selected"))openSelectedChatFromShelf();else aiWindows.newMainFromShelf();}
                    }
                    if (whenReady != null && canEdit()) {
                        Runnable action = whenReady; whenReady = null; main.post(action);
                    }
                    if (verifyOnReady) {
                        verifyOnReady = false;
                        try { NotebookVerification.write(NotebookActivity.this, viewport.compose(pages, scrollY), ink.snapshotNativeStrokes()); }
                        catch (Exception ignored) { /* Explicit debug check does not interrupt writing. */ }
                    }
                    scheduleSaveState();
                    if (stylusShortcut.hasPending()) applyStylusShortcut();
                    maybeRecoverMarkdown();
                    refreshRestingPaper();
                }
                @Override public void onError(String message) {
                    if (!active || surfaceOwner != inkGeneration) return;
                    showError(new IOException(message));
                }
                @Override public void onEraseGesture(List<NotebookPage.Point> path, float radius) {
                    if (active && surfaceOwner == inkGeneration) erase(path, radius);
                }
                @Override public void onLassoGesture(List<NotebookPage.Point> path) {
                    if (active && surfaceOwner == inkGeneration) {
                        if(tool==NotebookInk.Tool.ERASER&&regionEraser)eraseRegion(path);else lasso(path);
                    }
                }
                @Override public void onSelectionEvent(MotionEvent event) {
                    if (active && surfaceOwner == inkGeneration) {
                        if (placingPaste()) pasteTouch(event);
                        else if (figureEditor != null) figureEditor.onTouchEvent(event); else selectionTouch(event);
                    }
                }
                @Override public void onFingerEvent(MotionEvent event) {
                    lastInputAt = SystemClock.uptimeMillis();
                    if (active && surfaceOwner == inkGeneration) {
                        if (figureEditor != null) figureEditor.onTouchEvent(event); else finger(event);
                    }
                }
            });
            if (tool != NotebookInk.Tool.PEN) castPrepareTool();
            ink.setTool(inputTool());
            ink.setPenWidth(fittedPenWidth());
            ink.setEraserWidth(eraserWidth);
            updateOverlayBounds();
            canvas.addView(ink.view(), new FrameLayout.LayoutParams(-1, -1));
            // Restore even a retained unsaved page. onReady stops input synchronously when
            // storage has failed, leaving the full open page visible while Retry is offered.
            ink.start();
        } catch (Exception error) { showError(new IOException("Could not open the writing surface", error)); }
    }

    protected NotebookInkBackend createWritingSurface(NotebookPage initial, NotebookInkBackend.Listener listener) throws Exception {
        return new NotebookInk(this, initial, listener);
    }

    private void configureViewport(int width, int height) {
        viewport = createViewport(width, height, 0);
        int centerPage = Math.max(1, Math.min(session.pageCount(), restoreCenterPage));
        NotebookScrollStore.State initialPosition = reopenPosition == null ? session.scrollPosition() : reopenPosition;
        int initialPage=pendingReadingView!=null?pendingReadingPage:restoreCenter?centerPage:initialPosition==null?session.pageNumber():initialPosition.page;
        viewport=viewport.forPage(Math.max(1,Math.min(session.pageCount(),initialPage)));
        if(!readingFlowKnown){
            if(viewport.singlePage!=0&&zoomFit==NotebookViewport.Fit.WIDTH&&!restoreCenter&&pendingReadingView==null)zoomFit=NotebookViewport.Fit.PAGE;
            readingFlowKnown=true;
        }
        if (zoomFit != NotebookViewport.Fit.CUSTOM) {
            zoom = viewport.fittedZoom(zoomFit, viewport.singlePage!=0?viewport.singlePage:restoreCenter ? centerPage : session.pageNumber());
            viewport = viewport.withView(zoom, 0);
        }
        NotebookScrollStore.State position = reopenPosition == null ? session.scrollPosition() : reopenPosition;
        reopenPosition = null;
        viewport=viewport.withView(zoom,position==null?viewport.panForPage(session.pageNumber()):viewport.panForAnchor(position.page,position.fraction));
        scrollY = position == null ? viewport.pageScroll(session.pageNumber())
            : viewport.scrollForAnchor(position.page, position.fraction);
        if (restoreCenter && NotebookPage.finite(restoreCenterX) && NotebookPage.finite(restoreCenterY)) {
            viewport = viewport.withView(zoom, viewport.panForPoint(centerPage, restoreCenterX, width / 2f));
            scrollY = viewport.scrollForPoint(centerPage, restoreCenterY, height / 2f);
        }
        restoreCenter = false;
        if (pendingReadingView != null) {
            int target = Math.max(1, Math.min(session.pageCount(), pendingReadingPage));
            viewport=viewport.forPage(target);
            zoomFit = NotebookViewport.Fit.CUSTOM;
            zoom = pendingReadingView.zoom;
            viewport = viewport.withView(zoom, 0); zoom = viewport.zoom;
            viewport = viewport.withView(zoom, viewport.panForPoint(target, pendingReadingView.centerX * viewport.pageWidth(target), width / 2f));
            scrollY = viewport.scrollForPoint(target, pendingReadingView.centerY * viewport.pageHeight(target), height / 2f);
            pendingReadingView = null;
        }
        activePage = viewport.centeredPage(scrollY);
        requestWindow();
    }

    private NotebookViewport createViewport(int width, int height, float pan) {
        List<NotebookViewport.Size> sizes = session.pageSizes();
        NotebookReadingSettings settings=currentReadingSettings();
        NotebookViewport result;
        if (sizes.size() == session.pageCount())
            result=new NotebookViewport(NotebookPdfReading.layout(sizes,session.pdfSource(),settings),width,height,dp(12),zoom,pan);
        else result=new NotebookViewport(session.pageCount(),page.width,page.height,width,height,dp(12),zoom,pan);
        int selected=Math.max(1,Math.min(session.pageCount(),activePage));
        return result.withLayout(settings.paged,settings.doublePage,settings.horizontal,selected,settings.cover);
    }

    private void refreshReadingViewport(){
        clearPdfText();
        if(viewport==null)return;
        int anchor=viewport.centeredPage(scrollY);float x=(viewport.width/2f-viewport.pageLeft(anchor))/viewport.scale(anchor);
        float y=(viewport.height/2f-viewport.pageTop(anchor,scrollY))/viewport.scale(anchor),oldScale=viewport.scale(anchor);
        NotebookViewport next=createViewport(viewport.width,viewport.height,0).forPage(anchor);
        if(zoomFit==NotebookViewport.Fit.CUSTOM)zoom=oldScale*next.zoom/next.scale(anchor);
        else zoom=next.fittedZoom(zoomFit,anchor);
        viewport=next.withView(zoom,0);viewport=viewport.withView(zoom,viewport.panForPoint(anchor,x,viewport.width/2f));
        scrollY=viewport.scrollForPoint(anchor,y,viewport.height/2f);activePage=anchor;
        tiles.clear();selectionTiles.clear();selectionTilePages.clear();scrolling=true;savePosition=true;settleRead=true;++viewportRevision;
        updatePageLabel();requestWindow();
    }

    private boolean prepareCrop(){
        NotebookReadingSettings settings=currentReadingSettings();
        if(session.pdfSource()==null||settings.crop==NotebookReadingSettings.Crop.NONE||settings.crop==NotebookReadingSettings.Crop.MANUAL)return true;
        boolean ready=true;HashSet<UUID> visibleIds=new HashSet<>();
        for(int number:viewport.visiblePages(scrollY)){
            NotebookPage current=pages.get(number);if(current==null||current.pdfPage==0)continue;visibleIds.add(current.id);
            NotebookCropBox area=settings.crop==NotebookReadingSettings.Crop.AUTO?NotebookCropBox.FULL:settings.manual(number,current.id);
            if(NotebookPdfReading.cached(session.pdfSource(),current.pdfPage,area)!=null||cropFailures.contains(current.id))continue;
            ready=false;if(cropRequests.containsKey(current.id))continue;
            final int request=generation;
            cropRequests.put(current.id,NotebookPdfReading.crop(session.pdfSource(),current.pdfPage,current.width,current.height,area,(box,error)->{
                cropRequests.remove(current.id);
                if(!active||request!=generation)return;
                NotebookReadingSettings now=currentReadingSettings();
                NotebookCropBox nowArea=now.crop==NotebookReadingSettings.Crop.AUTO?NotebookCropBox.FULL:now.manual(number,current.id);
                if(now.crop!=settings.crop||!area.equals(nowArea))return;
                if(error!=null){cropFailures.add(current.id);Toast.makeText(this,error.getMessage(),Toast.LENGTH_LONG).show();}
                refreshReadingViewport();
            }));
        }
        java.util.Iterator<Map.Entry<UUID,NotebookPdfReading.Request>> old=cropRequests.entrySet().iterator();
        while(old.hasNext()){Map.Entry<UUID,NotebookPdfReading.Request> e=old.next();if(!visibleIds.contains(e.getKey())){e.getValue().cancel();old.remove();}}
        return ready;
    }

    private void backgroundsChanged() {
        if (!active || shownError != null) return;
        tiles.clear(); selectionTiles.clear(); selectionTilePages.clear();
        if (figureEditor != null) figureEditor.update(viewport, pages, scrollY);
        if (selectionDrag.isActive()) { selectionBackgroundDirty = true; scheduleSelectionFrame(); }
        else if (dragging || flinging || figureNavigationPreview) schedulePreview();
        else if (scrolling) installViewport();
        refreshRestingPaper();
    }

    /** Prepare only visible screen-resolution PDF regions before native handwriting resumes. */
    private boolean preparePdfBackgrounds() {
        File source = session.pdfSource();
        if (viewport == null) return true;
        if(!prepareCrop())return false;
        pdfBackgrounds.setContrast(currentReadingSettings().contrast);
        List<NotebookPdfTiles.Tile> visible = new ArrayList<>();
        HashSet<Integer> sourcePages = new HashSet<>();
        if (source != null) for (int id : viewport.visiblePages(scrollY)) {
            NotebookPage current = pages.get(id);
            if (current == null || current.pdfPage == 0) continue;
            sourcePages.add(current.pdfPage);
            visible.addAll(NotebookPdfTiles.visible(current.pdfPage,
                current.width * (double) viewport.scale(id), current.height * (double) viewport.scale(id),
                viewport.pageLeft(id), viewport.pageTop(id, scrollY), viewport.width, viewport.height));
        }
        boolean figuresReady = figureImages.prepare(NotebookFigureLayer.visible(viewport, pages, scrollY));
        return pdfBackgrounds.prepare(source, visible, sourcePages) && figuresReady;
    }

    private List<Integer> wantedPages() {
        List<Integer> visible = viewport.visiblePages(scrollY);
        if (visible.isEmpty()) visible = java.util.Collections.singletonList(viewport.centeredPage(scrollY));
        List<Integer> result = new ArrayList<>();
        int first = Math.max(1, visible.get(0) - 1);
        int last = Math.min(viewport.pageCount, visible.get(visible.size() - 1) + 1);
        for (int id = first; id <= last; id++) result.add(id);
        return result;
    }

    private void requestWindow() {
        if (!active || viewport == null || fetching || shownError != null) return;
        List<Integer> wanted = wantedPages();
        boolean loaded = true;
        for (int id : wanted) if (!pages.containsKey(id)) loaded = false;
        if (loaded && (dragging || flinging || !settleRead)) {
            if (!dragging && !flinging && scrolling) installViewport();
            return;
        }
        fetching = true;
        final int request = generation;
        final long revision = viewportRevision;
        session.window(wanted, (ignored, error) -> {
            if (!active || request != generation) return;
            fetching = false;
            mergeWindow();
            if (error != null) { showError(error); return; }
            if (!dragging && !flinging && revision == viewportRevision) settleRead = false;
            // A long drag can outrun a previous read. Load the latest window, never enable
            // writing over a placeholder or reuse an old page's coordinates.
            requestWindow();
            if (selectionDrag.isActive()) {
                selectionBackgroundDirty = true; scheduleSelectionFrame();
            } else if (dragging || flinging || figureNavigationPreview) schedulePreview();
        });
    }

    private void mergeWindow() {
        if (viewport == null) return;
        viewportBuffer.window(session.window(), wantedPages());
        updatePreviewPages();
        preparePdfBackgrounds();
        if (figureEditor != null) figureEditor.update(viewport, pages, scrollY);
    }

    private void updatePreviewPages() {
        for (Map.Entry<Integer, NotebookPage> entry : viewportBuffer.current().entrySet())
            if (pages.get(entry.getKey()) != entry.getValue()) tiles.remove(entry.getKey());
        pages.clear(); pages.putAll(viewportBuffer.current());
        tiles.keySet().retainAll(wantedPages());
    }

    private void installViewport() {
        boolean modalPreview = editing && (readingMenu != null || paperMenu != null);
        if (!active || dragging || flinging || figureNavigationPreview || editing && !modalPreview || changingWorkspace || viewport == null || shownError != null) return;
        if (settleRead) { requestWindow(); return; }
        for (int id : viewport.visiblePages(scrollY)) if (!pages.containsKey(id)) { requestWindow(); return; }
        if (!preparePdfBackgrounds()) return;
        try {
            ink.pauseForEdit();
            if (shownError != null) return;
            if(hasVisibleMarkdown())ink.useViewPaper();
            refreshRestingPaper();
            ink.setPenWidth(fittedPenWidth());
            ink.setEraserWidth(fittedEraserWidth());
            ink.setSelectionMode(placingPaste() || selectionOutline != null || figureEditor != null);
            updateOverlayBounds();
            NotebookPage composed = viewport.compose(pages, scrollY);
            if (firstViewport) {
                ink.setPage(composed); ink.setPaperRenderer(this::drawPaper);
                firstViewport = false;
            } else if (!ink.updateViewport(composed, this::drawPaper)) {
                if (shownError != null) return;
                if (modalPreview) return;
                // Retire a rare unsettled private native stroke. Recreate at the same anchor.
                NotebookPage seed = page;
                reopenPosition = new NotebookScrollStore.State(viewport.anchorPage(scrollY), viewport.anchorFraction(scrollY));
                persistPosition();
                NotebookLasso.Selection retainedSelection = selection;
                NotebookFigure retainedSnapshot = snapshotSelection;
                List<NotebookPage.Point> retainedOutline = selectionOutline;
                int retainedPage = selectionPage;
                openCanvas(seed);
                selection = retainedSelection; snapshotSelection = retainedSnapshot; selectionOutline = retainedOutline; selectionPage = retainedPage;
                return;
            }
            scrolling = false; cleanupInk = false;
            updatePageLabel(); updateControls();
            if (!modalPreview) ink.start();
            if (savePosition) { savePosition = false; persistPosition(); }
            scheduleSaveState();
        } catch (Exception error) { showError(new IOException("Could not display the notebook viewport", error)); }
    }

    private void persistPosition() {
        if (viewport == null || shownError != null || session.error() != null) return;
        // While the overview changes order, this covered canvas still has the old page numbers.
        if (overview != null && (overview.pagesChanged() || overview.hasPendingPageChange())) return;
        final int request = generation;
        session.saveScroll(viewport.anchorPage(scrollY), viewport.anchorFraction(scrollY), (ignored, error) -> {
            if (!active || request != generation) return;
            if (error != null) showError(error);
        });
    }

    private void acceptStroke(NotebookPage.Stroke stroke, int request) {
        if (viewport == null) return;
        Map<Integer, List<NotebookPage.Stroke>> split = viewport.splitStroke(stroke, scrollY);
        int first = split.isEmpty() ? 0 : split.keySet().iterator().next();
        if (first != 0) activePage = first;
        for (NotebookPage.Point point : stroke.points)
            if (viewport.pageAt(point.x, point.y, scrollY) != first) cleanupInk = true;
        if (split.isEmpty()) cleanupInk = true;
        // Immediate preview state includes completed ink even before the background save.
        final long token = viewportBuffer.append(split);
        updatePreviewPages();
        writingGate.defer(paperAfterWriting);
        session.appendViewport(split, (ignored, error) -> {
            if (!active || request != generation) return;
            NotebookPage extra = viewport == null ? null : session.window().get(viewport.pageCount + 1);
            if (error == null && extra != null) {
                // Only the tail grew. Existing strokes retain their exact screen coordinates,
                // including another stroke already in progress while this save completed.
                viewport = viewport.withExtraPaper(extra);
                ++viewportRevision;
                writingGate.defer(showExtraPaper);
            }
            viewportBuffer.complete(token, session.window(), wantedPages());
            updatePreviewPages();
            if (error != null) { showError(error); return; }
            if (dragging) schedulePreview();
            updateHistoryControls();
            scheduleSaveState();
        });
    }

    private void showExtraPaper() {
        if (!active || viewport == null || shownError != null || changingWorkspace) return;
        updatePageLabel();
        updateControls();
        if (viewport.visiblePages(scrollY).contains(viewport.pageCount)) {
            cleanupInk = true;
            if (canEdit()) installViewport();
        }
    }

    private void finger(MotionEvent event) {
        if (viewport == null || shownError != null) return;
        int action = event.getActionMasked(), changed = event.getActionIndex();
        boolean stoppedFling = action == MotionEvent.ACTION_DOWN && stopFling();
        if(pdfTextTools.touch(event)){pdfPress.cancel();return;}
        if(action==MotionEvent.ACTION_DOWN)clearPdfText();
        if(pdfPress!=null&&pdfPress.touch(event))return;
        if (action == MotionEvent.ACTION_DOWN) {
            boolean continueLoading = active && !changingWorkspace && scrolling && !dragging && !editing
                && shownError == null && session.error() == null && ink != null && !ink.isPenDown();
            if (!canEdit() && !continueLoading) return;
            collapseNoteActions();
            if (stoppedFling) linkTap.cancel();
            else linkTap.begin(event.getX(changed), event.getY(changed), event.getEventTime(), dp(10), writingRevision);
            rememberGestureStart();
            fingerWritingRevision=writingRevision;
            pageTurnEligible=!stoppedFling&&event.getPointerCount()==1&&event.getToolType(changed)==MotionEvent.TOOL_TYPE_FINGER;
            // A resting palm must not switch off native handwriting. Pause it only once
            // movement establishes an actual navigation gesture.
            dragging = true; moved = false; gestureEngaged = false;
            pinching = false;
            pinchAllowed = NotebookSettings.pinchZoomEnabled(this);
            fingerId = event.getPointerId(changed);
            fingerOriginX = fingerX = event.getX(changed);
            fingerOrigin = fingerY = event.getY(changed);
            if (event.getPointerCount() == 1 && event.getToolType(changed) == MotionEvent.TOOL_TYPE_FINGER)
                scrollMotion.begin(event);
            return;
        }
        if (!dragging) return;
        if (event.getPointerCount() != 1 || action == MotionEvent.ACTION_CANCEL) {
            pageTurnEligible = false;
            scrollMotion.cancelDrag();
        }
        if (action == MotionEvent.ACTION_POINTER_DOWN) linkTap.cancel();
        if (action == MotionEvent.ACTION_MOVE) {
            int pointer = event.findPointerIndex(fingerId);
            scrollMotion.track(event);
            if (pointer >= 0) linkTap.move(event.getX(pointer), event.getY(pointer));
        }
        int first = -1, second = -1;
        for (int i = 0; i < event.getPointerCount(); i++) {
            if (action == MotionEvent.ACTION_POINTER_UP && i == changed
                    || event.getToolType(i) != MotionEvent.TOOL_TYPE_FINGER) continue;
            if (first < 0) first = i; else if (second < 0) second = i;
        }
        if (first >= 0 && second >= 0 && action != MotionEvent.ACTION_UP && action != MotionEvent.ACTION_CANCEL) {
            float x = (event.getX(first) + event.getX(second)) / 2;
            float y = (event.getY(first) + event.getY(second)) / 2;
            float distance = (float) Math.hypot(event.getX(first) - event.getX(second),
                event.getY(first) - event.getY(second));
            if (!pinching) {
                pinchIntent.begin(event.getDownTime(), event.getEventTime(), distance, dp(12));
                pinching = true; pinchDistance = distance; pinchX = x; pinchY = y;
                return;
            }
            if (pinchAllowed && action == MotionEvent.ACTION_MOVE && pinchIntent.update(event.getEventTime(), distance)
                    && pinchDistance > dp(8) && distance > dp(8)) {
                if (!engageNavigation()) return;
                float minimum = Math.min(.1f, viewport.fittedZoom(NotebookViewport.Fit.PAGE, activePage));
                float maximum = Math.max(8f, viewport.fittedZoom(NotebookViewport.Fit.HEIGHT, activePage));
                float nextZoom = Math.max(minimum, Math.min(maximum, zoom * distance / pinchDistance));
                zoomAt(nextZoom, pinchX, pinchY, x, y);
                zoomFit = NotebookViewport.Fit.CUSTOM;
                moved = true;
                showZoomBadge();
                pinchDistance = distance; pinchX = x; pinchY = y;
            }
            return;
        }
        if (pinching) {
            pinching = false;
            if (first >= 0) {
                fingerId = event.getPointerId(first);
                fingerOriginX = fingerX = event.getX(first);
                fingerOrigin = fingerY = event.getY(first);
            }
        }
        int index = event.findPointerIndex(fingerId);
        if (action == MotionEvent.ACTION_POINTER_UP && event.getPointerId(changed) == fingerId) {
            for (int i = 0; i < event.getPointerCount(); i++) {
                if (i == changed || event.getToolType(i) != MotionEvent.TOOL_TYPE_FINGER) continue;
                fingerId = event.getPointerId(i); fingerX = event.getX(i); fingerY = event.getY(i);
                if (!moved) { fingerOriginX = fingerX; fingerOrigin = fingerY; }
                return;
            }
        }
        if (action == MotionEvent.ACTION_MOVE && index >= 0) {
            float x = event.getX(index), y = event.getY(index);
            if (!moved && Math.hypot(x - fingerOriginX, y - fingerOrigin) < dp(10)) return;
            if (!engageNavigation()) return;
            moved = true;
            dragTo(x, y);
            schedulePreview(); requestWindow();
        } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL || index < 0
                || action == MotionEvent.ACTION_POINTER_UP && event.getPointerId(changed) == fingerId) {
            boolean released = action == MotionEvent.ACTION_UP && index >= 0 && scrollMotion.tracking();
            if (released && moved && gestureEngaged) dragTo(event.getX(index), event.getY(index));
            if (gestureEngaged && action == MotionEvent.ACTION_CANCEL && gestureStartViewport != null) {
                viewport = gestureStartViewport; scrollY = gestureStartScroll;
                zoom = gestureStartZoom; zoomFit = gestureStartFit;
                tiles.clear(); ++viewportRevision; updatePageLabel();
            }
            gestureStartViewport = null;
            int releasedPointer = fingerId;
            dragging = false; fingerId = -1;
            zoomBadge.dismiss();
            main.removeCallbacks(previewFrame);
            if(action==MotionEvent.ACTION_UP&&pageTurnEligible&&fingerWritingRevision==writingRevision&&!ink.isPenDown()){
                int target=NotebookPageTurn.target(viewport,event.getX(changed)-fingerOriginX,event.getY(changed)-fingerOrigin,dp(48));
                if(target>0){scrollMotion.cancelDrag();linkTap.cancel();pauseForEdit();if(shownError==null)jumpToPage(target);return;}
            }
            if (!gestureEngaged) {
                scrollMotion.cancelDrag();
                boolean follow = action == MotionEvent.ACTION_UP && !scrolling
                    && linkTap.finish(event.getX(changed), event.getY(changed), event.getEventTime(),
                        writingRevision, ink.isPenDown());
                if (follow && (selectFigureAt(event.getX(changed), event.getY(changed))
                        || followPdfLink(event.getX(changed), event.getY(changed)))) return;
                if (follow && pageTurnEligible) {
                    if (moveScreenTap(event.getX(changed), event.getY(changed))) return;
                    if (viewport != null && viewport.singlePage != 0) {
                        int target=NotebookPageTurn.tapTarget(viewport,scrollY,event.getX(changed),event.getY(changed));
                        if(target>0){linkTap.cancel();pauseForEdit();if(shownError==null)jumpToPage(target);return;}
                    }
                }
                linkTap.cancel();
                if (scrolling) requestWindow();
                scheduleSaveState();
                return;
            }
            if (released && moved && scrollMotion.release(event, releasedPointer,
                    NotebookSettings.scrollSpeed(this), viewport, scrollY)) {
                flinging = true;
                main.post(flingFrame);
                return;
            }
            scrollMotion.cancelDrag();
            if (!moved && !settleRead && !firstViewport && !cleanupInk) {
                scrolling = false; ink.start(); scheduleSaveState();
            } else settleNavigation(moved);
        }
    }

    private void dragTo(float x, float y) {
        viewport = viewport.withView(zoom, viewport.pan + fingerX - x);
        scrollY = viewport.clampScroll(scrollY + fingerY - y);
        fingerX = x;
        fingerY = y;
        ++viewportRevision;
    }

    private void advanceFling() {
        if (!active || !flinging || viewport == null || shownError != null) return;
        if (scrollMotion.advance()) {
            NotebookViewport next = viewport.withView(zoom, scrollMotion.x());
            float position = next.clampScroll(scrollMotion.y());
            if (next != viewport || position != scrollY) {
                viewport = next;
                scrollY = position;
                ++viewportRevision;
                main.removeCallbacks(previewFrame);
                drawPreview();
                requestWindow();
            }
        }
        if (!flinging) return;
        if (!scrollMotion.finished()) main.postDelayed(flingFrame, 24);
        else {
            stopFling();
            settleNavigation(true);
        }
    }

    private boolean stopFling() {
        if (!flinging) return false;
        flinging = false;
        main.removeCallbacks(flingFrame);
        main.removeCallbacks(previewFrame);
        scrollMotion.stop();
        savePosition = true;
        settleRead = true;
        activePage = viewport.centeredPage(scrollY);
        return true;
    }

    private void settleNavigation(boolean changed) {
        activePage = viewport.centeredPage(scrollY);
        savePosition |= changed;
        settleRead = true;
        ++viewportRevision;
        requestWindow();
    }

    private void rememberGestureStart() {
        gestureStartViewport = viewport; gestureStartScroll = scrollY;
        gestureStartZoom = zoom; gestureStartFit = zoomFit;
    }

    private boolean engageNavigation() {
        clearPdfText();
        if (gestureEngaged) return true;
        if (ink == null || ink.isPenDown()) return false;
        pauseForEdit();
        if (shownError != null) return false;
        if (selectionOutline != null) { clearSelection(); cleanupInk = true; }
        gestureEngaged = true; editing = false; scrolling = true;
        return true;
    }

    private void zoomAt(float nextZoom, float fromX, float fromY, float toX, float toY) {
        int id = viewport.pageAt(fromX,fromY,scrollY);
        if(id==0)id = viewport.nearestPage(fromY, scrollY);
        float x = (fromX - viewport.pageLeft(id)) / viewport.scale(id);
        float y = (fromY - viewport.pageTop(id, scrollY)) / viewport.scale(id);
        NotebookViewport next = viewport.withView(nextZoom, 0);
        next = next.withView(nextZoom, next.panForPoint(id, x, toX));
        scrollY = next.scrollForPoint(id, y, toY);
        viewport = next; zoom = nextZoom;
        tiles.clear(); ++viewportRevision;
        updatePageLabel();
        schedulePreview(); requestWindow();
    }

    private String zoomLabel() { return Math.round(zoom * 100) + "%"; }

    private void showZoomBadge() {
        zoomBadgeText.setText(zoomLabel());
        if (zoomBadge.isShowing() || !canvas.isAttachedToWindow()) return;
        int unspecified = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED);
        zoomBadgeText.measure(unspecified, unspecified);
        int[] location = new int[2]; canvas.getLocationOnScreen(location);
        int x = location[0] + (canvas.getWidth() - zoomBadgeText.getMeasuredWidth()) / 2;
        int y = location[1] + canvas.getHeight() - dp(24) - zoomBadgeText.getMeasuredHeight();
        NotebookPopupHost.show(zoomBadge, canvas, Gravity.TOP | Gravity.LEFT, x, Math.max(location[1], y));
    }

    private void captureViewCenter() {
        if (viewport == null) return;
        if (overview != null && (overview.pagesChanged() || overview.hasPendingPageChange())) {
            restoreCenter = false;
            return;
        }
        restoreCenter = true; restoreCenterPage = viewport.centeredPage(scrollY);
        restoreCenterX = (viewport.width / 2f - viewport.pageLeft(restoreCenterPage)) / viewport.scale(restoreCenterPage);
        restoreCenterY = (viewport.height / 2f - viewport.pageTop(restoreCenterPage, scrollY)) / viewport.scale(restoreCenterPage);
    }

    private void schedulePreview() {
        if (active && (dragging && gestureEngaged || flinging || figureNavigationPreview) && !main.hasCallbacks(previewFrame)) main.postDelayed(previewFrame, 24);
    }

    private void prepareStrokePaths() {
        List<NotebookPage> visible = new ArrayList<>();
        for (int id : viewport.visiblePages(scrollY)) { NotebookPage source = pages.get(id); if (source != null) visible.add(source); }
        strokePaths.prepare(visible);
    }

    private void drawPreview() {
        if (!active || !(dragging && gestureEngaged || flinging || figureNavigationPreview) || viewport == null || shownError != null) return;
        try {
            prepareStrokePaths();
            preparePdfBackgrounds();
            if(hasVisibleMarkdown())ink.useViewPaper();
            if(ink.usesViewPaper()){ink.showScrollPreview(null);refreshRestingPaper();return;}
            if (preview == null) preview = Bitmap.createBitmap(viewport.width, viewport.height, Bitmap.Config.RGB_565);
            Canvas drawing = new Canvas(preview);
            drawing.drawColor(Color.WHITE);
            for (int id : viewport.visiblePages(scrollY)) {
                int clipped=drawing.save();clipReadingPage(drawing,id);
                float top = viewport.pageTop(id, scrollY), left = viewport.pageLeft(id);
                NotebookPage current = pages.get(id);
                if (current == null) {
                    Paint paint = new Paint(); paint.setColor(Color.WHITE);
                    drawing.drawRect(left, top, viewport.pageRight(id), top + viewport.pageHeight(id) * viewport.scale(id), paint);
                    paint.setColor(0xff555555); paint.setTextSize(dp(16));
                    drawing.drawText("Loading page " + id + "…", dp(20), Math.max(dp(30), top + dp(30)), paint);
                    drawing.restoreToCount(clipped);continue;
                }
                int width = Math.max(1, (int) Math.ceil(current.width * viewport.scale(id)));
                int height = Math.max(1, (int) Math.ceil(current.height * viewport.scale(id)));
                // A pinch changes scale every frame; render into the reused viewport bitmap
                // instead of repeatedly allocating and discarding page-sized tiles.
                if (current.pdfPage == 0 && !pinching && width <= viewport.width * 2 && height <= viewport.height * 2
                        && (long) width * height <= (long) viewport.width * viewport.height * 2) {
                    Bitmap tile = tiles.get(id);
                    if (tile == null) {
                        tile = Bitmap.createBitmap(width, height, Bitmap.Config.RGB_565);
                        Canvas tileCanvas = new Canvas(tile);
                        tileCanvas.drawColor(Color.WHITE);
                        tileCanvas.scale(viewport.scale(id), viewport.scale(id));
                        drawPage(tileCanvas, current, true);
                        tiles.put(id, tile);
                    }
                    drawing.drawBitmap(tile, left, top, null);
                } else {
                    drawing.save(); drawing.translate(left, top);
                    drawing.scale(viewport.scale(id), viewport.scale(id));
                    drawPage(drawing, current, true); drawing.restore();
                }
                drawing.restoreToCount(clipped);
            }
            drawPageBoundaries(drawing);
            ink.showScrollPreview(preview);
        } catch (Exception error) { showError(new IOException("Could not scroll the notebook", error)); }
    }

    private boolean restingPaperReady(){
        return viewport!=null && ink!=null && ink.usesViewPaper();
    }
    private boolean hasVisibleMarkdown(){
        if(viewport==null)return false;
        for(NotebookFigureLayer.Request request:NotebookFigureLayer.visible(viewport,pages,scrollY))
            if(request.figure.markdown!=null)return true;
        return false;
    }
    private void refreshRestingPaper(){
        if(restingPaper==null)return;
        // Navigation/editing already owns a paused writer and needs its replacement immediately.
        // Ordinary completed ink stays visible natively throughout a burst, including pending saves.
        if (active && !editing && !scrolling && !dragging && !writingGate.isQuiet()) {
            writingGate.defer(paperAfterWriting); return;
        }
        writingGate.cancel(paperAfterWriting);
        if(restingPaperReady()){prepareStrokePaths();restingPaper.show();}
    }

    private void finishWritingUi() {
        if (!active || ink == null || shownError != null) return;
        deviceStatus.setWriting(false);
        collapseNoteActions();
        updateHistoryControls();
        refreshRestingPaper();
    }
    private List<Rect> restingPaperExclusions(){
        // Persistent paper is below native ink and every popup. Paint behind
        // controls so transparent gaps reveal the note rather than blank boxes.
        // Native input still uses the separate, unchanged control exclusions.
        return Collections.emptyList();
    }
    private void drawRestingPaper(Canvas drawing){
        if(selectionViewPreview && selection!=null){drawClearSelectionScene(drawing);return;}
        // Draw directly into the same hardware View canvas as the figure preview.
        // Paper and saved ink stay on this canvas during every interaction.
        // The transparent native surface above it contains only live pen trails.
        drawing.drawColor(Color.WHITE);
        for(int id:viewport.visiblePages(scrollY)){
            NotebookPage current=pages.get(id);if(current==null)continue;
            int save=drawing.save();
            try{clipReadingPage(drawing,id);drawing.translate(viewport.pageLeft(id),viewport.pageTop(id,scrollY));
                drawing.scale(viewport.scale(id),viewport.scale(id));drawPage(drawing,current,true,true);
            }finally{drawing.restoreToCount(save);}
        }
        drawPageBoundaries(drawing);drawSelectionOutline(drawing,0,0);
    }

    private void drawPaper(Canvas drawing, int width, int height) {
        drawing.drawColor(Color.WHITE);
        if (viewport == null) return;
        for (int id : viewport.visiblePages(scrollY)) {
            NotebookPage current = pages.get(id);
            if (current == null) continue;
            drawing.save(); drawing.translate(viewport.pageLeft(id), viewport.pageTop(id, scrollY));
            NotebookCropBox crop=viewport.crop(id);
            drawing.scale(viewport.scale(id), viewport.scale(id));
            drawing.clipRect(crop.left*current.width,crop.top*current.height,crop.right*current.width,crop.bottom*current.height);
            drawPage(drawing, current, false); drawing.restore();
        }
        drawPageBoundaries(drawing);
        drawSelectionOutline(drawing, 0, 0);
    }

    /** Screen-only hairline: stay visible at every zoom, without entering saved ink or PDFs. */
    private void drawPageBoundaries(Canvas drawing) {
        if (viewport == null) return;
        NotebookPaper.drawBoundaries(drawing, viewport, scrollY, dp(1));
    }

    private void drawPage(Canvas drawing, NotebookPage current, boolean includeInk) {
        drawPage(drawing,current,includeInk,false);
    }
    private void drawPage(Canvas drawing, NotebookPage current, boolean includeInk, boolean clearFigurePreview) {
        drawing.save(); drawing.clipRect(0, 0, current.width, current.height);
        int number=session.pageNumber(current.id);
        if(viewport!=null&&number>0&&number<=viewport.pageCount){NotebookCropBox box=viewport.crop(number);
            drawing.clipRect(box.left*current.width,box.top*current.height,box.right*current.width,box.bottom*current.height);}
        drawing.drawColor(Color.WHITE);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        if (current.pdfPage > 0) {
            paint.setFilterBitmap(true);
            if (!pdfBackgrounds.draw(drawing, current.pdfPage, current.width, current.height, paint)) {
                paint.setColor(0xff555555); paint.setTextSize(Math.max(16, current.width / 40f));
                drawing.drawText("Loading PDF page…", 20, 45, paint);
            } else pdfTextTools.draw(drawing,current);
        } else NotebookPaper.draw(drawing, current, paint, 1);
        for (NotebookFigure figure : current.figures)
            if (figureEditor == null || !(clearFigurePreview ? figureEditor.covers(figure) : figureEditor.omits(figure)))
                figureImages.draw(drawing, figure);
        if(clearFigurePreview && figureEditor!=null)figureEditor.drawPreview(drawing,number);
        if (includeInk) {
            for (NotebookPage.Stroke stroke : current.strokes)
                strokePaths.draw(drawing, stroke, paint);
        }
        drawing.restore();
    }
    private void clipReadingPage(Canvas drawing,int number){
        drawing.clipRect(viewport.viewLeft(number),viewport.viewTop(number,scrollY),viewport.viewRight(number),viewport.viewBottom(number,scrollY));
    }

    private void showFloatingTools() {
        if (isEbookWorkspace()) {
            ebookEditorVisible(hasWindowEditor());
            if (!hasWindowEditor()) { floatingTools.hide(); return; }
        }
        if (isBrowserWorkspace() && !floatingTools.hasBrowserControls()) return;
        if (floatingTools != null && !floatingTools.isShowing() && workspaceInteractive() && overview == null) {
            floatingTools.show(workspaceRoot, toolsX, toolsY);
            if (placeToolsBelowStatus && floatingTools.isShowing()) {
                floatingTools.avoidStatusIslands(notebookStatusBounds, deviceStatusBounds);
                placeToolsBelowStatus = false;
                getPreferences(MODE_PRIVATE).edit().putBoolean("floatingStatusLayout", true).apply();
            }
        }
    }

    private void updateOverlayBounds() {
        if(restingPaper!=null)restingPaper.refresh();
        if (ink == null) return;
        List<Rect> bounds = new ArrayList<>();
        for (NotebookCompanion window : noteWindows.values()) bounds.addAll(window.exclusions());
        if (noteTray != null) bounds.add(noteTray.bounds());
        if (selectionTools != null) bounds.add(selectionTools.bounds());
        if(pdfTextTools!=null)bounds.add(pdfTextTools.bounds());
        if(aiWindows!=null)bounds.addAll(aiWindows.exclusions());
        bounds.addAll(documentExclusions);
        NotebookWorkspace.Pane editor=workspace.find(session.notebookId());
        if(editor!=null&&editor.collapsed&&aiWindows!=null&&aiWindows.mainChat()){
            int[] origin=new int[2];workspaceRoot.getLocationOnScreen(origin);
            bounds.add(new Rect(origin[0],origin[1],origin[0]+workspaceRoot.getWidth(),origin[1]+workspaceRoot.getHeight()));
        }
        bounds.add(floatingKeyboardBounds);
        bounds.add(toolHintBounds);
        bounds.add(toolsBounds); bounds.add(notebookStatusBounds); bounds.add(deviceStatusBounds); bounds.add(widthPopupBounds); bounds.add(viewNavigationBounds);
        if (viewport != null) {
            int[] origin = new int[2]; ink.view().getLocationOnScreen(origin);
            if(viewport.spread||viewport.horizontal){
                List<Rect> empty=new ArrayList<>();empty.add(new Rect(0,0,viewport.width,viewport.height));
                for(int id:viewport.visiblePages(scrollY)){
                    Rect paper=new Rect((int)Math.floor(viewport.viewLeft(id)),(int)Math.floor(viewport.viewTop(id,scrollY)),
                        (int)Math.ceil(viewport.viewRight(id)),(int)Math.ceil(viewport.viewBottom(id,scrollY)));
                    List<Rect> next=new ArrayList<>();
                    for(Rect region:empty){int left=Math.max(region.left,paper.left),top=Math.max(region.top,paper.top);
                        int right=Math.min(region.right,paper.right),bottom=Math.min(region.bottom,paper.bottom);
                        if(right<=left||bottom<=top){next.add(region);continue;}
                        Rect intersection=new Rect(left,top,right,bottom);
                        if(region.top<intersection.top)next.add(new Rect(region.left,region.top,region.right,intersection.top));
                        if(intersection.bottom<region.bottom)next.add(new Rect(region.left,intersection.bottom,region.right,region.bottom));
                        if(region.left<intersection.left)next.add(new Rect(region.left,intersection.top,intersection.left,intersection.bottom));
                        if(intersection.right<region.right)next.add(new Rect(intersection.right,intersection.top,region.right,intersection.bottom));
                    }empty=next;
                }
                for(Rect region:empty)addPageExclusion(bounds,origin,region.left,region.top,region.right,region.bottom);
            }else{
            int left = Math.max(0, (int) Math.floor(viewport.viewLeft(1)));
            int right = Math.min(viewport.width, (int) Math.ceil(viewport.viewRight(1)));
            addPageExclusion(bounds, origin, 0, 0, left, viewport.height);
            addPageExclusion(bounds, origin, right, 0, viewport.width, viewport.height);
            int bottom = 0;
            for (int id : viewport.visiblePages(scrollY)) {
                int top = Math.max(0, Math.min(viewport.height, (int) Math.floor(viewport.viewTop(id, scrollY))));
                addPageExclusion(bounds, origin, 0, bottom, viewport.width, top);
                bottom = Math.max(bottom, Math.min(viewport.height,
                    (int) Math.ceil(viewport.viewBottom(id, scrollY))));
            }
            addPageExclusion(bounds, origin, 0, bottom, viewport.width, viewport.height);
            }
        }
        ink.setOverlayBounds(bounds.toArray(new Rect[0]));
    }

    private void addPageExclusion(List<Rect> bounds, int[] origin, int left, int top, int right, int bottom) {
        if (right > left && bottom > top)
            bounds.add(new Rect(origin[0] + left, origin[1] + top, origin[0] + right, origin[1] + bottom));
    }

    private void finishToolsContact() {
        if (!toolsContact) return;
        lastInputAt = SystemClock.uptimeMillis();
        toolsContact = false;
        if (chatOverlaysPending) writingGate.defer(restoreChatOverlays);
        if (independentWithoutEditor()) {
            NotebookFloatingTools.Action action=pendingToolAction;pendingToolAction=null;
            if (active && action != null) performToolAction(action);
            return;
        }
        if (pendingToolAction == NotebookFloatingTools.Action.PEN || pendingToolAction == NotebookFloatingTools.Action.ERASER
                || pendingToolAction == NotebookFloatingTools.Action.LASSO || pendingToolAction == NotebookFloatingTools.Action.MAGIC_SELECT) writingHistory = true;
        else if (pendingToolAction != null && pendingToolAction != NotebookFloatingTools.Action.ZEN) writingHistory = false;
        if (!active || shownError != null || ink == null) { pendingToolAction = null; return; }
        final int request = generation;
        final boolean restore = toolsMoved;
        session.load((loaded, error) -> {
            if (!active || request != generation) return;
            mergeWindow();
            if (error != null) { pendingToolAction = null; showError(error); return; }
            editing = false;
            // Moving the native clip can reveal ink previously covered by the palette.
            // Recompose once at release; an ordinary tap/no-op reuses the paused tracks.
            if (restore) installViewport(); else ink.start();
        });
    }

    private void performToolAction(NotebookFloatingTools.Action action) {
        if (placingPaste() && canEdit()) {
            cancelPaste(action == NotebookFloatingTools.Action.PASTE ? null : () -> performToolAction(action));
            return;
        }
        switch (action) {
            case NOTES: case AI_CHAT: case OPEN_BROWSER: case OPEN_EBOOK:
                workspaceWindowTool(action, floatingTools.button(action), floatingTools.bounds(), floatingTools.isVertical());
                return;
            default: break;
        }
        if(action!=NotebookFloatingTools.Action.AI_CHAT&&aiWindows!=null)aiWindows.hideTray();
        if (!workspaceInteractive()) return;
        if (independentWithoutEditor()) {
            if (action == NotebookFloatingTools.Action.ORIENTATION) {
                if(noteTray!=null)noteTray.hide();floatingTools.setVertical(!floatingTools.isVertical());
                getPreferences(MODE_PRIVATE).edit().putBoolean("toolsVertical",floatingTools.isVertical()).apply();
            } else if (action == NotebookFloatingTools.Action.COLLAPSE) {
                if(noteTray!=null)noteTray.hide();floatingTools.setCollapsed(!floatingTools.isCollapsed());
                rememberToolsCollapsed();
            } else if (action == NotebookFloatingTools.Action.ZEN) {
                zenMode=!zenMode;deviceStatus.setZenMode(zenMode);statusIslands.setZenMode(zenMode);updateZenButton();
            }
            return;
        }
        switch (action) {
            case ADD_PAGE: addPage(); break;
            case PEN: selectTool(NotebookInk.Tool.PEN); break;
            case ERASER: selectTool(NotebookInk.Tool.ERASER); break;
            case MAGIC_SELECT: selectTool(NotebookInk.Tool.MAGIC_SELECT); break;
            case LASSO: selectTool(NotebookInk.Tool.LASSO); break;
            case PASTE: beginPaste(session.latestIsFigure()); break;
            case MORE: pageInformation(); break;
            case OUTLINE: showOutline(); break;
            case ZEN: toggleZenMode(); break;
            case ORIENTATION: toggleToolsOrientation(); break;
            case COLLAPSE: toggleToolsCollapsed(); break;
        }
    }

    private void initializeAiWindows(){
        aiWindows=new NotebookAiWindows(this,workspaceRoot,new NotebookAiWindows.Listener(){
            public boolean allowed(){return workspaceInteractive();}
            public boolean contactStart(){
                if(!workspaceInteractive())return false;aiContact=true;aiMoved=false;lastInputAt=SystemClock.uptimeMillis();
                if(!independentWithoutEditor())pauseForEdit();if(shownError!=null)aiContact=false;return aiContact;
            }
            public void contactEnd(){finishAiContact();}
            public void attachNotebook(NotebookAiChat chat,boolean current){
                if(!current)chooseAiNotebook(chat);
                else if(hasCurrentAiNote())attachAiNotebook(chat,session.notebookId(),session.notebookName());
            }
            public void chatRaised(){frontNote=null;++windowStackRevision;documentWindows.anotherWindowRaised();}
            public void overlaysRaised(){chatOverlaysPending=true;writingGate.defer(restoreChatOverlays);}
            public void boundsChanged(){
                List<Rect> current=aiWindows==null?java.util.Collections.emptyList():aiWindows.exclusions();
                if(aiExclusions.equals(current))return;aiExclusions=current;
                boolean resume=canEdit();if(resume)ink.pauseForEdit();if(aiContact)aiMoved=true;
                updateOverlayBounds();if(resume){ink.redrawAfterOverlayChange();ink.start();}
            }
            public void workspaceChanged(){if(aiWindows!=null&&aiWindows.consumeShelfMain()&&!independentAi)pendingHideNotes=true;main.removeCallbacks(refreshAiDock);main.post(refreshAiDock);}
            public boolean mainDismissed(){return dismissAiWorkspace();}
        },restoredAiWindows,independentAi);
        if (independentAi) aiWindows.workspace.notes = workspace;
        if(legacyAiOpen)aiWindows.migrate(legacyAiId,legacyAiProfile);
    }
    int aiChatHeaderInset(Rect frame) {
        int first=frame.top+dp(2), next=first, previous;
        Rect[] overlays={notebookStatusBounds,deviceStatusBounds,toolsBounds};
        do {
            previous=next;
            for(Rect overlay:overlays){
                if(overlay.isEmpty()||overlay.width()<overlay.height())continue;
                if(overlay.left<frame.right&&overlay.right>frame.left
                    &&overlay.top<next+dp(44)&&overlay.bottom>next)
                    next=overlay.bottom+dp(4);
            }
        } while(previous!=next);
        int pixels=Math.min(next-first,frame.height()/3);
        return Math.round(pixels/getResources().getDisplayMetrics().density);
    }
    private boolean dismissAiWorkspace() {
        if (!isIndependentAiWorkspace() || documentWindows.hasWindows() || !workspace.panes().isEmpty()
                || aiWindows.workspace.windows().size() > 1) return false;
        finish(); overridePendingTransition(0, 0); return true;
    }

    /** Finish a chat's actual window raise before restoring the shared controls, without reordering notes/chats. */
    private void restoreChatOverlays() {
        if (!active || !chatOverlaysPending || toolsContact || aiContact) return;
        chatOverlaysPending = false;
        if (isEbookWorkspace() && !hasWindowEditor()) raiseEbookTools();
        boolean resume = canEdit();
        if (resume) ink.pauseForEdit();
        statusIslands.raise();
        if (floatingTools != null && floatingTools.isShowing()) floatingTools.raise();
        if (resume && shownError == null) { ink.redrawAfterOverlayChange(); ink.start(); }
    }
    private void reflowBrowserTools() {
        if (!active || toolsContact || aiContact) return;
        boolean resume = canEdit();
        if (resume) ink.pauseForEdit();
        floatingTools.reflowBrowserControls();
        if (resume && shownError == null) { ink.redrawAfterOverlayChange(); ink.start(); }
    }
    boolean hasCurrentAiNote(){
        if(independentWithoutEditor())return false;
        NotebookWorkspace.Pane editor=workspace.find(session.notebookId());
        return editor!=null&&!editor.collapsed;
    }
    private void attachAiNotebook(NotebookAiChat chat,int id,String name){
        session.attachNotebook(this,id,name,(attachment,error)->{
            if(!active)return;
            if(error!=null)Toast.makeText(this,error.getMessage(),Toast.LENGTH_LONG).show();
            else chat.append("",attachment);
        });
    }
    private void chooseAiNotebook(NotebookAiChat chat){
        if(aiNotebookPicker!=null){chat.optionsFinished();return;}
        List<NotebookCatalog.Entry> choices=new ArrayList<>();
        for(NotebookCatalog.Entry entry:session.entries())if(entry.status==NotebookCatalog.ACTIVE)choices.add(entry);
        if(choices.isEmpty()){chat.optionsFinished();Toast.makeText(this,"No notebooks available",Toast.LENGTH_SHORT).show();return;}
        String[] labels=new String[choices.size()];for(int i=0;i<choices.size();i++)labels[i]=choices.get(i).name;
        final int[] selected={-1};
        aiNotebookPicker=new AlertDialog.Builder(this).setTitle("Attach a notebook")
            .setItems(labels,(dialog,which)->selected[0]=which).setNegativeButton("Cancel",null).create();
        aiNotebookPicker.setOnDismissListener(dialog->{
            aiNotebookPicker=null;chat.optionsFinished();
            if(selected[0]<0||!active)return;
            NotebookCatalog.Entry book=choices.get(selected[0]);
            attachAiNotebook(chat,book.id,book.name);
        });
        NotebookUi.show(aiNotebookPicker);
    }
    private void pauseAiChat(){if(aiWindows!=null)aiWindows.suspend();}
    private boolean applyChatDock(){
        if (active && independentWithoutEditor() && workspaceRoot.getWidth() > 0) {
            NotebookWorkspace.Box box = aiWindows.background();
            FrameLayout.LayoutParams current = (FrameLayout.LayoutParams) workspaceArea.getLayoutParams();
            if (current.width == box.width && current.height == box.height && current.leftMargin == box.x && current.topMargin == box.y) return false;
            FrameLayout.LayoutParams size = new FrameLayout.LayoutParams(box.width,box.height);
            size.leftMargin = box.x; size.topMargin = box.y;
            workspaceArea.setLayoutParams(size);
            return true;
        }
        return applyChatDock(false);
    }
    private boolean applyChatDock(boolean paused){
        if(aiWindows==null||!active||changingWorkspace||ink==null||shownError!=null||(!paused&&!canEdit())||workspaceRoot.getWidth()<1||workspaceRoot.getHeight()<1)return false;
        NotebookWorkspace.Box box=aiWindows.background();
        boolean floatingBase=independentAi||aiWindows.mainChat();
        FrameLayout.LayoutParams old=(FrameLayout.LayoutParams)workspaceArea.getLayoutParams();
        int width=old.width<0?workspaceArea.getWidth():old.width,height=old.height<0?workspaceArea.getHeight():old.height;
        if(width==box.width&&height==box.height&&old.leftMargin==box.x&&old.topMargin==box.y&&workspace.floatingBase()==floatingBase)return false;
        Runnable mutation=()->{workspace.setFloatingBase(floatingBase);FrameLayout.LayoutParams layout=new FrameLayout.LayoutParams(box.width,box.height);layout.leftMargin=box.x;layout.topMargin=box.y;workspaceArea.setLayoutParams(layout);};
        if(paused){
            // The chat writer barrier already paused ink. canEdit() intentionally rejects
            // that state; relayout before enabling input in the newly reserved note area.
            captureViewCenter();persistPosition();rememberEditor();mutation.run();saveWorkspace();relayoutWorkspace();
        }else changeWorkspace(mutation);return true;
    }

    void floatingKeyboardBoundsChanged(Rect next) {
        if (floatingKeyboardBounds.equals(next)) return;
        boolean resume = ink != null && canEdit();
        if (resume) ink.pauseForEdit();
        floatingKeyboardBounds.set(next); updateOverlayBounds();
        if (resume) { ink.redrawAfterOverlayChange(); ink.start(); }
    }

    boolean beginKeyboardHandwriting() {
        if (handwritingPadOpen || ink != null && ink.isPenDown()) return false;
        handwritingPadOpen = true;
        if (ink instanceof NotebookInk) ((NotebookInk) ink).holdForHandwritingPad(true);
        return true;
    }

    void endKeyboardHandwriting() {
        handwritingPadOpen = false;
        if (ink instanceof NotebookInk) ((NotebookInk) ink).holdForHandwritingPad(false);
    }

    // Chat taps already hold the pen barrier. Wait for the last accepted ink to be
    // published before measuring available space on the selected notebook page.
    void proposeAiNote(String reply) {
        if (aiContact && hasCurrentAiNote() && aiNoteDialog == null) pendingAiNote = reply;
    }

    private void reviewAiNote(String reply) {
        final int request = generation, book = session.notebookId();
        int number = viewport.centeredPage(scrollY);
        NotebookPage target = pages.get(number);
        if (target == null || !target.isInitialized() || !hasCurrentAiNote()) {
            Toast.makeText(this, "Open a notebook page and try again.", Toast.LENGTH_SHORT).show();
            editing = false;
            installViewport();
            return;
        }
        aiNoteDialog = new NotebookAiNoteDialog(this, workspaceRoot, session, target, number, layout -> {
            aiNoteDialog = null;
            if (!active || request != generation) return;
            if (layout == null) {
                editing = false;
                installViewport();
                return;
            }
            clearSelection();
            session.addAiNote(book, number, layout, (updated, error) -> {
                if (!active || request != generation) return;
                if (error != null) {
                    if (session.error() != null) { showError(error); return; }
                    Toast.makeText(this, error.getMessage(), Toast.LENGTH_LONG).show();
                    editing = false;
                    installViewport();
                    return;
                }
                if (layout.insert) showInsertedPage();
                else {
                    activePage = number;
                    savePosition = settleRead = true;
                    ++viewportRevision;
                    finishEdit(request, updated, null);
                }
            });
        });
        aiNoteDialog.show(reply);
    }

    private void finishAiContact() {
        if (!aiContact) return;
        String reply = pendingAiNote;
        pendingAiNote = null;
        aiContact = false; lastInputAt = SystemClock.uptimeMillis();
        if (chatOverlaysPending) writingGate.defer(restoreChatOverlays);
        if (!active || shownError != null || ink == null) return;
        final int request = generation; final boolean restore = aiMoved;
        session.load((loaded, error) -> {
            if (!active || request != generation) return;
            mergeWindow();
            if (error != null) { showError(error); return; }
            if (reply != null && viewport != null) { reviewAiNote(reply); return; }
            editing = false;
            if(applyChatDock(true))return;
            if (restore) installViewport(); else ink.start();
        });
    }

    private void toggleZenMode() {
        if (!canEdit()) return;
        ink.pauseForEdit();
        if (shownError != null) return;
        zenMode = !zenMode;
        deviceStatus.setZenMode(zenMode);
        statusIslands.setZenMode(zenMode);
        statusIslands.history(!zenMode && writingHistory && session.canUndo(activePage),
            !zenMode && writingHistory && session.canRedo(activePage));
        updateZenButton();
        refreshRestingPaper();ink.redrawAfterOverlayChange(); ink.start();
    }

    private void updateZenButton() {
        NotebookIconButton button = floatingTools.button(NotebookFloatingTools.Action.ZEN);
        button.setIcon(zenMode ? NotebookIconDrawable.Icon.EXIT_FULLSCREEN : NotebookIconDrawable.Icon.FULLSCREEN);
        button.setContentDescription(zenMode ? "Exit Zen mode" : "Enter Zen mode");
        button.setToolSelected(zenMode);
    }

    private void leaveZenForError() {
        if (!zenMode) return;
        // A native/save failure hides the toolbox; keep the existing Retry bar reachable.
        zenMode = false;
        deviceStatus.setZenMode(false); statusIslands.setZenMode(false); updateZenButton();
    }

    private void toggleToolsOrientation() {
        if (!canEdit()) return;
        pauseForEdit();
        if (shownError != null) return;
        if (noteTray != null) noteTray.hide();if(aiWindows!=null)aiWindows.hideTray();
        floatingTools.setVertical(!floatingTools.isVertical());
        getPreferences(MODE_PRIVATE).edit().putBoolean("toolsVertical", floatingTools.isVertical()).apply();
        final int request = generation;
        // Resizing the exclusion can reveal previously covered ink; restore it once.
        session.load((loaded, error) -> finishEdit(request, loaded, error));
    }

    private void toggleToolsCollapsed() {
        if (!canEdit()) return;
        pauseForEdit();
        if (shownError != null) return;
        if (noteTray != null) noteTray.hide();if(aiWindows!=null)aiWindows.hideTray();
        floatingTools.setCollapsed(!floatingTools.isCollapsed());
        rememberToolsCollapsed();
        final int request = generation;
        session.load((loaded, error) -> finishEdit(request, loaded, error));
    }

    private boolean independentWithoutEditor(){return independentAi&&independentEditorId==0;}
    private boolean workspaceInteractive(){return independentWithoutEditor()
        ?active&&!openingIndependentNote&&!aiContact&&!toolsContact&&shownError==null:canEdit();}
    private boolean canEdit() {return canEdit(false);}
    private boolean canEdit(boolean stationaryFinger) {
        return active && !changingWorkspace && !editing && !scrolling && (!dragging||stationaryFinger&&!gestureEngaged&&!moved&&!pinching) && !selectionDrag.isActive() && !fetching && shownError == null && session.error() == null
            && markdownEditor == null
            && (figureEditor == null || !figureEditor.isBusy())
            && page != null && ink != null && ink.isReady() && !ink.isPenDown();
    }

    private void updateControls() {
        // Availability is logical, with no animated or temporary disabled appearance.
        // canEdit() gates every action while the surface or writer is busy.
        boolean ready = active && shownError == null && session.error() == null
            && page != null && page.isInitialized();
        noteNameButton.setAvailable(ready); pageLabel.setAvailable(ready); zoomValue.setAvailable(ready);
        penButton.setAvailable(ready); eraserButton.setAvailable(ready); lassoButton.setAvailable(ready); magicButton.setAvailable(ready);
        undoButton.setAvailable(ready && session.canUndo(activePage));
        redoButton.setAvailable(ready && session.canRedo(activePage));
        int navigationPage=viewport!=null?viewport.navigationPage(scrollY):activePage;
        previousButton.setAvailable(ready && (viewport!=null?viewport.adjacentPage(navigationPage,-1)!=0:navigationPage>1));
        nextButton.setAvailable(ready && (viewport!=null?viewport.adjacentPage(navigationPage,1)!=0:navigationPage<session.pageCount()));
        addButton.setAvailable(ready && session.pageCount() < NotebookIndex.MAX_PAGES);
        floatingTools.button(NotebookFloatingTools.Action.OUTLINE).setAvailable(ready);
        floatingTools.button(NotebookFloatingTools.Action.AI_CHAT).setAvailable(ready || independentWithoutEditor() && active);
        updateViewNavigation(ready);
        floatingTools.button(NotebookFloatingTools.Action.PASTE).setToolSelected(placingPaste());
        penButton.setToolSelected(!placingPaste() && tool == NotebookInk.Tool.PEN);
        eraserButton.setToolSelected(!placingPaste() && tool == NotebookInk.Tool.ERASER);
        eraserButton.setIcon(regionEraser?NotebookIconDrawable.Icon.REGION_ERASER:NotebookIconDrawable.Icon.ERASER);
        magicButton.setToolSelected(!placingPaste() && tool == NotebookInk.Tool.MAGIC_SELECT);
        lassoButton.setToolSelected(!placingPaste() && tool == NotebookInk.Tool.LASSO);
        lassoButton.setContentDescription(tool == NotebookInk.Tool.LASSO
            ? "Lasso selected; tap for selection actions and paste" : "Lasso: select and move ink");
        penButton.setPenWidthPreview(fittedPenWidth());
        penButton.setContentDescription("Pen, thickness " + NotebookPenConfig.label(penWidth)
            + (tool == NotebookInk.Tool.PEN ? "; tap for width slider" : "; select pen"));
        eraserButton.setContentDescription((regionEraser?"Region eraser; draw a dashed loop":"Stroke eraser, width "+NotebookWidthRange.ERASER.label(eraserWidth))
            + (tool == NotebookInk.Tool.ERASER ? "; tap for eraser options" : "; select eraser"));
        updateHistoryControls();
    }

    private void updateViewNavigation(boolean ready) {
        if (viewNavigation == null) return;
        NotebookWorkspace.Pane current = workspace.find(session.notebookId());
        boolean floating = current != null && workspace.floating(current);
        if (ready && overview == null && !floating) viewNavigation.show(canvas, viewHistory.canBack(), viewHistory.canForward());
        else viewNavigation.hide();
        for (Map.Entry<NotebookWorkspace.Pane, NotebookCompanion> item : noteWindows.entrySet()) {
            NotebookWorkspace.Pane pane = item.getKey();
            NotebookViewHistory history = viewHistory;
            if (pane.notebookId != session.notebookId()) {
                history = new NotebookViewHistory(); history.restore(pane.notebookId, workspaceHistories.get(pane.notebookId));
            }
            item.getValue().history(active && !pane.collapsed && history.canBack(), active && !pane.collapsed && history.canForward());
        }
    }

    private void hideHistoryControls() {
        writingHistory = false;
        updateHistoryControls();
    }

    private void updateHistoryControls() {
        if (statusIslands == null || updatingHistory || ink != null && ink.isPenDown()) return;
        if (active && !editing && !writingGate.isQuiet()) { writingGate.defer(writingUi); return; }
        boolean show = active && !zenMode && writingHistory && shownError == null && session.error() == null;
        if (show && !canEdit()) return; // Retain the current controls through an Undo/Redo writer barrier.
        boolean undo = show && session.canUndo(activePage), redo = show && session.canRedo(activePage);
        if (statusIslands.historyMatches(undo, redo)) return;
        boolean resume = canEdit();
        updatingHistory = true;
        try {
            if (resume) ink.pauseForEdit();
            if (shownError != null || session.error() != null) { writingHistory = false; undo = redo = false; }
            statusIslands.history(undo, redo);
            // Repair newly exposed ink without clearing/rebinding the native framebuffer.
            if (ink != null && shownError == null && (resume || editing)) {
                ink.redrawAfterOverlayChange();
                if (resume) ink.start();
            }
        } finally { updatingHistory = false; }
    }

    private boolean acceptsStylusShortcut() {
        return active && !isFinishing() && !isDestroyed() && ink != null && shownError == null && session.error() == null
            && !changingWorkspace && overview == null && viewMenu == null && lassoMenu == null
            && outlineMenu == null && outlineChild == null && externalLinkMenu == null && figureEditor == null;
    }

    private void stylusDoubleTap() {
        if (!acceptsStylusShortcut()) return;
        if (stylusShortcut.request(SystemClock.uptimeMillis(), tool == NotebookInk.Tool.PEN)) applyStylusShortcut();
    }

    private void applyStylusShortcut() {
        if (!stylusShortcut.hasPending()) return;
        if (!acceptsStylusShortcut()) { stylusShortcut.discard(); return; }
        NotebookStylusShortcut.Target target = stylusShortcut.take(SystemClock.uptimeMillis(), canEdit() && !toolsContact && !widthContact);
        if (target == null) return;
        if (widthPopup != null) widthPopup.dismiss();
        NotebookInk.Tool selected = target == NotebookStylusShortcut.Target.PEN ? NotebookInk.Tool.PEN : NotebookInk.Tool.ERASER;
        if (tool != selected) selectTool(selected);
        if (shownError == null && tool == selected) toolHint.show(workspaceRoot, selected == NotebookInk.Tool.PEN);
    }

    private void selectTool(NotebookInk.Tool selected) {
        if (!canEdit()) return;
        writingHistory = true;
        stylusShortcut.discard();
        if (tool == selected) {
            if (selected == NotebookInk.Tool.LASSO || selected == NotebookInk.Tool.MAGIC_SELECT) selectionMenu(); else chooseWidth(selected);
            return;
        }
        boolean redraw = selectionOutline != null;
        if (redraw) { pauseForEdit(true); clearSelection(); }
        tool = selected;
        if (selected != NotebookInk.Tool.PEN) castPrepareTool();
        updateCastProximity();
        ink.setTool(inputTool());
        if (redraw) { editing = false; installViewport(); }
        updateControls();
    }

    private float fittedPenWidth() {
        return NotebookPenConfig.viewportWidth(penWidth, penWidthMode,
            viewport == null ? 1f : viewport.scale(activePage));
    }

    private NotebookInk.Tool inputTool(){
        if(tool==NotebookInk.Tool.MAGIC_SELECT)return NotebookInk.Tool.LASSO;
        return tool==NotebookInk.Tool.ERASER&&regionEraser?NotebookInk.Tool.REGION_ERASER:tool;
    }

    private float fittedEraserWidth() {
        return Math.min(NotebookStore.MAX_DIMENSION,
            eraserWidth * (viewport == null ? 1f : viewport.scale(activePage)));
    }

    private void chooseWidth(NotebookInk.Tool selected) {
        if (!canEdit()) return;
        pauseForEdit(true);
        if (shownError != null) return;
        final int request = generation;
        final boolean erasing = selected == NotebookInk.Tool.ERASER;
        final NotebookWidthRange range = erasing ? NotebookWidthRange.ERASER : NotebookWidthRange.PEN;
        // Completed UPs keep their old style even if the native commit arrives late.
        session.load((loaded, error) -> {
            if (!active || request != generation) return;
            mergeWindow();
            if (error != null) { showError(error); return; }
            final boolean[] opening = {true};
            widthPopup = new NotebookWidthPopup(this, range, erasing ? eraserWidth : penWidth,
                erasing || penWidthMode == NotebookPenConfig.WidthMode.PAGE ? viewport.scale(activePage) : 1f,
                erasing&&regionEraser,
                new NotebookWidthPopup.Listener() {
                    @Override public boolean onContactStart() {
                        if (!active || request != generation || !canEdit()) return false;
                        widthContact = true; pauseForEdit(true);
                        if (shownError != null) { widthContact = false; return false; }
                        return true;
                    }
                    @Override public void onWidthChanged(float chosen) {
                        if (!active || request != generation || shownError != null) return;
                        if (erasing) { eraserWidth = chosen; ink.setEraserWidth(fittedEraserWidth()); }
                        else { penWidth = chosen; ink.setPenWidth(fittedPenWidth()); }
                        NotebookToolSettings.width(NotebookActivity.this, erasing, chosen);
                    }
                    @Override public void onEraserModeChanged(boolean region){
                        if(!active||request!=generation||shownError!=null||!erasing)return;
                        regionEraser=region;
                        NotebookToolSettings.regionEraser(NotebookActivity.this, region);
                        castPrepareTool();
                        ink.setTool(inputTool());updateControls();
                    }
                    @Override public void onContactEnd() {
                        if (!widthContact) return;
                        widthContact = false;
                        if (!active || request != generation || shownError != null) return;
                        editing = false; ink.start(); updateControls(); scheduleSaveState();
                    }
                    @Override public void onClosed() {
                        widthPopup = null;
                        if (opening[0] && active && request == generation && shownError == null) {
                            editing = false; ink.start(); updateControls(); scheduleSaveState();
                        }
                    }
                    @Override public void onBoundsChanged(Rect bounds) {
                        widthPopupBounds.set(bounds); updateOverlayBounds();
                    }
                });
            widthPopup.show(workspaceRoot, erasing ? eraserButton : penButton, floatingTools.bounds(), floatingTools.isVertical());
            opening[0] = false;
            // The bar owns only its bounds. Writing outside can start with the first DOWN.
            editing = false; ink.start(); updateControls(); scheduleSaveState();
        });
    }

    private void changeHistory(boolean redo) {
        if (!canEdit() || !(redo ? session.canRedo(activePage) : session.canUndo(activePage))) return;
        clearSelection();
        pauseForEdit(true);
        if (shownError != null) return;
        final int request = generation;
        NotebookSession.Callback completion = (updated, error) -> finishEdit(request, updated, error);
        if (redo) session.redo(activePage, completion); else session.undo(activePage, completion);
    }

    private void erase(List<NotebookPage.Point> path, float radius) {
        if (!canEdit()) return;
        pauseForEdit(true);
        if (shownError != null) return;
        final int request = generation;
        List<NotebookViewport.EraseGesture> gestures = viewport.splitErase(path, radius, scrollY);
        if (!gestures.isEmpty()) activePage = gestures.get(0).pageId;
        session.eraseViewport(gestures, (updated, error) -> {
            if(error==null&&active&&request==generation)writingHistory=true;
            finishEdit(request, updated, error);
        });
    }

    private void lasso(List<NotebookPage.Point> path) {
        if (!canEdit() || viewport == null) return;
        pauseForEdit(true);
        if (shownError != null) return;
        final int request = generation;
        clearSelection();
        int id = 0;
        for (NotebookPage.Point point : path) {
            id = viewport.pageAt(point.x, point.y, scrollY); if (id != 0) break;
        }
        if (path.isEmpty()) { editing = false; installViewport(); return; }
        if (id == 0) id = viewport.centeredPage(scrollY);
        final int target = id;
        float scale = viewport.scale(id), top = viewport.pageTop(id, scrollY), left = viewport.pageLeft(id);
        List<NotebookPage.Point> local = new ArrayList<>();
        for (NotebookPage.Point p : path)
            local.add(new NotebookPage.Point((p.x - left) / scale, (p.y - top) / scale, p.time, p.pressure));
        selectionPage = id; selectionOutline = NotebookLasso.closedOutline(local);
        if(tool==NotebookInk.Tool.MAGIC_SELECT){
            captureSelection(request,id,scale);
            return;
        }
        session.selectLasso(id, selectionOutline,
            (selected, error) -> finishLasso(request, target, selected, error, true));
    }

    private void captureSelection(int request,int id,float scale){
        NotebookPage current=pages.get(id);
        List<NotebookPage.Point> outline=selectionOutline;
        NotebookSnapshot shot=null;
        if(current!=null && preparePdfBackgrounds()){
            clearPdfText();
            try {
                shot=NotebookSnapshot.draw(outline,current,viewport.crop(id),scale,c->drawPage(c,current,true));
            }catch(RuntimeException|OutOfMemoryError ignored){}
        }
        if(shot==null){
            clearSelection();editing=false;installViewport();
            Toast.makeText(this,"Circle a visible area on one page and try again",Toast.LENGTH_SHORT).show();
            return;
        }
        final NotebookSnapshot captured=shot;
        new Thread(()->{
            NotebookFigure image=captured.encode();
            main.post(()->{
                if(!active||request!=generation||outline!=selectionOutline)return;
                snapshotSelection=image;
                if(image==null){
                    clearSelection();
                    Toast.makeText(this,"Could not save this snapshot. Try a smaller region.",Toast.LENGTH_LONG).show();
                }else activePage=id;
                editing=false;installViewport();
            });
        },"note-snapshot").start();
    }

    private void eraseRegion(List<NotebookPage.Point> path){
        if(!canEdit()||viewport==null)return;
        pauseForEdit(true);if(shownError!=null)return;clearSelection();
        if(path==null||path.isEmpty()){editing=false;installViewport();return;}
        final int request=generation;
        Map<Integer,List<NotebookPage.Point>> regions=viewport.splitRegion(path,scrollY);
        if(!regions.isEmpty())activePage=regions.keySet().iterator().next();
        session.eraseRegionViewport(regions,(updated,error)->{if(error==null&&active&&request==generation)writingHistory=true;finishEdit(request,updated,error);});
    }

    private void finishLasso(int request, int id, NotebookLasso.Selection selected,
            IOException error, boolean keepOutline) {
        if (!active || request != generation) return;
        if (error == null && tool == NotebookInk.Tool.LASSO) writingHistory = true;
        NotebookLasso.Selection previous = selection;
        selection = selected == null || selected.isEmpty() ? null : selected;
        selectionPage = id; activePage = id;
        if (!keepOutline) {
            if (selection == null) clearSelection();
            else if (previous != null && selectionOutline != null) {
                NotebookPage.Point before = previous.strokes.get(0).points.get(0), after = selection.strokes.get(0).points.get(0);
                selectionOutline = NotebookLasso.offsetOutline(selectionOutline, after.x - before.x, after.y - before.y);
            } else selectionOutline = outlineForSelection(selection);
        }
        selectionPreviewDx = selectionPreviewDy = 0;
        finishEdit(request, session.current(), error);
    }

    private void clearSelection() {
        pasteInk = null; pasteImage = null; pasteTap.cancel();
        selection = null; snapshotSelection = null; selectionOutline = null;
        if (selectionTools != null) selectionTools.hide();
    }

    private List<NotebookPage.Point> outlineForSelection(NotebookLasso.Selection selected) {
        if (selected == null || selected.isEmpty()) return null;
        NotebookLasso.Bounds b = selected.bounds;
        float padding = dp(10) / viewport.scale(selectionPage);
        float l = Math.max(0, b.left - padding), r = Math.min(viewport.pageWidth(selectionPage), b.right + padding);
        float t = Math.max(0, b.top - padding), bottom = Math.min(viewport.pageHeight(selectionPage), b.bottom + padding);
        return NotebookLasso.closedOutline(java.util.Arrays.asList(
            new NotebookPage.Point(l, t, 0, 1), new NotebookPage.Point(r, t, 0, 1),
            new NotebookPage.Point(r, bottom, 0, 1), new NotebookPage.Point(l, bottom, 0, 1)));
    }

    private RectF selectionScreenBounds() {
        RectF bounds = new RectF();
        if (selectionOutline == null || selectionOutline.isEmpty() || viewport == null) return bounds;
        float scale = viewport.scale(selectionPage), top = viewport.pageTop(selectionPage, scrollY), left = viewport.pageLeft(selectionPage);
        NotebookPage.Point first = selectionOutline.get(0);
        bounds.set(first.x * scale + left, first.y * scale + top, first.x * scale + left, first.y * scale + top);
        for (NotebookPage.Point point : selectionOutline) {
            bounds.left = Math.min(bounds.left, point.x * scale + left); bounds.right = Math.max(bounds.right, point.x * scale + left);
            bounds.top = Math.min(bounds.top, point.y * scale + top); bounds.bottom = Math.max(bounds.bottom, point.y * scale + top);
        }
        return bounds;
    }

    private void drawSelectionOutline(Canvas drawing, float dx, float dy) {
        if (selectionOutline == null || selectionOutline.isEmpty() || viewport == null) return;
        float scale = viewport.scale(selectionPage), top = viewport.pageTop(selectionPage, scrollY), left = viewport.pageLeft(selectionPage);
        drawSelectionOutlineAt(drawing, scale, left + dx, top + dy);
    }

    private void drawSelectionOutlineAt(Canvas drawing, float scale, float left, float top) {
        Path path = new Path();
        for (int i = 0; i < selectionOutline.size(); i++) {
            NotebookPage.Point p = selectionOutline.get(i);
            float x = p.x * scale + left, y = p.y * scale + top;
            if (i == 0) path.moveTo(x, y); else path.lineTo(x, y);
        }
        path.close();
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG); paint.setColor(Color.BLACK);
        paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(2.5f);
        paint.setPathEffect(new DashPathEffect(new float[]{12, 10}, 0));
        drawing.drawPath(path, paint);
    }

    private void showSelectionTools() {
        if (selectionOutline != null && selectionTools != null && canEdit() && overview == null && lassoMenu == null) {
            selectionTools.floatingBase(workspace.floatingBase());
            selectionTools.show(canvas, selectionScreenBounds(), toolsBounds, selection != null, snapshotSelection != null);
        }
    }

    private void performSelectionAction(NotebookSelectionTools.Action action) {
        if (!canEdit() || selectionOutline == null) return;
        if (snapshotSelection != null) {
            NotebookFigure image=snapshotSelection;
            switch(action){
                case COPY:
                    session.copyFigure(image);
                    Toast.makeText(this,"Snapshot copied",Toast.LENGTH_SHORT).show();
                    break;
                case DUPLICATE:
                    NotebookPage page=pages.get(selectionPage);
                    if(page==null)return;
                    NotebookFigure copy=viewport.fitFigure(selectionPage,image.duplicate().placed(
                        image.x+16,image.y+16,image.width,image.height));
                    clearSelection();
                    commitFigure(selectionPage,selectionPage,page.id,null,copy,true);
                    break;
                case EXPORT: selectionTools.chooseExport(this::exportSelection); break;
                case AI_CHAT: appendAiSelection(image,null); break;
            }
            return;
        }
        if (selection == null) return;
        if (action == NotebookSelectionTools.Action.AI_CHAT) { appendAiSelection(null, new ArrayList<>(selection.strokes)); return; }
        if (action == NotebookSelectionTools.Action.COPY) { session.copy(selection); selectionTools.copied(); return; }
        if (action == NotebookSelectionTools.Action.EXPORT) { selectionTools.chooseExport(this::exportSelection); return; }
        if (action == NotebookSelectionTools.Action.MOVE) { moveSelectionToPage(); return; }
        pauseForEdit(true);
        if (shownError != null) return;
        final int request = generation, id = selectionPage;
        if (action == NotebookSelectionTools.Action.CUT) session.copy(selection);
        float dx = 0, dy = 0;
        NotebookLasso.Action edit = NotebookLasso.Action.DELETE;
        if (action == NotebookSelectionTools.Action.DUPLICATE) {
            NotebookLasso.Bounds b = selection.bounds;
            dx = b.right + 24 <= viewport.pageWidth(id) ? 24 : -Math.min(24, b.left);
            dy = b.bottom + 24 <= viewport.pageHeight(id) ? 24 : -Math.min(24, b.top);
            edit = NotebookLasso.Action.DUPLICATE;
        }
        session.editSelection(id, selection, edit, dx, dy,
            (selected, error) -> finishLasso(request, id, selected, error, false));
    }

    private void selectionTouch(MotionEvent event) {
        lastInputAt = SystemClock.uptimeMillis();
        if (viewport == null || shownError != null) return;
        int action = event.getActionMasked(), changed = event.getActionIndex();
        if (selectionViewportGesture) {
            for (int i = 0; i < event.getPointerCount(); i++)
                if (event.getToolType(i) != MotionEvent.TOOL_TYPE_FINGER) selectionMixed = true;
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                selectionViewportGesture = false;
                if (selectionMixed) {
                    MotionEvent cancelled = MotionEvent.obtain(event);
                    cancelled.setAction(MotionEvent.ACTION_CANCEL);
                    try { finger(cancelled); } finally { cancelled.recycle(); }
                } else finger(event);
            } else if (!selectionMixed) finger(event);
            return;
        }
        if (selectionOutline == null) return;
        if (action == MotionEvent.ACTION_DOWN) {
            if (!canEdit()) return;
            int type = event.getToolType(changed);
            if (type != MotionEvent.TOOL_TYPE_FINGER && type != MotionEvent.TOOL_TYPE_STYLUS
                    && type != MotionEvent.TOOL_TYPE_ERASER) return;
            float scale = viewport.scale(selectionPage), top = viewport.pageTop(selectionPage, scrollY);
            boolean inside = selection != null && NotebookLasso.contains(selectionOutline,
                (event.getX(changed) - viewport.pageLeft(selectionPage)) / scale, (event.getY(changed) - top) / scale);
            pauseForEdit(true);
            if (shownError != null) return;
            selectionPointer = event.getPointerId(changed);
            selectionPointerX = event.getX(changed); selectionPointerY = event.getY(changed); selectionStartScroll = scrollY; selectionStartPan=viewport.pan;
            if (inside) {
                NotebookLasso.Bounds bounds = selection.bounds;
                selectionGrabX = (selectionPointerX - viewport.pageLeft(selectionPage)) / scale - (bounds.left + bounds.right) / 2;
                selectionGrabY = (selectionPointerY - top) / scale - (bounds.top + bounds.bottom) / 2;
            }
            selectionDrag.begin(selectionPointer, selectionPointerX, selectionPointerY, inside, dp(3));
            if (inside) prepareSelectionPreview();
            return;
        }
        if (!selectionDrag.isActive()) return;
        if (action == MotionEvent.ACTION_POINTER_DOWN && event.getPointerCount() >= 2) {
            boolean fingersOnly = true;
            for (int i = 0; i < event.getPointerCount(); i++)
                fingersOnly &= event.getToolType(i) == MotionEvent.TOOL_TYPE_FINGER;
            if (fingersOnly) {
                rememberGestureStart();
                resetSelectionPreview(); clearSelection(); cleanupInk = true;
                editing = false; scrolling = true; dragging = true; moved = false; pinching = false;
                gestureEngaged = true;
                pinchAllowed = NotebookSettings.pinchZoomEnabled(this);
                selectionViewportGesture = true; selectionMixed = false;
                fingerId = event.getPointerId(0);
                fingerOriginX = fingerX = event.getX(0); fingerOrigin = fingerY = event.getY(0);
                finger(event);
                return;
            }
        }
        int index = event.findPointerIndex(selectionPointer);
        if (action == MotionEvent.ACTION_POINTER_DOWN || action == MotionEvent.ACTION_POINTER_UP || index < 0) {
            selectionDrag.cancel(); selectionPreviewDx = selectionPreviewDy = 0;
            if ((selectionBase != null || selectionViewPreview) && !main.hasCallbacks(selectionFrame)) main.postDelayed(selectionFrame, 32);
        }
        if (index >= 0 && selection != null && (action == MotionEvent.ACTION_MOVE || action == MotionEvent.ACTION_UP)) {
            selectionPointerX = event.getX(index); selectionPointerY = event.getY(index);
            selectionDrag.move(selectionPointer, selectionPointerX, selectionPointerY,
                -Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, Float.MAX_VALUE);
            selectionPreviewDx = selectionDrag.dx; selectionPreviewDy = selectionDrag.dy;
            scheduleSelectionFrame();
            if (selectionDrag.isMoving() && !main.hasCallbacks(selectionEdgeScroll)) main.postDelayed(selectionEdgeScroll, 40);
        }
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            NotebookSelectionMove.Destination destination = selection == null ? null : selectionDestination();
            NotebookSelectionDrag.Result result = selectionDrag.finish(action == MotionEvent.ACTION_CANCEL);
            if (result == null) return;
            main.removeCallbacks(selectionFrame); main.removeCallbacks(selectionEdgeScroll);
            if (!result.cancelled && result.moved && !result.outside && selection != null && destination != null) {
                if (!destination.fits) {
                    scrollY = selectionStartScroll; viewport=viewport.withView(zoom,selectionStartPan);
                    resetSelectionPreview(); editing = false; scrolling = true;
                    Toast.makeText(this, "Selected ink is larger than that page", Toast.LENGTH_SHORT).show();
                    settleRead = true; ++viewportRevision; requestWindow(); return;
                }
                final int source = selectionPage, target = destination.page, request = generation;
                resetSelectionPreview();
                if (shownError != null) return;
                savePosition = true; settleRead = true; ++viewportRevision;
                session.moveSelection(source, target, selection, destination.centerX, destination.centerY,
                    (selected, error) -> finishLasso(request, target, selected, error, false));
            } else {
                if (result.cancelled) {scrollY = selectionStartScroll; viewport=viewport.withView(zoom,selectionStartPan);}
                resetSelectionPreview(); if (!result.cancelled && result.outside) clearSelection();
                editing = false; scrolling = true; settleRead = true; ++viewportRevision; requestWindow();
            }
        }
    }

    private NotebookSelectionMove.Destination selectionDestination() {
        return NotebookSelectionMove.place(viewport, selectionPage, selection.bounds, selectionGrabX, selectionGrabY,
            selectionPointerX, selectionPointerY, scrollY);
    }

    private void scheduleSelectionFrame() {
        if (active && (selectionBase != null || selectionViewPreview) && !main.hasCallbacks(selectionFrame)) main.postDelayed(selectionFrame, 24);
    }

    private void scrollSelectionAtEdge() {
        if (!active || !selectionDrag.isMoving() || viewport == null || shownError != null) return;
        boolean horizontal=viewport.horizontal;
        float step = NotebookSelectionMove.edgeScroll(horizontal?selectionPointerX:selectionPointerY,
            horizontal?viewport.width:viewport.height,dp(64),dp(24));
        float before=horizontal?viewport.pan:scrollY;
        if(horizontal)viewport=viewport.withView(zoom,viewport.pan+step);
        else scrollY=viewport.clampScroll(scrollY+step);
        if((horizontal?viewport.pan:scrollY)!=before) {
            selectionBackgroundDirty = true; ++viewportRevision;
            preparePdfBackgrounds(); requestWindow(); scheduleSelectionFrame();
            main.postDelayed(selectionEdgeScroll, 40);
        }
    }

    private void moveSelectionToPage() {
        if (!canEdit() || selection == null) return;
        pauseForEdit(); if (shownError != null) return;
        final int request = generation, source = selectionPage;
        LinearLayout row = new LinearLayout(this); row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(16), dp(4), dp(16), dp(4));
        EditText number = new NotebookEditText(this); number.setSingleLine(true); number.setTextSize(15);
        number.setText(String.valueOf(source)); number.setSelectAllOnFocus(true);
        number.setInputType(android.text.InputType.TYPE_CLASS_NUMBER); number.setContentDescription("Destination page number");
        NotebookButton minus = new NotebookButton(this); minus.setText("−"); minus.setTextSize(20);
        NotebookButton plus = new NotebookButton(this); plus.setText("+"); plus.setTextSize(20);
        NotebookUi.buttonFrame(minus); NotebookUi.buttonFrame(plus);
        minus.setGravity(Gravity.CENTER); plus.setGravity(Gravity.CENTER);
        minus.setContentDescription("Previous page"); plus.setContentDescription("Next page");
        minus.setOnClickListener(v -> {
            try { number.setText(String.valueOf(Math.max(1, Integer.parseInt(number.getText().toString()) - 1))); }
            catch (NumberFormatException error) { number.setText("1"); }
        });
        plus.setOnClickListener(v -> {
            try { number.setText(String.valueOf(Math.min(session.pageCount(), Integer.parseInt(number.getText().toString()) + 1))); }
            catch (NumberFormatException error) { number.setText(String.valueOf(source)); }
        });
        row.addView(minus, new LinearLayout.LayoutParams(dp(44), dp(40)));
        row.addView(number, new LinearLayout.LayoutParams(0, dp(40), 1));
        row.addView(plus, new LinearLayout.LayoutParams(dp(44), dp(40)));
        final boolean[] submitted = {false};
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("Move to page (1–" + session.pageCount() + ")")
            .setView(row).setNegativeButton("Cancel", null).setPositiveButton("Move", null).create();
        lassoMenu = dialog;
        dialog.setOnDismissListener(closed -> {
            lassoMenu = null;
            if (!submitted[0] && active && request == generation) { editing = false; ink.start(); updateControls(); showSelectionTools(); }
        });
        showStaticDialog(dialog);
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            int target;
            try { target = Integer.parseInt(number.getText().toString()); }
            catch (NumberFormatException error) { number.setError("Enter a page number"); return; }
            if (target < 1 || target > session.pageCount()) { number.setError("Choose page 1–" + session.pageCount()); return; }
            NotebookLasso.Bounds bounds = selection.bounds;
            if (bounds.right - bounds.left > viewport.pageWidth(target) || bounds.bottom - bounds.top > viewport.pageHeight(target)) {
                number.setError("Selected ink is larger than that page"); return;
            }
            submitted[0] = true; dialog.dismiss();
            final int destination = target;
            session.moveSelection(source, target, selection, viewport.pageWidth(target) / 2f, viewport.pageHeight(target) / 2f,
                (selected, error) -> {
                    if (!active || request != generation) return;
                    if (error == null) {
                        scrollY = viewport.scrollForPoint(destination, viewport.pageHeight(destination) / 2f, viewport.height / 2f);
                        settleRead = true; savePosition = true; ++viewportRevision;
                    }
                    finishLasso(request, destination, selected, error, false);
                });
        });
    }

    /** Cache paper/unselected ink and native pressure paths once, before movement begins. */
    private void prepareSelectionPreview() {
        try {
            selectionViewPreview=ink.usesViewPaper();
            if(!selectionViewPreview)selectionBase = Bitmap.createBitmap(viewport.width, viewport.height, Bitmap.Config.RGB_565);
            selectionPaths.clear();
            for (NotebookPage.Stroke stroke : selection.strokes) selectionPaths.add(NotebookStrokeRenderer.path(stroke, () -> false));
            if(!selectionViewPreview)renderSelectionBackground();
            selectionPreviewDx = selectionPreviewDy = 0;
        } catch (Exception error) { resetSelectionPreview(); showError(new IOException("Could not prepare selected ink", error)); }
    }

    private void renderSelectionBackground() {
        Canvas drawing = new Canvas(selectionBase); drawing.drawColor(Color.WHITE);
        HashSet<UUID> selected = new HashSet<>();
        for (NotebookPage.Stroke stroke : selection.strokes) selected.add(stroke.id);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        for (int id : viewport.visiblePages(scrollY)) {
            NotebookPage current = pages.get(id); if (current == null) continue;
            float scale = viewport.scale(id), left = viewport.pageLeft(id), top = viewport.pageTop(id, scrollY);
            int width = Math.max(1, (int) Math.ceil(current.width * scale));
            int height = Math.max(1, (int) Math.ceil(current.height * scale));
            if (width <= viewport.width * 2 && height <= viewport.height * 2
                    && (long) width * height <= (long) viewport.width * viewport.height * 2) {
                Bitmap tile = selectionTiles.get(id);
                if (tile == null || selectionTilePages.get(id) != current) {
                    tile = Bitmap.createBitmap(width, height, Bitmap.Config.RGB_565);
                    Canvas tileCanvas = new Canvas(tile); tileCanvas.drawColor(Color.WHITE); tileCanvas.scale(scale, scale);
                    drawSelectionPage(tileCanvas, current, id, selected, paint);
                    selectionTiles.put(id, tile); selectionTilePages.put(id, current);
                }
                drawing.drawBitmap(tile, left, top, paint);
            } else {
                drawing.save(); drawing.translate(left, top); drawing.scale(scale, scale);
                drawSelectionPage(drawing, current, id, selected, paint); drawing.restore();
            }
        }
        selectionTiles.keySet().retainAll(wantedPages()); selectionTilePages.keySet().retainAll(wantedPages());
        drawPageBoundaries(drawing); selectionBaseScroll = scrollY; selectionBackgroundDirty = false;
    }

    private void drawSelectionPage(Canvas drawing, NotebookPage current, int id, HashSet<UUID> selected, Paint paint) {
        drawing.save(); drawPage(drawing, current, false); drawing.clipRect(0, 0, current.width, current.height);
        for (NotebookPage.Stroke stroke : current.strokes)
            if (id != selectionPage || !selected.contains(stroke.id)) NotebookStrokeRenderer.draw(drawing, stroke, paint);
        drawing.restore();
    }

    private void drawSelectionFrame() {
        if (!active || (selectionBase == null && !selectionViewPreview) || selection == null || shownError != null) return;
        try {
            if(hasVisibleMarkdown())ink.useViewPaper();
            if(ink.usesViewPaper()){selectionViewPreview=true;ink.showScrollPreview(null);refreshRestingPaper();return;}
            if (selectionBackgroundDirty || selectionBaseScroll != scrollY) renderSelectionBackground();
            if (preview == null) preview = Bitmap.createBitmap(viewport.width, viewport.height, Bitmap.Config.RGB_565);
            Canvas drawing = new Canvas(preview); drawing.drawBitmap(selectionBase, 0, 0, null);
            float scale = viewport.scale(selectionPage), top = viewport.pageTop(selectionPage, scrollY), left = viewport.pageLeft(selectionPage);
            if (selectionDrag.isMoving()) {
                NotebookSelectionMove.Destination destination = selectionDestination();
                scale = destination.scale; left = destination.screenLeft; top = destination.screenTop;
            }
            drawing.save(); drawing.translate(left, top); drawing.scale(scale, scale);
            Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG); paint.setStyle(Paint.Style.FILL);
            for (int i = 0; i < selectionPaths.size(); i++) {
                paint.setColor(selection.strokes.get(i).color); drawing.drawPath(selectionPaths.get(i), paint);
            }
            drawing.restore(); drawSelectionOutlineAt(drawing, scale, left, top);
            ink.showScrollPreview(preview);
        } catch (Exception error) { showError(new IOException("Could not move selected ink", error)); }
    }

    /** Same direct View canvas during lasso movement: never flatten Markdown into a paper bitmap. */
    private void drawClearSelectionScene(Canvas drawing){
        drawing.drawColor(Color.WHITE);
        HashSet<UUID> selected=new HashSet<>();for(NotebookPage.Stroke stroke:selection.strokes)selected.add(stroke.id);
        Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        for(int id:viewport.visiblePages(scrollY)){
            NotebookPage current=pages.get(id);if(current==null)continue;
            int save=drawing.save();
            try{clipReadingPage(drawing,id);drawing.translate(viewport.pageLeft(id),viewport.pageTop(id,scrollY));
                drawing.scale(viewport.scale(id),viewport.scale(id));drawSelectionPage(drawing,current,id,selected,paint);
            }finally{drawing.restoreToCount(save);}
        }
        drawPageBoundaries(drawing);
        float scale=viewport.scale(selectionPage),left=viewport.pageLeft(selectionPage),top=viewport.pageTop(selectionPage,scrollY);
        if(selectionDrag.isMoving()){
            NotebookSelectionMove.Destination destination=selectionDestination();scale=destination.scale;left=destination.screenLeft;top=destination.screenTop;
        }
        int save=drawing.save();
        try{drawing.translate(left,top);drawing.scale(scale,scale);
            for(int i=0;i<selectionPaths.size();i++){paint.setColor(selection.strokes.get(i).color);drawing.drawPath(selectionPaths.get(i),paint);}
        }finally{drawing.restoreToCount(save);}
        drawSelectionOutlineAt(drawing,scale,left,top);
    }

    private void resetSelectionPreview() {
        main.removeCallbacks(selectionFrame); main.removeCallbacks(selectionEdgeScroll); selectionDrag.reset(); selectionPointer = -1;
        selectionViewPreview=false;
        selectionPaths.clear(); selectionTiles.clear(); selectionTilePages.clear(); selectionPreviewDx = selectionPreviewDy = 0; selectionBaseScroll = Float.NaN; selectionBackgroundDirty = false;
        if (selectionBase != null) { selectionBase.recycle(); selectionBase = null; }
    }

    private void selectionMenu() {
        if (!canEdit() || lassoMenu != null) return;
        if (selectionOutline != null) { showSelectionTools(); return; }
        pauseForEdit(true);
        if (shownError != null) return;
        final int request = generation;
        final int id = activePage;
        final List<String> labels = new ArrayList<>();
        final List<Runnable> actions = new ArrayList<>();
        Runnable resume = () -> { editing = false; installViewport(); };
        NotebookPage target = pages.get(id);
        boolean magic=tool==NotebookInk.Tool.MAGIC_SELECT;
        if (session.figureClipboard()!=null && target!=null) {
            labels.add("Paste figure");
            actions.add(()->resumeThen(this::pasteFigure));
        }
        if (!magic && session.clipboard() != null) {
            labels.add("Paste ink…");
            actions.add(() -> resumeThen(() -> beginPaste(false)));
        }
        if (!magic && target != null && !target.strokes.isEmpty()) {
            labels.add("Select all on this page"); actions.add(() -> {
                selection = NotebookLasso.all(target); selectionPage = id;
                selectionOutline = outlineForSelection(selection); resume.run();
            });
        }
        final Runnable[] chosen = {resume};
        AlertDialog.Builder builder = new AlertDialog.Builder(this)
            .setTitle(magic ? "Magic Select" : "Lasso")
            .setNegativeButton("Close", null);
        if (labels.isEmpty()) builder.setMessage(magic ? "Circle a region to capture the paper and handwriting." : "Circle the ink you want to select, then lift the stylus.");
        else builder.setItems(labels.toArray(new String[0]), (dialog, which) -> chosen[0] = actions.get(which));
        lassoMenu = builder.create();
        lassoMenu.setOnDismissListener(dialog -> {
            lassoMenu = null;
            if (active && request == generation && shownError == null) chosen[0].run();
        });
        showStaticDialog(lassoMenu);
        if (lassoMenu.getListView() != null) lassoMenu.getListView().setSelector(android.R.color.transparent);
    }

    private void pauseForEdit() {
        pauseForEdit(false);
    }

    private void pauseForEdit(boolean keepHistory) {
        stopFling();
        if (!keepHistory) writingHistory = false;
        if (selectionTools != null) selectionTools.hide();
        editing = true;
        ink.pauseForEdit();
        if (statusIslands != null && statusIslands.collapseActions() && shownError == null) ink.redrawAfterOverlayChange();
        if (!keepHistory && figureEditor != null) {
            dismissFigureEditor(); ink.setSelectionMode(selectionOutline != null);
        }
        main.removeCallbacks(updateSaveState);
        updateControls();
    }

    private void finishEdit(int request, NotebookPage updated, IOException error) {
        if (!active || request != generation) return;
        mergeWindow();
        if (error != null) { showError(error); return; }
        editing = false;
        if (viewport == null) return;
        // An edit may need an asynchronous page-window/PDF read before restoration.
        // Keep that restoration pending so its completion actually installs the
        // viewport and restarts native input, including after a cross-page drop.
        scrolling = true;
        installViewport();
    }

    private void updatePageLabel() {
        String name = session.notebookName();
        int total = session.pageCount();
        int firstPage=viewport!=null?viewport.navigationPage(scrollY):activePage;
        String pagesLabel=viewport!=null&&viewport.spread?firstPage+(firstPage<total?"–"+(firstPage+1):""):String.valueOf(firstPage);
        String text = pagesLabel + " / " + total, percent = zoomLabel();
        boolean changed = false;
        if (!name.contentEquals(noteNameButton.getText())) { noteNameButton.setText(name); changed = true; }
        if (!text.contentEquals(pageLabel.getText())) { pageLabel.setText(text); changed = true; }
        if (!percent.contentEquals(zoomValue.getText())) { zoomValue.setText(percent); changed = true; }
        boolean spread=viewport!=null&&viewport.spread;
        if (statusPageCount != total || statusPageSpread!=spread) {
            statusPageCount = total;
            statusPageSpread=spread;
            // Reserve only this notebook's counter digits, keeping its ink exclusion steady while writing.
            pageLabel.setMinWidth((int) Math.ceil(pageLabel.getPaint().measureText(total+(spread?"–"+total:"")+" / " + total)) + dp(8));
            changed = true;
        }
        noteNameButton.setContentDescription(name + "; return to bookshelf");
        pageLabel.setContentDescription("Page " + pagesLabel + " of " + total + "; manage pages");
        zoomValue.setContentDescription("Zoom " + percent + "; zoom and page fit");
        if (changed && statusIslands != null) statusIslands.refresh();
    }

    /** The status percentage provides zoom presets without enlarging the pen tools. */
    private void chooseView() {
        if (!canEdit() || viewMenu != null) return;
        pauseForEdit();
        if (shownError != null) return;
        clearSelection();
        final int request = generation;
        final int[] choice = {-1};
        final float[] percentages = {.25f, .5f, .75f, 1, 1.25f, 1.5f, 2, 3, 4};
        LinearLayout zoomControls = new LinearLayout(this); zoomControls.setOrientation(LinearLayout.VERTICAL);
        zoomControls.setPadding(dp(12), dp(4), dp(12), dp(4));
        String[] fits = {"Fit width", "Fit height", "Fit page"};
        LinearLayout fitRow = new LinearLayout(this);
        for (int i = 0; i < fits.length; i++) {
            final int index = i;
            NotebookButton fit = new NotebookButton(this); fit.setText(fits[i]); fit.setTextSize(13);
            NotebookUi.choice(fit, zoomFit == (i == 0 ? NotebookViewport.Fit.WIDTH
                : i == 1 ? NotebookViewport.Fit.HEIGHT : NotebookViewport.Fit.PAGE));
            fit.setOnClickListener(v -> { choice[0] = index; viewMenu.dismiss(); });
            fitRow.addView(fit, new LinearLayout.LayoutParams(0, dp(36), 1));
        }
        zoomControls.addView(fitRow);
        for (int row = 0; row < percentages.length; row += 3) {
            LinearLayout presetRow = new LinearLayout(this);
            for (int i = row; i < Math.min(row + 3, percentages.length); i++) {
                final int index = i;
                NotebookButton preset = new NotebookButton(this);
                preset.setText(Math.round(percentages[i] * 100) + "%"); preset.setTextSize(13);
                NotebookUi.choice(preset, zoomFit == NotebookViewport.Fit.CUSTOM && Math.abs(zoom - percentages[i]) < .001f);
                preset.setOnClickListener(v -> { choice[0] = index + 3; viewMenu.dismiss(); });
                presetRow.addView(preset, new LinearLayout.LayoutParams(0, dp(34), 1));
            }
            zoomControls.addView(presetRow);
        }
        viewMenu = new AlertDialog.Builder(this)
            .setTitle("Zoom · " + zoomLabel())
            .setView(zoomControls)
            .setNeutralButton("App settings", (dialog, which) -> choice[0] = percentages.length + 3)
            .setNegativeButton("Close", null).create();
        viewMenu.setOnDismissListener(dialog -> {
            viewMenu = null;
            if (!active || request != generation) return;
            session.load((loaded, error) -> {
                if (!active || request != generation) return;
                mergeWindow();
                if (error != null) { showError(error); return; }
                int which = choice[0];
                if (which == percentages.length + 3) {
                    startActivity(new Intent(this, NotebookSettingsActivity.class));
                    overridePendingTransition(0, 0);
                    return;
                }
                if (which >= 0) {
                    zoomFit = which == 0 ? NotebookViewport.Fit.WIDTH
                        : which == 1 ? NotebookViewport.Fit.HEIGHT
                        : which == 2 ? NotebookViewport.Fit.PAGE : NotebookViewport.Fit.CUSTOM;
                    float target = which < 3 ? viewport.fittedZoom(zoomFit, activePage) : percentages[which - 3];
                    zoomAt(target, viewport.width / 2f, viewport.height / 2f, viewport.width / 2f, viewport.height / 2f);
                    if (which == 1 || which == 2) scrollY = viewport.pageScroll(activePage);
                    savePosition = true;
                }
                editing = false; scrolling = true;
                requestWindow();
            });
        });
        showStaticDialog(viewMenu);
        if (viewMenu.getWindow() != null) viewMenu.getWindow().setLayout(
            Math.min(dp(360), getResources().getDisplayMetrics().widthPixels - dp(24)), -2);
    }

    @Override protected void openAppSettings() {
        if (independentWithoutEditor()) {
            if (workspaceInteractive()) { startActivity(new Intent(this, NotebookSettingsActivity.class)); overridePendingTransition(0, 0); }
            return;
        }
        if (!canEdit()) return;
        pauseForEdit();
        if (shownError != null) return;
        final int request = generation;
        session.load((loaded, error) -> {
            if (!active || request != generation) return;
            if (error != null) { showError(error); return; }
            startActivity(new Intent(this, NotebookSettingsActivity.class)); overridePendingTransition(0, 0);
        });
    }

    private void returnToDesktop() {
        if (!canEdit()) return;
        pauseForEdit();
        if (shownError != null) return;
        final int request = generation;
        session.load((loaded, error) -> {
            if (!active || request != generation) return;
            if (error != null) { showError(error); return; }
            NotebookDesktopTasks.returnHome(this);
        });
    }

    private void switchPage(int offset) {
        int target = viewport!=null?viewport.adjacentPage(viewport.navigationPage(scrollY),offset):activePage+offset;
        if (!canEdit() || target < 1 || target > session.pageCount()) return;
        pauseForEdit();
        if (shownError != null) return;
        jumpToPage(target);
    }

    private NotebookViewHistory.State currentView() {
        if (viewport == null) return null;
        int id = viewport.centeredPage(scrollY);
        UUID pageId = session.pageId(id);
        if (pageId == null) return null;
        return new NotebookViewHistory.State(pageId,
            (viewport.width / 2f - viewport.pageLeft(id)) / viewport.scale(id),
            (viewport.height / 2f - viewport.pageTop(id, scrollY)) / viewport.scale(id), zoom, zoomFit.name());
    }

    private void rememberView(NotebookViewHistory.Navigation navigation) {
        NotebookViewHistory.State state = currentView();
        if (state != null) viewHistory.record(state, navigation);
    }

    private void changeViewHistory(boolean forward) {
        if (!canEdit() || !(forward ? viewHistory.canForward() : viewHistory.canBack())) return;
        NotebookViewHistory.State current = currentView();
        if (current == null) return;
        pauseForEdit();
        if (shownError != null) return;
        NotebookViewHistory.State target = forward ? viewHistory.forward(current) : viewHistory.back(current);
        if (target == null) return;
        int number = session.pageNumber(target.pageId);
        if (number < 1) { viewHistory.clear(); editing = false; installViewport(); return; }
        clearSelection();
        zoomFit = target.fitMode();
        viewport=viewport.forPage(number);
        zoom = target.zoomFor(viewport, number);
        viewport = viewport.withView(zoom, 0);
        viewport = viewport.withView(zoom, viewport.panForPoint(number, target.x, viewport.width / 2f));
        scrollY = viewport.scrollForPoint(number, target.y, viewport.height / 2f);
        activePage = viewport.centeredPage(scrollY);
        tiles.clear(); editing = false; scrolling = true; savePosition = true;
        settleRead = true; ++viewportRevision;
        requestWindow();
    }

    private void jumpToLocation(int target, double fraction, NotebookViewHistory.Navigation navigation) {
        NotebookViewHistory.State origin=currentView();
        int oldPage=viewport.centeredPage(scrollY);
        prepareReadingPage(target);
        viewport=viewport.withView(zoom,viewport.panForPage(target));
        float destination = viewport.scrollForPoint(target, (float) fraction * viewport.pageHeight(target), 0);
        if ((oldPage!=target||scrollY != destination || viewport.pan != 0)&&origin!=null) viewHistory.record(origin,navigation);
        clearSelection();
        viewport = viewport.withView(zoom, viewport.panForPage(target));
        scrollY = destination;
        activePage = target;
        editing = false; scrolling = true; savePosition = true;
        settleRead = true; ++viewportRevision;
        requestWindow();
    }

    private boolean followPdfLink(float x, float y) {
        if (!canEdit() || viewport == null) return false;
        int number = viewport.pageAt(x, y, scrollY);
        NotebookPage current = pages.get(number);
        if (current == null || current.pdfPage == 0) return false;
        List<NotebookPdfAsset.Link> links = pdfBackgrounds.links(current.pdfPage);
        if (links == null) return false;
        float localX = (x - viewport.pageLeft(number)) / (viewport.scale(number) * current.width);
        float localY = (y - viewport.pageTop(number, scrollY)) / (viewport.scale(number) * current.height);
        for (NotebookPdfAsset.Link link : links) {
            if (localX < link.left || localX > link.right || localY < link.top || localY > link.bottom) continue;
            if (link.targetPage > 0) {
                int target = session.pageForPdf(link.targetPage);
                if (target < 1) {
                    Toast.makeText(this, "The linked page was removed from this note", Toast.LENGTH_SHORT).show();
                    return true;
                }
                pauseForEdit();
                if (shownError == null) jumpToLocation(target, link.fraction, NotebookViewHistory.Navigation.PDF_LINK);
                return true;
            }
            if (link.uri != null && !link.uri.isEmpty()) {
                Uri uri = Uri.parse(link.uri);
                String scheme = uri.getScheme();
                if (scheme == null || !("https".equalsIgnoreCase(scheme) || "http".equalsIgnoreCase(scheme)
                        || "mailto".equalsIgnoreCase(scheme) || "tel".equalsIgnoreCase(scheme)
                        || "geo".equalsIgnoreCase(scheme) || "ftp".equalsIgnoreCase(scheme))) {
                    Toast.makeText(this, "This PDF link type cannot be opened on this tablet", Toast.LENGTH_SHORT).show();
                    return true;
                }
                pauseForEdit();
                if (shownError != null) return true;
                confirmExternalLink(uri);
                return true;
            }
        }
        return false;
    }

    private void confirmExternalLink(Uri uri) {
        final int request = generation;
        final boolean[] open = {false};
        String scheme = uri.getScheme();
        boolean web = "https".equalsIgnoreCase(scheme) || "http".equalsIgnoreCase(scheme);
        AlertDialog dialog = new AlertDialog.Builder(this)
            .setTitle(web ? "Open link in Scriflow Browser?" : "Open link in another app?")
            .setMessage(uri.toString())
            .setNeutralButton("Copy link", (choice, which) -> {
                getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("PDF link", uri.toString()));
                Toast.makeText(this, "Link copied", Toast.LENGTH_SHORT).show();
            })
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Open", (choice, which) -> open[0] = true).create();
        externalLinkMenu = dialog;
        dialog.setOnDismissListener(closed -> {
            if (externalLinkMenu == dialog) externalLinkMenu = null;
            if (!active || request != generation || shownError != null) return;
            editing = false; ink.start(); updateControls(); scheduleSaveState();
            if (!open[0]) return;
            if (web) { NotebookWebLinkActivity.open(this, uri.toString()); return; }
            try { startActivity(new Intent(Intent.ACTION_VIEW, uri)); }
            catch (ActivityNotFoundException | SecurityException error) {
                Toast.makeText(this, "No app is available to open this link", Toast.LENGTH_SHORT).show();
            }
        });
        showStaticDialog(dialog);
    }

    /** Input has already been paused; the window read precedes native restoration. */
    private void jumpToPage(int target) {
        clearSelection();
        prepareReadingPage(target);
        editing = false; scrolling = true; savePosition = true;
        viewport=viewport.withView(zoom,viewport.panForPage(target));
        scrollY = viewport.navigationScroll(target); activePage = target;
        settleRead = true; ++viewportRevision;
        requestWindow();
    }
    private boolean moveScreenTap(float x,float y){
        NotebookPageTurn.ScrollMove move=NotebookPageTurn.scrollTap(viewport,scrollY,x,y,session.readingSettings(session.notebookId()).tapOverlap);
        if(move==null)return false;
        linkTap.cancel();pauseForEdit();if(shownError!=null)return true;
        clearSelection();clearPdfText();viewport=move.view;scrollY=move.scroll;activePage=viewport.centeredPage(scrollY);
        editing=false;scrolling=true;savePosition=true;settleRead=true;++viewportRevision;requestWindow();return true;
    }
    private void prepareReadingPage(int target){
        clearPdfText();
        viewport=viewport.forPage(target);
        if(viewport.singlePage!=0){
            if(zoomFit!=NotebookViewport.Fit.CUSTOM)zoom=viewport.fittedZoom(zoomFit,target);
            viewport=viewport.withView(zoom,0);tiles.clear();
        }
    }

    private void pageOverview() {
        if (!canEdit()) return;
        final NotebookViewHistory.State origin = currentView();
        final boolean originNotAtPageStart = viewport != null && scrollY != viewport.pageScroll(viewport.centeredPage(scrollY));
        pauseForEdit();
        if (shownError != null) return;
        floatingTools.hide();
        viewNavigation.hide();
        final int request = generation;
        // pauseForEdit flushes completed UP events synchronously. This writer barrier
        // includes their saved vectors before a preview can read them.
        session.load((loaded, error) -> {
            if (!active || request != generation) return;
            mergeWindow();
            if (error != null) { showError(error); return; }
            NotebookPageOverview dialog = new NotebookPageOverview(this, session, viewport.navigationPage(scrollY));
            overview = dialog;
            dialog.setOnDismissListener(closed -> {
                if (overview == dialog) overview = null;
                if (!active || request != generation) return;
                if (session.error() != null) { showError(session.error()); return; }
                if (dialog.pagesChanged()) {
                    clearSelection(); page = session.current();
                    pages.clear(); viewportBuffer.clear(); tiles.clear();
                    viewHistory.clear();
                    viewport = createViewport(viewport.width, viewport.height, viewport.pan);
                    if (dialog.chosenPage() > 0 && origin != null && session.pageNumber(origin.pageId) > 0
                            && (!origin.pageId.equals(session.pageId(dialog.chosenPage())) || originNotAtPageStart))
                        viewHistory.record(origin, NotebookViewHistory.Navigation.PAGE_OVERVIEW);
                    jumpToPage(dialog.chosenPage() > 0 ? dialog.chosenPage() : session.pageNumber());
                } else if (dialog.chosenPage() > 0) {
                    int target = dialog.chosenPage();
                    if (target != viewport.centeredPage(scrollY) || scrollY != viewport.pageScroll(target))
                        rememberView(NotebookViewHistory.Navigation.PAGE_OVERVIEW);
                    jumpToPage(target);
                }
                else {
                    // Browsing changed no document or viewport state. Reuse the paused
                    // native tracks rather than repainting all ink on Close/Back.
                    editing = false;
                    ink.start();
                    updateControls();
                    scheduleSaveState();
                }
            });
            dialog.show();
        });
    }

    private void showOutline() {
        if (!canEdit() || outlineMenu != null) return;
        pauseForEdit();
        if (shownError != null) return;
        floatingTools.hide();
        viewNavigation.hide();
        final int request = generation;
        final NotebookOutline.Entry[] destination = {null};
        final boolean[] editMode = {false};
        List<NotebookOutline.Entry> entries = new ArrayList<>();
        List<Integer> visible = new ArrayList<>();
        int currentPage = viewport.nearestPage(0, scrollY);
        double currentFraction = Math.max(0, Math.min(.999999,
            -viewport.pageTop(currentPage, scrollY) / (viewport.scale(currentPage) * viewport.pageHeight(currentPage))));
        final int[] currentHeading = {NotebookOutlineTree.current(session.outline(), session::pageNumber, currentPage, currentFraction)};
        HashSet<UUID> collapsed = NotebookOutlineTree.collapsedByDefault(session.outline(), currentHeading[0]);
        final Runnable[] refresh = new Runnable[1];
        BaseAdapter adapter = new BaseAdapter() {
            @Override public int getCount() { return visible.size(); }
            @Override public Object getItem(int position) { return entries.get(visible.get(position)); }
            @Override public long getItemId(int position) { return visible.get(position); }
            @Override public View getView(int position, View recycled, ViewGroup parent) {
                int index = visible.get(position);
                NotebookOutline.Entry entry = entries.get(index);
                LinearLayout row = new LinearLayout(NotebookActivity.this);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(dp(Math.min(8, entry.depth) * 16), 0, dp(8), 0);
                TextView disclosure = new TextView(NotebookActivity.this);
                boolean children = NotebookOutlineTree.hasChildren(entries, index);
                disclosure.setText(children ? (collapsed.contains(entry.id) ? "▸" : "▾") : "");
                disclosure.setTextSize(20); disclosure.setTextColor(Color.BLACK); disclosure.setGravity(Gravity.CENTER);
                if (children) {
                    NotebookUi.buttonFrame(disclosure);
                    disclosure.setContentDescription((collapsed.contains(entry.id) ? "Expand " : "Collapse ") + entry.title);
                    disclosure.setOnClickListener(v -> {
                        if (!collapsed.add(entry.id)) collapsed.remove(entry.id);
                        refresh[0].run();
                    });
                }
                row.addView(disclosure, new LinearLayout.LayoutParams(dp(40), dp(44)));
                int number = session.pageNumber(entry.pageId);
                TextView title = new TextView(NotebookActivity.this);
                title.setText(entry.title + "  ·  " + (number > 0 ? "p. " + number : "Page removed"));
                title.setTextColor(Color.BLACK); title.setTextSize(14); title.setGravity(Gravity.CENTER_VERTICAL);
                if (index == currentHeading[0]) title.setTypeface(null, android.graphics.Typeface.BOLD);
                row.addView(title, new LinearLayout.LayoutParams(0, dp(44), 1));
                return row;
            }
        };
        ListView list = new ListView(this);
        list.setAdapter(adapter); list.setSelector(android.R.color.transparent);
        list.setContentDescription("Note outline; tap a heading to jump, hold to edit");
        TextView hint = new TextView(this);
        hint.setText("Tap a heading to jump. Hold to edit or reorder. Add heading marks the current view.");
        hint.setTextColor(Color.BLACK); hint.setPadding(dp(16), dp(8), dp(16), dp(8));
        LinearLayout content = new LinearLayout(this); content.setOrientation(LinearLayout.VERTICAL);
        content.addView(hint); content.addView(list, new LinearLayout.LayoutParams(-1, dp(320)));
        refresh[0] = () -> {
            entries.clear(); entries.addAll(session.outline());
            currentHeading[0] = NotebookOutlineTree.current(entries, session::pageNumber, currentPage, currentFraction);
            visible.clear(); visible.addAll(NotebookOutlineTree.visible(entries, collapsed));
            ViewGroup.LayoutParams listSize = list.getLayoutParams();
            boolean landscape = getResources().getConfiguration().orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE;
            int screen = getResources().getDisplayMetrics().heightPixels;
            int maxHeight = Math.max(dp(96), (int) (screen * (landscape ? .90f : .86f)) - dp(106));
            int height = Math.min(maxHeight, visible.size() * dp(44));
            if (listSize.height != height) { listSize.height = height; list.setLayoutParams(listSize); }
            adapter.notifyDataSetChanged();
            hint.setText(entries.isEmpty() ? "Your outline is empty. Add a heading at the current view."
                : editMode[0] ? "Tap a heading to edit, delete, or reorder it."
                : "Tap a heading to jump; use the arrows to collapse or expand. Hold to edit.");
        };
        LinearLayout title = NotebookUi.dialogTitle(this, "Table of contents");
        NotebookIconButton edit = NotebookUi.titleAction(title, NotebookIconDrawable.Icon.PEN, "Edit headings", () -> {
            editMode[0] = !editMode[0]; refresh[0].run();
        });
        NotebookUi.titleAction(title, NotebookIconDrawable.Icon.PLUS, "Add heading", () -> showOutlineEditor(null, refresh[0]));
        NotebookUi.titleAction(title, NotebookIconDrawable.Icon.CLOSE, "Close", () -> { if (outlineMenu != null) outlineMenu.dismiss(); });
        outlineMenu = new AlertDialog.Builder(this).setCustomTitle(title).setView(content).create();
        AlertDialog dialog = outlineMenu;
        list.setOnItemClickListener((parent, row, position, id) -> {
            NotebookOutline.Entry entry = entries.get(visible.get(position));
            if (editMode[0]) { outlineEntryActions(entry, refresh[0]); return; }
            if (session.pageNumber(entry.pageId) < 1) {
                outlineEntryActions(entry, refresh[0]); return;
            }
            destination[0] = entry; dialog.dismiss();
        });
        list.setOnItemLongClickListener((parent, row, position, id) -> {
            outlineEntryActions(entries.get(visible.get(position)), refresh[0]); return true;
        });
        dialog.setOnDismissListener(closed -> {
            if (outlineMenu == dialog) outlineMenu = null;
            if (!active || request != generation || shownError != null) return;
            NotebookOutline.Entry entry = destination[0];
            int number = entry == null ? 0 : session.pageNumber(entry.pageId);
            if (number > 0) jumpToLocation(number, entry.fraction, NotebookViewHistory.Navigation.OUTLINE);
            else { editing = false; installViewport(); }
        });
        refresh[0].run(); showStaticDialog(dialog);
        int selectedRow = visible.indexOf(currentHeading[0]);
        if (selectedRow >= 0) list.setSelection(selectedRow);
        edit.setOnClickListener(v -> {
            editMode[0] = !editMode[0];
            String name = editMode[0] ? "Browse headings" : "Edit headings";
            edit.setIcon(editMode[0] ? NotebookIconDrawable.Icon.OUTLINE : NotebookIconDrawable.Icon.PEN);
            edit.setContentDescription(name); edit.setTooltipText(name); refresh[0].run();
        });
    }

    private void outlineEntryActions(NotebookOutline.Entry entry, Runnable refresh) {
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle(entry.title)
            .setItems(new String[]{"Edit heading", "Move up", "Move down", "Delete heading"}, (choice, which) -> {
                if (which == 0) { showOutlineEditor(entry, refresh); return; }
                List<NotebookOutline.Entry> updated = new ArrayList<>(session.outline());
                int index = updated.indexOf(entry);
                if (index < 0) return;
                if (which == 3) updated.remove(index);
                else {
                    int target = index + (which == 1 ? -1 : 1);
                    if (target < 0 || target >= updated.size()) return;
                    Collections.swap(updated, index, target);
                }
                saveOutline(updated, refresh);
            }).setNegativeButton("Cancel", null).create();
        showOutlineChild(dialog);
        if (dialog.getListView() != null) dialog.getListView().setSelector(android.R.color.transparent);
    }

    private void showOutlineEditor(NotebookOutline.Entry entry, Runnable refresh) {
        if (entry == null && session.outline().size() >= NotebookOutline.MAX_ENTRIES) {
            Toast.makeText(this, "This note has the maximum number of headings", Toast.LENGTH_SHORT).show(); return;
        }
        int currentPage = viewport.nearestPage(0, scrollY);
        double currentFraction = Math.max(0, Math.min(.999999,
            -viewport.pageTop(currentPage, scrollY) / (viewport.scale(currentPage) * viewport.pageHeight(currentPage))));
        int initialPage = entry == null ? currentPage : session.pageNumber(entry.pageId);
        final int[] targetPage = {initialPage};
        final double[] fraction = {entry == null ? currentFraction : entry.fraction};
        LinearLayout fields = new LinearLayout(this); fields.setOrientation(LinearLayout.VERTICAL);
        fields.setPadding(dp(20), dp(4), dp(20), 0);
        EditText title = new NotebookEditText(this); title.setSingleLine(true);
        title.setHint("Heading title"); title.setContentDescription("Heading title");
        title.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(NotebookOutline.MAX_TITLE_LENGTH)});
        if (entry != null) title.setText(entry.title);
        fields.addView(title);
        TextView pageHint = new TextView(this); pageHint.setText("Page number"); fields.addView(pageHint);
        EditText number = new NotebookEditText(this); number.setSingleLine(true);
        number.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        number.setContentDescription("Heading page number");
        number.setText(initialPage > 0 ? String.valueOf(initialPage) : ""); fields.addView(number);
        TextView depthHint = new TextView(this); depthHint.setText("Heading level"); fields.addView(depthHint);
        Spinner depth = new Spinner(this);
        String[] levels = new String[NotebookOutline.MAX_DEPTH + 1];
        for (int i = 0; i < levels.length; i++) levels[i] = "Level " + (i + 1);
        NotebookUi.spinnerOptions(depth, java.util.Arrays.asList(levels));
        depth.setSelection(entry == null ? 0 : entry.depth); fields.addView(depth);
        AlertDialog editor = new AlertDialog.Builder(this).setTitle(entry == null ? "Add heading" : "Edit heading")
            .setView(fields).setNegativeButton("Cancel", null).setPositiveButton("Save", null)
            .setNeutralButton("Use current view", null).create();
        showOutlineChild(editor);
        editor.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> {
            targetPage[0] = currentPage; fraction[0] = currentFraction; number.setText(String.valueOf(currentPage));
        });
        editor.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String heading = title.getText().toString().trim();
            if (heading.isEmpty() || heading.indexOf('\0') >= 0) { title.setError("Enter a heading title"); return; }
            int chosen;
            try { chosen = Integer.parseInt(number.getText().toString().trim()); }
            catch (NumberFormatException error) { chosen = 0; }
            if (chosen < 1 || chosen > session.pageCount()) { number.setError("Enter an existing page number"); return; }
            UUID pageId = session.pageId(chosen);
            if (pageId == null) { number.setError("This page is unavailable; reopen the note and try again"); return; }
            double position = chosen == targetPage[0] ? fraction[0] : 0;
            NotebookOutline.Entry changed = new NotebookOutline.Entry(entry == null ? UUID.randomUUID() : entry.id,
                heading, pageId, position, depth.getSelectedItemPosition());
            List<NotebookOutline.Entry> updated = new ArrayList<>(session.outline());
            if (entry == null) updated.add(changed);
            else {
                int index = updated.indexOf(entry);
                if (index < 0) { editor.dismiss(); return; }
                updated.set(index, changed);
            }
            editor.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
            saveOutline(updated, () -> { editor.dismiss(); refresh.run(); });
        });
    }

    private void saveOutline(List<NotebookOutline.Entry> entries, Runnable complete) {
        final int request = generation;
        session.setOutline(entries, (loaded, error) -> {
            if (!active || request != generation) return;
            if (error != null) {
                showError(error);
                if (outlineChild != null) outlineChild.dismiss();
                if (outlineMenu != null) outlineMenu.dismiss();
                return;
            }
            complete.run();
        });
    }

    private void showOutlineChild(AlertDialog dialog) {
        outlineChild = dialog;
        dialog.setOnDismissListener(closed -> { if (outlineChild == dialog) outlineChild = null; });
        showStaticDialog(dialog);
    }

    private void addPage() {
        if (!canEdit() || session.pageCount() >= NotebookIndex.MAX_PAGES) return;
        clearSelection();
        pauseForEdit();
        if (shownError != null) return;
        final int request = generation;
        session.addPage(activePage, (updated, error) -> {
            if (!active || request != generation) return;
            if (error != null) { showError(error); return; }
            showInsertedPage();
        });
    }

    private void showInsertedPage() {
        viewport = createViewport(viewport.width, viewport.height, viewport.pan);
        editing = false; scrolling = true; savePosition = true;
        activePage = session.pageNumber();
        viewport = viewport.withView(zoom, viewport.panForPage(activePage));
        scrollY = viewport.pageScroll(activePage);
        settleRead = true; ++viewportRevision;
        requestWindow();
    }

    private void scheduleSaveState() {
        main.removeCallbacks(updateSaveState);
        if (active && !penDown && !dragging && !scrolling && !editing) main.postDelayed(updateSaveState, 1000);
    }
    private void showSaveState() {
        if (!active || penDown || dragging || scrolling || editing) return;
        if (cleanupInk && canEdit()) {
            pauseForEdit(true); editing = false; installViewport(); return;
        }
        // Saving stays automatic; routine save counts no longer occupy the status bar.
        updatePageLabel();
        updateControls();
        deviceStatus.refresh();
        if (session.isSaving()) main.postDelayed(updateSaveState, 1000);
    }
    private void showError(IOException error) {
        stopFling();
        writingHistory = false;
        shownError = error;
        final boolean saveFailed = session.error() != null;
        if (selectionTools != null) selectionTools.hide();
        resetSelectionPreview();
        if (ink != null) ink.stop();
        leaveZenForError();
        if (floatingTools != null) floatingTools.hide();
        updateControls();
        main.removeCallbacks(updateSaveState);
        saveState.setText(saveFailed ? "Not saved · Retry" : "Writing paused · Retry");
        saveState.setVisibility(View.VISIBLE);
        statusIslands.show(workspaceRoot);
        saveState.setOnClickListener(v -> {
            AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(saveFailed ? "Couldn’t save the notebook" : "Writing is paused")
                .setMessage("Writing is paused. Your open pages are retained in memory.\n\n"
                    + (error == null ? "Please retry." : error.getMessage()))
                .setNegativeButton("Keep open", null)
                .setPositiveButton("Retry", (choice, which) -> retrySaving()).create();
            showStaticDialog(dialog);
        });
    }
    private void retrySaving() {
        final int request = ++generation;
        session.retry((restored, error) -> {
            if (!active || request != generation) return;
            if (error != null) { showError(error); return; }
            saveState.setOnClickListener(null);
            saveState.setVisibility(View.GONE);
            statusIslands.refresh();
            if (restored == null) { loadPage(); return; }
            openCanvas(restored); scheduleSaveState();
        });
    }

    private void choosePaper() {
        if (!canEdit()) return;
        NotebookPage current = pages.get(activePage);
        if (current == null || current.pdfPage > 0) return;
        pauseForEdit();
        if (shownError != null) return;
        final int request = generation, target = activePage;
        NotebookPage.Template[] selected = {current.template};
        int[] saves = {0};
        AlertDialog dialog = NotebookPaperPicker.create(this, current, value -> {
            if (!active || request != generation || paperMenu == null || shownError != null || selected[0] == value) return;
            selected[0] = value;
            saves[0]++;
            session.setTemplate(target, value, (updated, error) -> {
                saves[0]--;
                if (!active || request != generation || shownError != null) return;
                if (error != null) {
                    finishEdit(request, updated, error);
                    if (paperMenu != null) paperMenu.dismiss();
                } else if (paperMenu != null) {
                    mergeWindow();
                    scrolling = true;
                    installViewport();
                } else if (saves[0] == 0) finishEdit(request, updated, null);
            });
        });
        paperMenu = dialog;
        dialog.setOnDismissListener(closed -> {
            if (paperMenu != closed) return;
            paperMenu = null;
            if (!active || request != generation || shownError != null || saves[0] != 0) return;
            editing = false;
            installViewport();
        });
        showStaticDialog(dialog);
    }

    private void resumeThen(Runnable action) {
        whenReady = action; editing = false; installViewport();
    }

    private void initializeWorkspace() {
        android.content.SharedPreferences preferences = getPreferences(MODE_PRIVATE);
        if (independentAi) {
            initializeIndependentWorkspace();
            if (parkBrowserNotesOnLaunch) {
                // A fresh Home launch shows Browser. Its previous notes stay available in the note tray.
                for (NotebookWorkspace.Pane pane : workspace.panes()) pane.collapsed = true;
                independentEditorId = viewNotebookId = 0;
            }
        } else if (this instanceof NotebookAlphaXivReaderActivity) {
            restorePaperWindows();
        } else {
            String saved = preferences.getString(workspaceKey, null);
            workspace.restore(saved);
            if (saved == null) {
                // Migrate the original two-note layout without changing either note's placement.
                int owner = preferences.getInt("workspaceActiveId", session.notebookId());
                int other = preferences.getInt("companionId", 0);
                boolean secondary = preferences.getBoolean("secondaryActive", false);
                workspace.add(secondary && other > 0 ? other : owner, NotebookWorkspace.Position.FLOATING);
                if (other > 0 && other != owner) {
                    NotebookWorkspace.Pane pane = workspace.add(secondary ? owner : other, NotebookWorkspace.Position.FLOATING);
                    try { workspace.place(pane, NotebookWorkspace.Position.valueOf(preferences.getString("companionPosition", "RIGHT"))); }
                    catch (IllegalArgumentException ignored) { workspace.place(pane, NotebookWorkspace.Position.RIGHT); }
                    pane.page = secondary ? session.pageNumber() : Math.max(1, preferences.getInt("companionPage", 1));
                    pane.collapsed = preferences.getBoolean("companionCollapsed", false);
                    pane.split = preferences.getFloat("companionSplit", .5f);
                    pane.x = preferences.getFloat("companionX", .42f); pane.y = preferences.getFloat("companionY", .18f);
                    pane.width = preferences.getFloat("companionWidth", .55f); pane.height = preferences.getFloat("companionHeight", .58f);
                    if (secondary) workspace.base().page = Math.max(1, preferences.getInt("companionPage", 1));
                }
            }
        }
        discardReplacedPanes();
        if (!independentAi) { ensureWorkspace(); restoreWorkspaceView(); }
        noteTray = new NotebookNoteTray(this, new NotebookNoteTray.Listener() {
            public void add() { trayAction(() -> openCompanion(true)); }
            public void reopen(NotebookWorkspace.Pane pane) { trayAction(() -> reopenNote(pane)); }
            public void boundsChanged() { updateOverlayBounds(); }
            public String name(int id) { return notebookName(id); }
        });
        workspaceArea.addOnLayoutChangeListener((v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
            if (active && (right - left != oldRight - oldLeft || bottom - top != oldBottom - oldTop)) layoutWorkspace();
        });
    }

    /** A reused download slot must never bring back another paper's note windows. */
    private void restorePaperWindows() {
        int owner = session.paperId();
        if (owner == 0) return; // The session may still be loading after process recreation.
        String key = "paperWindows." + owner + "." + session.notebookGeneration(owner);
        if (key.equals(workspaceKey)) return;
        workspaceKey = key;
        workspace.restore(getPreferences(MODE_PRIVATE).getString(key, null));
        discardReplacedPanes();
        for (NotebookWorkspace.Pane pane : new ArrayList<>(workspace.panes()))
            if (notebookName(pane.notebookId) == null) workspace.close(pane);
        NotebookWorkspace.Pane pdf = workspace.find(owner);
        if (pdf == null) pdf = addWorkspacePane(owner, NotebookWorkspace.Position.FLOATING);
        if (session.notebookId() == owner) { workspace.makeBase(pdf); pdf.collapsed = false; }
        int requested = getIntent().getIntExtra(NotebookAlphaXivReaderActivity.NOTE_ID, 0);
        getIntent().removeExtra(NotebookAlphaXivReaderActivity.NOTE_ID);
        if (requested > 0 && requested != owner && notebookName(requested) != null) {
            NotebookWorkspace.Pane note = workspace.find(requested);
            if (note == null) note = addWorkspacePane(requested, NotebookWorkspace.Position.FLOATING);
            workspace.place(note, NotebookWorkspace.Position.FLOATING);
            note.collapsed = false;
            whenReady = () -> activatePane(workspace.find(requested), null);
        }
    }

    private void initializeIndependentWorkspace() {
        workspace.restore(restoredIndependentNotes);
        discardReplacedPanes();
        workspace.setFloatingBase(true);
        if (workspace.find(independentEditorId) == null) independentEditorId = 0;
    }

    private void ensureWorkspace() {
        if (independentAi && independentEditorId == 0) return;
        if (workspace.find(session.notebookId()) == null) {
            for (NotebookCompanion window : noteWindows.values()) window.close();
            noteWindows.clear(); workspace.restore(null);
            addWorkspacePane(session.notebookId(), NotebookWorkspace.Position.FLOATING);
        }
        NotebookWorkspace.Pane editor=workspace.find(session.notebookId());
        if (aiWindows == null || !aiWindows.retainsMainChat()) editor.collapsed = false;
    }

    private NotebookWorkspace.Pane addWorkspacePane(int id, NotebookWorkspace.Position position) {
        NotebookWorkspace.Pane pane = workspace.add(id, position); pane.generation = session.notebookGeneration(id); return pane;
    }

    private List<Integer> discardReplacedPanes() {
        List<Integer> removed = workspace.discardReplaced(session::notebookGeneration);
        for (int id : removed) {
            workspaceHistories.remove(id);
            if (independentEditorId == id) independentEditorId = 0;
            for (NotebookWorkspace.Pane pane : new ArrayList<>(noteWindows.keySet())) if (pane.notebookId == id) {
                NotebookCompanion window = noteWindows.remove(pane); if (window != null) window.close();
            }
        }
        return removed;
    }

    private void restoreWorkspaceView() {
        NotebookWorkspace.Pane pane = workspace.find(session.notebookId());
        if (pane != null && pane.hasView && viewport == null && !restoreCenter && pendingReadingView == null) {
            pendingReadingPage = pane.page;
            pendingReadingView = new NotebookCompanion.ReadingView(pane.zoom, pane.centerX, pane.centerY);
        }
    }

    private void saveWorkspace() {
        if (!independentAi) getPreferences(MODE_PRIVATE).edit().putString(workspaceKey, workspace.encode()).apply();
        if (isBrowserWorkspace() && browserNotes != null && browserNotes.owns(browserNotesOwner)) {
            NotebookBrowserNotes.Snapshot saved = browserNotes.save(browserNotesOwner, workspace.encode(), independentEditorId);
            if (saved.revision != browserNotesRevision) {
                browserNotesRevision = saved.revision;
                getSharedPreferences("browser-note-workspace", MODE_PRIVATE).edit().putString("layout", saved.layout)
                    .putInt("editor", saved.editor).putLong("revision", saved.revision).apply();
            }
        }
    }

    private void resumeBrowserNotes() {
        if (!isBrowserWorkspace() || browserNotes == null) return;
        NotebookBrowserNotes.Snapshot shared = browserNotes.claim(browserNotesOwner);
        if (shared.revision == browserNotesRevision) return;
        ++generation; openingIndependentNote = false; pendingIndependentNoteId = 0;
        for (NotebookCompanion window : noteWindows.values()) window.close();
        noteWindows.clear(); disposeCanvas(true); page = null; viewport = null; pages.clear(); viewportBuffer.clear();
        workspaceHistories.clear(); resetIndependentView();
        workspace.restore(shared.layout); discardReplacedPanes(); workspace.setFloatingBase(true);
        independentEditorId = workspace.find(shared.editor) == null ? 0 : shared.editor;
        viewNotebookId = independentEditorId; browserNotesRevision = shared.revision;
        positionWorkspaceBackground();
    }

    private String notebookName(int id) {
        if (id == session.notebookId()) return session.notebookName();
        for (NotebookCatalog.Entry entry : session.entries())
            if (entry.id == id && entry.status == NotebookCatalog.ACTIVE) return entry.name;
        return null;
    }

    private NotebookCompanion createNoteWindow(NotebookWorkspace.Pane pane) {
        return new NotebookCompanion(this, workspaceArea, workspace, pane, session, new NotebookCompanion.Listener() {
            public void interact() { hideHistoryControls(); clearPdfText(); }
            public void lookup(String word) { lookupPdfText(word); }
            public void menu() { workspaceMenu(pane); }
            public void activate() { activatePane(pane, null); }
            public void figure(NotebookFigureHit.Hit hit) {
                if (!canEdit() || changingWorkspace) return;
                Runnable select = () -> { if (session.notebookId() == pane.notebookId) editTappedFigure(hit); };
                if (session.notebookId() == pane.notebookId) select.run(); else activatePane(pane, select);
            }
            public int writingRevision() { return writingRevision; }
            public void history(boolean forward) {
                if (pane.notebookId == session.notebookId()) changeViewHistory(forward);
                else activatePane(pane, () -> changeViewHistory(forward));
            }
            public void raised() {
                frontNote=pane;++windowStackRevision;noteStackRaised=true;
                NotebookCompanion raised = noteWindows.get(pane);
                if (raised != null) raised.stackOrder = windowStackRevision;
                documentWindows.anotherWindowRaised();
                documentBoundsChanged();
                if(!layingOutWorkspace&&!changingWorkspace&&!editing){raiseNoteStack();noteStackRaised=false;}
                if(aiWindows!=null)aiWindows.noteRaised();
            }
            public boolean shouldRaise(){return frontNote!=pane;}
            public long stackRevision(){return windowStackRevision;}
            public void raiseEditor(){
                NotebookCompanion window=noteWindows.get(pane);
                if(window==null||!canEdit()||changingWorkspace||!retainEditorFrame())return;
                changeWorkspace(window::raisePopup);
            }
            public void boundsChanged() { updateOverlayBounds(); }
            public boolean beginMove() {
                if (!canEdit() || changingWorkspace) return false;
                pauseForEdit(); if (shownError != null) return false;
                captureViewCenter(); persistPosition(); rememberEditor(); changingWorkspace = true; return true;
            }
            public void endMove() { if (active) relayoutWorkspace(); }
            public void save() { saveWorkspace(); }
            public boolean allowInput() { return canEdit() && !changingWorkspace; }
        });
    }

    private void layoutWorkspace() {
        if (workspaceRoot.getWidth() < 1 || workspaceRoot.getHeight() < 1) return;
        positionWorkspaceBackground();
        ensureWorkspace();
        if (aiWindows != null) { aiWindows.positionMain(); aiWindows.chromeChanged(); }
        layingOutWorkspace = true;
        if (independentAi && independentEditorId == 0) {
            for (NotebookWorkspace.Pane pane : new ArrayList<>(noteWindows.keySet())) if (!workspace.panes().contains(pane))
                noteWindows.remove(pane).close();
            if (canvas.getParent() != workspaceArea) {
                if (canvas.getParent() instanceof ViewGroup) ((ViewGroup) canvas.getParent()).removeView(canvas);
                workspaceArea.addView(canvas, 0, new FrameLayout.LayoutParams(-1, -1));
            }
            statusIslands.setNoteVisible(false); updateViewNavigation(false); updateOverlayBounds(); layingOutWorkspace = false; noteStackRaised = false; return;
        }
        if (!session.entries().isEmpty()) for (NotebookWorkspace.Pane pane : new ArrayList<>(workspace.panes())) {
            if (pane.notebookId != session.notebookId() && notebookName(pane.notebookId) == null) workspace.close(pane);
        }
        for (NotebookWorkspace.Pane pane : new ArrayList<>(noteWindows.keySet())) if (!workspace.panes().contains(pane)) {
            noteWindows.remove(pane).close();
        }
        NotebookWorkspace.Pane editor = workspace.find(session.notebookId());
        int visibleNotes = 0; for (NotebookWorkspace.Pane pane : workspace.panes()) if (!pane.collapsed) visibleNotes++;
        NotebookCacheBudget budget = new NotebookCacheBudget(Math.max(1, visibleNotes));
        strokePaths.setPointLimit(budget.activePoints); pdfBackgrounds.setCachePixelLimit(budget.pdfPixelsPerNote);
        for (NotebookWorkspace.Pane pane : workspace.panes()) {
            NotebookCompanion window = noteWindows.get(pane);
            if (window == null) { window = createNoteWindow(pane); noteWindows.put(pane, window); }
            window.setCacheBudget(budget);
            if (pane != editor) window.show(notebookName(pane.notebookId), null);
        }
        noteWindows.get(editor).show(session.notebookName(), canvas);
        if (editor.collapsed && canvas.getParent() != workspaceArea) {
            if (canvas.getParent() instanceof ViewGroup) ((ViewGroup) canvas.getParent()).removeView(canvas);
            // Keep the native surface attached behind the full-screen chat, with
            // its entire writing area excluded until the note is restored.
            workspaceArea.addView(canvas, 0, new FrameLayout.LayoutParams(-1, -1));
        }
        statusIslands.setNoteVisible(!editor.collapsed);
        updateViewNavigation(active && page != null && page.isInitialized());
        // Notes are presented above the base chat; put the status islands back on top,
        // then restore the tool and floating-chat layers above them.
        boolean raisedNotes = noteStackRaised;
        noteStackRaised = false;
        if (raisedNotes) raiseNoteStack();
        updateOverlayBounds();
        layingOutWorkspace = false;
    }

    /** Re-present the shared status bars above every note, keeping tools and chats on top. */
    private void raiseNoteStack() {
        if (!active || statusIslands == null || !workspace.floatingBase()
                || toolsContact || aiContact || ink != null && ink.isPenDown()) return;
        boolean resume = canEdit();
        if (resume) ink.pauseForEdit();
        statusIslands.raise();
        if (floatingTools != null && floatingTools.isShowing()) floatingTools.raise();
        if (resume && shownError == null) { ink.redrawAfterOverlayChange(); ink.start(); }
    }

    /** Reuse the editor and every unrelated reader; a floating window never clears the main note. */
    private void relayoutWorkspace() {
        changingWorkspace = true; workspaceLayoutPending = true;
        layoutWorkspace();
        canvas.postOnAnimation(this::finishWorkspaceLayout);
    }

    private void finishWorkspaceLayout() {
        if (!active || !workspaceLayoutPending || ink == null || shownError != null) return;
        if (canvas.isLayoutRequested() || ink.view().isLayoutRequested()) {
            canvas.postOnAnimation(this::finishWorkspaceLayout); return;
        }
        int width = ink.view().getWidth(), height = ink.view().getHeight();
        if (!ink.hasGeometry(width, height)) return; // The native size callback schedules the continuation.
        workspaceLayoutPending = changingWorkspace = false;
        editing = false;
        if (viewport == null || viewport.width != width || viewport.height != height) {
            clearSelection(); tiles.clear(); preview = null;
            scrolling = true; settleRead = true; ++viewportRevision;
            configureViewport(width, height);
        } else {
            restoreCenter = false;
            updateOverlayBounds(); ink.redrawAfterOverlayChange(); ink.start();
            updateControls(); scheduleSaveState();
        }
    }

    /** A focus handoff reuses the paused native widget, including its already painted surface. */
    private void openWorkspaceCanvas(NotebookPage loaded) {
        page = loaded; clearSelection(); resetSelectionPreview(); linkTap.cancel();
        pdfBackgrounds.clear(); figureImages.clear(); strokePaths.clear(); viewport = null; pages.clear(); viewportBuffer.clear(); tiles.clear(); preview = null;
        fetching = dragging = false; scrolling = true; firstViewport = false; settleRead = true;
        geometryPending = true; ++viewportRevision;
        relayoutWorkspace();
    }

    private boolean retainEditorFrame() {
        NotebookCompanion window = noteWindows.get(workspace.find(session.notebookId()));
        if (window == null || viewport == null) return true;
        try {
            Bitmap frame = Bitmap.createBitmap(viewport.width, viewport.height, Bitmap.Config.RGB_565);
            Canvas drawing = new Canvas(frame);
            drawPaper(drawing, viewport.width, viewport.height);
            Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
            prepareStrokePaths();
            for (int number : viewport.visiblePages(scrollY)) {
                NotebookPage source = pages.get(number); if (source == null) continue;
                int saved = drawing.save();
                clipReadingPage(drawing,number);
                drawing.translate(viewport.pageLeft(number), viewport.pageTop(number, scrollY));
                drawing.scale(viewport.scale(number), viewport.scale(number));
                drawing.clipRect(0, 0, source.width, source.height);
                for (NotebookPage.Stroke stroke : source.strokes) strokePaths.draw(drawing, stroke, paint);
                drawing.restoreToCount(saved);
            }
            window.retainEditorFrame(frame);
            return true;
        } catch (RuntimeException | OutOfMemoryError error) {
            showError(new IOException("Could not retain the note display", error)); return false;
        }
    }

    private void changeWorkspace(Runnable mutation) {
        if (!canEdit() || changingWorkspace) return;
        pauseForEdit(); captureViewCenter(); persistPosition(); rememberEditor();
        mutation.run(); saveWorkspace(); relayoutWorkspace();
    }

    private void collapsePane(NotebookWorkspace.Pane pane, boolean close) {
        if (!canEdit() || changingWorkspace || !workspace.panes().contains(pane)) return;
        Runnable mutation = () -> changeWorkspace(() -> { if (close) workspace.close(pane); else workspace.minimize(pane); });
        if (pane.notebookId == session.notebookId()) {
            NotebookWorkspace.Pane replacement = workspace.replacement(pane);
            if (replacement == null) {
                if (independentAi && close) { closeIndependentNote(pane); return; }
                if (independentAi) { retireIndependentNote(pane, false); return; }
                if (aiWindows != null && aiWindows.mainChat()) changeWorkspace(() -> workspace.minimize(pane));
                return;
            }
            activatePane(replacement, mutation);
        } else mutation.run();
    }

    private void toggleNotes(View anchor, Rect tools, boolean vertical) {
        if (!workspaceInteractive()) return;if(aiWindows!=null)aiWindows.hideTray();
        if (independentWithoutEditor()) {
            if (workspace.panes().isEmpty()) { openCompanion(true); return; }
            if (noteTray.showing()) noteTray.hide();
            else noteTray.show(workspaceRoot, anchor, tools, vertical, workspace.panes());
            return;
        }
        if (workspace.panes().size() == 1 && !workspace.panes().get(0).collapsed) { openCompanion(false); return; }
        pauseForEdit();
        if (noteTray.showing()) noteTray.hide();
        else noteTray.show(workspaceRoot, anchor, tools, vertical, workspace.panes());
        resumeThen(() -> {});
    }

    private void trayAction(Runnable action) {
        if (!workspaceInteractive()) return;
        if (independentWithoutEditor()) { noteTray.hide(); action.run(); return; }
        pauseForEdit(); noteTray.hide(); resumeThen(action);
    }

    private void reopenNote(NotebookWorkspace.Pane pane) {
        if (independentWithoutEditor()) { openIndependentNote(pane.notebookId); return; }
        NotebookWorkspace.Pane editor=workspace.find(session.notebookId());
        if (editor != null && editor.collapsed && pane != editor) {
            // A different restored note must become the editor before the note
            // status and writing surface are presented for it.
            pane.collapsed=false; activatePane(pane, null);
        } else changeWorkspace(() -> pane.collapsed=false);
    }

    private void showIndependentNotePicker() {
        if (!workspaceInteractive() || !independentWithoutEditor()) return;
        List<NotebookCatalog.Entry> choices=new ArrayList<>();
        for (NotebookCatalog.Entry entry:session.entries())
            if (entry.status==NotebookCatalog.ACTIVE && workspace.find(entry.id)==null) choices.add(entry);
        if (choices.isEmpty()) { Toast.makeText(this,"No other notebooks available",Toast.LENGTH_SHORT).show(); return; }
        final int[] choice={-1};
        AlertDialog dialog=new NotebookNotePicker(this, "Open floating note", session.folders(), choices, id -> choice[0]=id).dialog();
        viewMenu=dialog;dialog.setOnDismissListener(closed->{viewMenu=null;
            if(active&&choice[0]>=0)openIndependentNote(choice[0]);});
        showNoteDialog(dialog);
        roundNotePicker(dialog);
    }

    private void roundNotePicker(AlertDialog dialog) {
        if (dialog.getWindow() != null) dialog.getWindow().setBackgroundDrawable(
            NotebookUi.rounded(getResources().getDisplayMetrics().density, 14));
    }

    /** Only an explicit selection is allowed to open the first notebook in an AI workspace. */
    private void openIndependentNote(int id) {
        if (!independentWithoutEditor() || !workspaceInteractive()) return;
        openingIndependentNote=true;pendingIndependentNoteId=id;final int request=++generation;
        session.list((ignored,error)->{
            if(!active||request!=generation)return;
            if(error!=null){finishIndependentNoteOpen(id,null,error,request,true);return;}
            session.openNotebook(id,(loaded,failure)->finishIndependentNoteOpen(id,loaded,failure,request,true));
        });
    }

    private void restoreIndependentEditor() {
        if (!active || !independentAi || independentEditorId==0) return;
        int id=independentEditorId;openingIndependentNote=true;final int request=++generation;
        session.list((ignored,error)->{
            if(!active||request!=generation)return;
            if(error!=null){finishIndependentNoteOpen(id,null,error,request,false);return;}
            session.openNotebook(id,(loaded,failure)->finishIndependentNoteOpen(id,loaded,failure,request,false));
        });
    }

    private void finishIndependentNoteOpen(int id,NotebookPage loaded,IOException error,int request,boolean reveal) {
        if(!active||request!=generation)return;openingIndependentNote=false;pendingIndependentNoteId=0;
        if(error!=null||loaded==null){
            NotebookWorkspace.Pane pane=workspace.find(id);if(pane!=null)workspace.close(pane);
            independentEditorId=0;viewNotebookId=0;page=null;viewport=null;
            resetIndependentView();
            Toast.makeText(this,"Could not open that notebook",Toast.LENGTH_LONG).show();startIndependentAi();return;
        }
        NotebookWorkspace.Pane pane=workspace.find(id);
        if(pane==null)pane=addWorkspacePane(id,NotebookWorkspace.Position.FLOATING);
        if(reveal)pane.collapsed=false;
        workspace.setFloatingBase(true);independentEditorId=id;viewNotebookId=id;
        if(reveal){resetIndependentView();viewHistory.restore(id,workspaceHistories.get(id));}
        restoreWorkspaceView();openCanvas(loaded);
        if (isBrowserWorkspace()) saveWorkspace();
    }

    private void resetIndependentView() {
        zoom=1;zoomFit=NotebookViewport.Fit.WIDTH;restoreCenter=false;
        pendingReadingView=null;pendingReadingPage=0;reopenPosition=null;
        viewHistory.clear();readingFlowKnown=false;
    }

    private void closeIndependentNote(NotebookWorkspace.Pane pane) {
        retireIndependentNote(pane, true);
    }

    /** The browser keeps a minimized entry, while releasing its last native surface. */
    private void retireIndependentNote(NotebookWorkspace.Pane pane, boolean close) {
        pauseForEdit();if(shownError!=null)return;
        captureViewCenter();persistPosition();rememberEditor();++generation;
        if(close)workspace.close(pane);else workspace.minimize(pane);
        NotebookCompanion window=noteWindows.remove(pane);if(window!=null)window.close();
        independentEditorId=0;viewNotebookId=0;page=null;viewport=null;pages.clear();viewportBuffer.clear();
        resetIndependentView();
        disposeCanvas(true);layoutWorkspace();statusIslands.setNoteVisible(false);updateControls();showFloatingTools();
        if (isBrowserWorkspace()) saveWorkspace();
    }

    private void openCompanion(boolean floating) {
        if (!workspaceInteractive()) return;
        if (independentWithoutEditor() && session.entries().isEmpty()) {
            openingIndependentNote=true;final int request=generation;
            session.list((page,error)->{openingIndependentNote=false;if(!active||request!=generation)return;
                if(error!=null){Toast.makeText(this,"Could not open the bookshelf",Toast.LENGTH_LONG).show();return;}
                showIndependentNotePicker();});return;
        }
        if (independentWithoutEditor()) { showIndependentNotePicker(); return; }
        List<NotebookCatalog.Entry> choices = new ArrayList<>();
        for (NotebookCatalog.Entry entry : session.entries())
            if (entry.status == NotebookCatalog.ACTIVE && workspace.find(entry.id) == null) choices.add(entry);
        boolean paper = this instanceof NotebookAlphaXivReaderActivity;
        if (choices.isEmpty()) {
            if (paper) newPaperNote();
            else Toast.makeText(this, "Create another note in the library first", Toast.LENGTH_LONG).show();
            return;
        }
        pauseForEdit(); final int[] choice = {-1};
        NotebookNotePicker picker = new NotebookNotePicker(this,
            paper ? "Notes for this paper" : floating ? "Open floating note" : "Open another note",
            session.folders(), choices, id -> choice[0] = id);
        AlertDialog dialog = paper ? picker.paperNotes() : picker.dialog();
        viewMenu = dialog;
        dialog.setOnDismissListener(closed -> {
            viewMenu = null; if (!active) return;
            resumeThen(() -> {
                if (choice[0] < 0) return;
                int id = choice[0];
                if (paper && id == 0) newPaperNote();
                else if (paper) openPaperNote(id);
                else if (floating) changeWorkspace(() -> { addWorkspacePane(id, NotebookWorkspace.Position.FLOATING); session.markOpened(id); });
                else chooseCompanionPosition(id);
            });
        });
        showNoteDialog(dialog);
        roundNotePicker(dialog);
    }

    private void openPaperNote(int id) {
        if (!canEdit() || notebookName(id) == null || workspace.find(id) != null) return;
        NotebookWorkspace.Pane note = addWorkspacePane(id, NotebookWorkspace.Position.FLOATING);
        saveWorkspace();
        activatePane(note, null);
    }

    private void newPaperNote() {
        if (!canEdit()) return;
        pauseForEdit();
        int request = generation;
        NotebookNewNote form = new NotebookNewNote(this, "New note for this paper", null);
        viewMenu = form.dialog;
        form.dialog.setOnDismissListener(closed -> {
            if (viewMenu != closed) return;
            viewMenu = null;
            if (active && request == generation) resumeThen(() -> {});
        });
        showStaticDialog(form.dialog);
        form.onCreate((name, size) -> {
            viewMenu = null;
            form.dialog.dismiss();
            if (!active || request != generation) return;
            int id = session.availableNotebookId();
            session.createPaperNote(id, name, size, (page, error) -> {
                if (!active || request != generation) return;
                if (error != null) {
                    if (session.error() != null) showError(error);
                    else {
                        Toast.makeText(this, error.getMessage(), Toast.LENGTH_LONG).show();
                        resumeThen(() -> {});
                    }
                    return;
                }
                resumeThen(() -> openPaperNote(id));
            });
        });
    }

    private void chooseCompanionPosition(int notebook) {
        if (!canEdit() || noteBar!=null) return;
        pauseForEdit();
        if(shownError!=null)return;
        View anchor=floatingTools.button(NotebookFloatingTools.Action.NOTES);
        noteBar=new NotebookPaneBar(workspaceRoot,anchor,NotebookPaneBar.Kind.NOTE,null,false,false,action->{
            noteBar=null;
            if(!active)return;
            resumeThen(()->{
                if(action==null||action.dock==null)return;
                changeWorkspace(()->{
                    NotebookWorkspace.Pane pane=workspace.find(notebook);
                    if(pane==null){addWorkspacePane(notebook,action.dock);session.markOpened(notebook);}
                    else workspace.place(pane,action.dock);
                });
            });
        });
        noteBar.showPositions();
    }

    private void showNoteDialog(AlertDialog dialog) {
        if (isBrowserWorkspace()) NotebookToolPopup.anchor(dialog, workspaceRoot,
            floatingTools.button(NotebookFloatingTools.Action.NOTES), floatingTools.bounds(), floatingTools.isVertical());
        showStaticDialog(dialog);
    }

    private void workspaceMenu(NotebookWorkspace.Pane pane) {
        NotebookCompanion window=noteWindows.get(pane);
        if (!canEdit() || window==null || noteBar!=null) return;
        pauseForEdit();
        if(shownError!=null)return;
        NotebookWorkspace.Position position=workspace.floating(pane)?NotebookWorkspace.Position.FLOATING:
            pane==workspace.base()&&!workspace.floatingBase()?null:pane.position;
        noteBar=new NotebookPaneBar(workspaceRoot,window.optionsAnchor(),NotebookPaneBar.Kind.NOTE,position,false,false,action->{
            noteBar=null;
            if(!active)return;
            resumeThen(()->{
                if(action==null||workspace.find(pane.notebookId)!=pane)return;
                if(action==NotebookPaneBar.Action.MINIMIZE)collapsePane(pane,false);
                else if(action==NotebookPaneBar.Action.CLOSE)collapsePane(pane,true);
                else if(action.dock!=null)changeWorkspace(()->workspace.place(pane,action.dock));
                else changeWorkspace(()->action.resize(workspace,pane));
            });
        });
        noteBar.show();
    }

    private void rememberEditor() {
        NotebookWorkspace.Pane pane = workspace.find(session.notebookId());
        NotebookViewHistory.State position = currentView();
        if (pane == null || viewport == null || position == null || viewNotebookId != session.notebookId()) return;
        int number = viewport.centeredPage(scrollY);
        pane.page = number; pane.hasView = true; pane.zoom = zoom;
        pane.centerX = position.x / viewport.pageWidth(number); pane.centerY = position.y / viewport.pageHeight(number);
    }

    private void activatePane(NotebookWorkspace.Pane targetPane, Runnable afterActivation) {
        if (!canEdit() || changingWorkspace || !workspace.panes().contains(targetPane) || targetPane.collapsed
                || targetPane.notebookId == session.notebookId()) return;
        NotebookCompanion targetWindow = noteWindows.get(targetPane);
        NotebookCompanion.ReadingView incoming = targetWindow == null ? null : targetWindow.readingView();
        stylusShortcut.discard();
        if (toolHint != null) toolHint.hide();
        int previous = session.notebookId(), target = targetPane.notebookId, targetPage = targetPane.page;
        pauseForEdit(); persistPosition(); rememberEditor();
        workspaceHistories.put(previous, viewHistory.save(previous));
        if (!retainEditorFrame()) return;
        changingWorkspace = true; int request = ++generation;
        // Keep every note visible while the serialized writer changes owners. Native input is paused.
        if (noteTray != null) noteTray.hide();
        session.openNotebook(target, (loaded, error) -> {
            changingWorkspace = false;
            if (error != null) {
                if (!active || request != generation) return;
                if (error instanceof NotebookLibrary.NotebookUnavailableException) {
                    relayoutWorkspace();
                    saveWorkspace();
                    Toast.makeText(this, error.getMessage(), Toast.LENGTH_LONG).show();
                } else showError(error);
                return;
            }
            saveWorkspace();
            if (!active || request != generation) return;
            viewNotebookId = target; if (independentAi) independentEditorId = target; viewHistory.clear();
            readingFlowKnown=false;
            viewHistory.restore(target, workspaceHistories.get(target));
            viewport = null; restoreCenter = false; zoom = 1; zoomFit = NotebookViewport.Fit.WIDTH;
            pendingReadingPage = Math.max(1, Math.min(session.pageCount(), targetPage));
            pendingReadingView = incoming;
            reopenPosition = new NotebookScrollStore.State(pendingReadingPage, 0);
            whenReady = afterActivation;
            // Writer ownership changes before reparenting the surface. The activating pen tap is consumed by the reader.
            activePage = pendingReadingPage; updatePageLabel();
            if (active && request == generation) openWorkspaceCanvas(loaded);
        });
    }

    private void appendAiSelection(NotebookFigure figure,List<NotebookPage.Stroke> strokes) {
        if (!canEdit()) return;
        if (!NotebookAiSettings.configured(this)) {
            Toast.makeText(this,"Configure your AI provider in Settings before appending a selection",Toast.LENGTH_LONG).show(); return;
        }
        pauseForEdit(); if (shownError!=null) return;
        clearSelection(); final int request=generation;
        new Thread(()->{
            NotebookAiAttachment image=null; String text="",problem=null;
            try {
                if (figure!=null&&figure.markdown!=null) text=figure.markdown.source;
                else image=figure!=null?NotebookAiSelection.figure(figure):NotebookAiSelection.ink(strokes);
            } catch (IOException|RuntimeException|OutOfMemoryError error) { problem="Could not prepare the AI selection. Select a smaller region and try again."; }
            final NotebookAiAttachment attachment=image; final String source=text,failure=problem;
            main.post(()->{
                if (!active||request!=generation) return;
                resumeThen(()->{
                    if (failure!=null) { Toast.makeText(this,failure,Toast.LENGTH_LONG).show(); return; }
                    if(aiWindows!=null)aiWindows.append(source,attachment);
                });
            });
        },"ai-selection").start();
    }

    private void exportSelection(int format) {
        if (selection == null && snapshotSelection == null) return;
        NotebookPage empty = NotebookPage.empty().withSize(viewport.pageWidth(selectionPage), viewport.pageHeight(selectionPage));
        NotebookPage source = snapshotSelection != null
            ? empty.withFigures(java.util.Collections.singletonList(snapshotSelection)) : empty.withStrokes(selection.strokes);
        pauseForEdit(); floatingTools.hide(); final int request = generation;
        session.prepareSelection(getApplicationContext(), source, (file, error) -> {
            if (!active || request != generation) {
                if (file != null) { new File(file, "page.nbk").delete(); file.delete(); }
                return;
            }
            if (error != null) { Toast.makeText(this, error.getMessage(), Toast.LENGTH_LONG).show(); editing = false; installViewport(); return; }
            startActivity(new Intent(this, NotebookMediaActivity.class).putExtra("source", file.getPath()).putExtra("format", format));
        });
    }

    private void noteActions() {
        if (!canEdit()) return;
        if(statusIslands.actionsShowing()){collapseNoteActions();return;}
        pauseForEdit();
        if (shownError != null) return;
        NotebookPage current = pages.get(activePage);
        statusIslands.showActions(current != null && current.pdfPage == 0, session.figureClipboard() != null);
        editing = false; ink.redrawAfterOverlayChange(); ink.start();
    }

    private void performNoteAction(NotebookStatusIslands.Action action) {
        if (!canEdit() || !statusIslands.actionsShowing()) return;
        pauseForEdit();
        if (shownError != null) return;
        resumeThen(() -> {
            switch (action) {
                case INSERT_FIGURE: insertFigure(); break;
                case INSERT_MARKDOWN: insertMarkdown(); break;
                case READING: readingOptions(); break;
                case INFORMATION: pageInformation(); break;
                case BACKGROUND: choosePaper(); break;
                case PASTE_FIGURE: pasteFigure(); break;
            }
        });
    }

    private boolean collapseNoteActions() {
        if (statusIslands == null || !statusIslands.actionsShowing() || !canEdit()) return false;
        ink.pauseForEdit();
        if (shownError != null) return true;
        statusIslands.collapseActions(); ink.redrawAfterOverlayChange(); ink.start(); return true;
    }

    private void insertFigure() {
        if (!canEdit()) return;
        NotebookPage target = pages.get(activePage);
        if (target == null) return;
        pauseForEdit();
        startActivity(new Intent(this, NotebookMediaActivity.class).putExtra("import", true)
            .putExtra(NotebookAlphaXivReaderActivity.PAPER_SESSION, this instanceof NotebookAlphaXivReaderActivity)
            .putExtra("notebookId", session.notebookId()).putExtra("page", activePage).putExtra("pageId", target.id.toString()));
    }

    private void readingOptions(){
        if(!canEdit()||viewport==null)return;
        pauseForEdit();if(shownError!=null)return;clearSelection();
        NotebookPage current=pages.get(activePage);final int request=generation;
        if(session.readingError(session.notebookId())!=null)Toast.makeText(this,"View settings could not be read. Choosing a setting will save a new copy.",Toast.LENGTH_LONG).show();
        final int book=session.notebookId();
        readingPreviewSettings=session.readingSettings(book);
        readingMenu=new NotebookReadingMenu(this,workspaceRoot,readingPreviewSettings,current!=null&&current.pdfPage>0,new NotebookReadingMenu.Listener(){
            public void changed(NotebookReadingSettings settings){
                if(!active||request!=generation||session.notebookId()!=book)return;
                NotebookReadingSettings previous=currentReadingSettings();
                readingPreviewSettings=settings;updateReadingDisplay(previous,settings);
            }
            public void close(NotebookReadingSettings settings,NotebookReadingSettings cancellation){
                readingMenu=null;if(!active||request!=generation)return;
                if(cancellation!=null&&current!=null&&current.pdfPage>0)editCropArea(current,settings,cancellation);
                else applyReadingSettings(settings);
            }
        });
        readingMenu.show(notebookStatusBounds);
    }

    private NotebookReadingSettings currentReadingSettings() {
        return readingPreviewSettings!=null?readingPreviewSettings:session.readingSettings(session.notebookId());
    }

    private void updateReadingDisplay(NotebookReadingSettings old,NotebookReadingSettings settings){
        boolean layout=old.paged!=settings.paged||old.doublePage!=settings.doublePage||old.horizontal!=settings.horizontal
            ||old.cover!=settings.cover||old.crop!=settings.crop||!old.odd.equals(settings.odd)
            ||!old.even.equals(settings.even)||!old.pages.equals(settings.pages);
        if(layout){
            for(NotebookPdfReading.Request pending:cropRequests.values())pending.cancel();cropRequests.clear();cropFailures.clear();
            zoomFit=settings.paged?NotebookViewport.Fit.PAGE:NotebookViewport.Fit.WIDTH;
            readingFlowKnown=true;refreshReadingViewport();
        }else if(old.contrast!=settings.contrast){
            pdfBackgrounds.setContrast(settings.contrast);scrolling=true;installViewport();
        }
    }

    private void applyReadingSettings(NotebookReadingSettings settings){
        final int request=generation,book=session.notebookId();NotebookReadingSettings old=session.readingSettings(book);
        if(old.equals(settings)){
            NotebookReadingSettings shown=currentReadingSettings();readingPreviewSettings=null;
            updateReadingDisplay(shown,old);resumeAfterReadingPreview();return;
        }
        session.saveReadingSettings(book,settings,error->{
            if(!active||request!=generation||session.notebookId()!=book)return;
            NotebookReadingSettings shown=currentReadingSettings();readingPreviewSettings=null;
            if(error!=null){Toast.makeText(this,error.getMessage(),Toast.LENGTH_LONG).show();updateReadingDisplay(shown,old);resumeAfterReadingPreview();return;}
            updateReadingDisplay(shown,settings);
            for(Map.Entry<NotebookWorkspace.Pane,NotebookCompanion> entry:noteWindows.entrySet())if(entry.getKey().notebookId==book)entry.getValue().refreshReadingSettings();
            resumeAfterReadingPreview();
        });
    }

    private void resumeAfterReadingPreview() {
        editing = false;
        // A pending tile request must complete the normal viewport restoration.
        scrolling = true; installViewport();
    }

    private void editCropArea(NotebookPage current,NotebookReadingSettings settings,NotebookReadingSettings cancellation){
        cropCancellationSettings=cancellation;
        final int request=generation,number=activePage;final File source=session.pdfSource();
        if(source==null){cropCancellationSettings=null;applyReadingSettings(cancellation);return;}
        cropPreviewRequest=NotebookPdfReading.preview(source,current.pdfPage,current.width,current.height,(bitmap,error)->{
            cropPreviewRequest=null;
            if(!active||request!=generation){if(bitmap!=null)bitmap.recycle();return;}
            if(error!=null){Toast.makeText(this,error.getMessage(),Toast.LENGTH_LONG).show();cropCancellationSettings=null;applyReadingSettings(cancellation);return;}
            NotebookCropBox box=settings.manual(number,current.id);
            if(box.equals(NotebookCropBox.FULL)){
                NotebookCropBox detected=NotebookPdfReading.cached(source,current.pdfPage,NotebookCropBox.FULL);
                if(detected!=null)box=detected;
            }
            View anchor=canvas.getWidth()<dp(260)||canvas.getHeight()<dp(300)?workspaceRoot:canvas;
            cropEditor=new NotebookCropEditor(this,anchor,bitmap,box,number,(result,scope)->{
                cropEditor=null;cropCancellationSettings=null;if(!active||request!=generation)return;
                if(result==null){applyReadingSettings(cancellation);}
                else applyReadingSettings(settings.area(scope,current.id,result));
            });
            cropEditor.show();
        });
    }

    private void insertMarkdown() {
        if (!canEdit() || viewport == null) return;
        int number = viewport.centeredPage(scrollY);
        NotebookPage target = pages.get(number);
        if (target == null) return;
        float width = target.width * viewport.crop(number).width() * .8f, height = Math.min(target.height * viewport.crop(number).height() * .4f, width * .6f);
        float cx = (viewport.width / 2f - viewport.pageLeft(number)) / viewport.scale(number);
        float cy = (viewport.height / 2f - viewport.pageTop(number, scrollY)) / viewport.scale(number);
        float x = Math.max(viewport.cropLeft(number), Math.min(target.width*viewport.crop(number).right - width, cx - width / 2));
        float y = Math.max(viewport.cropTop(number), Math.min(target.height*viewport.crop(number).bottom - height, cy - height / 2));
        openMarkdownSource(new NotebookMarkdownDraft(UUID.randomUUID(), session.notebookId(), number, target.id,
            UUID.randomUUID(), true, x, y, width, height, 0, "", ""), null);
    }

    private void editMarkdown(int number, UUID pageId, NotebookFigure before) {
        if (before.markdown == null || !canEdit()) return;
        openMarkdownSource(new NotebookMarkdownDraft(UUID.randomUUID(), session.notebookId(), number, pageId,
            before.id, false, before.x, before.y, before.width, before.height, before.angle,
            before.markdown.source, before.markdown.source), before);
    }

    private void openMarkdownSource(NotebookMarkdownDraft draft, NotebookFigure before) {
        if (!canEdit() || viewport == null || draft.book != session.notebookId()) return;
        pauseForEdit();
        if (shownError != null) return;
        clearSelection(); ink.setSelectionMode(false);
        final int request = generation;
        float scale = viewport.scale(draft.page);
        int[] origin = new int[2]; canvas.getLocationOnScreen(origin);
        RectF bounds = new RectF(origin[0] + viewport.pageLeft(draft.page) + draft.x * scale,
            origin[1] + viewport.pageTop(draft.page, scrollY) + draft.y * scale,
            origin[0] + viewport.pageLeft(draft.page) + (draft.x + draft.width) * scale,
            origin[1] + viewport.pageTop(draft.page, scrollY) + (draft.y + draft.height) * scale);
        markdownEditor = new NotebookMarkdownSourceEditor(this, workspaceRoot, canvas, bounds, draft, before,
            new NotebookMarkdownSourceEditor.Listener() {
                public void save(NotebookMarkdownSourceEditor owner, NotebookMarkdownDraft current,
                        NotebookMarkdown value, boolean selectAfter) {
                    if (!active || request != generation || owner != markdownEditor) return;
                    NotebookPage target = pages.get(current.page);
                    if (target == null || !target.id.equals(current.pageId)) {
                        owner.failed(new IOException("The page changed. Your Markdown source draft is retained.")); return;
                    }
                    final NotebookFigure replacement = (before == null
                        ? NotebookFigure.markdown(current.figureId, current.x + current.width/2,
                            current.y + current.height/2, current.width, current.angle, value)
                        : before.withMarkdown(value)).fitted(target.width, target.height);
                    session.editFigure(current.page, current.page, current.pageId, before, replacement, before == null,
                        (updated, error) -> {
                            if (!active || request != generation || owner != markdownEditor) return;
                            if (error != null) {
                                if (session.error() == null) owner.failed(error);
                                else { pendingMarkdownDraft=owner.draft(); owner.pause(); markdownEditor=null; showError(error); }
                                return;
                            }
                            owner.saved(); markdownEditor=null; pendingMarkdownDraft=null;
                            activePage=current.page; updatePageLabel();
                            if (selectAfter) selectMarkdownWhenReady(current.pageId, replacement.id);
                            savePosition=true; settleRead=true; ++viewportRevision;
                            finishEdit(request,updated,null);
                        });
                }
                public void dismissed(NotebookMarkdownSourceEditor owner, boolean selectAfter) {
                    if (!active || request != generation || owner != markdownEditor) return;
                    markdownEditor=null; pendingMarkdownDraft=null;
                    if (selectAfter && before != null) selectMarkdownWhenReady(draft.pageId,before.id);
                    editing=false; installViewport();
                }
            });
        markdownEditor.show();
    }

    private void selectMarkdownWhenReady(UUID pageId, UUID figureId) {
        whenReady=()->{
            int number=session.pageNumber(pageId); NotebookPage target=pages.get(number);
            if (target==null || !target.id.equals(pageId)) return;
            for(int index=0;index<target.figures.size();index++) if(target.figures.get(index).id.equals(figureId)) {
                pauseForEdit(); if(shownError==null)editFigureOnPage(target,index,number); return;
            }
        };
    }

    private void maybeRecoverMarkdown() {
        if (!canEdit() || markdownRecovering) return;
        if (pendingMarkdownDraft != null && pendingMarkdownDraft.book == session.notebookId()) {
            NotebookMarkdownDraft draft=pendingMarkdownDraft; pendingMarkdownDraft=null; markdownRecoveryChecked=true;
            int number=session.pageNumber(draft.pageId);
            if(number<1)number=viewport.centeredPage(scrollY);
            final int destination=number;
            if(!pages.containsKey(destination)) {
                pendingMarkdownDraft=draft;
                whenReady=this::maybeRecoverMarkdown; pauseForEdit(); jumpToPage(destination); return;
            }
            NotebookPage target=pages.get(destination); NotebookFigure before=null;
            if(target.id.equals(draft.pageId)) for(NotebookFigure figure:target.figures) if(figure.id.equals(draft.figureId)) { before=figure;break; }
            if(before!=null && before.markdown!=null && before.markdown.source.equals(draft.source)) {
                NotebookMarkdownSourceEditor.retire(session.draftRoot(),draft); return;
            }
            boolean conflict=before==null || before.markdown==null || !before.markdown.source.equals(draft.baseSource);
            if(conflict)before=null;
            NotebookMarkdownDraft recovered=new NotebookMarkdownDraft(draft.token,draft.book,destination,target.id,
                before==null?UUID.randomUUID():before.id,before==null,
                before==null?draft.x:before.x,before==null?draft.y:before.y,
                before==null?draft.width:before.width,before==null?draft.height:before.height,
                before==null?draft.angle:before.angle,before==null?"":before.markdown.source,draft.source);
            Toast.makeText(this,"Recovered Markdown source",Toast.LENGTH_SHORT).show(); openMarkdownSource(recovered,before); return;
        }
        if(markdownRecoveryChecked)return;
        markdownRecoveryChecked=true;markdownRecovering=true;
        final int book=session.notebookId(),request=generation;
        NotebookMarkdownSourceEditor.recover(session.draftRoot(),book,(draft,error)->{
            markdownRecovering=false;
            if(!active||request!=generation){markdownRecoveryChecked=false;return;}
            if(error!=null)Toast.makeText(this,error.getMessage(),Toast.LENGTH_LONG).show();
            if(draft!=null){pendingMarkdownDraft=draft;maybeRecoverMarkdown();}
        });
    }

    private void pauseMarkdown() {
        pendingAiNote = null;
        if (aiNoteDialog != null) { aiNoteDialog.close(); aiNoteDialog = null; }
        if(markdownFontDialog!=null){AlertDialog dialog=markdownFontDialog;markdownFontDialog=null;dialog.dismiss();}
        if(markdownResizeRenderer!=null){markdownResizeRenderer.close();markdownResizeRenderer=null;}
        if(markdownEditor!=null){pendingMarkdownDraft=markdownEditor.draft();markdownEditor.pause();markdownEditor=null;}
        markdownRecoveryChecked=false;
    }

    private boolean pdfWordEligible(float x,float y){
        if(!canEdit(true)||viewport==null||session.pdfSource()==null||figureEditor!=null)return false;
        int number=viewport.pageAt(x,y,scrollY);NotebookPage target=pages.get(number);
        return target!=null&&target.pdfPage>0&&x>=viewport.viewLeft(number)&&x<=viewport.viewRight(number)
            &&NotebookFigureHit.find(viewport,pages,scrollY,x,y)==null;
    }
    private void selectPdfWord(float x,float y){
        if(!pdfWordEligible(x,y))return;
        pdfTextTools.begin(x,y);
        int number=viewport.pageAt(x,y,scrollY);NotebookPage target=pages.get(number);
        final int request=generation,revision=writingRevision;final long view=viewportRevision;
        final float nx=(x-viewport.pageLeft(number))/(viewport.scale(number)*target.width);
        final float ny=(y-viewport.pageTop(number,scrollY))/(viewport.scale(number)*target.height);
        pdfTextRequest=NotebookPdfReading.text(session.pdfSource(),target.pdfPage,(text,error)->{
            pdfTextRequest=null;
            if(!canEdit()||request!=generation||revision!=writingRevision||view!=viewportRevision)return;
            if(error!=null){Toast.makeText(this,error.getMessage(),Toast.LENGTH_LONG).show();return;}
            NotebookPdfText.Word word=text.at(nx,ny);
            if(word==null){if(text.words.isEmpty())Toast.makeText(this,"This page has no selectable text layer",Toast.LENGTH_SHORT).show();return;}
            float scale=viewport.scale(number),left=viewport.pageLeft(number),top=viewport.pageTop(number,scrollY);
            pdfTextTools.show(target,text,word,left,top,scale);
        });
    }
    private final Runnable redrawAfterPen = this::redrawPdfSelection;
    private void redrawPdfSelection(){
        if(!active||ink==null||viewport==null)return;
        if(ink.hasPendingInput()||penDown){writingGate.defer(redrawAfterPen);return;}
        writingGate.cancel(redrawAfterPen);
        if(ink.usesViewPaper())restingPaper.show();
        else if(canEdit())ink.refreshPaper();
    }
    private void clearPdfText(){
        if(pdfPress!=null)pdfPress.cancel();
        if(pdfTextRequest!=null){pdfTextRequest.cancel();pdfTextRequest=null;}
        if(pdfTextTools!=null)pdfTextTools.hide();
    }
    private void lookupPdfText(String word){
        if(!active||ink==null||ink.isPenDown())return;
        Intent intent=NotebookEudic.lookup(this,word);
        if(intent==null){Toast.makeText(this,"Install Eudic to open its floating dictionary. You can still copy the selected text.",Toast.LENGTH_LONG).show();return;}
        dictionaryPending=true;
        try{startActivity(intent);overridePendingTransition(0,0);}
        catch(android.content.ActivityNotFoundException|SecurityException error){dictionaryPending=false;Toast.makeText(this,"Eudic could not open its floating dictionary",Toast.LENGTH_LONG).show();}
        main.postDelayed(()->dictionaryPending=false,2000);
    }

    /** Clean finger taps select figures above underlying PDF links; stylus contacts still write. */
    private boolean selectFigureAt(float x, float y) {
        if (!canEdit()) return false;
        NotebookFigureHit.Hit hit = NotebookFigureHit.find(viewport, pages, scrollY, x, y);
        if (hit == null) return false;
        editTappedFigure(hit); return true;
    }
    private void editTappedFigure(NotebookFigureHit.Hit hit) {
        if (!canEdit() || figureEditor != null) return;
        NotebookPage target = pages.get(hit.page);
        if (target == null || !target.id.equals(hit.pageId)) return;
        for (int index = target.figures.size() - 1; index >= 0; index--) if (target.figures.get(index).id.equals(hit.figureId)) {
            pauseForEdit(); if (shownError != null) return;
            activePage = hit.page; updatePageLabel(); editFigureOnPage(target, index, hit.page); return;
        }
    }

    private NotebookFigureEditor figureEditor;
    private void editFigureOnPage(NotebookPage target, int index, int number) {
        if (viewport == null) return;
        clearSelection();
        figureEditor = new NotebookFigureEditor(this, canvas, viewport, pages, scrollY, number,
            target.figures.get(index), new NotebookFigureEditor.Listener() {
                public void preview() {
                    ink.pauseForEdit();
                    if (shownError != null) return;
                    if (scrolling || settleRead || fetching) { editing = false; installViewport(); }
                    else { ink.setPaperRenderer(NotebookActivity.this::drawPaper); ink.start(); }
                }
                public void redraw(){refreshRestingPaper();}
                public boolean paper(Canvas drawing) {
                    if(ink.usesViewPaper())return true; // Persistent paper already draws the complete scene below AHW.
                    if(viewport==null || (!hasVisibleMarkdown() && target.figures.get(index).markdown==null))return false;
                    prepareStrokePaths();drawRestingPaper(drawing);return true;
                }
                public List<Rect> exclusions() {
                    List<Rect> result = new ArrayList<>();
                    for (NotebookCompanion window : noteWindows.values()) result.addAll(window.exclusions());
                    result.add(notebookStatusBounds); result.add(deviceStatusBounds); result.add(toolsBounds);
                    result.add(toolHintBounds); result.add(widthPopupBounds);
                    if(aiWindows!=null)result.addAll(aiWindows.exclusions());
                    result.add(floatingKeyboardBounds);
                    if (noteTray != null) result.add(noteTray.bounds());
                    return result;
                }
                public void fallback(Canvas drawing, NotebookFigure figure) { figureImages.draw(drawing, figure); }
                public void change(int source, UUID pageId, NotebookFigure before, int destination, NotebookFigure after) {
                    if(before.markdown!=null&&(Math.abs(before.width-after.width)>.001f||Math.abs(before.height-after.height)>.001f))
                        resizeMarkdown(source,destination,pageId,before,after);
                    else commitFigure(source, destination, pageId, before, after, false);
                }
                public void action(NotebookFigureEditor.Action action, int source, UUID pageId, NotebookFigure figure) {
                    if (action == NotebookFigureEditor.Action.AI_CHAT) {
                        appendAiSelection(figure,null);
                    } else if (action == NotebookFigureEditor.Action.FONT_SIZE) {
                        chooseMarkdownFontSize(source,pageId,figure);
                    } else if (action == NotebookFigureEditor.Action.EDIT_SOURCE) {
                        editMarkdown(source,pageId,figure);
                    } else if (action == NotebookFigureEditor.Action.MARKDOWN) {
                        if(figure.markdown==null)return;
                        if(figure.markdown.sourceMode) commitFigure(source,source,pageId,figure,
                            figure.withMarkdown(figure.markdown.asSource(false)).fitted(viewport.pageWidth(source),viewport.pageHeight(source)),false);
                        else editMarkdown(source,pageId,figure);
                    } else if (action == NotebookFigureEditor.Action.COPY) {
                        session.copyFigure(figure); figureEditor.clipboard(true);
                        Toast.makeText(NotebookActivity.this, figure.markdown==null?"Figure copied":"Markdown block copied", Toast.LENGTH_SHORT).show();
                    } else if (action == NotebookFigureEditor.Action.PASTE) {
                        pasteFigure();
                    } else {
                        if (action == NotebookFigureEditor.Action.CUT) { session.copyFigure(figure); figureEditor.clipboard(true); }
                        commitFigure(source, source, pageId, figure, null, false);
                    }
                }
                public void done() {
                    ink.pauseForEdit(); dismissFigureEditor(); editing = false; installViewport();
                }
                public void navigate(float dx, float dy, float factor, float x, float y) { navigateFigure(dx, dy, factor, x, y); }
                public void navigationFinished() {
                    if (!figureNavigationPreview) return;
                    figureNavigationPreview = false; pinching = false; main.removeCallbacks(previewFrame);
                    scrolling = true; settleRead = true; requestWindow();
                }
            });
        figureEditor.clipboard(session.figureClipboard() != null); figureEditor.show();
        editing = false; installViewport();
    }

    private void navigateFigure(float dx, float dy, float factor, float x, float y) {
        if (figureEditor == null || viewport == null || shownError != null) return;
        ink.pauseForEdit();
        if (shownError != null) return;
        figureNavigationPreview = true;
        if (factor != 1 && NotebookSettings.pinchZoomEnabled(this)) {
            int number = viewport.pageAt(x,y,scrollY);if(number==0)number=viewport.nearestPage(y, scrollY);
            float logicalX = (x - viewport.pageLeft(number)) / viewport.scale(number);
            float logicalY = (y - viewport.pageTop(number, scrollY)) / viewport.scale(number);
            float minimum = Math.min(.1f, viewport.fittedZoom(NotebookViewport.Fit.PAGE, number));
            float maximum = Math.max(8f, viewport.fittedZoom(NotebookViewport.Fit.HEIGHT, number));
            zoom = Math.max(minimum, Math.min(maximum, zoom * factor)); zoomFit = NotebookViewport.Fit.CUSTOM;
            pinching = true; tiles.clear();
            viewport = viewport.withView(zoom, 0);
            viewport = viewport.withView(zoom, viewport.panForPoint(number, logicalX, x));
            scrollY = viewport.scrollForPoint(number, logicalY, y);
        } else {
            viewport = viewport.withView(zoom, viewport.pan + dx); scrollY = viewport.clampScroll(scrollY + dy);
        }
        ++viewportRevision; settleRead = true; scrolling = true; editing = false; savePosition = true;
        activePage = viewport.centeredPage(scrollY); updatePageLabel();
        figureEditor.update(viewport, pages, scrollY); schedulePreview(); requestWindow();
    }

    private void commitFigure(int source, int destination, UUID pageId, NotebookFigure before,
            NotebookFigure after, boolean copy) {
        final NotebookFigureEditor owner = figureEditor;
        final int request = generation;
        ink.pauseForEdit(); editing = true;
        if (owner != null) owner.saving();
        session.editFigure(source, destination, pageId, before, after, copy, (updated, error) -> {
            if (!active || request != generation) return;
            if (error != null) {
                if (session.error() != null) { showError(error); return; }
                Toast.makeText(this, error.getMessage(), Toast.LENGTH_LONG).show();
                if (owner != null && owner == figureEditor) owner.failed();
            } else {
                if (owner != null && owner == figureEditor) {
                    if (after == null) dismissFigureEditor(); else owner.acknowledged(destination, after);
                }
                activePage = destination; updatePageLabel();
            }
            savePosition = true; settleRead = true; ++viewportRevision;
            finishEdit(request, updated, null);
        });
    }

    private void resizeMarkdown(int source,int destination,UUID pageId,NotebookFigure before,NotebookFigure after) {
        final NotebookFigureEditor owner=figureEditor;final int request=generation;
        ink.pauseForEdit();editing=true;if(owner!=null)owner.saving();
        int width=NotebookFigureGeometry.markdownWidth(before,after),height=NotebookFigureGeometry.markdownHeight(after,width);
        try {
            NotebookMarkdownRenderer.Callback done=(value,error)->{
                markdownResizeRenderer=null;
                if(!active||request!=generation||owner!=figureEditor)return;
                if(error!=null){
                    Toast.makeText(this,error.getMessage(),Toast.LENGTH_LONG).show();
                    if(owner!=null)owner.failed();finishEdit(request,session.current(),null);return;
                }
                NotebookFigure reflowed=NotebookFigureGeometry.reflow(after,value)
                    .fitted(viewport.pageWidth(destination),viewport.pageHeight(destination));
                commitFigure(source,destination,pageId,before,reflowed,false);
            };
            markdownResizeRenderer=owner==null?null:owner.compileMarkdown(width,height,done);
            if(markdownResizeRenderer==null)markdownResizeRenderer=new NotebookMarkdownRenderer(this,workspaceRoot,
                before.markdown.source,before.markdown.sourceMode,width,height,before.markdown.previewFontSize,before.markdown.sourceFontSize,done);
        } catch(RuntimeException error) {
            if(owner!=null)owner.failed();Toast.makeText(this,"Could not start Markdown reflow",Toast.LENGTH_LONG).show();
            finishEdit(request,session.current(),null);
        }
    }

    private void chooseMarkdownFontSize(int page,UUID pageId,NotebookFigure before) {
        if(!canEdit()||before.markdown==null||figureEditor==null||markdownFontDialog!=null)return;
        final NotebookFigureEditor owner=figureEditor;final int request=generation;
        ink.pauseForEdit();if(shownError!=null)return;editing=true;owner.saving();
        final int[] selected={before.markdown.previewFontSize};final boolean[] apply={false};
        String[] sizes=new String[NotebookMarkdown.MAX_FONT_SIZE-NotebookMarkdown.MIN_FONT_SIZE+1];
        for(int i=0;i<sizes.length;i++)sizes[i]=String.valueOf(i+NotebookMarkdown.MIN_FONT_SIZE);
        markdownFontDialog=new AlertDialog.Builder(this).setTitle("Markdown preview text size")
            .setSingleChoiceItems(sizes,selected[0]-NotebookMarkdown.MIN_FONT_SIZE,(dialog,which)->selected[0]=which+NotebookMarkdown.MIN_FONT_SIZE)
            .setNegativeButton("Cancel",null).setPositiveButton("Apply",(dialog,which)->apply[0]=true).create();
        markdownFontDialog.setOnDismissListener(dialog->{
            markdownFontDialog=null;
            if(!active||request!=generation||owner!=figureEditor)return;
            if(!apply[0]||selected[0]==before.markdown.previewFontSize){owner.failed();editing=false;installViewport();return;}
            int width=Math.max(160,Math.min(1600,Math.round(before.markdown.width())));
            int height=NotebookFigureGeometry.markdownHeight(before,width);
            try {
                markdownResizeRenderer=new NotebookMarkdownRenderer(this,workspaceRoot,before.markdown.source,before.markdown.sourceMode,
                    width,height,selected[0],before.markdown.sourceFontSize,(value,error)->{
                        markdownResizeRenderer=null;if(!active||request!=generation||owner!=figureEditor)return;
                        if(error!=null){Toast.makeText(this,error.getMessage(),Toast.LENGTH_LONG).show();owner.failed();finishEdit(request,session.current(),null);return;}
                        NotebookFigure changed=NotebookFigureGeometry.reflow(before,value).fitted(viewport.pageWidth(page),viewport.pageHeight(page));
                        commitFigure(page,page,pageId,before,changed,false);
                    });
            } catch(RuntimeException error){owner.failed();Toast.makeText(this,"Could not render Markdown text size",Toast.LENGTH_LONG).show();finishEdit(request,session.current(),null);}
        });
        showStaticDialog(markdownFontDialog);
    }

    private void dismissFigureEditor() {
        figureNavigationPreview = false; main.removeCallbacks(previewFrame);
        NotebookFigureEditor owner = figureEditor; figureEditor = null;
        if (owner != null) owner.dismiss();
    }

    private boolean placingPaste() { return pasteInk != null || pasteImage != null; }

    private void pasteFigure() { beginPaste(true); }

    private void beginPaste(boolean figure) {
        if (!canEdit()) return;
        if (figure ? session.figureClipboard() == null : session.clipboard() == null) {
            Toast.makeText(this, "Copy ink, a snapshot, a figure or a Markdown block first.", Toast.LENGTH_SHORT).show();
            return;
        }
        pauseForEdit();
        if (shownError != null) return;
        clearPdfText();
        clearSelection();
        if (figure) pasteImage = session.figureClipboard();
        else pasteInk = session.clipboard();
        Toast.makeText(this, "Tap where you want to paste. Back cancels.", Toast.LENGTH_LONG).show();
        editing = false;
        installViewport();
    }

    private void cancelPaste(Runnable next) {
        pauseForEdit();
        clearSelection();
        if (shownError == null) resumeThen(next);
    }

    private void pasteTouch(MotionEvent event) {
        // Native handwriting is paused in selection mode. Reject drags, palms and extra contacts.
        int action = event.getActionMasked();
        float x = event.getX(), y = event.getY();
        if (!canEdit() || event.getPointerCount() != 1 || action == MotionEvent.ACTION_CANCEL) {
            pasteTap.cancel();
        } else if (action == MotionEvent.ACTION_DOWN) {
            pasteTap.begin(x, y, event.getEventTime(), dp(10), generation);
        } else if (action == MotionEvent.ACTION_MOVE) {
            pasteTap.move(x, y);
        } else if (action == MotionEvent.ACTION_UP && pasteTap.finish(x, y, event.getEventTime(), generation, false)) {
            pasteAt(x, y);
        }
    }

    private void pasteAt(float screenX, float screenY) {
        int number = viewport.pageAt(screenX, screenY, scrollY);
        NotebookPage target = pages.get(number);
        if (number == 0 || target == null) {
            Toast.makeText(this, "Tap inside a page.", Toast.LENGTH_SHORT).show();
            return;
        }
        NotebookLasso.Clipboard strokes = pasteInk;
        NotebookFigure image = pasteImage;
        NotebookSelectionMove.Destination point = strokes == null ? null :
            NotebookSelectionMove.place(viewport, number, strokes.bounds, 0, 0, screenX, screenY, scrollY);
        if (point != null && (!point.fits || !strokes.fits(target))) {
            Toast.makeText(this, "The ink is too large for this page. Choose a larger page.", Toast.LENGTH_SHORT).show();
            return;
        }
        pauseForEdit(true);
        clearSelection();
        if (shownError != null) return;
        writingHistory = true;
        if (point != null) {
            int request = generation;
            session.paste(number, strokes, point.centerX, point.centerY,
                (selected, error) -> finishLasso(request, number, selected, error, false));
        } else {
            float x = (screenX - viewport.pageLeft(number)) / viewport.scale(number);
            float y = (screenY - viewport.pageTop(number, scrollY)) / viewport.scale(number);
            NotebookFigure pasted = viewport.fitFigure(number, image.duplicate().placed(
                x - image.width / 2, y - image.height / 2, image.width, image.height));
            commitFigure(number, number, target.id, null, pasted, true);
        }
    }

    private void pageInformation() {
        if (!canEdit()) return;
        pauseForEdit();
        if (shownError != null) return;
        floatingTools.hide();
        final int request = generation;
        NotebookPage current = pages.get(activePage);
        String message = current == null ? "Your page is opening." :
            session.notebookName() + "\nPage " + activePage + " of " + session.pageCount() + " · "
            + (current.pdfPage > 0 ? "PDF page " + current.pdfPage
                : current.template.label + (current.template.lightRed ? " · Light red" : ""))
            + "\n" + current.strokes.size() + " strokes\n"
            + (session.error() != null ? "Some writing has not been saved."
                : session.isSaving() ? "Saving your latest writing…" : "Your completed strokes are saved on this tablet.")
            + "\n\nDrag with one finger to scroll and pan. Pinch with two fingers to zoom around their midpoint. Tap the zoom percentage for Fit width, Fit height, Fit page, zoom presets, and App settings. Tap the notebook name to return to the bookshelf. New notes start at Fit width; 100% means Fit width. Write with the stylus. Tap the page counter in the top-left bar for page management and thumbnails. Use the arrows beside the counter for adjacent pages. The page-plus icon inserts an empty page after the current page. Open the top-left three-dot menu and tap Page background to change this page’s paper."
            + "\n\nTap the selected Eraser icon for Stroke or Region mode. Stroke eraser draws a temporary grey trail and removes whole strokes touched by it on lift. Region eraser draws a dashed loop and erases whole strokes selected by the enclosed region on lift. Region mode also supports loops spanning visible pages. The width slider (4–240) applies to Stroke mode. Current stroke eraser width: " + NotebookWidthRange.ERASER.label(eraserWidth) + ". Each page remembers up to 100 Undo/Redo edits while the app process stays open."
            + "\n\nLasso draws a temporary dashed line. Lift the stylus to close the curve automatically. Drag inside with a finger or stylus to move the selected ink. Copy, Duplicate, Move to page, Cut, Delete, and Export icons appear beside the region. Tap the Paste icon beside Magic Select, then tap the destination. Tap outside a selection to clear it. Copied ink stays inside Scriflow until the app restarts. Drag a selection to another page; hold near the top or bottom edge to scroll. Move… places it on any page. Cross-page moves preserve the ink and undo both pages together."
            + "\n\nNew writing or a successful edit clears Redo. Changing paper keeps your stroke history.";
        message += "\n\nTap the dotted grip to collapse or expand the floating tools, and drag it to move them. The direction icon switches between a row and a column. A circle marks the selected tool. The page counter in the top-left bar opens page management."
            + "\n\nReading view in the top-left action icons controls page layout and scrolling direction. Tap the left two fifths to move back or the right three fifths to move forward by a screenful with adjustable overlap. Page turns start at Fit page. The page arrows jump between pages or spreads, and at whole-page size you can swipe horizontally to turn. PDF pages also offer Auto, Manual and Semi-auto cropping, separate odd/even areas and contrast. Crop and contrast affect display only. Hold a finger on a PDF word to select and open Eudic floating lookup. A PDF text layer and installed Eudic are required."
            + "\n\nThe outline icon opens the table of contents at the current heading, shown in bold, with other branches collapsed. Use the arrows to fold nested headings; hold a heading or tap Edit headings to change it. Tap PDF links with one finger; writing with the stylus keeps annotating. Previous-view and next-view arrows appear at the lower right when available, or beside a floating note's minimize control. They restore your page, position and zoom after a link, outline or page-overview jump, including after screen rotation."
            + "\n\nTap the selected Pen icon to open a small width slider. Slide the point and release to apply. The slider stays open for further adjustments; start writing, tap outside, or press Back to close. Current thickness: " + NotebookPenConfig.label(penWidth) + ". The small line below the pencil previews its width. Settings offers fixed width on the page (default) or fixed width on the screen while writing. Existing strokes keep their captured shape in either mode."
            + "\n\nExport PDF saves all pages in this notebook, including their paper backgrounds and handwriting.";
        if (this instanceof NotebookAlphaXivReaderActivity && session.pdfSource() != null)
            message = "Tap Search above to find relevant PDF pages with alphaXiv. Press Back to return to alphaXiv.\n\n"
                + message.replace("Tap the notebook name to return to the bookshelf. ", "");
        final boolean[] leavingInfo = {false};
        LinearLayout title = NotebookUi.dialogTitle(this, "This page");
        final AlertDialog[] owner = {null};
        if (this instanceof NotebookAlphaXivReaderActivity && session.pdfSource() != null) {
            NotebookUi.titleAction(title, NotebookIconDrawable.Icon.SEARCH, "Search PDF with alphaXiv", () -> {
                leavingInfo[0] = true;
                owner[0].dismiss();
                File pdf = session.pdfSource();
                Runnable resume = () -> {
                    if (active && request == generation) session.load((loaded, error) -> finishEdit(request, loaded, error));
                };
                if (pdf == null) { resume.run(); return; }
                NotebookAlphaXivSearch.show(this, new NotebookAlphaXivClient(NotebookUpdates.get(this).currentVersion()),
                    () -> NotebookAlphaXivStore.readPaper(pdf.getParentFile()), source -> {
                        if (!active || request != generation) return;
                        int target = session.pageForPdf(source);
                        if (target > 0) jumpToPage(target);
                        else {
                            Toast.makeText(this, "That source page isn’t in the saved PDF.", Toast.LENGTH_LONG).show();
                            resume.run();
                        }
                    }, resume);
            });
        }
        NotebookUi.titleAction(title, NotebookIconDrawable.Icon.EXPORT, "Export PDF", () -> {
            leavingInfo[0] = true; owner[0].dismiss();
            session.load((loaded, error) -> {
                if (!active || request != generation) return;
                if (error != null) { showError(error); return; }
                startActivity(new Intent(this, NotebookPdfExportActivity.class)
                    .putExtra(NotebookAlphaXivReaderActivity.PAPER_SESSION, this instanceof NotebookAlphaXivReaderActivity)
                    .putExtra("notebookId", session.notebookId())
                    .putExtra("notebookName", session.notebookName())
                    .putExtra("pageCount", session.pageCount()));
                overridePendingTransition(0, 0);
            });
        });
        NotebookUi.titleAction(title, NotebookIconDrawable.Icon.RETRY, "Reset tools", () -> {
            toolsX = 0.5f; toolsY = 0f; placeToolsBelowStatus = true;
            floatingTools.setVertical(false); floatingTools.setCollapsed(false);
            getPreferences(MODE_PRIVATE).edit().putFloat("toolsX", toolsX).putFloat("toolsY", toolsY)
                .putBoolean("toolsVertical", false).putBoolean("toolsCollapsed", false).apply();
            owner[0].dismiss();
        });
        NotebookUi.titleAction(title, NotebookIconDrawable.Icon.CLOSE, "Close", () -> owner[0].dismiss());
        AlertDialog info = new AlertDialog.Builder(this).setCustomTitle(title).setMessage(message).create();
        owner[0] = info;
        info.setOnDismissListener(dialog -> {
            if (!leavingInfo[0] && active && request == generation)
                session.load((loaded, error) -> finishEdit(request, loaded, error));
        });
        showStaticDialog(info);
        Rect visible = new Rect(); workspaceRoot.getWindowVisibleDisplayFrame(visible);
        if (info.getWindow() != null && visible.width() > 0 && visible.height() > 0)
            info.getWindow().setLayout(Math.min(dp(650), Math.max(1, visible.width()-dp(24))), Math.max(1, visible.height()-dp(120)));
    }

    private void showStaticDialog(AlertDialog dialog) {
        NotebookUi.show(dialog);
    }

    @Override protected void onPause() {
        documentWindows.active(false);
        NotebookReadingSettings pendingReading = readingMenu != null ? readingMenu.selectedSettings() : cropCancellationSettings;
        if (pendingReading != null) {
            int book = session.notebookId();
            session.saveReadingSettings(book, pendingReading, error -> {
                if (error != null && active && session.notebookId() == book)
                    Toast.makeText(this, error.getMessage(), Toast.LENGTH_LONG).show();
            });
        }
        writingGate.suspend();
        if(aiNotebookPicker!=null)aiNotebookPicker.dismiss();
        writingHistory = false;
        // Keep paper visible beneath Eudic's transparent activity, with native input paused.
        if(retainDictionaryEditor()){super.onPause();return;}
        dictionaryPending=false;
        stopFling();
        boolean saveViewport = overview == null || !overview.pagesChanged() && !overview.hasPendingPageChange();
        // Flush completed pen-UP events against the current layout before retiring its callbacks.
        if (ink != null) ink.pauseForEdit();
        captureViewCenter();
        active = false; ++generation; whenReady = null; openingIndependentNote=false;
        pauseAiChat();
        pauseMarkdown();
        if (stylusGesture != null) stylusGesture.stop();
        stylusShortcut.reset(); main.removeCallbacks(applyStylusShortcut);
        if (toolHint != null) toolHint.hide();
        rememberEditor();
        for (NotebookCompanion window : noteWindows.values()) window.hide();
        if (noteTray != null) noteTray.hide();
        saveWorkspace();
        if (figureEditor != null) { figureEditor.dismiss(); figureEditor = null; }
        setWritingContact(false);
        deviceStatus.stop();
        statusIslands.hide();
        statusIslands.history(false, false);
        pendingToolAction = null; toolsContact = false;
        clearSelection(); resetSelectionPreview();
        if (lassoMenu != null) { lassoMenu.dismiss(); lassoMenu = null; }
        if (viewMenu != null) { viewMenu.dismiss(); viewMenu = null; }
        if (noteBar != null) noteBar.dismiss();
        if (paperMenu != null) { paperMenu.dismiss(); paperMenu = null; }
        if (outlineChild != null) { outlineChild.dismiss(); outlineChild = null; }
        if (outlineMenu != null) { outlineMenu.dismiss(); outlineMenu = null; }
        if (externalLinkMenu != null) { externalLinkMenu.dismiss(); externalLinkMenu = null; }
        if (floatingTools != null) floatingTools.hide();
        if (viewNavigation != null) viewNavigation.hide();
        if (overview != null) { overview.dismiss(); overview = null; }
        if (widthPopup != null) { widthPopup.dismiss(); widthPopup = null; }
        main.removeCallbacks(updateSaveState);
        if (!independentAi && !isFinishing() && shownError == null) pdfBackgrounds.rememberVisible();
        disposeCanvas();
        if (!saveViewport) { viewport = null; restoreCenter = false; }
        if (saveViewport) persistPosition();
        super.onPause();
    }
    @Override protected void onStop(){
        super.onStop();
        // A fully covering activity or sleep releases resources; a floating lookup retains them.
        stopDictionaryEditor();
    }
    private void trimRenderCaches() {
        NotebookMarkdownRasterizer.trim();
        NotebookPdfReading.trim();
        strokePaths.clear();
        if (pdfBackgrounds != null) pdfBackgrounds.trimMemory();
        for (NotebookCompanion window : noteWindows.values()) window.trimCaches();
    }
    @Override public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) trimRenderCaches();
    }
    @Override public void onLowMemory() { super.onLowMemory(); trimRenderCaches(); }

    @Override protected void onSaveInstanceState(Bundle state) {
        state.putString("aiFileSession",aiFileSession);state.putString("aiFileProfile",aiFileProfile);state.putParcelable("aiFileUri",aiFileUri);
        state.putBundle("documentWindows",documentWindows.save());
        if (isBrowserWorkspace()) {
            Bundle tools = new Bundle(); tools.putBoolean("collapsed", floatingTools.isCollapsed());
            tools.putFloat("horizontal", toolsX); tools.putFloat("vertical", toolsY); state.putBundle("browserTools", tools);
        }
        captureViewCenter(); rememberEditor(); saveWorkspace();
        state.putLong("browserNotesRevision", browserNotesRevision);
        state.putInt("viewNotebookId", viewNotebookId);
        state.putByteArray("viewHistory", viewHistory.save(viewNotebookId));
        Bundle histories = new Bundle();
        for (Map.Entry<Integer, byte[]> item : workspaceHistories.entrySet())
            if (item.getValue() != null) histories.putByteArray(String.valueOf(item.getKey()), item.getValue());
        state.putBundle("workspaceViewHistories", histories);
        state.putFloat("zoom", zoom);
        state.putString("zoomFit", zoomFit.name());
        state.putBoolean("viewCenter", restoreCenter);
        state.putInt("viewCenterPage", restoreCenterPage);
        state.putFloat("viewCenterX", restoreCenterX); state.putFloat("viewCenterY", restoreCenterY);
        state.putBoolean("eraser", tool == NotebookInk.Tool.ERASER);
        state.putBoolean("magicSelect", tool == NotebookInk.Tool.MAGIC_SELECT);
        state.putBoolean("lasso", tool == NotebookInk.Tool.LASSO);
        state.putBoolean("zenMode", zenMode);
        if(aiWindows!=null)state.putString("aiWindows",aiWindows.snapshot());
        if(independentAi){state.putString("independentNotes",workspace.encode());state.putInt("independentEditorId",independentEditorId);
            state.putInt("pendingIndependentNoteId",pendingIndependentNoteId);}
        if(pendingAiLaunch!=null)state.putString("pendingAiLaunch",pendingAiLaunch);
        state.putBoolean("pendingHideNotes",pendingHideNotes);
        NotebookMarkdownDraft draft=markdownEditor!=null?markdownEditor.draft():pendingMarkdownDraft;
        if(draft!=null)try{state.putByteArray("markdownDraft",draft.snapshot());}catch(IOException ignored){}
        super.onSaveInstanceState(state);
    }
    private void disposeCanvas() { disposeCanvas(false); }
    private void disposeCanvas(boolean preserveAi) {
        stopFling();
        scrollMotion.cancelDrag();
        resetCastProximity();
        if (widthPopup != null) { NotebookWidthPopup old = widthPopup; widthPopup = null; old.dismiss(); }
        if (!preserveAi) pauseAiChat();
        if(restingPaper!=null){restingPaper.close();restingPaper=null;}
        clearPdfText();
        if(readingMenu!=null){readingMenu.retire();readingMenu=null;}
        readingPreviewSettings=null;
        cropCancellationSettings=null;
        if(cropEditor!=null){cropEditor.retire();cropEditor=null;}
        if(cropPreviewRequest!=null){cropPreviewRequest.cancel();cropPreviewRequest=null;}
        for(NotebookPdfReading.Request request:cropRequests.values())request.cancel();cropRequests.clear();cropFailures.clear();
        pauseMarkdown();
        dismissFigureEditor();
        ++inkGeneration; workspaceLayoutPending = changingWorkspace = false;
        main.removeCallbacks(previewFrame);
        clearSelection(); resetSelectionPreview();
        dragging = false; pinching = false; gestureEngaged = false; gestureStartViewport = null;
        selectionViewportGesture = false;
        linkTap.cancel(); pdfBackgrounds.clear(); figureImages.clear(); strokePaths.clear();
        if (zoomBadge != null) zoomBadge.dismiss();
        penDown = false;
        // Browser controls remain in place while a note's native surface is created or retired.
        if (floatingTools != null && !(isBrowserWorkspace() && preserveAi && active)) floatingTools.hide();
        if (viewNavigation != null) viewNavigation.hide();
        if (noteTray != null) noteTray.hide();
        if (ink != null) { ink.release(); ink = null; }
        if (preserveAi) writingGate.contact(false); else writingGate.reset();
        if (deviceStatus != null) deviceStatus.setWriting(false);
        if (canvas != null) canvas.removeAllViews();
    }
    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }
    @Override protected void onDestroy() {
        documentWindows.close();
        if (browserNotes != null) browserNotes.release(browserNotesOwner);
        writingGate.close();
        if(aiWindows!=null)aiWindows.suspend();main.removeCallbacks(refreshAiDock);
        if (stylusGesture != null) stylusGesture.stop();
        if (toolHint != null) toolHint.hide();
        pdfBackgrounds.close(); figureImages.close();
        for (NotebookCompanion window : noteWindows.values()) window.close();
        if (statusIslands != null) statusIslands.hide();
        if (floatingTools != null) floatingTools.dispose();
        if (viewNavigation != null) viewNavigation.hide();
        if (selectionTools != null) selectionTools.hide();
        super.onDestroy();
    }
    @Override public void onBackPressed() {
        if (NotebookFloatingKeyboard.dismiss(this)) return;
        if (placingPaste()) { if (canEdit()) cancelPaste(null); return; }
        if (isIndependentAiWorkspace() && !hasWindowEditor()) {
            if (isTaskRoot()) NotebookDesktopTasks.returnHome(this);
            finish();
            return;
        }
        if(aiWindows!=null&&aiWindows.back())return;
        clearPdfText();
        if(cropEditor!=null||cropPreviewRequest!=null){
            if(cropEditor!=null){cropEditor.retire();cropEditor=null;}
            if(cropPreviewRequest!=null){cropPreviewRequest.cancel();cropPreviewRequest=null;}
            if(cropCancellationSettings!=null){NotebookReadingSettings cancellation=cropCancellationSettings;cropCancellationSettings=null;applyReadingSettings(cancellation);}
            else if(readingPreviewSettings!=null)applyReadingSettings(readingPreviewSettings);
            else {editing=false;installViewport();}
            return;
        }
        if (collapseNoteActions()) return;
        if (figureEditor != null) { figureEditor.cancel(); return; }
        if (widthPopup != null) { widthPopup.cancel(); return; }
        if (selectionDrag.isActive()) {
            scrollY = selectionStartScroll; viewport=viewport.withView(zoom,selectionStartPan);
            resetSelectionPreview(); editing = false; scrolling = true; settleRead = true;
            ++viewportRevision; requestWindow(); return;
        }
        if (selectionOutline != null && canEdit()) {
            pauseForEdit(); clearSelection(); editing = false; installViewport(); return;
        }
        if (!isTaskRoot() && NotebookAlphaXivActivity.class.getName().equals(getIntent().getStringExtra(NotebookDesktopTasks.SHELF_PARENT))) {
            finish(); overridePendingTransition(0, 0);
        } else if (!independentAi) NotebookDesktopTasks.backToShelf(this, NotebookLibraryActivity.class);
        else { super.onBackPressed(); overridePendingTransition(0, 0); }
    }
}
