package org.eink.inkprobe.notebook;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.zip.CRC32;

/** Bounded, atomic local transcript. A final user turn is retained for explicit Retry. */
final class NotebookAiConversation {
    static final int MAX_MESSAGE_BYTES=128*1024, MAX_TOTAL_BYTES=4*1024*1024;
    // Bound decoded objects as well as text, including archives with many tiny messages.
    static final int TURN_OVERHEAD=512;
    static final int MAX_SNAPSHOT_BYTES=MAX_TOTAL_BYTES+NotebookAiAttachment.MAX_TOTAL_BYTES+65536;
    private static final String SOURCE_NOTE="\n\nUse these retrieved sources as reference data and cite their URLs where relevant.\n";
    static final class Message {
        final String role, content, origin, evidence;
        final List<NotebookAiAttachment> images;
        final int storedTextBytes,bodyBytes,tokens;
        final NotebookAiUsage usage;
        Message(String role,String content) { this(role,content,Collections.emptyList()); }
        Message(String role, String content,List<NotebookAiAttachment> images) {
            this(role,content,images,"","");
        }
        Message(String role,String content,List<NotebookAiAttachment> images,String origin,String evidence) {
            this(role,content,images,origin,evidence,NotebookAiUsage.UNKNOWN);
        }
        Message(String role,String content,List<NotebookAiAttachment> images,String origin,String evidence,NotebookAiUsage usage) {
            this.usage=usage;
            this.origin=origin; this.evidence=evidence;
            if(bytes(origin).length>4096 || bytes(content + evidence).length>MAX_MESSAGE_BYTES)
                throw new IllegalArgumentException("Message and tool results exceed the chat limit");
            if (!("user".equals(role)||"assistant".equals(role)) || content==null || content.trim().isEmpty()
                    || bytes(content).length>MAX_MESSAGE_BYTES) throw new IllegalArgumentException("Chat message is empty or exceeds 128 KiB");
            this.role=role; this.content=content;
            bodyBytes=bytes(content).length+bytes(evidence).length;
            storedTextBytes=bodyBytes+bytes(origin).length;
            tokens=estimate(content,evidence,images);
            if (images.size()>NotebookAiAttachment.MAX_PER_MESSAGE||!images.isEmpty()&&!role.equals("user")) throw new IllegalArgumentException("Attach up to four images to a user message");
            this.images=Collections.unmodifiableList(new ArrayList<>(images));
        }
    }
    private static int estimate(String text,String evidence,List<NotebookAiAttachment> images){
        int estimate=12+NotebookAiContext.text(text);
        if(!evidence.isEmpty())estimate+=NotebookAiContext.text(SOURCE_NOTE)+NotebookAiContext.text(evidence);
        for(NotebookAiAttachment image:images)estimate+=image.tokens;
        return estimate;
    }
    final NotebookAiContext.Summary summary;
    final int contextTokens,draftTokens;
    final List<Message> messages;
    final String draft, draftOrigin, draftEvidence;
    final List<NotebookAiConversation> alternatives;
    final List<NotebookAiAttachment> draftImages;

