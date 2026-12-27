package org.eink.inkprobe.notebook;

import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/** Window-independent state machine. All state and callbacks belong to the UI dispatcher. */
final class NotebookAiSession {
    // Serialize loads and writes across reopened windows; a late save cannot overwrite a newer chat.
    private static final ExecutorService STORAGE=Executors.newSingleThreadExecutor(r->new Thread(r,"ai-chat-storage"));
    interface Transport {
        NotebookAiClient.Reply complete(NotebookAiConfig config,NotebookAiConversation chat,NotebookAiClient.Cancellation cancel) throws IOException;
        default NotebookAiClient.Reply stream(NotebookAiConfig config,NotebookAiConversation chat,NotebookAiClient.Cancellation cancel,Consumer<String> progress)throws IOException {
            return complete(config,chat,cancel);
        }
        default NotebookAiClient.Reply web(NotebookAiConfig config,NotebookAiConversation chat,NotebookAiClient.Cancellation cancel,
                Consumer<String> progress,NotebookAiSearch.Lookup lookup,BiConsumer<String,String> update)throws IOException {
            return new NotebookAiClient().web(config,chat.requestMessages(),cancel,progress,lookup,update);
        }
    }
    private final File directory;
    NotebookAiConfig config;
    private final Consumer<Runnable> dispatch;
    private final Executor storage,network;
    private Runnable changed;
    // UI thread only. Keep only in-flight requests, never a suspended window or its Activity.
    private static final Map<File,NotebookAiSession> detached=new HashMap<>();
    private final Transport transport;
    NotebookAiConversation chat=new NotebookAiConversation();
    // A proposal lives only until the UI consumes this completed reply. History never triggers writes.
    private NotebookAiConversation.Message noteProposal;

    NotebookAiConversation.Message takeNoteProposal() {
        NotebookAiConversation.Message proposal = noteProposal;
        noteProposal = null;
        return proposal != null && !chat.messages.isEmpty() && chat.messages.get(chat.messages.size() - 1) == proposal
            ? proposal : null;
    }

    boolean loaded,busy,loadFailed,saveFailed,closed,switching;
    String id;
    private long created;
    private final boolean restoring;
    boolean rebindAllowed;
    String sendProblem="";
    interface HistoryCallback { void complete(List<NotebookAiHistory.Entry> entries,String error); }
    interface DeleteCallback { void complete(String error); }
    String status="Loading chat…";
    String streamText="", streamEvidence="";
    NotebookAiSearch.Lookup webSearch;
    private int generation;
    private NotebookAiClient.Cancellation cancellation;

