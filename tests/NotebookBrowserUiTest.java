package org.eink.inkprobe.notebook;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Arrays;

/** Geometry, real presentation callbacks and native-history dispatch without Android stub execution. */
public final class NotebookBrowserUiTest {
    private static int assertions;

    public static void main(String[] args) throws Exception {
        displayContrast();
        fontTransfer();
        externalNotes(); sharedNotes(); startup(); anchors(); generatedDownloads(); moduleRecovery(); presentation(); history(); backNavigation(); visibility(); closeTabs(); selectCurrentTab(); homeTabs(); captureBridgeRetry();
        System.out.println("NotebookBrowserUi: " + assertions + " assertions passed (shared toolbox, state restoration and offline anchor mapping).");
    }

    private static void displayContrast() throws Exception {
        String display = source("NotebookBrowserDisplay");
        String fixture = String.join("\n",
            "package org.eink.inkprobe.notebook; public class BrowserContrastFixture {",
            method(display,"static float factor("), method(display,"static float[] matrix("),
            "static int tone(int step,int n){float[] m=matrix(factor(step));",
            "if(m[0]!=m[6]||m[0]!=m[12]||m[4]!=m[9]||m[4]!=m[14]||m[18]!=1||m[19]!=0)throw new AssertionError();",
            "return Math.max(0,Math.min(255,Math.round(n*m[0]+m[4])));}",
            "public static void run(){if(factor(-1)!=.2f||factor(16)!=1||factor(57)!=3)throw new AssertionError();",
            "for(int n=0;n<256;n++){if(tone(16,n)!=n)throw new AssertionError();",
            "for(int step=1;step<=56;step++)if(tone(step,n)>tone(step-1,n)||tone(step,255)!=255)throw new AssertionError();}",
            "if(tone(36,128)!=65||tone(36,80)!=0||tone(36,200)>=200)throw new AssertionError();",
            "System.out.println(\"Browser contrast passed all slider positions, gray levels and reset.\");}}");
        NotebookWorkspaceActivationTest.runFixture("org.eink.inkprobe.notebook.BrowserContrastFixture",fixture);
    }

    private static void fontTransfer() throws Exception {
        String font = source("NotebookBrowserFont");
        String fixture = String.join("\n",
            "package org.eink.inkprobe.notebook; import java.io.*;import java.nio.file.*;import java.util.*;",
            "public class BrowserFontFixture {",
            "static final int CHUNK=192*1024,MAX_MIB=32;",
            "static class Context {File folder;String selected,chinese;}",
            "static String selection(Context c,boolean zh){return zh?c.chinese:c.selected;}static File directory(Context c){return c.folder;}",
            "static class Base64{static int NO_WRAP=2;static String encodeToString(byte[] b,int flag){return java.util.Base64.getEncoder().encodeToString(b);}}",
            method(font,"static boolean custom("), method(font,"static final class Chunk"), method(font,"static File selectedFile("), method(font,"static Chunk read("),
            "static void rejected(Context c,String id,int offset)throws Exception{try{read(c,id,offset);throw new AssertionError();}catch(IOException expected){}}",
            "public static void run()throws Exception{Context c=new Context();c.folder=Files.createTempDirectory(\"browser-font\").toFile();",
            "String id=c.selected=\"font-\"+UUID.randomUUID();File file=new File(c.folder,id);",
            "try{byte[] bytes=new byte[CHUNK+120];new Random(1).nextBytes(bytes);Files.write(file.toPath(),bytes);",
            "Chunk first=read(c,id,0),last=read(c,id,CHUNK);",
            "if(first.size!=bytes.length||first.data.length()!=262144||!Arrays.equals(bytes,java.util.Base64.getDecoder().decode(first.data+last.data)))throw new AssertionError();",
            "rejected(c,id,-1);rejected(c,id,1);rejected(c,id,2*CHUNK);c.selected=\"site\";rejected(c,id,0);c.chinese=id;read(c,id,0);c.chinese=\"site\";rejected(c,id,0);",
            "if(custom(\"../\"+id)||custom(\"serif\"))throw new AssertionError();",
            "}finally{Files.deleteIfExists(file.toPath());Files.delete(c.folder.toPath());}",
            "System.out.println(\"Browser fonts passed chunk boundaries, private selection and reset.\");}}");
        NotebookWorkspaceActivationTest.runFixture("org.eink.inkprobe.notebook.BrowserFontFixture",fixture);
    }

