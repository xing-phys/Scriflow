package org.eink.inkprobe.notebook;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.*;
import android.graphics.Color;
import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;
import android.view.*;
import android.widget.*;
import java.util.*;
import org.json.*;

/** A focusable floating chat above native ink, with explicit input exclusions and contact barriers. */
final class NotebookAiChat {
    interface Listener {
        boolean contactStart();void contactEnd();void boundsChanged(Rect bounds);void closed();
        boolean activated();boolean mayRaise();void minimized();void options();void changed();
        void attachNotebook(NotebookAiChat chat,boolean current);
        void open(NotebookAiConfig config,String sessionId,boolean rebind);
        default void raised() { }
    }
    private final Activity activity;
    private final FrameLayout anchor;
    private final NotebookAiWorkspace workspace;
    private final NotebookAiWorkspace.Window window;
    private final NotebookWindowControls controls;
    private final Listener listener;
    private final NotebookWritingGate writingGate;
    private final Runnable refreshAfterWriting = this::refresh;
    private final PopupWindow popup;
    private int popupLayer = -1;
    private final NotebookWindowFrame frame;
    private final FrameLayout content;
    private final LinearLayout paneContent, header;
    private final NotebookButton title, branches;
    private final View resizeBottom,resizeRight;
    private final NotebookAiToolActions tools;
    private final Handler main=new Handler(Looper.getMainLooper());
    private NotebookAiSurface surface;
    private NotebookAiSession session;
    private String draftText="", publishedDraft="";
    private int draftRevision, draftCursor, selectionStart, selectionEnd, headerInset;
    private boolean editorFocused,hasCurrentNote;
    private final Rect bounds=new Rect();
    private final java.util.List<Runnable> pendingSelections=new java.util.ArrayList<>();
    private boolean closed,hidden,contact,composerLoaded,optionsOpen,raisePending;
    private String displayProblem="";
    private AlertDialog modelDialog;
    private String visibleSessionId;
    private int openingGeneration,rendererGeneration,modelRevision;
    private List<NotebookAiConfig> modelChoices;
    private final Runnable saveDraft=this::saveDraft;
    private final Runnable finishWebContact=this::finishContact;
    private boolean webContact;
    private final View.OnLayoutChangeListener layout=(v,l,t,r,b,ol,ot,or,ob)->position();