    NotebookAiSession(File directory,NotebookAiConfig config,Consumer<Runnable> dispatch,Runnable changed) {
        this(directory,config,null,dispatch,changed);
    }
    NotebookAiSession(File directory,NotebookAiConfig config,String id,Consumer<Runnable> dispatch,Runnable changed) {
        this(directory,config,id,dispatch,changed,STORAGE,r->new Thread(r,"ai-chat-request").start(),new Transport(){
            public NotebookAiClient.Reply complete(NotebookAiConfig settings,NotebookAiConversation chat,NotebookAiClient.Cancellation cancel)throws IOException {
                return new NotebookAiClient().complete(settings,chat.requestMessages(),cancel);
            }
            public NotebookAiClient.Reply stream(NotebookAiConfig settings,NotebookAiConversation chat,NotebookAiClient.Cancellation cancel,Consumer<String> progress)throws IOException {
                return new NotebookAiClient().stream(settings,chat.requestMessages(),cancel,progress);
            }
        });
    }
    NotebookAiSession(File directory,NotebookAiConfig config,Consumer<Runnable> dispatch,Runnable changed,Executor storage,Executor network,Transport transport) {
        this(directory,config,null,dispatch,changed,storage,network,transport);
    }
    NotebookAiSession(File directory,NotebookAiConfig config,String id,Consumer<Runnable> dispatch,Runnable changed,Executor storage,Executor network,Transport transport) {
        this.directory=directory; this.config=config; this.dispatch=dispatch; this.changed=changed;
        this.storage=storage; this.network=network; this.transport=transport;
        restoring=id!=null; this.id=restoring?id:NotebookAiHistory.newId(); NotebookAiHistory.validateId(this.id);
        created=Math.max(1,System.currentTimeMillis());
    }
    void detach() {
        if (!busy) { close(); return; }
        File key=new File(directory,id);
        detached.put(key,this);
        // Completion queues the final write before notifying. A later load uses the same storage queue.
        changed=()->{ if(!busy)detached.remove(key,this); };
    }
    static NotebookAiSession reconnect(File directory,String id,NotebookAiConfig connection,Runnable changed) {
        if(id==null)return null;
        File key=new File(directory,id);
        NotebookAiSession live=detached.get(key);
        if(live==null||!live.config.providerId.equals(connection.providerId)
                ||!live.config.profile().equals(connection.profile()))return null;
        detached.remove(key);
        live.changed=changed;
        live.config=connection;
        return live;
    }
    private static void cancelDetached(File directory,String id) {
        NotebookAiSession live=detached.remove(new File(directory,id));
        if(live!=null)live.close();
    }
    void load() {
        final String requested=id;
        storage.execute(()->{
            NotebookAiHistory.Saved value=null; String problem=null;
            try {
                NotebookAiHistory.migrate(directory,Collections.singletonList(config));
                if (restoring) value=NotebookAiHistory.read(directory,requested);
                if (value!=null&&!value.entry.profile.equals(config.profile())&&(value.entry.config!=null||!rebindAllowed))
                    throw new IOException("This chat belongs to a different AI configuration");
                if (value!=null&&value.entry.config!=null&&!value.entry.config.providerId.equals(config.providerId))
                    throw new IOException("This chat belongs to a different AI provider");
            } catch (IOException error) { problem=error.getMessage()==null?"Saved AI chat could not be read":error.getMessage(); }
            final NotebookAiHistory.Saved result=value; final String failure=problem;
            dispatch.accept(()->{
                if (closed) return; loaded=true; loadFailed=failure!=null;
                if (result!=null&&failure==null) { chat=result.chat; created=result.entry.created; }
                status=failure!=null?failure+". You can start a new chat; the saved file is retained.":chat.awaitingReply()?"Previous reply was interrupted. Tap Retry.":"";
                changed.run();
            });
        });
    }
    void history(List<NotebookAiConfig> known,HistoryCallback callback) {
        history(storage, directory, known, (entries, error) ->
            dispatch.accept(() -> { if (!closed) callback.complete(entries, error); }));
    }
    // The start page only reads headers. Share the session queue without creating a chat ID.
    static void savedChats(File directory, List<NotebookAiConfig> known, HistoryCallback callback) {
        history(STORAGE, directory, known, callback);
    }
    private static void history(Executor storage, File directory, List<NotebookAiConfig> known, HistoryCallback callback) {
        storage.execute(()->{
            List<NotebookAiHistory.Entry> entries=null;String problem=null;
            try {entries=NotebookAiHistory.list(directory,known);}catch(IOException error){problem="Cannot open chat history. Check device storage and retry.";}
            callback.complete(entries, problem);
        });
    }
    static void deleteSavedChat(File directory, String id, DeleteCallback callback) {
        cancelDetached(directory,id);
        STORAGE.execute(() -> callback.complete(removeSavedChat(directory, id)));
    }
    private static String removeSavedChat(File directory, String target) {
        try { NotebookAiHistory.delete(directory, target); return null; }
        catch (IOException error) { return "Could not finish deleting this chat. Retry Delete in History."; }
    }
    void delete(String target,DeleteCallback callback) {
        if (closed||switching) return;
        cancelDetached(directory,target);
        final boolean current=id.equals(target);
        if (current) {stop();++generation;switching=true;changed.run();}
        storage.execute(()->{
            final String failure = removeSavedChat(directory, target);
            boolean removed = failure == null;
            if (!removed) try { removed = NotebookAiHistory.deleted(directory, target); } catch (IOException ignored) { }
            final boolean deleted=removed;
            dispatch.accept(()->{
                if(closed)return;
                if(current) {
                    switching=false;
                    if(deleted) fresh();
                    if(failure!=null)status=failure;
                    changed.run();
                }
                callback.complete(failure);
            });
        });
    }
    void draft(String text) {
        if (closed||!loaded||loadFailed||switching) return;
        if (chat.draft.equals(text)) return;
        try { chat=chat.draft(text); save(chat,null); changed.run(); }
        catch (IllegalArgumentException error) { status=error.getMessage(); changed.run(); }
    }
    void attach(NotebookAiAttachment image) {
        if (closed||!loaded||loadFailed||switching) return;
        try { chat=chat.attach(image); status=""; save(chat,null); changed.run(); }
        catch (IllegalArgumentException error) { status=error.getMessage(); changed.run(); }
    }
    void removeImage(int index) {
        if (closed||!loaded||loadFailed||switching) return;
        if(index<0||index>=chat.draftImages.size())return;
        chat=chat.removeImage(index); save(chat,null); changed.run();
    }
    List<NotebookAiConversation.Message> displayMessages() {
        if(streamText.trim().isEmpty())return chat.messages;
        List<NotebookAiConversation.Message> visible=new ArrayList<>(chat.messages);
        visible.add(new NotebookAiConversation.Message("assistant",streamText));return visible;
    }
    String displayAnswer(){return streamText.trim().isEmpty()?chat.lastAnswer():streamText;}
    void send(String text) { begin(text,false); }
    void compact() { begin("",true); }