    private static void externalNotes() {
        for (int[] size : new int[][]{{702,936},{936,702},{1404,1872},{1872,1404}}) {
            NotebookWorkspace model = new NotebookWorkspace(); model.setExternalBase(true); model.setFloatingBase(true);
            NotebookWorkspace.Pane note = model.add(1, NotebookWorkspace.Position.FLOATING);
            check(model.backgroundBox(size[0], size[1]).width == size[0], "floating notes leave the browser full width");
            for (NotebookWorkspace.Position side : NotebookWorkspace.Position.values()) if (side != NotebookWorkspace.Position.FLOATING) {
                model.place(note, side);
                NotebookWorkspace.Box box = model.box(note,size[0],size[1]), page = model.backgroundBox(size[0],size[1]);
                check(!model.floating(note), "the first browser note supports every split position");
                check(box.width*box.height+page.width*page.height==size[0]*size[1], "split note and browser cover the full 4:3 viewport");
                check(Math.max(box.x,page.x)>=Math.min(box.x+box.width,page.x+page.width)
                    || Math.max(box.y,page.y)>=Math.min(box.y+box.height,page.y+page.height), "browser reflows beside docked notes without overlap");
                model.resize(note,.1f,false); check(note.split>.5f,"enlarging a docked first note grows its split"); model.resize(note,0,true);
                note.collapsed=true; check(model.backgroundBox(size[0],size[1]).width==size[0]&&model.backgroundBox(size[0],size[1]).height==size[1],"minimizing restores the browser viewport"); note.collapsed=false;
            }
            NotebookWorkspace.Pane second=model.add(2,NotebookWorkspace.Position.RIGHT);
            check(note.position==NotebookWorkspace.Position.FLOATING&&!model.floating(second),"docking another note floats the previous split");
            NotebookWorkspace restored=new NotebookWorkspace();restored.setExternalBase(true);restored.restore(model.encode());
            check(restored.find(2).position==NotebookWorkspace.Position.RIGHT,"split geometry survives recreation");
        }
    }
    private static void sharedNotes() {
        NotebookWorkspace online=new NotebookWorkspace();online.setExternalBase(true);online.add(8,NotebookWorkspace.Position.RIGHT);
        Object live=new Object(),offline=new Object();NotebookBrowserNotes notes=new NotebookBrowserNotes(null,0,0);
        notes.claim(live);NotebookBrowserNotes.Snapshot first=notes.save(live,online.encode(),8);
        check(first.revision==1&&first.editor==8,"opening an online note publishes its selected editor and layout");
        NotebookBrowserNotes.Snapshot saved=notes.claim(offline);NotebookWorkspace local=new NotebookWorkspace();local.setExternalBase(true);local.restore(saved.layout);
        check(local.find(8).position==NotebookWorkspace.Position.RIGHT&&!local.find(8).collapsed,"saved pages acquire the same split note");
        local.minimize(local.find(8));NotebookBrowserNotes.Snapshot minimized=notes.save(offline,local.encode(),0);
        check(minimized.revision==2&&minimized.editor==0,"offline minimization publishes one shared change");
        check(notes.save(live,online.encode(),8)==minimized,"a covered online screen cannot resurrect an older note layout");
        notes.release(live);check(notes.owns(offline),"destroying an old screen cannot release the active owner");
        NotebookBrowserNotes.Snapshot resumed=notes.claim(live);online.restore(resumed.layout);
        check(online.find(8).collapsed&&resumed.editor==0,"returning online respects offline minimization");
        online.close(online.find(8));NotebookBrowserNotes.Snapshot closed=notes.save(live,online.encode(),0);
        NotebookBrowserNotes restarted=new NotebookBrowserNotes(closed.layout,closed.editor,closed.revision);
        check(restarted.claim(new Object()).layout.equals("2\n")&&restarted.current().editor==0,"a persisted closed workspace stays closed after process restart");
        check(notes.save(live,closed.layout,closed.editor)==closed,"unchanged metadata does not churn the shared revision");
        notes.release(live);check(notes.save(live,first.layout,first.editor)==closed,"a destroyed owner cannot overwrite saved state");
    }

    private static void startup() {
        NotebookBrowserTabs tabs = new NotebookBrowserTabs();
        tabs.current().home=false; tabs.current().url="https://example.org/retained";String old=tabs.current().id;
        tabs.startHome();check(tabs.current().home&&tabs.find(old).url.endsWith("retained")&&!tabs.find(old).home,"fresh entry opens Home and retains the previous website");
        int count=tabs.items.size();tabs.startHome();check(tabs.items.size()==count,"repeated entry reuses an existing Home tab");
        for(NotebookBrowserTabs.Tab t:tabs.items)t.home=false;
        while(tabs.items.size()<NotebookBrowserTabs.MAX){tabs.add().home=false;}
        tabs.startHome();check(tabs.items.size()==NotebookBrowserTabs.MAX&&tabs.find(old)!=null,"Home at the tab limit never deletes a website");
    }

    private static void anchors() {
        String archive = "file:///private/websites/page.mht", source = "https://example.org/article?q=%23value#old";
        equal(archive + "#section%20one", NotebookBrowserAddress.offlineTarget(archive, source, "https://example.org/article?q=%23value#section%20one"), "source anchors map to the selected archive");
        equal(archive + "#", NotebookBrowserAddress.offlineTarget(archive, source, "https://example.org/article?q=%23value#"), "empty fragment can return to the top");
        equal(archive + "#section-two", NotebookBrowserAddress.offlineTarget(archive, source, archive + "#section-two"), "local anchor history keeps its URL");
        for (String target : Arrays.asList("https://other.example/article#one", "https://example.org/other#one",
                "https://example.org/article?q=different#one", "https://example.org/article?q=%23value", "file:///private/other.mht#one",
                "content://private#one", "javascript:alert(1)#one", null))
            check(NotebookBrowserAddress.offlineTarget(archive, source, target) == null, "external pages and other local files cannot become offline destinations");
        check(NotebookBrowserAddress.offlineTarget("https://example.org", source, source) == null, "an archive destination must be local");
    }

