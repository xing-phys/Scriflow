package org.eink.inkprobe.notebook;

import java.io.*;
import java.net.*;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import org.json.JSONObject;

public final class NotebookAiUnifiedTest {
    static int checks;
    static void check(boolean ok,String description){if(!ok)throw new AssertionError(description);checks++;}
    static final class Fixture extends HttpURLConnection {
        final byte[] reply;
        final ByteArrayOutputStream body=new ByteArrayOutputStream();
        Fixture(URL url,byte[] reply){super(url);this.reply=reply;}
        public int getResponseCode(){return 200;}
        public OutputStream getOutputStream(){return body;}
        public InputStream getInputStream(){return new ByteArrayInputStream(reply);}
        public boolean usingProxy(){return false;}
        public void connect(){}
        public void disconnect(){}
    }
    static void tools()throws Exception{
        List<Fixture> calls=new ArrayList<>();
        NotebookAiTools tools=new NotebookAiTools(url->{
            String response;
            switch(url.getPath()){
                case "/v1/tools/search":response="{\"results\":[{\"title\":\"Paper\",\"url\":\"https://example.org/paper\",\"summary\":\"Evidence\"}]}";break;
                case "/v1/tools/fetch":response="{\"title\":\"Paper\",\"content\":\"Article body\"}";break;
                case "/v1/tools/asr":response="{\"text\":\"Draft only\"}";break;
                case "/v1/tools/tts":response="abcd";break;
                case "/v1/tools/ocr":response="{\"pages\":[{\"text\":\"Page text\"}]}";break;
                default:throw new AssertionError(url);
            }
            Fixture result=new Fixture(url,response.getBytes(StandardCharsets.UTF_8));calls.add(result);return result;
        });
        NotebookAiClient.Cancellation cancel=new NotebookAiClient.Cancellation();
        String key="tool-account";
        String sources=tools.retrieve(true,"query",key,cancel);
        check(sources.contains("https://example.org/paper")&&sources.contains("Evidence"),"search retains URL and evidence");
        check(new JSONObject(calls.get(0).body.toString("UTF-8")).getString("query").equals("query"),"search receives only query");
        check(tools.retrieve(false,"https://example.org/paper",key,cancel).contains("Article body"),"fetch returns page text");
        check(tools.transcribe(new byte[]{1,0,2,0},key,cancel).equals("Draft only"),"transcript returned for editing");
        check(calls.get(2).body.toString("ISO-8859-1").contains("RIFF"),"ASR receives WAV multipart");
        ByteBuffer audio=ByteBuffer.wrap(tools.speak("answer",key,cancel)).order(ByteOrder.LITTLE_ENDIAN);
        check(audio.getInt(24)==24000&&audio.getInt(40)==4,"read-aloud PCM wrapped as 24 kHz mono");
        check(tools.recognize("page.pdf",new byte[]{1},key,cancel).contains("Page text"),"recognized file pages kept");
        for(Fixture c:calls)check(c.getURL().getHost().equals("api.deepseek.com")&&!c.getInstanceFollowRedirects()
            &&c.getRequestProperty("Authorization").equals("Bearer "+key),"tool uses official origin and independent account");
    }
    static void history()throws Exception{
        File directory=Files.createTempDirectory("unified-chat-").toFile();
        NotebookAiConfig a=new NotebookAiConfig(NotebookAiConfig.Provider.OPENAI,"https://api.openai.com/v1","model-a","model-a-key");
        NotebookAiConfig b=new NotebookAiConfig(NotebookAiConfig.Provider.CUSTOM,"https://second.example/v1","model-b","model-b-key");
        List<String> seen=new ArrayList<>();
        NotebookAiSession.Transport network=(config,chat,cancel)->{
            seen.add(config.apiKey);
            check(chat.requestMessages().get(0).content.contains("https://example.org"),"sources reach selected provider on every branch");
            return new NotebookAiClient.Reply("Answer from "+config.model,false);
        };
        NotebookAiSession session=new NotebookAiSession(directory,a,Runnable::run,()->{},Runnable::run,Runnable::run,network);
        session.load();String id=session.id;
        session.updateChat(session.chat.toolDraft("Question","Dictation · DeepSeek","Web search · DeepSeek\nhttps://example.org"));
        check(seen.isEmpty(),"editing tool-enriched draft makes no model request");
        session.send("Edited question");
        session.config=b;session.updateChat(session.chat);
        session.send("Follow up");
        check(seen.equals(Arrays.asList("model-a-key","model-b-key")),"model switch changes only reply billing");
        session.updateChat(session.chat.fork(0,true));session.send("");
        check(session.id.equals(id)&&session.chat.messages.size()==2,"regeneration stays in conversation");
        NotebookAiSession restored=new NotebookAiSession(directory,b,id,Runnable::run,()->{},Runnable::run,Runnable::run,network);
        restored.load();check(restored.loaded&&!restored.loadFailed,"reopened branched chat");
        check(restored.chat.messages.get(1).origin.contains("model-b"),"alternate model attribution restored");
        restored.updateChat(restored.chat.switchBranch(0));
        check(restored.chat.messages.size()==4&&restored.chat.messages.get(1).origin.contains("model-a"),"original exchange restored intact");
        restored.updateChat(restored.chat.fork(0,false));
        check(restored.chat.draft.equals("Edited question")&&restored.chat.draftEvidence.contains("https://example.org"),"editing restores original sources and draft");
        check(NotebookAiHistory.list(directory,Arrays.asList(a,b)).size()==1,"one history entry across models and branches");
        String bytes=new String(NotebookAiConversation.snapshot(restored.chat),StandardCharsets.ISO_8859_1);
        check(!bytes.contains("model-a-key")&&!bytes.contains("model-b-key"),"credentials excluded from history");
    }
    public static void main(String[] args)throws Exception{tools();history();System.out.println("NotebookAiUnified: "+checks+" assertions passed.");}
}