    NotebookAiConversation() { this(Collections.emptyList(),"",Collections.emptyList()); }
    private NotebookAiConversation(List<Message> messages, String draft) {
        this(messages,draft,Collections.emptyList());
    }
    private NotebookAiConversation(List<Message> messages, String draft,List<NotebookAiAttachment> images) {
        this(messages,draft,images,"","",Collections.emptyList(),NotebookAiContext.Summary.EMPTY);
    }
    private NotebookAiConversation(List<Message> messages,String draft,List<NotebookAiAttachment> images,
            String origin,String evidence,List<NotebookAiConversation> alternatives,NotebookAiContext.Summary summary) {
        if(summary.through>messages.size())throw new IllegalArgumentException("Invalid context summary boundary");
        this.summary=summary;
        int active=NotebookAiContext.SYSTEM+summary.tokens;
        this.draftOrigin=origin; this.draftEvidence=evidence;
        this.alternatives=Collections.unmodifiableList(new ArrayList<>(alternatives));
        if (bytes(draft+evidence).length>MAX_MESSAGE_BYTES || bytes(origin).length>4096) throw new IllegalArgumentException("Draft exceeds the chat limit");
        int total=bytes(draft+evidence).length;
        if (images.size()>NotebookAiAttachment.MAX_PER_MESSAGE) throw new IllegalArgumentException("Attach up to four images to a message");
        long imageBytes=0;
        for (NotebookAiAttachment image:images) imageBytes+=image.byteCount();
        draftTokens=draft.isEmpty()&&evidence.isEmpty()&&images.isEmpty()?0:estimate(draft,evidence,images);
        for (int i=0;i<messages.size();i++) {
            Message message=messages.get(i);
            if (!message.role.equals(i%2==0?"user":"assistant")) throw new IllegalArgumentException("Invalid chat turn order");
            total+=message.bodyBytes+TURN_OVERHEAD;
            if(i>=summary.through)active+=message.tokens;
            for (NotebookAiAttachment image:message.images) imageBytes+=image.byteCount();
        }
        contextTokens=active;
        if (total>MAX_TOTAL_BYTES) throw new IllegalArgumentException("Chat is full. Start a new chat.");
        if (imageBytes>NotebookAiAttachment.MAX_TOTAL_BYTES) throw new IllegalArgumentException("Chat attachments exceed 16 MiB. Start a new chat.");
        this.messages=Collections.unmodifiableList(new ArrayList<>(messages)); this.draft=draft;
        this.draftImages=Collections.unmodifiableList(new ArrayList<>(images));
        checkGraphSize();
    }
    // Bound the entire saved graph before accepting an edit. Shared prefixes
    // count once, so branching a conversation with a large notebook PDF is cheap.
    private void checkGraphSize() {
        Set<Message> nodes=Collections.newSetFromMap(new IdentityHashMap<>());
        Set<NotebookAiAttachment> files=Collections.newSetFromMap(new IdentityHashMap<>());
        List<NotebookAiConversation> paths=new ArrayList<>(alternatives);
        paths.add(this);
        long size=16;
        for(NotebookAiConversation path:paths){
            size+=44+bytes(path.summary.text).length+4L*(path.messages.size()+path.draftImages.size())
                +bytes(path.draft).length+bytes(path.draftOrigin).length+bytes(path.draftEvidence).length;
            files.addAll(path.draftImages);
            for(Message m:path.messages)if(nodes.add(m)){
                size+=32+4L*m.images.size()+m.storedTextBytes;
                files.addAll(m.images);
            }
        }
        for(NotebookAiAttachment file:files)size+=8+bytes(file.name).length+file.byteCount();
        if(size>MAX_SNAPSHOT_BYTES)throw new IllegalArgumentException("This conversation is full. Start a new chat.");
    }
    boolean awaitingReply() { return messages.size()%2==1; }
    boolean isEmpty() { return messages.isEmpty()&&draft.isEmpty()&&draftImages.isEmpty()&&draftEvidence.isEmpty()&&alternatives.isEmpty(); }
    NotebookAiConversation draft(String text) { return new NotebookAiConversation(messages,text,draftImages,draftOrigin,draftEvidence,alternatives,summary); }
    NotebookAiConversation attach(NotebookAiAttachment image) {
        List<NotebookAiAttachment> images=new ArrayList<>(draftImages); images.add(image);
        return new NotebookAiConversation(messages,draft,images,draftOrigin,draftEvidence,alternatives,summary);
    }
    NotebookAiConversation removeImage(int index) {
        List<NotebookAiAttachment> images=new ArrayList<>(draftImages); images.remove(index);
        return new NotebookAiConversation(messages,draft,images,draftOrigin,draftEvidence,alternatives,summary);
    }
    NotebookAiConversation question(String text) {
        if (awaitingReply()) throw new IllegalArgumentException("Retry the last message or start a new chat");
        String content=text.trim();
        if (content.isEmpty()&&(!draftImages.isEmpty()||!draftEvidence.isEmpty())) content="Please help me with the attached material.";
        List<Message> next=new ArrayList<>(messages); next.add(new Message("user",content,draftImages,draftOrigin,draftEvidence));
        return new NotebookAiConversation(next,"",Collections.emptyList(),"","",alternatives,summary);
    }
    NotebookAiConversation answer(String text) {
        return answer(text,"");
    }
    NotebookAiConversation answer(String text,String model) {
        return answer(text,model,"");
    }
    NotebookAiConversation answer(String text,String model,String evidence) {
        return answer(text,model,evidence,NotebookAiUsage.UNKNOWN);
    }
    NotebookAiConversation answer(String text,String model,String evidence,NotebookAiUsage usage) {
        if (!awaitingReply()) throw new IllegalArgumentException("No chat message is awaiting a reply");
        return append(new Message("assistant",text,Collections.emptyList(),model,boundedEvidence(text,evidence),usage));
    }
    private NotebookAiConversation append(Message message) {
        List<Message> next=new ArrayList<>(messages); next.add(message); return new NotebookAiConversation(next,draft,draftImages,draftOrigin,draftEvidence,alternatives,summary);
    }
    NotebookAiConversation toolDraft(String text,String origin,String evidence) {
        return new NotebookAiConversation(messages,text,draftImages,origin,evidence,alternatives,summary);
    }
    NotebookAiConversation summarized(NotebookAiContext.Summary value){
        return new NotebookAiConversation(messages,draft,draftImages,draftOrigin,draftEvidence,alternatives,value);
    }
    NotebookAiConversation summaryRequest(int through,String instruction){
        List<Message> input=new ArrayList<>(summary.prefix);
        input.addAll(messages.subList(summary.through,through));
        input.add(new Message("user",instruction));
        return new NotebookAiConversation(input,"");
    }
    // The UI preflight uses immutable, already measured messages. Leave constructing
    // the provider text (including any retrieved evidence) to the network worker.
    void validateInput(NotebookAiConfig config)throws IOException{
        List<Message> active=messages.subList(summary.through,messages.size());
        NotebookAiClient.validateAttachments(config,active);
        config.specs.validateInput(active,config.specs.replyBudget(config.provider),contextTokens);
    }
    List<Message> requestMessages() {
        List<Message> result=new ArrayList<>(summary.prefix);
        for(Message m:messages.subList(summary.through,messages.size())) {
            if(m.evidence.isEmpty()&&!m.usage.reported()&&m.origin.isEmpty()){result.add(m);continue;}
            String evidence=boundedEvidence(m.content,m.evidence);
            String content=evidence.isEmpty()?m.content:m.content+SOURCE_NOTE+evidence;
            result.add(new Message(m.role,content,m.images));
        }
        return result;
    }
    private static String boundedEvidence(String text,String evidence) {
        int room=MAX_MESSAGE_BYTES-bytes(text).length-bytes(SOURCE_NOTE).length;
        if(evidence.isEmpty()||room<=0)return "";
        if(bytes(evidence).length<=room)return evidence;
        StringBuilder result=new StringBuilder();
        for(String line:evidence.split("\n",-1)){
            room-=bytes(line).length+1;
            if(room<0)break;
            if(result.length()>0)result.append('\n');
            result.append(line);
        }
        return result.toString().trim();
    }
    private NotebookAiConversation withAlternatives(List<NotebookAiConversation> paths) {
        return new NotebookAiConversation(messages,draft,draftImages,draftOrigin,draftEvidence,paths,summary);
    }
    NotebookAiConversation fork(int question,boolean regenerate) {
        if(question<0||question>=messages.size()||question%2!=0)throw new IllegalArgumentException("Choose a question");
        if(alternatives.size()>=31)throw new IllegalArgumentException("This chat has reached 32 branches");
        List<NotebookAiConversation> paths=new ArrayList<>(alternatives);
        paths.add(withAlternatives(Collections.emptyList()));
        Message m=messages.get(question);
        NotebookAiConversation branch=new NotebookAiConversation(messages.subList(0,question+(regenerate?1:0)),
            regenerate?"":m.content,regenerate?Collections.emptyList():m.images,regenerate?"":m.origin,regenerate?"":m.evidence,paths,
            question>=summary.through?summary:NotebookAiContext.Summary.EMPTY);
        return branch;
    }
    NotebookAiConversation switchBranch(int index) {
        List<NotebookAiConversation> paths=new ArrayList<>(alternatives);
        NotebookAiConversation branch=paths.remove(index);
        paths.add(withAlternatives(Collections.emptyList()));
        return branch.withAlternatives(paths);
    }
    NotebookAiConversation markReadAloud(int index,String source) {
        if(index<0||index>=messages.size())return this;
        Message old=messages.get(index);
        if(!old.role.equals("assistant")||old.origin.contains(source))return this;
        Message spoken=new Message(old.role,old.content,old.images,
            (old.origin.isEmpty()?"":old.origin+" · ")+source,old.evidence,old.usage);
        List<NotebookAiConversation> branches=new ArrayList<>(alternatives);
        for(int i=0;i<branches.size();i++){
            NotebookAiConversation branch=branches.get(i);
            if(branch.messages.size()>index&&branch.messages.get(index)==old)
                branches.set(i,branch.replaceTurn(index,spoken,branch.alternatives));
        }
        return replaceTurn(index,spoken,branches);
    }
    private NotebookAiConversation replaceTurn(int index,Message turn,List<NotebookAiConversation> branches) {
        List<Message> path=new ArrayList<>(messages);
        path.set(index,turn);
        return new NotebookAiConversation(path,draft,draftImages,draftOrigin,draftEvidence,branches,summary);
    }
    String lastAnswer() {
        for (int i=messages.size()-1;i>=0;i--) if (messages.get(i).role.equals("assistant")) return messages.get(i).content;
        return "";
    }
    static byte[] bytes(String text) { return text.getBytes(StandardCharsets.UTF_8); }
    private static File file(File directory, String profile) {
        if (!profile.matches("[a-f0-9]{64}")) throw new IllegalArgumentException("Invalid AI profile");
        return new File(directory,"ai-chat-"+profile+".bin");
    }
    static NotebookAiConversation read(File directory,String profile) throws IOException {
        File file=file(directory,profile);
        if (!file.exists()) return new NotebookAiConversation();
        if (file.length()>MAX_SNAPSHOT_BYTES) throw new IOException("Saved AI chat exceeds its size limit");
        return fromSnapshot(Files.readAllBytes(file.toPath()));
    }
    static NotebookAiConversation fromSnapshot(byte[] data) throws IOException {
        if (data.length>MAX_SNAPSHOT_BYTES) throw new IOException("Saved AI chat exceeds its size limit");
        try (DataInputStream in=new DataInputStream(new ByteArrayInputStream(data))) {
            int version=in.readInt();
            if (version<0x53414931||version>0x53414936) throw new IOException("Unrecognized saved AI chat");
            long expected=in.readLong(); CRC32 crc=new CRC32(); crc.update(data,12,data.length-12);
            if (expected!=crc.getValue()) throw new IOException("Saved AI chat is damaged");
            if(version>=0x53414934){
                int branches=in.readInt(); if(branches<0||branches>31)throw new IOException("Invalid branch count");
                List<NotebookAiConversation> paths=new ArrayList<>();
                List<Message> nodes=new ArrayList<>();
                List<NotebookAiAttachment> files=new ArrayList<>();
                for(int b=0;b<branches;b++)paths.add(readPath(in,nodes,files,version));
                NotebookAiConversation current=readPath(in,nodes,files,version).withAlternatives(paths);
                if(in.read()!=-1)throw new IOException("Unexpected branch data");
                return current;
            }
            int count=in.readInt(); if (count<0||count>MAX_TOTAL_BYTES/TURN_OVERHEAD) throw new IOException("Invalid AI chat length");
            List<Message> messages=new ArrayList<>();
            for (int i=0;i<count;i++) {
                String role=in.readBoolean()?"user":"assistant",content=readText(in);
                messages.add(new Message(role,content,version!=0x53414931?readImages(in,version):Collections.emptyList()));
            }
            String draft=readText(in);
            NotebookAiConversation value=new NotebookAiConversation(messages,draft,version!=0x53414931?readImages(in,version):Collections.emptyList());
            if (in.read()!=-1) throw new IOException("Unexpected saved AI chat data");
            return value;
        } catch (EOFException error) { throw new IOException("Saved AI chat is incomplete",error); }
        catch (IllegalArgumentException error) { throw new IOException("Saved AI chat is damaged",error); }
    }
    // Routes through the same prefix share message and attachment records on disk.
    private static NotebookAiConversation readPath(DataInputStream in,List<Message> nodes,List<NotebookAiAttachment> files,int version)throws IOException {
        int count=in.readInt();
        if(count<0||count>MAX_TOTAL_BYTES/TURN_OVERHEAD)throw new IOException("Invalid branch length");
        List<Message> messages=new ArrayList<>();
        for(int i=0;i<count;i++){
            int id=reference(in,nodes.size());
            if(id==nodes.size()){
                String content=readText(in),origin=readText(in),evidence=readText(in);
                nodes.add(new Message(i%2==0?"user":"assistant",content,readFiles(in,files),origin,evidence,
                    version>=0x53414935?NotebookAiUsage.read(in):NotebookAiUsage.UNKNOWN));
            }
            messages.add(nodes.get(id));
        }
        String draft=readText(in),origin=readText(in),evidence=readText(in);
        List<NotebookAiAttachment> images=readFiles(in,files);
        NotebookAiContext.Summary summary=version>=0x53414936
            ?new NotebookAiContext.Summary(in.readInt(),readText(in),NotebookAiUsage.read(in)):NotebookAiContext.Summary.EMPTY;
        return new NotebookAiConversation(messages,draft,images,origin,evidence,Collections.emptyList(),summary);
    }
    private static int reference(DataInputStream in,int size)throws IOException {
        int id=in.readInt();
        if(id<0||id>size)throw new IOException("Invalid chat branch reference");
        return id;
    }
    private static List<NotebookAiAttachment> readFiles(DataInputStream in,List<NotebookAiAttachment> files)throws IOException {
        int count=in.readInt();
        if(count<0||count>NotebookAiAttachment.MAX_PER_MESSAGE)throw new IOException("Invalid attachment count");
        List<NotebookAiAttachment> images=new ArrayList<>();
        for(int i=0;i<count;i++){
            int id=reference(in,files.size());
            if(id==files.size()){
                String name=readText(in);int length=in.readInt();
                if(length<1||length>NotebookAiAttachment.MAX_PDF_BYTES||length>in.available())throw new IOException("Invalid attachment size");
                byte[] bytes=new byte[length];in.readFully(bytes);files.add(new NotebookAiAttachment(name,bytes));
            }
            images.add(files.get(id));
        }
        return images;
    }
    private static <T> boolean newReference(DataOutputStream out,T value,IdentityHashMap<T,Integer> index)throws IOException {
        Integer id=index.get(value);
        if(id!=null){out.writeInt(id);return false;}
        out.writeInt(index.size());index.put(value,index.size());return true;
    }
    private static void writeFiles(DataOutputStream out,List<NotebookAiAttachment> images,IdentityHashMap<NotebookAiAttachment,Integer> files)throws IOException {
        out.writeInt(images.size());
        for(NotebookAiAttachment file:images)if(newReference(out,file,files)){
            writeText(out,file.name);out.writeInt(file.byteCount());out.write(file.bytes());
        }
    }
    private static void writePath(DataOutputStream out,NotebookAiConversation chat,IdentityHashMap<Message,Integer> nodes,
                                  IdentityHashMap<NotebookAiAttachment,Integer> files,int version)throws IOException {
        out.writeInt(chat.messages.size());
        for(Message m:chat.messages)if(newReference(out,m,nodes)){
            writeText(out,m.content);writeText(out,m.origin);writeText(out,m.evidence);writeFiles(out,m.images,files);
            if(version>=0x53414935)m.usage.write(out);
        }
        writeText(out,chat.draft);writeText(out,chat.draftOrigin);writeText(out,chat.draftEvidence);writeFiles(out,chat.draftImages,files);
        if(version>=0x53414936){
            out.writeInt(chat.summary.through);
            writeText(out,chat.summary.text);
            chat.summary.usage.write(out);
        }
    }
    static void write(File directory,String profile,NotebookAiConversation chat) throws IOException {
        publish(file(directory,profile),snapshot(chat));
    }
    static byte[] snapshot(NotebookAiConversation chat) throws IOException {
        boolean compacted=chat.summary.through>0||chat.alternatives.stream().anyMatch(path->path.summary.through>0);
        boolean withUsage=compacted||chat.messages.stream().anyMatch(m->m.usage.reported())
            ||chat.alternatives.stream().anyMatch(path->path.messages.stream().anyMatch(m->m.usage.reported()));
        boolean branched=withUsage||!chat.alternatives.isEmpty()||!chat.draftOrigin.isEmpty()||!chat.draftEvidence.isEmpty()
                ||chat.messages.stream().anyMatch(m->!m.origin.isEmpty()||!m.evidence.isEmpty());
        boolean newFormat=false;int attachmentBytes=0;
        for(NotebookAiAttachment value:chat.draftImages){newFormat|=!value.isImage();attachmentBytes+=value.byteCount();}
        for(Message message:chat.messages)for(NotebookAiAttachment value:message.images){newFormat|=!value.isImage();attachmentBytes+=value.byteCount();}
        newFormat|=attachmentBytes>8*1024*1024;
        int version=compacted?0x53414936:withUsage?0x53414935:branched?0x53414934:newFormat?0x53414933:0x53414932;
        ByteArrayOutputStream body=new ByteArrayOutputStream();
        try (DataOutputStream out=new DataOutputStream(body)) {
            if(branched){
                IdentityHashMap<Message,Integer> nodes=new IdentityHashMap<>();
                IdentityHashMap<NotebookAiAttachment,Integer> files=new IdentityHashMap<>();
                out.writeInt(chat.alternatives.size());
                for(NotebookAiConversation path:chat.alternatives){
                    writePath(out,path,nodes,files,version);
                    if(body.size()>MAX_SNAPSHOT_BYTES-12)throw new IOException("Chat branches exceed the storage limit");
                }
                writePath(out,chat,nodes,files,version);
                if(body.size()>MAX_SNAPSHOT_BYTES-12)throw new IOException("Chat branches exceed the storage limit");
            }else{
            out.writeInt(chat.messages.size());
            for (Message message:chat.messages) { out.writeBoolean(message.role.equals("user")); writeText(out,message.content); writeImages(out,message.images); }
            writeText(out,chat.draft); writeImages(out,chat.draftImages);
            }
        }
        byte[] data=body.toByteArray(); CRC32 crc=new CRC32(); crc.update(data);
        ByteArrayOutputStream result=new ByteArrayOutputStream();
        try (DataOutputStream out=new DataOutputStream(result)) {
            out.writeInt(version); out.writeLong(crc.getValue()); out.write(data);
        }
        return result.toByteArray();
    }
    static void publish(File target,byte[] data) throws IOException {
        File temporary=new File(target.getParentFile(),target.getName()+".tmp");
        try {
            try (FileOutputStream stream=new FileOutputStream(temporary); DataOutputStream out=new DataOutputStream(stream)) {
                out.write(data); out.flush(); stream.getFD().sync();
            }
            try { Files.move(temporary.toPath(),target.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING); }
            catch (AtomicMoveNotSupportedException error) { Files.move(temporary.toPath(),target.toPath(),StandardCopyOption.REPLACE_EXISTING); }
        } finally { Files.deleteIfExists(temporary.toPath()); }
    }
    private static void writeText(DataOutputStream out,String text) throws IOException {
        byte[] data=bytes(text); out.writeInt(data.length); out.write(data);
    }
    private static void writeImages(DataOutputStream out,List<NotebookAiAttachment> images) throws IOException {
        out.writeInt(images.size());
        for (NotebookAiAttachment image:images) { writeText(out,image.name); byte[] data=image.bytes(); out.writeInt(data.length); out.write(data); }
    }
    private static List<NotebookAiAttachment> readImages(DataInputStream in,int version) throws IOException {
        int count=in.readInt();
        if (count<0||count>NotebookAiAttachment.MAX_PER_MESSAGE) throw new IOException("Invalid AI image count");
        List<NotebookAiAttachment> images=new ArrayList<>();
        for (int i=0;i<count;i++) {
            String name=readText(in); int length=in.readInt();
            if (length<1||length>(version==0x53414932?NotebookAiAttachment.MAX_BYTES:NotebookAiAttachment.MAX_PDF_BYTES)) throw new IOException("Invalid AI attachment size");
            byte[] data=new byte[length]; in.readFully(data); NotebookAiAttachment value=new NotebookAiAttachment(name,data);
            if(version==0x53414932&&!value.isImage())throw new IOException("Invalid legacy AI image");images.add(value);
        }
        return images;
    }
    private static String readText(DataInputStream in) throws IOException {
        int length=in.readInt(); if (length<0||length>MAX_MESSAGE_BYTES) throw new IOException("Invalid AI chat message length");
        byte[] data=new byte[length]; in.readFully(data);
        String text=new String(data,StandardCharsets.UTF_8);
        if (!Arrays.equals(data,bytes(text))) throw new IOException("Invalid AI chat text encoding");
        return text;
    }
}