    private static void generatedDownloads() {
        String page = "https://www.alphaxiv.org/pdf/1706.03762";
        check(NotebookBrowserAddress.isSameOriginBlob("blob:https://www.alphaxiv.org/paper-id", page),
            "The paper page can use a blob created in its own origin");
        check(NotebookBrowserAddress.isSameOriginBlob("blob:https://www.alphaxiv.org:443/paper-id", page),
            "The default HTTPS port is the same origin");
        for (String target : Arrays.asList("blob:https://www.alphaxiv.org.example/paper-id",
                "blob:https://www.alphaxiv.org:8443/paper-id", "blob:http://www.alphaxiv.org/paper-id",
                "blob:null/paper-id", "blob:file:///paper.pdf", "file:///paper.pdf", "data:application/pdf,bytes"))
            check(!NotebookBrowserAddress.isSameOriginBlob(target, page), "Download blob must come from the page origin: " + target);
        check(!NotebookBrowserAddress.isWebUrl("blob:https://www.alphaxiv.org/paper-id"),
            "The generated object is still outside the address-bar URL policy");
    }

    private static void moduleRecovery() throws Exception {
        String page = source("NotebookGeckoPage");
        String fixture = String.join("\n",
            "package org.eink.inkprobe.notebook;",
            "import java.util.function.BooleanSupplier;",
            "public class ModuleRecoveryFixture {",
            "static class GeckoSession {",
            "  static final int LOAD_FLAGS_BYPASS_CACHE=1, LOAD_FLAGS_REPLACE_HISTORY=2;",
            "  static class Loader {String uri;int flags;Loader uri(String v){uri=v;return this;}Loader flags(int v){flags=v;return this;}}",
            "  Loader requested;int loads,reloads,flags;String loaded;void loadUri(String uri){loaded=uri;}void restoreState(Object state){}",
            "  void load(Loader value){requested=value;loads++;}void reload(){reload(0);}void reload(int value){flags=value;reloads++;}",
            "}",
            "boolean closed,offline,ready=true,showing=true,startupRetryAvailable=true;Boolean active=true;Object capture;",
            "boolean fresh,prepared;Object pendingState;String pendingUrl,pageFont=\"old\",archive=\"file:///saved/page.html\";",
            "ModuleRecoveryFixture display=this;String url=\"file:///cache/reading.html\";int preparations;void updateFont(){preparations++;}",
            "final BooleanSupplier foreground=()->showing; final GeckoSession session=new GeckoSession();",
            method(page, "private boolean recoverFailedStartup("),
            method(page, "private String original("),
            method(page, "private void openPending("),
            method(page, "@Override void reload(").replace("@Override ", ""),
            "static void check(boolean result,String message){if(!result)throw new AssertionError(message);}",
            "public static void run(){",
            "  String url=\"https://www.alphaxiv.org/pdf/1706.03762\";",
            "  ModuleRecoveryFixture f=new ModuleRecoveryFixture();",
            "  f.showing=false;check(!f.recoverFailedStartup(url),\"a covered browser cannot trigger a reload\");",
            "  f.showing=true;f.active=false;check(!f.recoverFailedStartup(url),\"a background tab cannot reload itself\");",
            "  f.active=true;f.offline=true;check(!f.recoverFailedStartup(url),\"no startup recovery in offline copies\");",
            "  f.offline=false;f.capture=new Object();check(!f.recoverFailedStartup(url),\"an offline save keeps its document\");",
            "  f.capture=null;check(!f.recoverFailedStartup(\"file:///saved/page.html\"),\"local files cannot trigger an online retry\");",
            "  check(f.recoverFailedStartup(url)&&f.session.loads==1&&f.session.requested.uri.equals(url)&&f.session.requested.flags==3,\"retry current HTTP(S) address with fresh GET and replace history\");",
            "  check(!f.recoverFailedStartup(url)&&f.session.loads==1,\"a permanent module failure cannot loop\");",
            "  f.reload();check(f.session.reloads==1&&f.session.flags==1,\"Reload fetches online resources afresh\");",
            "  f.offline=true;f.reload();check(f.session.reloads==1&&f.preparations==1&&f.pageFont==null,\"offline reload prepares a fresh local display before navigating\");",
            "  f.pendingUrl=f.archive+\"#section\";f.openPending();check(f.session.loaded==null,\"wait for display file\");",
            "  f.prepared=true;f.openPending();check(f.session.loaded.equals(f.url+\"#section\")&&f.original(f.session.loaded).equals(f.archive+\"#section\"),\"display and history retain the same section\");",
            "  f.closed=true;f.reload();check(f.session.reloads==1&&f.preparations==1,\"retired tab does not reload\");",
            "  System.out.println(\"NotebookModuleRecovery passed fresh recovery, loop prevention, offline preparation, section links and manual reload.\");",
            "}}");
        NotebookWorkspaceActivationTest.runFixture("org.eink.inkprobe.notebook.ModuleRecoveryFixture", fixture);
    }