    NotebookAiChat(Activity activity,FrameLayout anchor,NotebookAiWorkspace workspace,NotebookAiWorkspace.Window window,Listener listener) {
        this.activity=activity;this.anchor=anchor;this.workspace=workspace;this.window=window;this.listener=listener;
        writingGate=NotebookWritingGate.from(activity);
        content=new FrameLayout(activity);
        frame=new NotebookWindowFrame(activity){
            @Override public boolean dispatchTouchEvent(MotionEvent event){
                if(event.getActionMasked()==MotionEvent.ACTION_DOWN){
                    if(!contact&&!listener.contactStart())return true;
                    main.removeCallbacks(finishWebContact);
                    contact=true;
                    webContact=surface!=null&&!hits(header,event)&&!hits(resizeBottom,event)&&!hits(resizeRight,event);
                    raisePending|=listener.activated();
                }
                try{return super.dispatchTouchEvent(event);}finally{
                    if(event.getActionMasked()==MotionEvent.ACTION_UP&&webContact){
                        // WebView click callbacks return asynchronously over the message port.
                        main.postDelayed(finishWebContact,180);
                    }else if(event.getActionMasked()==MotionEvent.ACTION_UP||event.getActionMasked()==MotionEvent.ACTION_CANCEL)finishContact();
                }
            }
        };
        content.setBackgroundColor(Color.WHITE);
        paneContent=new LinearLayout(activity);
        paneContent.setOrientation(LinearLayout.VERTICAL);
        paneContent.setBackgroundColor(Color.WHITE);
        header=new LinearLayout(activity);
        header.setGravity(Gravity.CENTER_VERTICAL);
        title=headerButton("New chat ▾",this::openOptions);
        title.setContentDescription("Chat options · New chat. Drag to move when floating.");
        title.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        title.setTypeface(null,android.graphics.Typeface.BOLD);
        title.setPadding(dp(13),0,dp(6),0);
        header.addView(title,new LinearLayout.LayoutParams(0,dp(38),1));
        branches=headerButton("Branches ▾",this::chooseBranch);
        NotebookUi.buttonFrame(branches);
        bindHeaderTap(branches);
        branches.setPadding(dp(9),0,dp(12),0);
        branches.setVisibility(View.GONE);
        header.addView(branches,new LinearLayout.LayoutParams(-2,dp(38)));
        paneContent.addView(header,new LinearLayout.LayoutParams(-1,dp(38)));
        View divider=new View(activity);divider.setBackgroundColor(Color.BLACK);
        paneContent.addView(divider,new LinearLayout.LayoutParams(-1,dp(1)));
        paneContent.addView(content,new LinearLayout.LayoutParams(-1,0,1));
        frame.addView(paneContent,new FrameLayout.LayoutParams(-1,-1));
        controls=new NotebookWindowControls(activity,anchor,frame,workspace.geometry,window.pane,new NotebookWindowControls.Listener(){
            public void menu(){openOptions();}
            public boolean beginMove(boolean resize){hideKeyboard();return contact;}
            public void endMove(){position();listener.changed();}
            public void save(){listener.changed();}public void position(){NotebookAiChat.this.position();}
            public boolean ready(){return !hidden&&!closed;}
        },"chat",true);
        controls.moveBy(title);
        controls.attachResizeEdges();
        resizeBottom=controls.resizeBottom;resizeRight=controls.resizeRight;
        tools=new NotebookAiToolActions((NotebookActivity)activity,new NotebookAiToolActions.Host(){
            public boolean chatGpt(){return configuration().provider==NotebookAiConfig.Provider.CHATGPT;}
            public void attach(NotebookAiAttachment file){session.attach(file);}
            public String sessionId(){return NotebookAiChat.this.sessionId();}
            public void transcript(String text,String origin){
                int start=Math.min(selectionStart,selectionEnd),end=Math.max(selectionStart,selectionEnd);
                String next=draftText.substring(0,start)+text+draftText.substring(end);
                NotebookAiConversation value=session.chat.toolDraft(next,origin,session.chat.draftEvidence);
                setDraft(next,start+text.length());
                session.updateChat(value);
            }
            public void evidence(String text){
                String previous=session.chat.draftEvidence;
                session.updateChat(session.chat.toolDraft(draftText,session.chat.draftOrigin,
                    previous.isEmpty()?text:previous+"\n\n"+text));
            }
            public void showDialog(AlertDialog dialog){showChatDialog(dialog);}
            public void spoken(int index,String source){session.updateChat(session.chat.markReadAloud(index,source));}
            public void changed(){refresh();}
        });
        frame.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->controls.presented());
        popup=new PopupWindow(frame,1,1,true); popup.setOutsideTouchable(false); popup.setTouchModal(false);
        NotebookWindowFrame.configure(popup);popup.setAnimationStyle(0); popup.setElevation(0);
        popup.setEnterTransition(null); popup.setExitTransition(null);
        popup.setInputMethodMode(PopupWindow.INPUT_METHOD_NEEDED); popup.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        popup.setOnDismissListener(()->{if(!hidden&&!closed)close();});
        frame.getViewTreeObserver().addOnPreDrawListener(()->{
            if (!closed&&popup.isShowing()) {
                int[] origin=new int[2]; frame.getLocationOnScreen(origin);
                publish(new Rect(origin[0],origin[1],origin[0]+frame.getWidth(),origin[1]+frame.getHeight()));
            }
            return true;
        });
        refresh();
    }
    void show() {
        if(closed)return;hidden=false;ensureRenderer();anchor.removeOnLayoutChangeListener(layout);anchor.addOnLayoutChangeListener(layout);position();
        if(!NotebookPopupHost.show(popup,anchor,Gravity.TOP|Gravity.LEFT,bounds.left,bounds.top)){close();return;}
        listener.raised();
        if(session==null){
            NotebookAiConfig config=new NotebookAiConfig(NotebookAiConfig.Provider.valueOf(window.provider),window.providerId,window.url,window.model,"",null);
            openSession(config,window.sessionId,window.rebind);
        }else refresh();
    }
    String sessionId(){return session==null?window.sessionId:session.id;}
    String name(){return session==null||!session.loaded?window.title:NotebookAiHistory.title(session.chat);}
    NotebookAiConfig configuration(){return session==null?new NotebookAiConfig(NotebookAiConfig.Provider.valueOf(window.provider),window.providerId,window.url,window.model,"",null):session.config;}
    void raise(){raise(false);}
    private void raise(boolean focusComposer){
        if(closed)return;if(hidden){show();return;}
        hidden=true;popup.dismiss();hidden=false;position();
        if(!NotebookPopupHost.show(popup,anchor,Gravity.TOP|Gravity.LEFT,bounds.left,bounds.top)){close();return;}
        listener.raised();
        if(focusComposer&&surface!=null){
            surface.view.requestFocus();
            surface.editorFocus(true);
        }
    }
    private void ensureRenderer(){
        if(surface!=null)return;
        content.removeAllViews();
        setDraft(draftText,selectionEnd);
        final int request=++rendererGeneration;
        surface=new NotebookAiSurface(activity,this::handleCommand,image->{
            if (!closed && !hidden && drafting()) session.attach(image);
            else Toast.makeText(activity,"Wait until the message field is ready.",Toast.LENGTH_SHORT).show();
        },problem->{
            if(closed||request!=rendererGeneration)return;
            releaseRenderer();
            TextView message=new TextView(activity);
            message.setText(problem);message.setTextColor(Color.BLACK);
            message.setGravity(Gravity.CENTER);message.setPadding(dp(28),dp(12),dp(28),dp(34));
            content.addView(message,new FrameLayout.LayoutParams(-1,-1));
        });
        content.addView(surface.view,new FrameLayout.LayoutParams(-1,-1));
    }
    private void releaseRenderer(){
        modelChoices=null;
        if(writingGate!=null)writingGate.cancel(refreshAfterWriting);
        ++rendererGeneration;
        if(surface!=null){content.removeView(surface.view);surface.close();surface=null;}
        editorFocused=false;
    }
    private void openSession(NotebookAiConfig publicConfig,String id,boolean rebind) {
        final int request=++openingGeneration;
        modelChoices=null;
        modelRevision++;
        main.removeCallbacks(saveDraft);saveDraft();
        if(session!=null)session.close();session=null;composerLoaded=false;visibleSessionId=null;
        setDraft("",0);displayProblem="";refresh();
        // Saved sessions remain readable even if their credential was removed or cannot be unlocked.
        new Thread(()->{
            String credential="",problem="";
            NotebookAiConfig destination=publicConfig;boolean allowRebind=rebind,canSend=true;
            if(id!=null) {
                try {
                    NotebookAiHistory.Entry entry=NotebookAiHistory.entry(activity.getFilesDir(),id);
                    if(entry!=null){entry=entry.resolved(NotebookAiSettings.publicConfigs(activity));
                        if(entry.config!=null)destination=entry.config;else allowRebind=true;}
                } catch(java.io.IOException error){problem="Cannot restore this saved chat. Use History to reopen or delete it.";}
            }
            NotebookAiSettings.Profile profile=NotebookAiSettings.profile(activity,destination.providerId);
            NotebookAiConfig configured=profile==null||profile.provider!=destination.provider?null
                :new NotebookAiConfig(destination.provider,profile.id,NotebookAiSettings.baseUrl(activity,profile),destination.model,"",null);
            if(!destination.sameEndpoint(configured)) {
                canSend=false;problem="Saved endpoint: "+destination.baseUrl+". Restore this provider and endpoint in Settings to send. History is readable.";
            } else if(destination.provider==NotebookAiConfig.Provider.CHATGPT){
                if(!new ChatGptAccount(activity,profile.id).enabled()){canSend=false;problem=ChatGptAccount.SIGN_IN;}
            } else try {credential=NotebookAiSettings.apiKey(activity,profile);}
            catch(java.security.GeneralSecurityException|java.io.IOException error){canSend=false;problem="Cannot unlock this provider's key. You can read history; enter the key again in Settings to send.";}
            if(credential.isEmpty()&&destination.provider!=NotebookAiConfig.Provider.CUSTOM
                    &&destination.provider!=NotebookAiConfig.Provider.CHATGPT&&problem.isEmpty())
                problem="Set this provider's API key in Settings to send. Saved chats remain available.";
            final NotebookAiConfig connection=profile==null||profile.provider!=destination.provider
                ?new NotebookAiConfig(destination.provider,destination.providerId,destination.baseUrl,destination.model,credential,null)
                :NotebookAiSettings.configuration(activity,profile,destination.baseUrl,destination.model,credential);
            final boolean acceptedRebind=allowRebind;
            final String blockedSend=canSend?"":problem;
            final String notice=problem;
            main.post(()->{
                if(closed||request!=openingGeneration)return;
                displayProblem=notice;
                session=NotebookAiSession.reconnect(activity.getFilesDir(),id,connection,this::refresh);
                if(session==null)session=new NotebookAiSession(activity.getFilesDir(),connection,id,main::post,this::refresh);
                session.providerName=NotebookAiSettings.name(activity,connection.providerId,connection.provider);
                session.rebindAllowed=acceptedRebind;session.sendProblem=blockedSend;
                if(!session.loaded)session.load();
                refresh();
            });
        },"ai-chat-open").start();
    }
    private void refresh() {
        if (closed||hidden) return;
        // Persistence and requests continue while ink owns presentation.
        if (!contact && writingGate!=null && !writingGate.isQuiet()) {
            writingGate.defer(refreshAfterWriting); return;
        }
        if (session!=null&&session.loaded&&(!composerLoaded||!session.id.equals(visibleSessionId))) {
            composerLoaded=true;visibleSessionId=session.id;
            setDraft(session.chat.draft,session.chat.draft.length());
        }
        if (session!=null&&session.loaded&&!session.switching&&!pendingSelections.isEmpty()) {
            List<Runnable> pending=new ArrayList<>(pendingSelections);
            pendingSelections.clear();
            for (Runnable selection:pending) selection.run();
        }
        if(drafting())deliverPendingTools();
        updateHeader();
        if(surface!=null)presentSession();
        listener.changed();
        offerNote();
    }

    private void offerNote() {
        if (session == null) return;
        NotebookAiConversation.Message proposed = session.takeNoteProposal();
        if (proposed == null || !hasCurrentNote || workspace.active() != window || contact || !ready()
                || !(frame.hasWindowFocus() || activity.hasWindowFocus()) || !listener.contactStart()) return;
        contact = true;
        try { addToNote(proposed); }
        finally { finishContact(); }
    }

    private void presentSession() {
        NotebookAiConfig config=configuration();
        NotebookAiConversation chat=session==null?new NotebookAiConversation():session.chat;
        String text=!tools.status.isEmpty()?tools.status:session==null?"Loading AI settings…"
            :session.loadFailed?session.status:!displayProblem.isEmpty()?displayProblem:session.status;
        String sendMode=session==null?"send":session.busy?"stop":chat.awaitingReply()?"retry":session.saveFailed?"save":"send";
        try {
            JSONObject state=new JSONObject()
                .put("model",config.specs==null?config.model:config.specs.name)
                .put("modelRevision",modelRevision)
                .put("provider",NotebookAiSettings.name(activity,config.providerId,config.provider))
                .put("chatGpt",config.provider==NotebookAiConfig.Provider.CHATGPT)
                .put("planActive",config.account!=null&&config.account.enabled())
                .put("draft",new JSONObject().put("revision",draftRevision).put("text",publishedDraft).put("cursor",draftCursor))
                .put("evidence",chat.draftEvidence).put("status",text).put("stream",session==null?"":session.streamText)
                .put("streamEvidence",session==null?"":session.streamEvidence).put("webSearch",session!=null&&session.webSearch!=null)
                .put("sendMode",sendMode).put("ready",ready()).put("drafting",drafting())
                .put("hasCurrentNote",hasCurrentNote).put("nativeFiles",NotebookAiClient.nativeFiles(config))
                .put("onlineTools",tools.available()).put("toolBusy",tools.running()).put("voice",tools.voice())
                .put("seconds",tools.seconds()).put("levels",new JSONArray(tools.levels())).put("speaking",tools.speaking())
                .put("textSize",NotebookSettings.aiTextSize(activity)).put("attachmentHeight",NotebookSettings.aiAttachmentHeight(activity));
            if(!chat.messages.isEmpty()||chat.draftTokens>0)
                state.put("context",new JSONObject().put("used",chat.contextTokens+chat.draftTokens)
                    .put("limit",NotebookAiContext.limit(config)).put("summarized",chat.summary.through/2));
            if(config.specs!=null&&!config.specs.efforts.isEmpty())
                state.put("effort",new JSONObject().put("levels",new JSONArray(config.specs.effortLabels()))
                    .put("selected",config.specs.effortIndex()));
            if(modelChoices!=null){
                JSONArray rows=new JSONArray();
                for(NotebookAiConfig choice:modelChoices){
                    boolean selected=choice.providerId.equals(config.providerId)&&choice.sameEndpoint(config)&&choice.model.equals(config.model);
                    rows.put(new JSONObject().put("model",choice.specs.name).put("selected",selected)
                        .put("provider",NotebookAiSettings.name(activity,choice.providerId,choice.provider)));
                }
                state.put("models",rows);
            }
            surface.present(chat,state);
        } catch (JSONException error) { throw new IllegalStateException(error); }
    }
    private boolean ready() {
        return session!=null&&session.loaded&&!session.loadFailed&&!session.busy&&!session.switching&&!tools.running();
    }
    private boolean drafting() { return ready()&&!session.chat.awaitingReply(); }
    private void deliverPendingTools(){((NotebookActivity)activity).deliverAiTools(this);}
    void beginRecording(String profileId){if(drafting())tools.beginRecording(profileId);}

    /** Process only semantic actions from this window's port. Native input
     * barriers are re-acquired for asynchronous WebView clicks. */
    private void handleCommand(JSONObject command) {
        if(closed||hidden||surface==null)return;
        String action=command.optString("action");
        if(action.equals("focus")){editorFocused=command.optBoolean("focused");return;}
        if(action.equals("close-models")){
            if(modelChoices!=null&&command.optInt("modelRevision",-1)==modelRevision){modelChoices=null;refresh();}
            return;
        }
        if(action.equals("draft")){if(drafting()&&acceptDraft(command))scheduleDraft();return;}
        if(session==null||!session.loaded||session.loadFailed||session.switching)return;
        if(!contact){if(!listener.contactStart())return;contact=true;}
        try {
            int index=command.optInt("index",-1);
            switch(action){
                case "send":
                    if(session.busy||ready()&&(session.chat.awaitingReply()||session.saveFailed||acceptDraft(command)))send();
                    break;
                case "model": case "select-model": case "effort": case "manage-usage":
                    if(!ready()||modelDialog!=null||command.optInt("modelRevision",-1)!=modelRevision
                            ||drafting()&&!acceptDraft(command))break;
                    // The renderer receives only labels. Resolve a selection against the
                    // exact list opened in this window, never a supplied endpoint or ID.
                    if(action.equals("model")){
                        modelChoices=NotebookAiSettings.savedModels(activity);
                        refresh();
                    }else if(action.equals("select-model")){
                        if(modelChoices==null||index<0||index>=modelChoices.size())break;
                        NotebookAiConfig selected=modelChoices.get(index);
                        modelChoices=null;
                        selectModel(selected);
                    }else if(action.equals("effort"))chooseEffort(index);
                    else manageUsage();
                    break;
                case "context":
                    if(ready()&&modelDialog==null&&command.optInt("modelRevision",-1)==modelRevision
                        &&surface.currentPath(command.optInt("pathRevision",-1),session.chat))showContext();
                    break;
                case "toggle-search":
                    if(ready()&&(!drafting()||acceptDraft(command))){
                        if(session.webSearch!=null){session.webSearch=null;refresh();}
                        else if(session.config.provider==NotebookAiConfig.Provider.CHATGPT){
                            session.webSearch=NotebookAiSearch.CHATGPT;refresh();
                        }
                        else tools.chooseWebSearch(session.config,lookup->{session.webSearch=lookup;refresh();});
                    }
                    break;
                case "attach-file": case "read-file": case "attach-notebook": case "attach-current-note":
                    if(drafting()&&acceptDraft(command)){
                        saveDraft();hideKeyboard();
                        if(action.equals("attach-notebook")){
                            optionsOpen=true;listener.attachNotebook(this,false);
                        }else if(action.equals("attach-current-note"))listener.attachNotebook(this,true);
                        else if(action.equals("read-file"))tools.recognizeFile();
                        else if(NotebookAiClient.nativeFiles(session.config))
                            ((NotebookActivity)activity).pickAiDocument(sessionId(),null);
                    }
                    break;
                case "dictate":
                    if(tools.recording()||drafting()&&acceptDraft(command)){
                        saveDraft();hideKeyboard();tools.dictate();
                    }
                    break;
                case "cancel-tool": tools.cancel();break;
                case "remove-file":
                    if(drafting())session.removeImage(surface.fileIndex(session.chat.draftImages,index));
                    break;
                case "remove-sources":
                    if(drafting()&&acceptDraft(command))
                        session.updateChat(session.chat.toolDraft(draftText,session.chat.draftOrigin,""));
                    break;
                case "add-to-note": case "copy": case "edit": case "regenerate": case "speak": case "switch-branch":
                    if(surface.currentPath(command.optInt("pathRevision",-1),session.chat))turnAction(action,index,command.optString("text"));
                    break;
                default: break;
            }
        } finally { finishContact(); }
    }
    private boolean acceptDraft(JSONObject command) {
        if(command.optInt("revision",-1)!=draftRevision||!(command.opt("text") instanceof String))return false;
        String text=command.optString("text");
        if(NotebookAiConversation.bytes(text+session.chat.draftEvidence).length>NotebookAiConversation.MAX_MESSAGE_BYTES){
            setDraft(draftText,selectionEnd);
            session.status="Draft exceeds the chat limit.";
            refresh();
            return false;
        }
        draftText=text;
        selectionStart=Math.max(0,Math.min(text.length(),command.optInt("start",text.length())));
        selectionEnd=Math.max(selectionStart,Math.min(text.length(),command.optInt("end",text.length())));
        return true;
    }
    private void scheduleDraft() {
        main.removeCallbacks(saveDraft);
        main.postDelayed(saveDraft,400);
    }
    private void turnAction(String action,int index,String text) {
        if(action.equals("switch-branch")){
            if(ready()&&index>=0&&index<session.chat.alternatives.size()){
                saveDraft();
                applyBranch(session.chat.switchBranch(index));
            }
            return;
        }
        if(index<0||index>=session.chat.messages.size())return;
        NotebookAiConversation.Message turn=session.chat.messages.get(index);
        if(action.equals("copy")){copy(turn.content,turn.role.equals("assistant")?"AI reply":"Question");return;}
        if(action.equals("speak")){
            if(turn.role.equals("assistant")&&(ready()||tools.speaking()==index))tools.speak(index,turn.content);
            return;
        }
        if(!ready())return;
        if (action.equals("add-to-note")) addToNote(turn);
        if(action.equals("edit")&&turn.role.equals("user"))fork(index,text);
        if(action.equals("regenerate")&&turn.role.equals("assistant"))fork(index-1,null);
    }
    private void addToNote(NotebookAiConversation.Message turn) {
        if (!turn.role.equals("assistant") || !hasCurrentNote) return;
        hideKeyboard();
        ((NotebookActivity) activity).proposeAiNote(turn.content);
    }

    void append(String source,NotebookAiAttachment image) {
        if (closed) return;
        if (session==null||!session.loaded||session.switching) {
            if (pendingSelections.size()>=4) { Toast.makeText(activity,"Wait for AI chat to load before appending more selections",Toast.LENGTH_LONG).show(); return; }
            pendingSelections.add(()->append(source,image)); return;
        }
        if (session.loadFailed) { Toast.makeText(activity,"Start a new AI chat to recover before appending selections",Toast.LENGTH_LONG).show(); return; }
        if (!source.isEmpty()) {
            String next=draftText+(draftText.isEmpty()?"":"\n\n")+source;
            try {
                NotebookAiConversation value=session.chat.draft(next);
                setDraft(next,next.length());
                session.updateChat(value);
            } catch (IllegalArgumentException error) {
                Toast.makeText(activity,error.getMessage(),Toast.LENGTH_LONG).show();
                return;
            }
        }
        if (image!=null) session.attach(image);
        else refresh();
    }
    private void send() {
        if(session!=null&&session.busy){session.stop();return;}
        if (!ready()) return;
        if (session.saveFailed&&!session.chat.awaitingReply()) { session.retrySave(); return; }
        saveDraft();
        tools.stopPlayback();
        displayProblem="";
        boolean retry=session.chat.awaitingReply();
        session.send(draftText);
        if(session.busy){
            if(!retry)setDraft("",0);
            hideKeyboard();
            refresh();
        }
    }
    void documentResult(String profile,android.net.Uri uri){if(drafting())tools.file(profile,uri);}
    boolean readyForFile(){return !closed&&!hidden&&drafting();}
    void saveDraft() {
        main.removeCallbacks(saveDraft);
        if(session!=null&&composerLoaded)session.draft(draftText);
    }
    private void setDraft(String text,int cursor) {
        draftText=text;publishedDraft=text;
        draftCursor=cursor;selectionStart=cursor;selectionEnd=cursor;draftRevision++;
    }
    View optionsAnchor(){return title;}
    private void copy(String text,String title){
        NotebookClipboard.text(activity,title,text);
        Toast.makeText(activity,title+" copied",Toast.LENGTH_SHORT).show();
    }
    private void chooseEffort(int index){
        NotebookAiConfig current=session.config;
        NotebookAiModel model=current.specs;
        if(modelDialog!=null||model==null||index<0||index>model.efforts.size()||index==model.effortIndex())return;
        saveDraft();hideKeyboard();
        NotebookAiSession target=session;
        target.switching=true;refresh();
        new Thread(()->{
            try{
                NotebookAiConfig updated=NotebookAiSettings.selectEffort(activity,current,model.effortAt(index));
                main.post(()->{
                    if(closed||session!=target)return;
                    modelRevision++;
                    target.config=updated;target.switching=false;refresh();
                });
            }catch(java.io.IOException|IllegalArgumentException error){
                main.post(()->{
                    if(closed||session!=target)return;
                    target.switching=false;refresh();
                    Toast.makeText(activity,error.getMessage(),Toast.LENGTH_LONG).show();
                });
            }
        },"ai-effort-select").start();
    }
    void manageUsage(){
        if(closed||configuration().provider!=NotebookAiConfig.Provider.CHATGPT)return;
        saveDraft();hideKeyboard();NotebookChatGptBrowser.usage(activity);
    }
    private void selectModel(NotebookAiConfig config){
        if(session.busy||tools.running()||session.switching)return;
        main.removeCallbacks(saveDraft);saveDraft();session.switching=true;refresh();
        new Thread(()->{
            try{
                NotebookAiSettings.Profile profile=NotebookAiSettings.profile(activity,config.providerId);
                NotebookAiConfig destination=NotebookAiSettings.connection(activity,profile,config.baseUrl,config.model,"");
                NotebookAiSettings.selectModel(activity,config);
                NotebookAiConfig selected=NotebookAiSettings.configuration(activity,profile,destination.baseUrl,destination.model,destination.apiKey);
                main.post(()->{if(closed)return;session.switching=false;
                    if(!selected.providerId.equals(session.config.providerId))session.webSearch=null;
                    modelRevision++;
                    session.config=selected;session.providerName=profile.name;session.sendProblem="";
                    displayProblem="";session.updateChat(session.chat);});
            }catch(Exception error){main.post(()->{if(!closed){session.switching=false;session.status="Could not select the model. Check its provider settings.";refresh();}});}
        },"ai-model-select").start();
    }
    private void showContext(){
        saveDraft();hideKeyboard();
        final NotebookAiSession target=session;
        final NotebookAiConversation chat=target.chat;
        final NotebookAiConfig config=target.config;
        int limit=NotebookAiContext.limit(config);
        String details=String.format(Locale.getDefault(),"Estimated input  %,d tokens",chat.contextTokens+chat.draftTokens)
            +(limit>0?String.format(Locale.getDefault(),"\nInput budget  %,d tokens",limit):"\nInput budget unknown")
            +"\n\nIncludes instructions, active history, files and draft. Actual counts depend on the model."
            +(limit>0?" Near 80% of the input budget, Send can make an extra summary request.":" Automatic compaction needs a known input budget.");
        boolean canCompact=chat.messages.size()/2>chat.summary.through/2;
        if(canCompact)details+="\n\nCompact context asks "+target.modelLabel()+" to summarize earlier exchanges, including their attachments. "
            +"This uses your account. Your draft stays local. Original messages stay in History.";
        else details+="\n\nNo more completed exchanges to summarize.";
        NotebookAiContext.Summary summary=chat.summary;
        if(summary.through>0){
            details+="\n\nSummary of the first "+summary.through/2+" exchanges";
            NotebookAiUsage usage=summary.usage;
            if(usage.input>=0)details+="\nInput tokens  "+usage.input;
            if(usage.output>=0)details+="\nOutput tokens  "+usage.output;
            if(usage.cached>=0)details+="\nCached tokens  "+usage.cached+(usage.input>0?" ("+Math.round(100.0*usage.cached/usage.input)+"%)":"");
            if(usage.written>=0)details+="\nCache writes  "+usage.written;
            details+="\n\n"+summary.text;
        }
        AlertDialog.Builder dialog=new AlertDialog.Builder(activity).setTitle("Chat context")
            .setMessage(details).setNegativeButton("Close",null);
        if(canCompact)dialog.setPositiveButton("Compact context",(d,w)->{
            if(!closed&&session==target&&ready()&&target.chat==chat&&target.config==config){
                tools.stopPlayback();displayProblem="";target.compact();
            }
        });
        showChatDialog(dialog.create());
    }
    private void showChatDialog(AlertDialog dialog){
        if(closed||hidden)return;
        if(!contact){if(!listener.contactStart())return;contact=true;}
        AlertDialog previous=modelDialog;
        modelDialog=dialog;
        dialog.setOnDismissListener(d->{if(modelDialog==dialog){modelDialog=null;finishContact();}});
        NotebookUi.show(dialog);
        if(previous!=null&&previous!=dialog)previous.dismiss();
    }
    private void fork(int question,String edited){
        saveDraft();
        try {
            NotebookAiConversation next=session.chat.fork(question,edited==null);
            if(edited!=null)next=next.draft(edited);
            applyBranch(next);
            send();
        } catch(IllegalArgumentException error) { Toast.makeText(activity,error.getMessage(),Toast.LENGTH_LONG).show(); }
    }
    private void applyBranch(NotebookAiConversation value){
        tools.stopPlayback();
        session.streamEvidence="";
        setDraft(value.draft,value.draft.length());
        session.updateChat(value);
    }
    void position() {
        if(closed||hidden||window.pane.collapsed||anchor.getWidth()<1||anchor.getHeight()<1)return;
        boolean floating = workspace.geometry.floating(window.pane);
        frame.setFloating(floating);
        resizeBottom.setVisibility(floating?View.VISIBLE:View.GONE);
        resizeRight.setVisibility(floating?View.VISIBLE:View.GONE);
        int layer=floating
            ? WindowManager.LayoutParams.TYPE_APPLICATION_SUB_PANEL
            : WindowManager.LayoutParams.TYPE_APPLICATION_PANEL;
        if(layer!=popupLayer){
            popupLayer=layer;popup.setWindowLayoutType(layer);
            if(popup.isShowing()){raise(editorFocused);return;}
        }
        NotebookWorkspace.Box box=workspace.box(window,anchor.getWidth(),anchor.getHeight());
        int[] origin=new int[2];anchor.getLocationOnScreen(origin);int x=origin[0]+box.x,y=origin[1]+box.y;
        publish(new Rect(x,y,x+box.width,y+box.height));
        if(popup.isShowing())popup.update(x,y,box.width,box.height);else{popup.setWidth(box.width);popup.setHeight(box.height);}
        controls.presented();
    }
    void optionsFinished(){optionsOpen=false;finishContact();}
    void minimize(){
        if(closed||hidden)return;main.removeCallbacks(saveDraft);saveDraft();tools.cancel();hidden=true;controls.cancel();
        if(modelDialog!=null)modelDialog.dismiss();
        hideKeyboard();popup.dismiss();anchor.removeOnLayoutChangeListener(layout);releaseRenderer();publish(new Rect());finishContact();listener.minimized();
    }
    private void publish(Rect next) {
        if(bounds.equals(next))return;
        bounds.set(next);
        listener.boundsChanged(new Rect(bounds));
        chromeChanged();
    }
    void chromeChanged(){
        if(closed||hidden||bounds.isEmpty())return;
        NotebookActivity host=(NotebookActivity)activity;
        int value=host.aiChatHeaderInset(bounds);
        boolean note=host.hasCurrentAiNote();
        if(value==headerInset&&note==hasCurrentNote)return;
        headerInset=value;hasCurrentNote=note;
        refresh();
    }
    private boolean hits(View view,MotionEvent event) {
        Rect box=new Rect();
        return view.getGlobalVisibleRect(box)&&box.contains((int)event.getRawX(),(int)event.getRawY());
    }
    private NotebookButton headerButton(String label,Runnable action){
        NotebookButton button=new NotebookButton(activity);
        button.setText(label);
        button.setTextSize(14);
        button.setSingleLine();
        button.setEllipsize(android.text.TextUtils.TruncateAt.END);
        button.setOnClickListener(v->action.run());
        return button;
    }
    private void bindHeaderTap(View button){
        NotebookGripGesture tap=new NotebookGripGesture(ViewConfiguration.get(activity).getScaledTouchSlop());
        button.setOnTouchListener((view,event)->{
            switch(event.getActionMasked()){
                case MotionEvent.ACTION_DOWN: tap.begin(event.getRawX(),event.getRawY()); break;
                case MotionEvent.ACTION_MOVE: tap.move(event.getRawX(),event.getRawY()); break;
                case MotionEvent.ACTION_POINTER_DOWN: case MotionEvent.ACTION_POINTER_UP: tap.cancelTap(); break;
                case MotionEvent.ACTION_UP: case MotionEvent.ACTION_CANCEL:
                    tap.move(event.getRawX(),event.getRawY());
                    if(tap.finish(event.getActionMasked()==MotionEvent.ACTION_CANCEL)&&hits(view,event))view.performClick();
                    break;
                default: break;
            }
            return true;
        });
    }
    private void openOptions(){
        if(optionsOpen)return;
        if(!contact){if(!listener.contactStart())return;contact=true;}
        optionsOpen=true;
        listener.options();
    }
    private void updateHeader(){
        if(paneContent.getPaddingTop()!=dp(headerInset))paneContent.setPadding(0,dp(headerInset),0,0);
        String name=name(), text=name+" ▾";
        if(!text.contentEquals(title.getText())){
            title.setText(text);
            title.setContentDescription("Chat options · "+name+". Drag to move when floating.");
        }
        boolean hasBranches=session!=null&&!session.chat.alternatives.isEmpty();
        branches.setVisibility(hasBranches?View.VISIBLE:View.GONE);
        branches.setAvailable(ready());
    }
    private void chooseBranch(){
        if(!ready()||session.chat.alternatives.isEmpty())return;
        saveDraft();
        List<NotebookAiConversation> paths=session.chat.alternatives;
        String[] labels=new String[paths.size()];
        for(int i=0;i<paths.size();i++)labels[i]=branchTitle(paths.get(i));
        showChatDialog(new AlertDialog.Builder(activity).setTitle("Conversation branches")
            .setItems(labels,(dialog,index)->{
                if(ready()&&paths.equals(session.chat.alternatives))applyBranch(session.chat.switchBranch(index));
            }).setNegativeButton("Cancel",null).create());
    }
    private static String branchTitle(NotebookAiConversation branch){
        String text=branch.messages.isEmpty()?branch.draft:branch.messages.get(branch.messages.size()-1).content;
        text=text.trim().replace('\n',' ');
        return text.isEmpty()?"Draft branch":text.substring(0,Math.min(80,text.length()));
    }
    private void finishContact() {
        main.removeCallbacks(finishWebContact);
        if (optionsOpen||modelDialog!=null&&modelDialog.isShowing()) return;
        if (contact) { contact=false; listener.contactEnd(); }
        queueRaise();
    }
    private void queueRaise() {
        if (raisePending) {
            raisePending=false;
            frame.post(()->{if(!closed&&!hidden&&!optionsOpen&&modelDialog==null&&workspace.active()==window&&listener.mayRaise())raise(editorFocused);});
        }
    }
    void suspend() { dispose(true); }
    void close() { dispose(false); }
    private void dispose(boolean keepReply) {
        if(closed)return;main.removeCallbacks(saveDraft);saveDraft();closed=true;tools.close();controls.cancel();anchor.removeOnLayoutChangeListener(layout);
        if(session!=null){if(keepReply)session.detach();else session.close();}
        if(modelDialog!=null)modelDialog.dismiss();
        pendingSelections.clear();hideKeyboard();popup.dismiss();releaseRenderer();publish(new Rect());optionsOpen=false;finishContact();listener.closed();
    }
    private void hideKeyboard() {
        if(surface==null)return;
        surface.editorFocus(false);
        editorFocused=false;
    }
    private int dp(int n) { return Math.round(n*activity.getResources().getDisplayMetrics().density); }
}
