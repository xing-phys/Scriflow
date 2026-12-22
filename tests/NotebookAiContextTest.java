package org.eink.inkprobe.notebook;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.function.*;
import org.eink.inkprobe.notebook.NotebookAiConversation.Message;
import org.eink.inkprobe.notebook.NotebookAiClient.Cancellation;
import org.eink.inkprobe.notebook.NotebookAiClient.Reply;

/** Exercise real session checkpoints and cache prefixes without sending user data. */
public final class NotebookAiContextTest {
    private static int checks;
    private static void check(boolean ok,String label){if(!ok)throw new AssertionError(label);checks++;}
    private static final String SUMMARY="The diffusion constant is 2. Test the next Fourier mode.";
    private static final String BLOCK=String.join("",Collections.nCopies(24,"Diffusion in the chain. "));
    private static final NotebookAiConfig CONFIG=config(4000);
    private static NotebookAiConfig config(int limit){
        NotebookAiModel model=new NotebookAiModel("physics").edit(limit,0,0,0,-1,"","");
        return new NotebookAiConfig(NotebookAiConfig.Provider.OPENAI,"https://api.openai.com/v1",model.id,"test-key",model);
    }
    private static NotebookAiConversation sample(int count){
        NotebookAiConversation chat=new NotebookAiConversation();
        for(int i=0;i<count;i++)chat=chat.question("question "+i+" "+BLOCK).answer("answer "+i+" "+BLOCK);
        return chat;
    }
    private static final class Fake implements NotebookAiSession.Transport {
        final List<List<Message>> summaries=new ArrayList<>(),answers=new ArrayList<>();
        boolean fail,truncate,failAnswer;
        int web;
        public Reply complete(NotebookAiConfig config,NotebookAiConversation request,Cancellation cancel)throws IOException{
            check(config.provider==CONFIG.provider&&config.apiKey.equals(CONFIG.apiKey),"same selected account");
            summaries.add(request.requestMessages());
            if(fail)throw new IOException("summary unavailable");
            return new Reply(SUMMARY,truncate,"",new NotebookAiUsage(1200,20,800,-1));
        }
        public Reply stream(NotebookAiConfig config,NotebookAiConversation chat,Cancellation cancel,Consumer<String> progress)throws IOException{
            answers.add(chat.requestMessages());
            if(failAnswer)throw new IOException("test interruption");
            return new Reply("model reply",false);
        }
        public Reply web(NotebookAiConfig config,NotebookAiConversation chat,Cancellation cancel,Consumer<String> progress,
                         NotebookAiSearch.Lookup lookup,BiConsumer<String,String> update)throws IOException{
            web++;
            return stream(config,chat,cancel,progress);
        }
    }
    static void automatic(File root)throws Exception{
        Fake fake=new Fake();
        NotebookAiSession session=new NotebookAiSession(root,CONFIG,Runnable::run,()->{},Runnable::run,Runnable::run,fake);
        session.load();
        session.updateChat(sample(7));
        session.webSearch=(q,c)->{throw new AssertionError("summary cannot issue web searches");};
        session.send("new question");
        check(!session.busy&&fake.summaries.size()==1&&fake.answers.size()==1&&fake.web==1,"one summary then one answer");
        List<Message> condensed=fake.summaries.get(0),sent=fake.answers.get(0);
        check(condensed.size()==9&&condensed.get(7).content.startsWith("answer 3")
            &&condensed.get(8).content.startsWith("Summarize"),"only old turns and instruction reach summary");
        check(sent.size()==9&&sent.get(1).content.equals(SUMMARY)&&sent.get(2).content.startsWith("question 4")
            &&sent.get(8).content.equals("new question"),"summary, three recent exchanges and pending question");
        NotebookAiConversation saved=NotebookAiHistory.read(root,session.id).chat;
        check(saved.messages.size()==16&&saved.messages.get(0).content.contains(BLOCK.trim())&&saved.summary.through==8
            &&saved.summary.usage.cached==800&&saved.contextTokens==NotebookAiContext.estimate(saved.requestMessages()),
            "original transcript, summary and counters survive reload");
        session.close();
        NotebookAiSession next=new NotebookAiSession(root,CONFIG,session.id,Runnable::run,()->{},Runnable::run,Runnable::run,fake);
        next.load();next.send("next");
        check(fake.summaries.size()==1&&fake.answers.size()==2,"reopening does not recompute the summary");
        List<Message> following=fake.answers.get(1);
        for(int i=0;i<sent.size();i++)check(following.get(i).role.equals(sent.get(i).role)
            &&following.get(i).content.equals(sent.get(i).content),"unchanged prefix "+i);
        NotebookAiConversation branch=next.chat.fork(2,false);
        check(branch.summary.through==0&&branch.requestMessages().size()==2,"editing before summary cannot see later information");
        branch=NotebookAiConversation.fromSnapshot(NotebookAiConversation.snapshot(branch)).switchBranch(0);
        check(branch.summary.through==8&&branch.fork(8,true).summary.through==8,"summary stays with its own branch and shared prefix");
        next.compact();
        check(fake.summaries.get(1).get(1).content.equals(SUMMARY)&&next.chat.summary.through>8
            &&fake.answers.size()==2,"next compaction reuses the previous summary and excludes archived turns");
        next.close();
    }
    static void manual(File root)throws Exception{
        Fake fake=new Fake();
        NotebookAiSession session=new NotebookAiSession(root,config(0),Runnable::run,()->{},Runnable::run,Runnable::run,fake);
        session.load();
        NotebookAiAttachment pdf=new NotebookAiAttachment("original.pdf",NotebookAiConversation.bytes("%PDF-1.4 /Type/Page /Type /Page %%EOF"));
        NotebookAiConversation chat=new NotebookAiConversation().attach(pdf).question("read").answer("data","model","cited paper");
        for(int i=0;i<4;i++)chat=chat.question("more "+BLOCK).answer("reply");
        session.updateChat(chat);
        session.send("follow up");
        check(fake.summaries.isEmpty()&&fake.answers.size()==1,"unknown limit does not trigger paid compaction");
        session.updateChat(session.chat.toolDraft("draft secret","origin","draft evidence").attach(pdf));
        session.compact();
        check(fake.summaries.size()==1&&fake.answers.size()==1&&session.chat.summary.through==6,"manual summary without model limit");
        List<Message> request=fake.summaries.get(0);
        check(request.get(0).images.get(0)==pdf&&request.get(1).content.contains("cited paper")
            &&request.stream().noneMatch(m->m.content.contains("draft")),"summary includes selected historical sources, excludes draft");
        NotebookAiConversation saved=NotebookAiHistory.read(root,session.id).chat;
        check(saved.draft.equals("draft secret")&&saved.draftEvidence.equals("draft evidence")&&saved.draftImages.size()==1
            &&saved.messages.get(0).images.size()==1&&saved.requestMessages().stream().allMatch(m->m.images.isEmpty()),
            "draft and original file remain local after compaction");
        check(saved.contextTokens<chat.contextTokens&&saved.draftTokens>=4000&&pdf.tokens==4000,"PDF page estimates affect active input");
        session.close();
    }
    static void boundaries(File root)throws Exception{
        Fake fake=new Fake();
        NotebookAiSession session=new NotebookAiSession(root,CONFIG,Runnable::run,()->{},Runnable::run,Runnable::run,fake);
        session.load();
        session.updateChat(sample(9));
        check(session.chat.contextTokens>NotebookAiContext.limit(CONFIG),"fixture exceeds model window");
        session.send("Recover");
        check(fake.answers.size()==1&&session.chat.summary.through==12&&session.chat.contextTokens<NotebookAiContext.limit(CONFIG),
            "compact an over-budget conversation while preserving three recent exchanges");
        session.updateChat(sample(23).draft("keep draft"));
        session.send("keep draft");
        check(!session.chat.awaitingReply()&&session.chat.draft.equals("keep draft")&&fake.summaries.size()==1,
            "a smaller model requiring multiple summaries cannot initiate a chain of paid requests");
        session.compact();
        check(session.chat.summary.through>0&&session.chat.summary.through<46&&session.chat.draft.equals("keep draft")
            &&fake.summaries.size()==2,"manual compaction takes a bounded chunk of oversized history");
        session.updateChat(new NotebookAiConversation().question("Hi").answer("Hi"));
        session.compact();
        check(fake.summaries.size()==2&&!session.busy,"skip an exchange too short to benefit");
        NotebookAiAttachment pdf=new NotebookAiAttachment("paper.pdf",NotebookAiConversation.bytes("%PDF-1.4 /Type/Page %%EOF"));
        session.updateChat(new NotebookAiConversation().attach(pdf).question("Read").answer(BLOCK+BLOCK));
        session.send("Describe Figure 1");
        check(fake.summaries.size()==2&&fake.answers.get(1).get(0).images.get(0)==pdf,
            "immediate follow-up keeps the most recent file when it fits");
        session.close();
    }
    static void recovery(File root)throws Exception{
        Fake fake=new Fake();
        NotebookAiSession session=new NotebookAiSession(root,CONFIG,Runnable::run,()->{},Runnable::run,Runnable::run,fake);
        session.load();session.updateChat(sample(7));
        fake.fail=true;session.send("pending question");
        check(fake.answers.isEmpty()&&!session.busy&&session.chat.awaitingReply()&&session.chat.summary.through==0
            &&NotebookAiHistory.read(root,session.id).chat.messages.size()==15,"failed summary preserves pending question");
        fake.fail=false;fake.truncate=true;session.send("");
        check(fake.answers.isEmpty()&&session.chat.summary.through==0,"truncated summary never replaces context");
        fake.truncate=false;fake.failAnswer=true;session.send("");
        check(NotebookAiHistory.read(root,session.id).chat.summary.through>0&&session.chat.awaitingReply(),"summary committed before answer");
        fake.failAnswer=false;session.send("");
        check(fake.summaries.size()==3&&!session.chat.awaitingReply(),"reply retry reuses the saved checkpoint");
        String tooLong=String.join("",Collections.nCopies(4000,"中"));
        session.draft(tooLong);session.send(tooLong);
        check(session.chat.draft.equals(tooLong)&&fake.summaries.size()==3&&!session.busy,"oversized question stays editable without extra calls");
        session.close();

        ArrayDeque<Runnable> network=new ArrayDeque<>();
        NotebookAiSession stopped=new NotebookAiSession(root,CONFIG,Runnable::run,()->{},Runnable::run,network::add,fake);
        stopped.load();stopped.updateChat(sample(7).draft("unsent"));stopped.compact();stopped.stop();
        network.remove().run();
        check(fake.summaries.size()==3&&stopped.chat.draft.equals("unsent")&&stopped.chat.summary.through==0
            &&!stopped.busy&&!stopped.chat.awaitingReply(),"stop cancels manual work without consuming draft");
        stopped.close();
    }
    public static void main(String[] args)throws Exception{
        Path root=Files.createTempDirectory("chat-context-");
        try{
            check(NotebookAiContext.text("a sentence with spaces")<15&&NotebookAiContext.text("中文")>=2,"script-aware text estimate");
            check(NotebookAiContext.limit(CONFIG)==3000,"reply reserve deducted once");
            automatic(root.toFile());manual(root.toFile());boundaries(root.toFile());recovery(root.toFile());
        }finally{
            try(java.util.stream.Stream<Path> files=Files.walk(root)){
                for(Path file:(Iterable<Path>)files.sorted(Comparator.reverseOrder())::iterator)Files.delete(file);
            }
        }
        System.out.println("NotebookAiContext: "+checks+" assertions passed (compaction, cache stability, attachments, branches, recovery).");
    }
}