    private static void presentation() throws Exception {
        String source = source("NotebookActivity");
        String fixture = String.join("\n",
            "package org.eink.inkprobe.notebook; public class BrowserToolsFixture {",
            "static class Ink {int pauses,redraws,starts;void pauseForEdit(){pauses++;}void redrawAfterOverlayChange(){redraws++;}void start(){starts++;}}static class Tools {boolean showing,collapsed;void setCollapsed(boolean b){collapsed=b;}}static class Width {int dismissals;void dismiss(){dismissals++;}}",
            "boolean active=true,editing;Ink ink;Tools floatingTools=new Tools();Width widthPopup;Object shownError;int remembers;boolean canEdit(){return ink!=null&&active&&!editing;}void showFloatingTools(){floatingTools.showing=true;}void rememberToolsCollapsed(){remembers++;}",
            method(source, "protected final void collapseWorkspaceTools("), method(source, "protected final void revealWorkspaceTools("),
            "static int checks;static void check(boolean b,String m){checks++;if(!b)throw new AssertionError(m);}public static void run(){BrowserToolsFixture f=new BrowserToolsFixture();f.collapseWorkspaceTools(true);check(f.floatingTools.collapsed&&f.remembers==1,\"one collapsed toolbox before a note exists\");f.ink=new Ink();f.widthPopup=new Width();f.revealWorkspaceTools();check(f.floatingTools.showing&&!f.floatingTools.collapsed,\"errors reveal the same expanded toolbox\");check(f.ink.pauses==1&&f.ink.redraws==1&&f.ink.starts==1,\"expanded browser and writing actions update native exclusions with ink paused\");f.collapseWorkspaceTools(true);check(f.widthPopup.dismissals==1&&f.floatingTools.collapsed,\"collapse dismisses pen options\");f.editing=true;int starts=f.ink.starts;f.collapseWorkspaceTools(false);check(f.ink.starts==starts,\"tool expansion cannot resume a separate edit in progress\");System.out.println(\"NotebookBrowserTools: \"+checks+\" assertions passed (shared toolbox and native pause/resume).\");}}"
        );
        NotebookWorkspaceActivationTest.runFixture("org.eink.inkprobe.notebook.BrowserToolsFixture", fixture);
    }

