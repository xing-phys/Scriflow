package org.eink.inkprobe.notebook;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;

/** Execute production saving/chat callbacks with input arriving before their queued UI work. */
public final class NotebookWritingPresentationTest {
    private static String method(String file, String signature) throws Exception {
        String source = new String(Files.readAllBytes(Paths.get(
            "app/src/main/java/org/eink/inkprobe/notebook/" + file + ".java")), StandardCharsets.UTF_8);
        return NotebookWorkspaceActivationTest.method(source, signature);
    }
    private static final String CLOCK =
        "static class SystemClock{static long now=1000;static long uptimeMillis(){return now;}}"
        + "static class Main implements NotebookWritingGate.Scheduler{static class Task{Runnable run;long at;Task(Runnable r,long t){run=r;at=t;}}final List<Task> queue=new ArrayList<>();public void postDelayed(Runnable r,long d){queue.add(new Task(r,SystemClock.now+d));}public void removeCallbacks(Runnable r){queue.removeIf(t->t.run==r);}void advance(long d){long end=SystemClock.now+d;for(int i=0;i<10000;i++){Task next=null;for(Task t:queue)if(t.at<=end&&(next==null||t.at<next.at))next=t;if(next==null){SystemClock.now=end;return;}queue.remove(next);SystemClock.now=next.at;next.run.run();}throw new AssertionError(\"busy loop\");}}"
        + "final Main main=new Main();boolean nativePending;final NotebookWritingGate writingGate=new NotebookWritingGate(SystemClock::uptimeMillis,main,()->nativePending);"
        + "static int checks;static void check(boolean b,String s){checks++;if(!b)throw new AssertionError(s);}";

    public static void main(String[] args) throws Exception { saving(); chat(); markdown(); resizePreview(); reader(); hint(); }

    private static void saving() throws Exception {
        String fixture = String.join("\n",
            "package org.eink.inkprobe.notebook;import java.util.*;import java.io.*;public class WritingSaveFixture{", CLOCK,
            "interface Callback{void complete(Object ignored,IOException error);}class Session{int appends;Callback ack;Map<Integer,NotebookPage> window=new LinkedHashMap<>();void appendViewport(Map<Integer,List<NotebookPage.Stroke>> split,Callback cb){appends++;ack=cb;for(Map.Entry<Integer,List<NotebookPage.Stroke>> entry:split.entrySet()){NotebookPage p=window.get(entry.getKey());for(NotebookPage.Stroke s:entry.getValue())p=p.withStroke(s);window.put(entry.getKey(),p);}}Map<Integer,NotebookPage> window(){return window;}}",
            "final Session session=new Session();NotebookViewport viewport=new NotebookViewport(1,200,300,200,300,12);final NotebookViewportBuffer viewportBuffer=new NotebookViewportBuffer();final Map<Integer,NotebookPage> pages=new LinkedHashMap<>();boolean active=true,cleanupInk,dragging;int generation=1,activePage=1,paperFrames,historyRequests;float scrollY;final Runnable paperAfterWriting=()->paperFrames++;List<Integer> wantedPages(){return Collections.singletonList(1);}void updatePreviewPages(){pages.clear();pages.putAll(viewportBuffer.current());}void showError(IOException e){throw new AssertionError(e);}void schedulePreview(){}void updateHistoryControls(){historyRequests++;}void scheduleSaveState(){}",
            "long viewportRevision;int paperUpdates;Runnable showExtraPaper=()->paperUpdates++;",
            method("NotebookActivity", "private void acceptStroke("),
            "public static void run(){WritingSaveFixture f=new WritingSaveFixture();NotebookPage page=NotebookPage.empty().withSize(200,300);f.session.window.put(1,page);f.viewportBuffer.window(f.session.window,f.wantedPages());f.updatePreviewPages();f.writingGate.contact(true);NotebookPage.Stroke stroke=new NotebookPage.Stroke(2,4,0xff000000,Arrays.asList(new NotebookPage.Point(10,10,100,.5f),new NotebookPage.Point(20,30,101,.8f)));f.acceptStroke(stroke,1);check(f.session.appends==1&&f.paperFrames==0,\"a previous stroke reaches the writer immediately while the next stroke owns the display\");check(f.pages.get(1).strokes.size()==1,\"unsaved preview retains the completed stroke immediately\");f.session.window.put(2,NotebookPage.empty().withSize(200,300));f.session.ack.complete(null,null);check(f.viewport.pageCount==2&&f.activePage==1&&f.paperUpdates==0,\"page growth leaves active input and selection untouched\");check(f.pages.get(1).strokes.size()==1&&f.paperFrames==0,\"writer acknowledgement does not repaint during input\");f.writingGate.contact(false);f.main.advance(299);check(f.paperFrames==0,\"saving is independent of the presentation quiet interval\");f.main.advance(1);check(f.paperUpdates==1,\"new paper is presented after writing settles\");check(f.paperFrames==1&&f.pages.get(1).strokes.size()==1,\"one settled publication retains the saved stroke\");System.out.println(\"NotebookWritingSave: \"+checks+\" assertions passed (production append dispatch, immediate preview and independent save acknowledgement).\");}}"
        );
        NotebookWorkspaceActivationTest.runFixture("org.eink.inkprobe.notebook.WritingSaveFixture", fixture);
    }

