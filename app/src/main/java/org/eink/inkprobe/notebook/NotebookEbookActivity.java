package org.eink.inkprobe.notebook;

import android.app.AlertDialog;
import android.content.*;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.TextView;
import java.io.*;
import java.nio.charset.StandardCharsets;
import org.json.JSONObject;

/** Native shell for offline ebook reading. */
public class NotebookEbookActivity extends NotebookActivity {
    private static final int EXPORT = 2472, FONT = 2473;
    private NotebookEbookStore store;
    private NotebookEbookPage page;
    private String book, title = "Book", pendingExport;
    private NotebookEbookChrome chrome;
    private TextView status;
    private boolean resumed, busy;
    private AlertDialog dialog;
    private File djvuStage;
    private NotebookDjvuExport djvuExport;
    private NotebookPdfImport djvuImport;
    private boolean isDjvu;

    @Override protected boolean isEbookWorkspace() { return true; }
    @Override protected void onWorkspaceOriginChanged() { if (chrome != null) chrome.show(); }
    @Override protected void raiseEbookTools() { if (chrome != null) chrome.raiseTools(); }
    @Override String baseBook() { return book; }
    @Override protected void ebookEditorVisible(boolean visible) {
        if (chrome != null) chrome.active(resumed && !visible);
    }

    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        book = getIntent().getStringExtra("book");
        String stage = getIntent().getStringExtra(NotebookEbookImportActivity.DJVU_STAGE);
        if (stage != null && stage.matches("djvu-stage-[a-f0-9-]{36}")) djvuStage = new File(getCacheDir(), stage);
        store = new NotebookEbookStore(djvuStage == null ? getFilesDir() : djvuStage);
        busy = djvuStage != null;
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN); getWindow().setWindowAnimations(0);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        FrameLayout root=new FrameLayout(this);root.setBackgroundColor(Color.WHITE);
        status=new TextView(this);status.setTextColor(Color.BLACK);status.setTextSize(13);status.setPadding(dp(12),dp(5),dp(12),dp(5));status.setVisibility(View.GONE);
        try {
            // Validate identities before creating any web/native bridge.
            if (book == null || !book.matches("[a-f0-9]{64}")) throw new IOException("Choose a book from Ebooks.");
            page = new NotebookEbookPage(this, store, book, djvuStage != null, this::message);
            root.addView(page,new FrameLayout.LayoutParams(-1,-1));
            NotebookEbookTasks.run(() -> store.book(book), (entry,error) -> { if (!isDestroyed() && error == null) { title=entry.title;if(chrome!=null)chrome.title(title); } });
        } catch (Exception error) { problem(error.getMessage()); }
        chrome=new NotebookEbookChrome(this,root,()->resumed&&!busy,this::action);
        FrameLayout.LayoutParams notice=new FrameLayout.LayoutParams(-2,-2,Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL);notice.setMargins(dp(12),0,dp(12),dp(10));
        status.setBackground(NotebookUi.statusIsland(this).getBackground());root.addView(status,notice);
        attachWorkspaceBackground(root);
        if (djvuStage != null) showStatus("Opening DjVu…");
    }
    @Override protected void onResume() {
        super.onResume(); resumed = true;
        if (page != null) { page.active(true); page.refreshTypography(); }
        if (chrome != null) chrome.active(!hasWindowEditor());
        if (djvuImport != null) finishDjvuImport();
    }
    @Override protected void onPause() { resumed=false;if(chrome!=null)chrome.active(false);if(page!=null)page.active(false);if(dialog!=null){dialog.dismiss();dialog=null;}super.onPause(); }
    @Override public void onConfigurationChanged(android.content.res.Configuration configuration) { super.onConfigurationChanged(configuration); }
    @Override protected void onDestroy() {
        if (djvuImport != null) djvuImport.detach();
        if (chrome != null) chrome.close();
        if (page != null) page.close();
        discardDjvuExport();
        if (djvuStage != null && !isChangingConfigurations()) {
            File path = djvuStage;
            NotebookEbookTasks.IO.execute(() -> NotebookBackup.deleteTree(path));
        }
        super.onDestroy();
    }
    @Override public void onBackPressed() {
        if (NotebookFloatingKeyboard.dismiss(this)) return;
        if (djvuExport != null || djvuStage != null && djvuImport == null) { finish(); return; }
        if (busy) return;
        if (page != null) page.command("back"); else leave();
    }
    private void message(JSONObject message) {
        try {
            switch(message.optString("type")) {
                case "ready":
                    title=message.optString("title",title);chrome.title(title);status.setVisibility(View.GONE);
                    isDjvu = "djvu".equals(message.optString("format"));
                    if (djvuStage != null) { if (isDjvu) startDjvuExport(); else failDjvu("This file is not a DjVu document."); break; }
                    String author=message.optString("author","");NotebookEbookTasks.run(()->{store.metadata(book,message.optString("documentTitle",title),author);return null;},(value,error)->{if(error!=null)problem(error.getMessage());});
                    onReaderMessage(message);break;
                case "error":
                    if (djvuStage != null || djvuExport != null) failDjvu(message.optString("message", "Could not open the DjVu file."));
                    else problem(message.optString("message","Could not read this book."));
                    onReaderMessage(message);break;
                case "convert-djvu": if (isDjvu && !busy) startDjvuExport(); break;
                case "djvu-write": writeDjvu(message); break;
                case "djvu-progress":
                    if (djvuExport != null) showStatus("Converting DjVu · page " + message.optInt("page") + " of " + message.optInt("total"));
                    break;
                case "djvu-finish": publishDjvu(); break;
                case "djvu-error": if (djvuExport != null) failDjvu(message.optString("message", "Could not convert DjVu.")); break;
                case "copy":
                    String selected=message.optString("text","");getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("Book text",selected));break;
                case "lookup":lookup(message.optString("text",""));break;
                case "export":if(!busy)export(message);break;
                case "import-font":if(!busy)pickFont();break;
                case "zen":chrome.zen(message.optBoolean("enabled"));break;
                case "selection":chrome.selection(message.optBoolean("enabled"));break;
                case "panel":chrome.panel(message.optBoolean("open"));break;
                case "reading-state":chrome.progress(message.optInt("percentage"));chrome.bookmark(message.optBoolean("bookmarked"));chrome.history(message.optBoolean("back"),message.optBoolean("forward"));break;
                case "external-link":externalLink(message.optString("url"));break;
                case "exit":
                    if ("home".equals(message.optString("destination"))) returnToDesktop();
                    else leave();
                    break;
                default:onReaderMessage(message);
            }
        } catch(Exception error){problem(error.getMessage());}
    }
    /** Debug-only fixture activities can observe real engine replies without exposing reader state. */
    protected void onReaderMessage(JSONObject message) { }
    protected final void readerCommand(JSONObject command) { if(page!=null)page.send(command); }
    protected final JSONObject readerUi()throws org.json.JSONException{return chrome==null?new JSONObject():chrome.debug();}

    private void startDjvuExport() throws org.json.JSONException {
        if (djvuExport != null || djvuImport != null || isFinishing() || isDestroyed()) return;
        djvuExport = new NotebookDjvuExport(getCacheDir());
        busy = true;
        working(true);
        showStatus("Converting DjVu to a notebook…");
        page.send(new JSONObject().put("type", "djvu-convert").put("maxPages", NotebookIndex.MAX_PAGES));
    }

    private void writeDjvu(JSONObject message) {
        NotebookDjvuExport job = djvuExport;
        if (job == null) return;
        int id = message.optInt("id", -1);
        if (id < 0) { failDjvu("Invalid DjVu write request."); return; }
        String data = message.optString("data");
        NotebookEbookTasks.run(() -> { job.append(data); return null; }, (value, error) -> {
            if (job != djvuExport || isDestroyed() || isFinishing()) return;
            try {
                page.send(new JSONObject().put("type", "djvu-write-result").put("id", id)
                    .put("error", error == null ? JSONObject.NULL : "Could not store the converted pages. " + error.getMessage()));
            } catch (org.json.JSONException impossible) { throw new AssertionError(impossible); }
        });
    }

    private void publishDjvu() {
        NotebookDjvuExport job = djvuExport;
        if (job == null) return;
        NotebookEbookTasks.run(job::finish, (file, error) -> {
            if (job != djvuExport || isDestroyed() || isFinishing()) { if (file != null) file.delete(); return; }
            if (error != null) { failDjvu(error.getMessage()); return; }
            djvuExport = null;
            djvuImport = new NotebookPdfImport(this);
            djvuImport.flow.beginPicker();
            djvuImport.observe(this::finishDjvuImport);
            djvuImport.importGeneratedPdf(file, title);
        });
    }

    private void finishDjvuImport() {
        if (isDestroyed() || isFinishing()) return;
        showStatus(djvuImport.message);
        if (djvuImport.flow.phase() == NotebookPdfImportFlow.Phase.ERROR) {
            String message = djvuImport.message;
            djvuImport.detach(); djvuImport = null;
            failDjvu(message);
        } else if (resumed && djvuImport.flow.phase() == NotebookPdfImportFlow.Phase.READY && djvuImport.flow.beginOpen()) {
            djvuImport.detach();
            launchNote();
            finish();
        }
    }

    private void discardDjvuExport() {
        NotebookDjvuExport job = djvuExport;
        djvuExport = null;
        if (job != null) NotebookEbookTasks.IO.execute(job::discard);
    }

    private void failDjvu(String detail) {
        discardDjvuExport();
        busy = false;
        working(false);
        problem(detail == null ? "Could not convert DjVu." : detail);
    }
    private void lookup(String text) {
        if(text.isEmpty())return;String term=text.substring(0,Math.min(200,text.length()));
        try { startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse("eudic://peek/"+Uri.encode(term)))); }
        catch(ActivityNotFoundException missing){problem("Install Eudic and enable its floating dictionary to look up selected text.");}
    }
    private void externalLink(String url) {
        Uri uri=Uri.parse(url);if(!"https".equals(uri.getScheme())){problem("Only HTTPS links can open in Browser.");return;}
        dialog=new AlertDialog.Builder(this).setTitle("Open link in Browser?").setMessage(url).setNegativeButton("Cancel",null)
            .setPositiveButton("Open",(d,n)->startActivity(new Intent(this,NotebookBrowserActivity.class).putExtra(NotebookBrowserActivity.INITIAL_URL,url))).create();NotebookUi.show(dialog);
    }
    private void launchNote() { if(!resumed||isDestroyed())return;status.setVisibility(View.GONE);startActivity(new Intent(this,NotebookActivity.class));overridePendingTransition(0,0); }
    private void pickFont() {
        try{startActivityForResult(NotebookFilePicker.open(this, "font"),FONT);}
        catch(ActivityNotFoundException error){problem("Could not open Files.");}
    }
    private void export(JSONObject message) {
        String contents=message.optString("text");if(contents.getBytes(StandardCharsets.UTF_8).length>NotebookEbookStore.MAX_STATE_BYTES){problem("This notes export exceeds 2 MiB.");return;}
        pendingExport=contents;
        Intent intent=NotebookFilePicker.save(this, title.replaceAll("[/\\\\\\p{Cntrl}]","_")+"-"+new File(message.optString("name","notes.json")).getName());
        try{startActivityForResult(intent,EXPORT);}catch(ActivityNotFoundException error){pendingExport=null;problem("Could not open Files.");}
    }
    @Override protected void onActivityResult(int request,int result,Intent data) {
        super.onActivityResult(request,result,data);if(result!=RESULT_OK||data==null||data.getData()==null){if(request==EXPORT)pendingExport=null;return;}
        Uri uri=data.getData();
        if(request==EXPORT){
            String contents=pendingExport;pendingExport=null;if(contents==null){problem("Export was interrupted. Choose Export reading notes again.");return;}
            NotebookEbookTasks.run(()->{try(OutputStream output=getContentResolver().openOutputStream(uri,"wt")){if(output==null)throw new IOException("Could not open the destination.");output.write(contents.getBytes(StandardCharsets.UTF_8));}return null;},(value,error)->{if(error!=null)problem(error.getMessage());else showStatus("Reading notes exported.");});
        }else if(request==FONT){
            NotebookEbookTasks.run(()->{try(InputStream input=getContentResolver().openInputStream(uri)){store.font(book,input);}return store.font(book).length();},(size,error)->{
                if(error!=null)problem(error.getMessage());else try{page.send(new JSONObject().put("type","font-imported").put("size",size));}catch(Exception failure){problem(failure.getMessage());}
            });
        }
    }
    private void action(String action){
        if(busy)return;
        try{if(page!=null)page.send(new JSONObject().put("type","command").put("action",action));else if(action.equals("home"))returnToDesktop();else if(action.equals("close"))leave();}
        catch(Exception error){problem(error.getMessage());}
    }
    private void returnToDesktop() {
        if (!busy && resumed) NotebookDesktopTasks.returnHome(this);
    }
    private void leave() {
        if (busy) return;
        NotebookDesktopTasks.backToShelf(this, NotebookEbookLibraryActivity.class);
    }
    private void showStatus(String message) { if(isDestroyed())return;status.setText(message);status.setVisibility(View.VISIBLE); }
    private void working(boolean value){try{if(page!=null)page.send(new JSONObject().put("type","busy").put("enabled",value));}catch(Exception impossible){throw new AssertionError(impossible);}}
    private void problem(String message) { if(isDestroyed())return;showStatus(message==null?"Could not complete the reading action.":message); }
    private int dp(int size) { return Math.round(size*getResources().getDisplayMetrics().density); }
}