    private static void history() throws Exception {
        String source = source("NotebookBrowserActivity");
        String fixture = String.join("\n",
            "package org.eink.inkprobe.notebook;public class BrowserHistoryFixture {",
            "static class Page{int progress=45;}static class Meter extends View{int percent;void setProgress(int value){percent=value;}}final Meter pageProgress=new Meter();Page pageState(Web view){return new Page();}",
            "static class View {static final int VISIBLE=0,GONE=8;int visibility;void setVisibility(int v){visibility=v;}}static class Button {boolean available;void setAvailable(boolean b){available=b;}void setText(String s){}}static class Address {void setEnabled(boolean b){}}static class Bundle {}",
            "static class Item {final String url;Item(String s){url=s;}String getUrl(){return url;}}static class WebBackForwardList {final java.util.List<Item> entries=new java.util.ArrayList<>();int index;WebBackForwardList(int i,String...urls){index=i;for(String s:urls)entries.add(new Item(s));}int getCurrentIndex(){return index;}int getSize(){return entries.size();}Item getItemAtIndex(int i){return entries.get(i);}}",
            "static class Web {WebBackForwardList history=new WebBackForwardList(2,\"file:///private/page.mht\",\"file:///private/page.mht#one\",\"file:///private/page.mht#two\");int moves,stops;boolean canGoBack(){return history.index>0;}boolean canGoForward(){return history.index+1<history.getSize();}WebBackForwardList copyBackForwardList(){return history;}void goBack(){history.index--;moves++;}void goForward(){history.index++;moves++;}String getUrl(){return history.getSize()==0?null:history.getItemAtIndex(history.index).getUrl();}WebBackForwardList restoreState(Bundle b){return history;}void stopLoading(){stops++;}}",
            "Web web=new Web();String archiveUrl=\"file:///private/page.mht\";boolean home,offline=true,saving,loading,failed,clearHistoryOnFinish,pageReady=true;String currentUrl=\"https://example.org/\";final Button go=new Button(),previous=new Button(),next=new Button(),reload=new Button(),save=new Button();final Address address=new Address();final View saveShield=new View(),hint=new View(),insecureConnection=new View();void showCurrentPage(){}",
            "final Object toolboxStatus=new Object();Object shownStatus;void placeWorkspaceStatus(Object slot){shownStatus=slot;}",
            method(source, "private void history("), method(source, "private boolean canHistory("), method(source, "private boolean isArchiveUrl("),
            method(source, "private void updateControls("), method(source, "private boolean restoreOfflineHistory("),
            "static int checks;static void check(boolean b,String m){checks++;if(!b)throw new AssertionError(m);}public static void run(){BrowserHistoryFixture f=new BrowserHistoryFixture();f.updateControls();check(f.previous.available&&!f.next.available,\"offline anchors expose previous navigation\");f.history(false);check(f.web.history.index==1&&f.previous.available&&f.next.available,\"Back traverses an offline section jump\");check(f.pageReady&&!f.loading&&!f.failed,\"same-document navigation cannot get stuck waiting for a load callback\");f.history(false);check(f.web.history.index==0&&!f.previous.available&&f.next.available,\"Back reaches the original saved-page position\");f.history(true);check(f.web.history.index==1&&f.previous.available&&f.next.available,\"Forward replays a section jump\");f.saving=true;int moves=f.web.moves;f.history(true);check(f.web.moves==moves,\"save ownership still gates history changes\");f.saving=false;f.web.history=new WebBackForwardList(1,\"file:///private/other.mht\",f.archiveUrl,\"https://example.org/online\");f.updateControls();check(!f.previous.available&&!f.next.available,\"offline history cannot leave its selected archive\");f.history(false);f.history(true);check(f.web.moves==moves,\"forbidden entries are never dispatched to the browser engine\");check(!f.restoreOfflineHistory(new Bundle())&&f.clearHistoryOnFinish&&f.web.stops==1,\"unsafe restored history falls back to a fresh local load\");f.web.history=new WebBackForwardList(1,f.archiveUrl,f.archiveUrl+\"#one\");check(f.restoreOfflineHistory(new Bundle())&&f.hint.visibility==View.GONE,\"valid local history restores across rotation\");check(!f.restoreOfflineHistory(null),\"missing state uses a normal archive open\");f.web.history=new WebBackForwardList(0);check(!f.restoreOfflineHistory(new Bundle()),\"empty history cannot leave a blank saved-page reader\");f.offline=false;f.web.history=new WebBackForwardList(1,\"https://example.org/\",\"https://example.org/#one\");f.history(false);check(f.web.history.index==0&&f.pageReady&&!f.loading,\"online section history also retains page readiness\");System.out.println(\"NotebookBrowserHistory: \"+checks+\" assertions passed (production offline Back/Forward, anchor readiness, confinement and restoration).\");}}"
        );
        fixture = fixture.replace("System.out.println(\"NotebookBrowserHistory:", "f.loading=true;f.updateControls();check(f.save.available,\"readable pages can save with pending network requests\");check(f.pageProgress.visibility==View.GONE,\"readable pages have no center overlay\");f.pageReady=false;f.updateControls();check(!f.save.available,\"an unreadable page still cannot save\");f.currentUrl=\"http://example.org/\";f.updateControls();check(f.insecureConnection.visibility==View.VISIBLE,\"online HTTP pages show an unencrypted indicator\");f.currentUrl=\"https://example.org/\";f.updateControls();check(f.insecureConnection.visibility==View.GONE,\"HTTPS pages hide the HTTP indicator\");System.out.println(\"NotebookBrowserHistory:");
        fixture = fixture.replace("System.out.println(\"NotebookBrowserHistory:", "check(f.pageProgress.visibility==View.VISIBLE&&f.pageProgress.percent==45,\"the active navigation exposes its progress\");f.home=true;f.updateControls();check(f.pageProgress.visibility==View.GONE,\"the start page has no stale loading indicator\");check(f.shownStatus==null,\"Home shows the corner status\");f.home=false;f.updateControls();check(f.shownStatus==f.toolboxStatus,\"web pages move status into the toolbox\");System.out.println(\"NotebookBrowserHistory:");
        NotebookWorkspaceActivationTest.runFixture("org.eink.inkprobe.notebook.BrowserHistoryFixture", fixture.replace("NotebookBrowserEngine.History", "WebBackForwardList"));
    }