    private static void chat() throws Exception {
        String fixture = String.join("\n",
            "package org.eink.inkprobe.notebook;import java.util.*;public class WritingChatFixture{", CLOCK,
            "static class Chat{String draft=\"draft\";List<Object> messages=new ArrayList<>();}static class Session{boolean loaded=true,switching;String id=\"session\";Chat chat=new Chat();}",
            "class Surface{Object view=new Object();int calls;List<Object> shown;void close(){}}static class Content{void removeView(Object v){}}class Listener{int changes;void changed(){changes++;}}final Listener listener=new Listener();Session session=new Session();Surface surface=new Surface();final Content content=new Content();final List<Runnable> pendingSelections=new ArrayList<>();void deliverPendingTools(){}boolean drafting(){return true;}void updateHeader(){}String visibleSessionId;boolean closed,hidden,contact,composerLoaded,editorFocused;int rendererGeneration;final Runnable refreshAfterWriting=this::refresh;void setDraft(String s,int cursor){}void presentSession(){surface.calls++;surface.shown=new ArrayList<>(session.chat.messages);}",
            "List<Object> modelChoices=new ArrayList<>();void offerNote(){}",
            method("NotebookAiChat", "private void refresh("), method("NotebookAiChat", "private void releaseRenderer("),
            "public static void run(){WritingChatFixture f=new WritingChatFixture();f.writingGate.contact(true);f.session.chat.messages.add(\"first\");f.refresh();f.session.chat.messages.add(\"latest\");f.refresh();check(f.surface.calls==0&&f.listener.changes==0,\"reply arrival does no serialization or workspace publication while writing\");f.writingGate.contact(false);f.nativePending=true;f.main.advance(1000);check(f.surface.calls==0,\"reply presentation waits for native completion\");f.nativePending=false;f.main.advance(25);check(f.surface.calls==1&&f.surface.shown.size()==2&&f.listener.changes==1,\"only the latest complete conversation is presented\");f.writingGate.contact(true);f.refresh();f.hidden=true;f.releaseRenderer();f.writingGate.contact(false);f.main.advance(300);check(f.listener.changes==1&&f.surface==null&&f.modelChoices==null&&f.writingGate.statistics()[3]==0,\"minimizing cancels retained presentation\");WritingChatFixture explicit=new WritingChatFixture();explicit.writingGate.contact(false);explicit.contact=true;explicit.refresh();check(explicit.surface.calls==1,\"a chat action with its own native barrier stays responsive\");System.out.println(\"NotebookWritingChat: \"+checks+\" assertions passed (presentation coalescing, pending input, explicit contacts and renderer retirement).\");}}"
        );
        NotebookWorkspaceActivationTest.runFixture("org.eink.inkprobe.notebook.WritingChatFixture", fixture);
    }