    private void begin(String text,boolean manual) {
        if (closed||!loaded||loadFailed||busy||switching) return;
        if(!sendProblem.isEmpty()){status=sendProblem;changed.run();return;}
        if(config.provider==NotebookAiConfig.Provider.CHATGPT&&(config.account==null||!config.account.enabled())){
            status=ChatGptAccount.SIGN_IN;changed.run();return;
        }
        final NotebookAiContext.Plan plan;
        try {
            config.validate();
            NotebookAiConversation candidate=manual||chat.awaitingReply()?chat:chat.question(text);
            if(!manual){
                // A new question that cannot fit on its own must stay editable.
                config.specs.validateRequest(Collections.singletonList(candidate.messages.get(candidate.messages.size()-1)),
                    config.specs.replyBudget(config.provider));
            }
            plan=NotebookAiContext.plan(candidate,config,manual);
            if(plan==null){
                if(manual)throw new IOException("No earlier exchanges to compact.");
                candidate.validateInput(config);
            }else if(!manual){
                List<NotebookAiConversation.Message> recent=candidate.messages.subList(plan.through,candidate.messages.size());
                NotebookAiClient.validateAttachments(config,recent);
                config.specs.validateRequest(recent,config.specs.replyBudget(config.provider));
            }
            chat=candidate;
        }catch(IllegalArgumentException|IOException error){status=error.getMessage();changed.run();return;}
        busy=true;streamText="";streamEvidence="";
        final int request=++generation;
        cancellation=new NotebookAiClient.Cancellation();
        if(plan==null){generate(request);return;}
        status="Compacting earlier turns with "+config.model+"…";
        changed.run();
        // Save the pending question or unsent draft before any billable request.
        save(chat,()->summarize(request,plan,manual));
    }

    private void summarize(int request,NotebookAiContext.Plan plan,boolean manual){
        final NotebookAiConfig destination=config;
        final NotebookAiClient.Cancellation cancel=cancellation;
        network.execute(()->{
            try {
                cancel.check();
                // No web tools or draft content. The same connection handles the summary and reply.
                NotebookAiContext.Summary summary=plan.result(transport.complete(destination,plan.request,cancel));
                cancel.check();
                dispatch.accept(()->{
                    if(closed||!busy||request!=generation)return;
                    try{
                        NotebookAiConversation next=chat.summarized(summary);
                        if(!manual)next.validateInput(destination);
                        chat=next;
                        if(!manual){generate(request);return;}
                        busy=false;cancellation=null;
                        status="Context compacted. Full history kept on this device.";
                        save(chat,null);changed.run();
                    }catch(IllegalArgumentException|IOException error){compactFailed(request,error);}
                });
            }catch(IOException|RuntimeException error){dispatch.accept(()->compactFailed(request,error));}
        });
    }
    private void compactFailed(int request,Exception error){
        if(closed||!busy||request!=generation)return;
        busy=false;cancellation=null;
        String detail=error instanceof IOException?error.getMessage():null;
        status="Could not compact context. "+(detail==null?"Original messages kept.":detail);
        changed.run();
    }