    private static void backNavigation() throws Exception {
        String code=source("NotebookBrowserActivity");
        String fixture=String.join("\n",
            "package org.eink.inkprobe.notebook;class BackBase {int exits;public void onBackPressed(){exits++;}void overridePendingTransition(int a,int b){}}public class BrowserBackFixture extends BackBase {",
            "static class Web {String getUrl(){return \"https://example.org/\";}}boolean collapsed=true;boolean workspaceToolsCollapsed(){return collapsed;}void collapseWorkspaceTools(boolean b){collapsed=b;}Web web=new Web();boolean home,offline,waiting,back;int restored,moves,shelfVisits;boolean waitForSave(){return waiting;}boolean canHistory(boolean forward){return back;}void history(boolean forward){moves++;}void showCurrentPage(){restored++;home=false;}void savedWebsites(){shelfVisits++;}",
            "boolean keyboard;static class NotebookFloatingKeyboard {static boolean dismiss(BrowserBackFixture owner){boolean showing=owner.keyboard;owner.keyboard=false;return showing;}}",
            method(code,"@Override public void onBackPressed("),
            "static void check(boolean b){if(!b)throw new AssertionError(\"Back navigation regression\");}public static void run(){BrowserBackFixture f=new BrowserBackFixture();f.keyboard=true;f.onBackPressed();check(!f.keyboard&&!f.home&&f.exits==0);f.onBackPressed();check(f.exits==1);f.home=true;f.onBackPressed();check(f.restored==1&&f.exits==1);f.home=true;f.web=null;f.onBackPressed();check(f.exits==2);f.home=false;f.back=true;f.collapsed=false;f.onBackPressed();check(f.collapsed&&f.moves==1&&f.exits==2);f.waiting=true;f.onBackPressed();check(f.moves==1&&f.shelfVisits==0);f.waiting=false;f.offline=true;f.onBackPressed();check(f.shelfVisits==1&&f.moves==1);System.out.println(\"NotebookBrowserBack: 7 assertions passed (keyboard, browser Home, previous page and Saved websites).\");}}"
        );
        NotebookWorkspaceActivationTest.runFixture("org.eink.inkprobe.notebook.BrowserBackFixture",fixture);
    }

    private static void visibility() throws Exception {
        String activity=source("NotebookBrowserActivity"),page=source("NotebookGeckoPage");
        String fixture=String.join("\n",
            "package org.eink.inkprobe.notebook;class VisibilityBase{protected void onPause(){}protected void onStop(){}}public class BrowserVisibilityFixture extends VisibilityBase{",
            "static class Session{boolean active=true;int changes;void setActive(boolean b){active=b;changes++;}void flushSessionState(){}}static class Prompts{void close(){}}static class Runtime{Runtime getWebExtensionController(){return this;}void setTabActive(Session s,boolean b){}}static class Page{Boolean active;boolean closed;Session session=new Session();Prompts prompts=new Prompts();Runtime runtime=new Runtime();",
            "static class Media{void cancelPrompt(){}}final Media media=new Media();final Runnable flushState=()->{};void removeCallbacks(Runnable r){}void updateFont(){}",
            method(page,"@Override void onResume(").replace("@Override ",""),method(page,"@Override void onWindowPause(").replace("@Override ",""),method(page,"@Override void onPause(").replace("@Override ",""),"}",
            "static class Dialog{void dismiss(){}}static class NotebookBrowserPreviews{static void remember(Object a,Page b){}}boolean offline,home,pageReady=true,resumed=true;Page web=new Page();Dialog shownDialog;java.util.Map<String,Page> engines=new java.util.HashMap<>();static class Content{void removeCallbacks(Runnable r){}}Content content=new Content();Runnable saveReadingPosition=()->{};void saveReadingPosition(){}void rememberTabs(){}",
            "Runnable previewUpdate;static class Microphone {void resumed(boolean b){}}final Microphone microphone=new Microphone();",
            method(activity,"@Override protected void onPause("),method(activity,"@Override protected void onStop("),
            "static int checks;static void check(boolean b){checks++;if(!b)throw new AssertionError(\"Visible page lifecycle regression\");}public static void run(){BrowserVisibilityFixture f=new BrowserVisibilityFixture();Page background=new Page();background.onPause();f.engines.put(\"current\",f.web);f.engines.put(\"background\",background);f.onPause();check(f.web.session.active);check(!background.session.active);check(!f.resumed);f.onStop();check(!f.web.session.active&&!background.session.active);f.web.onResume();check(f.web.session.active);f.web.onWindowPause();check(f.web.session.active);int changes=f.web.session.changes;f.web.onResume();check(f.web.session.changes==changes);f.web.onPause();changes=f.web.session.changes;f.web.onPause();check(f.web.session.changes==changes);f.web.onResume();f.web.closed=true;f.web.onPause();check(f.web.session.active);BrowserVisibilityFixture offline=new BrowserVisibilityFixture();offline.offline=true;offline.onPause();check(offline.web.session.active);offline.onStop();check(!offline.web.session.active);System.out.println(\"NotebookBrowserVisibility: \"+checks+\" assertions passed (production Gecko visibility, floating overlays, hidden tabs and full background).\");}}"
        ).replace("NotebookBrowserEngine page : engines.values()","Page page : engines.values()");
        NotebookWorkspaceActivationTest.runFixture("org.eink.inkprobe.notebook.BrowserVisibilityFixture",fixture);
    }