    private static void markdown() throws Exception {
        String fixture = String.join("\n",
            "package org.eink.inkprobe.notebook;import java.util.*;public class WritingMarkdownFixture{", CLOCK,
            "static class JSONException extends Exception{}static class JSONObject{String data=\"\";JSONObject put(String k,Object v)throws JSONException{data+=k+\"=\"+String.valueOf(v)+\" \";return this;}public String toString(){return data;}}static class WebMessage{String data;WebMessage(String s){data=s;}}static class Port{List<String> sent=new ArrayList<>();boolean ended;void postMessage(WebMessage packet){sent.add(packet.data);}void close(){ended=true;}}static class View{boolean destroyed;void destroy(){destroyed=true;}}static class NotebookAiConversation{}",
            "final Port port=new Port();final View view=new View();Runnable connectionTimeout=()->{};boolean closed,ready,failed;NotebookAiConversation pendingChat;JSONObject pendingState;String lastState;Object activeIds,branchData,fileData,previews;int pathRevision;final Runnable sendAfterWriting=this::publish;int reads;void syncTurns(NotebookAiConversation c){reads++;}void fail(String message){throw new AssertionError(message);}",
            method("NotebookAiSurface", "void present("), method("NotebookAiSurface", "private void publish("), method("NotebookAiSurface", "void close()"),
            "JSONObject state(String value)throws Exception{return new JSONObject().put(\"value\",value);}",
            "public static void run()throws Exception{WritingMarkdownFixture f=new WritingMarkdownFixture();NotebookAiConversation chat=new NotebookAiConversation();f.present(chat,f.state(\"starting\"));check(f.port.sent.isEmpty(),\"no state before the page acknowledges its private port\");f.writingGate.contact(true);f.ready=true;f.publish();f.present(chat,f.state(\"latest\"));check(f.port.sent.isEmpty()&&f.reads==0&&f.writingGate.statistics()[3]==1,\"port readiness and streaming cannot serialize during handwriting\");f.writingGate.contact(false);f.main.advance(299);check(f.port.sent.isEmpty(),\"quiet interval applies to the renderer\");f.main.advance(1);check(f.port.sent.size()==1&&f.port.sent.get(0).contains(\"latest\")&&f.reads==1,\"the newest snapshot is the only one queued to the WebView\");f.present(chat,f.state(\"latest\"));check(f.port.sent.size()==1,\"an identical snapshot does not cause another render\");f.writingGate.contact(true);f.present(chat,f.state(\"closed\"));f.close();f.writingGate.contact(false);f.main.advance(300);check(f.port.ended&&f.view.destroyed&&f.port.sent.size()==1&&f.writingGate.statistics()[3]==0,\"closing cancels queued publication and retires the port\");System.out.println(\"NotebookWritingMarkdown: \"+checks+\" assertions passed (ready handshake, gated message publishing and disposal).\");}}"
        );
        NotebookWorkspaceActivationTest.runFixture("org.eink.inkprobe.notebook.WritingMarkdownFixture", fixture);
    }

    private static void resizePreview() throws Exception {
        String fixture=String.join("\n",
            "package org.eink.inkprobe.notebook;import java.util.*;public class WritingResizePreviewFixture{",CLOCK,
            "static class JSONObject{static String quote(String s){return s;}}static class NotebookSettings{static int markdownTextSize(Object a){return 18;}}final Object activity=new Object();static class Source{String source=\"source\";boolean sourceMode;int previewFontSize=18,sourceFontSize=14;}static class WebView{int calls;void evaluateJavascript(String s,Object cb){calls++;}}final WebView view=new WebView();final Source source=new Source();boolean closed,pageReady=true,started,requested;long deadline;final Runnable poll=()->{},startAfterWriting=this::startPreview;",
            method("NotebookMarkdownPreview","private void startPreview("),
            "public static void run(){WritingResizePreviewFixture f=new WritingResizePreviewFixture();f.writingGate.contact(true);f.startPreview();check(!f.started&&f.view.calls==0,\"idle preview parsing waits while handwriting is active\");f.writingGate.contact(false);f.main.advance(299);check(!f.started,\"preview keeps the normal quiet interval\");f.main.advance(1);check(f.started&&f.view.calls==1,\"preview starts once after writing settles\");WritingResizePreviewFixture explicit=new WritingResizePreviewFixture();explicit.writingGate.contact(true);explicit.requested=true;explicit.startPreview();check(explicit.started&&explicit.view.calls==1,\"an explicit resize can start its preview immediately\");WritingResizePreviewFixture retired=new WritingResizePreviewFixture();retired.closed=true;retired.startPreview();check(!retired.started,\"a closed preview cannot restart\");System.out.println(\"NotebookWritingResizePreview: \"+checks+\" assertions passed (quiet prewarming, explicit resize and retirement).\");}}"
        );
        NotebookWorkspaceActivationTest.runFixture("org.eink.inkprobe.notebook.WritingResizePreviewFixture",fixture);
    }