    private void generate(int request) {
        final NotebookAiSearch.Lookup lookup=webSearch;
        final NotebookAiConfig destination=config;
        final NotebookAiClient.Cancellation cancel=cancellation;
        final NotebookAiConversation history=chat;
        status=lookup==null?"Generating…":"Web search enabled · preparing reply…";
        changed.run();
        // Persist a completed summary before starting the answer. Retry can reuse it.
        save(history,()->{
            if (closed||!busy||request!=generation) return;
            network.execute(()->{
                NotebookAiClient.Reply reply=null; String problem=null;
                try {
                    cancel.check();
                    Consumer<String> progress=partial->dispatch.accept(()->{
                        if(closed||!busy||request!=generation)return;
                        streamText=partial;status="";changed.run();
                    });
                    reply=lookup==null?transport.stream(destination,history,cancel,progress)
                        :transport.web(destination,history,cancel,progress,lookup,(message,evidence)->dispatch.accept(()->{
                            if(closed||!busy||request!=generation)return;
                            streamEvidence=evidence;
                            status=message;
                            changed.run();
                        }));
                }
                catch (IOException|RuntimeException error) { problem=error instanceof java.net.SocketTimeoutException?"AI request timed out. Tap Retry.":error instanceof IOException?error.getMessage():"Could not complete the AI request. Check Settings and Retry."; }
                final NotebookAiClient.Reply answer=reply; final String failure=problem;
                dispatch.accept(()->{
                    if (closed||request!=generation) return;
                    busy=false; cancellation=null;
                    if (answer!=null) {
                        try {
                            String text = answer.text;
                            boolean note = text.startsWith(NotebookAiClient.NOTE_MARKER + "\n")
                                || text.startsWith(NotebookAiClient.NOTE_MARKER + "\r\n");
                            if (note) text = text.substring(NotebookAiClient.NOTE_MARKER.length()).trim();
                            chat=chat.answer(text,modelLabel(),answer.evidence,answer.usage);
                            if (note && !answer.truncated) noteProposal = chat.messages.get(chat.messages.size() - 1);
                            streamText="";streamEvidence="";
                            status=answer.truncated?"Reply reached the provider's output limit. Ask it to continue.":"";
                            save(chat,null);
                        } catch (IllegalArgumentException error) { status=error.getMessage()+" Copy the visible reply from the window options."; }
                    } else {
                        boolean partial=retainPartial();
                        status=(failure==null?"Provider returned no reply. Tap Retry.":failure)
                            +(partial?" Partial reply saved.":streamText.trim().isEmpty()?"":" Copy the visible reply from the window options.");
                    }
                    changed.run();
                });
            });
        });
    }
    void stop() {
        if (!busy) return;
        ++generation; busy=false;
        if (cancellation!=null) cancellation.cancel(); cancellation=null;
        if(!chat.awaitingReply()){status="Context compaction stopped.";changed.run();return;}
        boolean partial=retainPartial();
        status=partial?"Stopped. Partial reply saved.":streamText.trim().isEmpty()?"Stopped. Tap Retry to send the last message again.":"Stopped. Copy the visible reply from the window options."; changed.run();
    }
    private boolean retainPartial(){
        String partial=streamText;
        if(partial.trim().isEmpty()||!chat.awaitingReply())return false;
        try{chat=chat.answer(partial,modelLabel(),streamEvidence);streamText="";streamEvidence="";save(chat,null);return true;}catch(IllegalArgumentException error){status=error.getMessage();return false;}
    }
    /** New chat archives the current conversation; it never overwrites a saved session. */
    void clear() {
        checkpoint(()->{fresh();changed.run();});
    }
    void checkpoint(Runnable after) {
        if(closed||!loaded||switching)return;
        stop();++generation;
        if(loadFailed){after.run();return;}
        switching=true;status="Saving chat…";changed.run();
        save(chat,()->{switching=false;after.run();});
    }
    private void fresh() {
        id=NotebookAiHistory.newId();created=Math.max(1,System.currentTimeMillis());
        chat=new NotebookAiConversation();streamText="";streamEvidence="";webSearch=null;
        loaded=true;busy=false;loadFailed=false;saveFailed=false;switching=false;status="";
    }
    String providerName;
    String modelLabel(){return (providerName==null?config.provider.label:providerName)+" · "+config.model;}
    void updateChat(NotebookAiConversation next) {
        if(!next.messages.equals(chat.messages)&&!busy)streamEvidence="";
        chat=next;status="";save(chat,null);changed.run();
    }
    void retrySave() {
        if (closed||busy||switching||!saveFailed) return;
        status="Saving chat…"; changed.run();
        save(chat,()->{ saveFailed=false; status=""; changed.run(); });
    }
    private void save(NotebookAiConversation snapshot,Runnable after) {
        final int request=generation; final NotebookAiConfig destination=config; final String savedId=id; final long savedCreated=created;
        storage.execute(()->{
            String problem=null;boolean deleted=false;
            try { NotebookAiHistory.save(directory,savedId,destination,savedCreated,snapshot); } catch (IOException error) { problem="Could not save AI chat. Check device storage and Retry."; }
            if(problem!=null)try{deleted=NotebookAiHistory.deleted(directory,savedId);}catch(IOException ignored){}
            final String failure=problem;
            final boolean removed=deleted;
            dispatch.accept(()->{
                if (closed||request!=generation) return;
                if (snapshot!=chat && after==null) return;
                if (failure!=null) { ++generation;busy=false; switching=false; saveFailed=true;loadFailed=removed;
                    if (cancellation!=null) cancellation.cancel(); cancellation=null;
                    status=removed?"This saved chat was deleted. Start a new chat.":failure;changed.run(); }
                else { saveFailed=false; if (after!=null) after.run(); }
            });
        });
    }
    void close() {
        if (closed) return; stop();closed=true; ++generation;
        if (cancellation!=null) cancellation.cancel(); cancellation=null;
    }
}