    private static void closeTabs() throws Exception {
        String fixture=String.join("\n",
            "package org.eink.inkprobe.notebook;import java.util.*;public class BrowserCloseTabsFixture {",
            "static class Page {int destroys;void destroy(){destroys++;}}static class Content{void removeView(Page p){}}static class Dialog{int dismisses;void dismiss(){dismisses++;}}",
            "final NotebookBrowserTabs tabs=new NotebookBrowserTabs();final Map<String,Page> engines=new HashMap<>();final Map<String,String> popupParents=new HashMap<>();final Map<Page,Object> pageStates=new HashMap<>();final Content content=new Content();final Dialog shownDialog=new Dialog();Page web;int activations,renders,updates;void activateTab(String id){activations++;tabs.select(id);web=engines.get(id);}void renderTabs(){renders++;}void updateTabButton(){updates++;}",
            method(source("NotebookBrowserActivity"),"private void closeTab(").replace("NotebookBrowserEngine page","Page page"),
            "static void check(boolean b,String m){if(!b)throw new AssertionError(m);}public static void run(){BrowserCloseTabsFixture f=new BrowserCloseTabsFixture();String first=f.tabs.current().id;Page live=new Page();f.engines.put(first,live);String second=f.tabs.add().id;Page other=new Page();f.engines.put(second,other);f.tabs.select(first);f.web=live;f.closeTab(second);check(f.web==live&&live.destroys==0&&f.activations==0,\"closing a background tab leaves the live document and visibility alone\");check(other.destroys==1&&f.renders==1&&f.updates==1&&f.shownDialog.dismisses==0,\"the same picker refreshes after closing a tab\");String replacement=f.tabs.add().id;Page next=new Page();f.engines.put(replacement,next);f.tabs.select(first);f.closeTab(first);check(f.web==next&&f.activations==1&&live.destroys==1&&f.shownDialog.dismisses==0,\"closing the selected tab switches to the existing neighbor without dismissing the picker\");f.closeTab(replacement);check(f.tabs.items.size()==1&&f.tabs.current().home&&f.shownDialog.dismisses==0,\"closing the last tab leaves an open picker and a start-page tab\");int renders=f.renders;f.closeTab(\"missing\");check(f.renders==renders,\"a stale close callback cannot change tabs\");System.out.println(\"NotebookBrowserCloseTabs: 5 assertions passed (background document preservation, same picker, selected and last tab).\");}}"
        );
        NotebookWorkspaceActivationTest.runFixture("org.eink.inkprobe.notebook.BrowserCloseTabsFixture",fixture);
    }

    private static void selectCurrentTab() throws Exception {
        String fixture=String.join("\n",
            "package org.eink.inkprobe.notebook;import java.util.*;public class BrowserSelectCurrentFixture {",
            "static class View{static final int GONE=8;}static class Page{int pauses;void onPause(){pauses++;}void setVisibility(int v){}}static class NotebookBrowserPreviews{static void remember(Object c,Page p){}}",
            "final NotebookBrowserTabs tabs=new NotebookBrowserTabs();final Map<String,Page> engines=new HashMap<>();Page web;boolean home,startupHome;String currentUrl;int homes,shown,loads,updates;boolean waitForSave(){return false;}void updateTabButton(){updates++;}void showHome(boolean b){home=true;homes++;}void navigate(String u){loads++;}void showCurrentPage(){shown++;}",
            method(source("NotebookBrowserActivity"),"private void activateTab("),
            "static void check(boolean b,String m){if(!b)throw new AssertionError(m);}public static void run(){BrowserSelectCurrentFixture f=new BrowserSelectCurrentFixture();f.tabs.current().home=false;f.currentUrl=f.tabs.current().url=\"https://example.org/kept\";Page live=new Page();f.web=live;f.engines.put(f.tabs.current().id,live);f.activateTab(f.tabs.current().id);check(live.pauses==0&&f.loads==0&&f.shown==0&&f.updates==1,\"selecting the current web tab cannot hide/reactivate or reload it\");f.home=true;NotebookBrowserTabs.Tab blank=f.tabs.add();f.activateTab(blank.id);check(f.homes==1,\"a newly selected home tab still presents its own start page\");String id=f.tabs.items.get(0).id;f.tabs.close(blank.id);f.web=null;f.activateTab(id);check(f.web==live&&f.shown==1&&f.loads==0,\"closing the active home switches to the already-live neighbor\");System.out.println(\"NotebookBrowserSelectCurrent: 3 assertions passed (active document, new Home and closed Home fallback).\");}}"
        );
        NotebookWorkspaceActivationTest.runFixture("org.eink.inkprobe.notebook.BrowserSelectCurrentFixture",fixture);
    }