    private static void reader() throws Exception {
        String fixture = String.join("\n",
            "package org.eink.inkprobe.notebook;import java.util.*;public class WritingReaderFixture{", CLOCK,
            "boolean opened=true;int configurations,reads,prepared,frames;final Runnable refreshAfterWriting=this::refreshDisplay,configureAfterWriting=this::requestConfiguration;void configure(){configurations++;}void requestPages(){reads++;}void preparePdf(){prepared++;}void invalidate(){frames++;}",
            method("NotebookReader", "private void requestConfiguration("), method("NotebookReader", "private void requestDisplayRefresh("),
            method("NotebookReader", "private void refreshDisplay("),
            "public static void run(){WritingReaderFixture f=new WritingReaderFixture();f.writingGate.contact(true);f.requestConfiguration();for(int i=0;i<100;i++)f.requestDisplayRefresh();check(f.frames==0&&f.prepared==0&&f.configurations==0&&f.writingGate.statistics()[3]==2,\"inactive metadata, PDF and image completions share bounded deferred work\");f.writingGate.contact(false);f.main.advance(300);check(f.configurations==1&&f.frames==1&&f.prepared==1&&f.reads==1,\"one complete inactive scene follows writing\");f.writingGate.contact(true);f.requestConfiguration();f.requestDisplayRefresh();f.opened=false;f.writingGate.contact(false);f.main.advance(300);check(f.configurations==1&&f.frames==1,\"a retired inactive note cannot publish late callbacks\");System.out.println(\"NotebookWritingReader: \"+checks+\" assertions passed (production inactive metadata, tile coalescing and retirement).\");}}"
        );
        NotebookWorkspaceActivationTest.runFixture("org.eink.inkprobe.notebook.WritingReaderFixture", fixture);
    }

    private static void hint() throws Exception {
        String fixture = String.join("\n",
            "package org.eink.inkprobe.notebook;import java.util.*;public class WritingHintFixture{", CLOCK,
            "static class Rect{}class Listener{int changed;void boundsChanged(Rect r){changed++;}}class Popup{boolean shown=true;int dismisses;boolean isShowing(){return shown;}void dismiss(){shown=false;dismisses++;listener.boundsChanged(new Rect());}}final Listener listener=new Listener();final Popup popup=new Popup();final Runnable hide=this::expire;",
            method("NotebookToolHint", "private void expire("), method("NotebookToolHint", "void hide()"),
            "public static void run(){WritingHintFixture f=new WritingHintFixture();f.writingGate.contact(true);f.expire();check(f.popup.shown&&f.listener.changed==0,\"tool feedback cannot dismiss itself or change native holes mid-stroke\");f.writingGate.contact(false);f.main.advance(300);check(!f.popup.shown&&f.popup.dismisses==1&&f.listener.changed==1,\"tool feedback expires after a quiet interval\");f.popup.shown=true;f.writingGate.contact(true);f.expire();f.hide();check(!f.popup.shown&&f.writingGate.statistics()[3]==0,\"explicit lifecycle cleanup dismisses immediately and cancels expiration\");f.writingGate.contact(false);f.main.advance(300);check(f.popup.dismisses==2&&f.listener.changed==2,\"cancelled expiration cannot touch a retired popup\");System.out.println(\"NotebookWritingHint: \"+checks+\" assertions passed (production quiet expiration and immediate explicit cleanup).\");}}"
        );
        NotebookWorkspaceActivationTest.runFixture("org.eink.inkprobe.notebook.WritingHintFixture", fixture);
    }
}