    private static void homeTabs() throws Exception {
        String source = source("NotebookBrowserActivity");
        String fixture = String.join("\n",
            "package org.eink.inkprobe.notebook;import java.util.*;public class BrowserHomeTabsFixture {",
            "static class View{static final int GONE=8;}static class Page{int pauses,destroys;void destroy(){destroys++;}void onPause(){pauses++;}void setVisibility(int v){}}static class Content{void removeView(Page p){}}",
            "final NotebookBrowserTabs tabs=new NotebookBrowserTabs();final Map<String,Page> engines=new HashMap<>();final Map<String,String> popupParents=new HashMap<>();final Map<Page,Object> pageStates=new HashMap<>();final Content content=new Content();Page web;boolean home=true,startupHome,waiting;String currentUrl,activated;int updates,refreshes,backgroundCloses;boolean waitForSave(){return waiting;}void activateTab(String id){activated=id;tabs.select(id);}void updateTabButton(){updates++;}void updateControls(){}void refreshHome(){refreshes++;}void closeTab(String id){backgroundCloses++;tabs.close(id);}",
            method(source,"private void openHomeTab("), method(source,"private void closeHomeTab(").replace("NotebookBrowserEngine page", "Page page"),
            "static void check(boolean b,String m){if(!b)throw new AssertionError(m);}public static void run(){BrowserHomeTabsFixture f=new BrowserHomeTabsFixture();NotebookBrowserTabs.Tab first=f.tabs.current();first.url=\"https://example.org/one\";first.home=true;Page live=new Page();f.web=live;f.engines.put(first.id,live);f.openHomeTab(first.id);check(!first.home&&first.id.equals(f.activated),\"Home opens the retained page in its existing tab\");NotebookBrowserTabs.Tab second=f.tabs.add();second.url=\"https://example.org/two\";second.home=false;Page neighbor=new Page();f.engines.put(second.id,neighbor);f.tabs.select(first.id);f.closeHomeTab(first.id);check(f.home&&f.web==neighbor&&live.destroys==1&&neighbor.destroys==0&&neighbor.pauses==1,\"closing the selected card keeps Home visible and does not load or destroy its neighbor\");check(f.refreshes==1&&f.updates==1&&f.currentUrl.equals(second.url),\"closing updates the Home cards and selected metadata\");f.closeHomeTab(second.id);check(f.home&&f.tabs.items.size()==1&&f.tabs.current().home&&neighbor.destroys==1,\"closing the last card leaves a usable start tab\");int refresh=f.refreshes;f.closeHomeTab(\"missing\");f.waiting=true;f.openHomeTab(f.tabs.current().id);check(f.refreshes==refresh&&f.activated.equals(first.id),\"stale and blocked actions do nothing\");System.out.println(\"NotebookBrowserHomeTabs: 5 assertions passed (open retained page, close selected and last tabs without leaving Home, guarded actions).\");}}"
        );
        NotebookWorkspaceActivationTest.runFixture("org.eink.inkprobe.notebook.BrowserHomeTabsFixture", fixture);
    }

    private static void captureBridgeRetry() throws Exception {
        String fixture=String.join("\n",
            "package org.eink.inkprobe.notebook;public class BrowserCaptureRetryFixture{static class Capture{String id;Capture(String s){id=s;}}static class Port{int sent;String id;void postMessage(Object message){sent++;id=message.toString();}}Capture capture=new Capture(\"current\");boolean closed;Port pagePort;int canceled;java.util.ArrayDeque<Runnable> queue=new java.util.ArrayDeque<>();void postDelayed(Runnable r,int ms){queue.add(r);}void cancelCapture(){canceled++;capture=null;}Object json(Object...args){return args[3];}",
            method(source("NotebookGeckoPage"),"private void beginCapture("),
            "static int checks;static void check(boolean b){checks++;if(!b)throw new AssertionError(\"Capture bridge wait regression\");}public static void run(){BrowserCaptureRetryFixture f=new BrowserCaptureRetryFixture();f.beginCapture(f.capture,50);check(f.canceled==0&&!f.queue.isEmpty());for(int i=0;i<5;i++)f.queue.remove().run();f.pagePort=new Port();f.queue.remove().run();check(f.pagePort.sent==1&&f.pagePort.id.equals(\"current\"));BrowserCaptureRetryFixture unavailable=new BrowserCaptureRetryFixture();unavailable.beginCapture(unavailable.capture,50);int steps=0;while(!unavailable.queue.isEmpty()&&steps++<100)unavailable.queue.remove().run();check(unavailable.canceled==1&&unavailable.capture==null&&unavailable.queue.isEmpty());BrowserCaptureRetryFixture replaced=new BrowserCaptureRetryFixture();replaced.beginCapture(replaced.capture,50);replaced.capture=new Capture(\"new\");replaced.pagePort=new Port();replaced.queue.remove().run();check(replaced.pagePort.sent==0&&replaced.canceled==0);replaced.closed=true;replaced.beginCapture(replaced.capture,50);check(replaced.pagePort.sent==0&&replaced.queue.isEmpty());System.out.println(\"NotebookBrowserCaptureRetry: \"+checks+\" assertions passed (production connection grace period, timeout, retired capture and closed page).\");}}"
        );
        NotebookWorkspaceActivationTest.runFixture("org.eink.inkprobe.notebook.BrowserCaptureRetryFixture",fixture);
    }

    private static String source(String name) throws Exception {
        return new String(Files.readAllBytes(Paths.get("app/src/main/java/org/eink/inkprobe/notebook/" + name + ".java")), StandardCharsets.UTF_8);
    }
    private static String method(String source, String signature) { return NotebookWorkspaceActivationTest.method(source, signature); }
    private static void equal(String expected, String value, String detail) { check(expected.equals(value), detail); }
    private static void check(boolean condition, String detail) { assertions++; if (!condition) throw new AssertionError(detail); }
}
