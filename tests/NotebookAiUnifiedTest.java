package org.eink.inkprobe.notebook;

import java.io.*;
import java.net.*;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import org.json.JSONArray;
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
                case "/v1/tools/asr":response="{\"text\":\"Draft only\"}";break;
                case "/v1/tools/tts":response="abcd";break;
                case "/v1/tools/ocr":response="{\"pages\":[{\"text\":\"Page text\"}]}";break;
                default:throw new AssertionError(url);
            }
            Fixture result=new Fixture(url,response.getBytes(StandardCharsets.UTF_8));calls.add(result);return result;
        });
        NotebookAiClient.Cancellation cancel=new NotebookAiClient.Cancellation();
        String key="tool-account";
        String sources=NotebookAiTools.format(tools.search("query",key,cancel));
        check(sources.contains("https://example.org/paper")&&sources.contains("Evidence"),"search retains URL and evidence");
        check(new JSONObject(calls.get(0).body.toString("UTF-8")).getString("query").equals("query"),"search receives only query");
        check(tools.transcribe(new byte[]{1,0,2,0},key,cancel).equals("Draft only"),"transcript returned for editing");
        check(calls.get(1).body.toString("ISO-8859-1").contains("RIFF"),"ASR receives WAV multipart");
        ByteBuffer audio=ByteBuffer.wrap(tools.speak("answer",key,cancel)).order(ByteOrder.LITTLE_ENDIAN);
        check(audio.getInt(24)==24000&&audio.getInt(40)==4,"read-aloud PCM wrapped as 24 kHz mono");
        JSONObject speech=posted(calls.get(2));
        check("answer".equals(speech.getString("text"))&&!speech.has("messages")&&!speech.has("input")
            &&!speech.has("instructions")&&!speech.has("model"),"speech receives only the selected reply and playback options");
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
    private static JSONObject posted(Fixture connection)throws Exception{
        return new JSONObject(connection.body.toString("UTF-8"));
    }
    private static final String QUESTION="What happened in the latest DeepSeek update?";
    private static final String SOURCE="https://example.org/new";
    private static final String TOOL="scriflow_web_search";

    private static NotebookAiClient client(List<Fixture> requests,String... responses){
        ArrayDeque<String> queue=new ArrayDeque<>(Arrays.asList(responses));
        return new NotebookAiClient(url->{
            if(queue.isEmpty())throw new AssertionError("Unexpected network round");
            Fixture call=new Fixture(url,queue.remove().getBytes(StandardCharsets.UTF_8));
            requests.add(call);
            return call;
        });
    }
    private static String sse(JSONObject... choices){
        StringBuilder result=new StringBuilder();
        for(JSONObject choice:choices)result.append("data: ").append(new JSONObject().put("choices",new JSONArray().put(choice))).append("\n\n");
        return result.append("data: [DONE]\n\n").toString();
    }
    private static void nativeSearch()throws Exception{
        NotebookAiConfig config=new NotebookAiConfig(NotebookAiConfig.Provider.DEEPSEEK,"https://api.deepseek.com/v1","deepseek-flash","deep-key");
        List<Fixture> requests=new ArrayList<>();
        List<String> updates=new ArrayList<>(),partial=new ArrayList<>();
        JSONObject call=new JSONObject().put("id","one")
            .put("action",new JSONObject().put("type","search").put("queries",new JSONArray().put("latest DeepSeek update")));
        JSONObject start=new JSONObject().put("server_tool_event",new JSONObject().put("type","call_started").put("call",call));
        JSONObject answer=new JSONObject().put("delta",new JSONObject().put("content","Here is the update."));
        JSONObject citations=new JSONObject().put("annotations",new JSONArray().put(new JSONObject().put("type","url_citation")
            .put("url_citation",new JSONObject().put("url",SOURCE).put("title","Release announcement"))));
        JSONObject finish=new JSONObject().put("finish_reason","stop").put("delta",citations);
        NotebookAiSearch.Lookup unused=(query,cancel)->{throw new AssertionError("Native search must use the reply endpoint");};
        NotebookAiConversation chat=new NotebookAiConversation().question(QUESTION);
        NotebookAiClient.Reply result=client(requests,sse(start,answer,finish)).web(config,chat.messages,new NotebookAiClient.Cancellation(),
            partial::add,unused,(status,evidence)->updates.add(status+" "+evidence));
        check(posted(requests.get(0)).getJSONArray("tools").getJSONObject(0).getString("type").equals("deepseek_web_search"),
            "official Flash delegates search decisions to DeepSeek in the streamed reply request");
        check(posted(requests.get(0)).getBoolean("stream")&&requests.get(0).getRequestProperty("Authorization").equals("Bearer deep-key"),
            "native search uses the model account and keeps streaming");
        check(updates.stream().anyMatch(update->update.contains("Searching")&&update.contains("latest DeepSeek update")),
            "the streamed tool event presents the model's own query");
        check(partial.contains(result.text)&&result.evidence.contains("Cited sources")&&result.evidence.contains(SOURCE),
            "citations in the last stream chunk accompany the answer");
        NotebookAiConversation restored=NotebookAiConversation.fromSnapshot(NotebookAiConversation.snapshot(chat.answer(result.text,"DeepSeek",result.evidence)));
        check(restored.messages.get(1).evidence.equals(result.evidence)&&restored.requestMessages().get(1).content.contains(SOURCE),
            "reply sources survive reopening and follow-ups");
        result=client(new ArrayList<>(),sse(answer,new JSONObject().put("finish_reason","stop"))).web(config,chat.messages,
            new NotebookAiClient.Cancellation(),partial::add,unused,(status,evidence)->{throw new AssertionError("No search expected");});
        check(result.evidence.isEmpty(),"a model may answer directly with web search enabled");
        check(posted(requests.get(0)).getJSONObject("thinking").getString("type").equals("disabled"),
            "Automatic keeps the existing lightweight DeepSeek search mode");
        NotebookAiModel flash=config.specs.withDocumentedEfforts(config.provider,config.endpoint()).withEffort("max");
        NotebookAiConfig thinking=new NotebookAiConfig(config.provider,config.baseUrl,config.model,config.apiKey,flash);
        client(requests,sse(start,answer,finish)).web(thinking,restored.question("Why?").requestMessages(),
            new NotebookAiClient.Cancellation(),partial::add,unused,(status,evidence)->{});
        JSONObject deep=posted(requests.get(1));
        check(deep.getString("reasoning_effort").equals("max")&&deep.getJSONObject("thinking").getString("type").equals("enabled")
            &&deep.has("tools"),"explicit effort survives web search on a follow-up");
    }

    private static JSONObject function(String id,String query){
        return new JSONObject().put("id",id).put("type","function").put("function",
            new JSONObject().put("name",TOOL).put("arguments",new JSONObject().put("query",query).toString()));
    }
    private static String completion(JSONObject item){
        return new JSONObject().put("choices",new JSONArray().put(new JSONObject().put("message",item))).toString();
    }
    private static List<NotebookAiTools.SearchResult> found(){
        return Collections.singletonList(new NotebookAiTools.SearchResult("Release announcement",SOURCE,"Verified update"));
    }
    private static void externalSearch()throws Exception{
        NotebookAiConfig config=new NotebookAiConfig(NotebookAiConfig.Provider.CUSTOM,"https://gateway.example/v1","selected","reply-key");
        List<Fixture> requests=new ArrayList<>();
        List<String> queries=new ArrayList<>();
        JSONArray calls=new JSONArray().put(function("1","latest update")).put(function("2","latest update"))
            .put(function("3","previous release")).put(function("4","follow up")).put(function("5","past the limit"));
        String toolOnly=completion(new JSONObject().put("content",JSONObject.NULL).put("tool_calls",calls));
        String finalReply=completion(new JSONObject().put("content","Here is the verified update."));
        List<NotebookAiConversation.Message> turns=new NotebookAiConversation().question(QUESTION).messages;
        JSONObject counters=new JSONObject().put("prompt_tokens",330).put("prompt_cache_hit_tokens",200).put("completion_tokens",4);
        toolOnly=new JSONObject(toolOnly).put("usage",counters).toString();
        finalReply=new JSONObject(finalReply).put("usage",counters.put("prompt_tokens",550)).toString();
        NotebookAiClient.Reply reply=client(requests,toolOnly,finalReply).web(config,turns,new NotebookAiClient.Cancellation(),text->{},
            (query,cancel)->{queries.add(query);return found();},(status,evidence)->{});
        check(reply.usage.input==880&&reply.usage.cached==400&&reply.usage.output==8,"search totals include each model round once");
        check(queries.equals(Arrays.asList("latest update","previous release","follow up")),
            "only distinct, permitted model queries are sent to DeepSeek");
        JSONObject first=posted(requests.get(0)),next=posted(requests.get(1));
        JSONArray messages=next.getJSONArray("messages");
        check(first.getJSONArray("tools").getJSONObject(0).getJSONObject("function").getString("name").equals(TOOL)
            &&next.getString("tool_choice").equals("none"),"tool-calling model gets a bounded search function and a final answer round");
        check(messages.getJSONObject(3).getString("tool_call_id").equals("1")
            &&messages.getJSONObject(3).getString("content").contains("Verified update")
            &&messages.getJSONObject(7).getString("content").contains("Search limit"),"results and rejected lookups match the original function call IDs");
        check(requests.stream().allMatch(call->call.getRequestProperty("Authorization").equals("Bearer reply-key"))
            &&reply.evidence.contains(SOURCE),"the selected model answers and its sources are retained");
        requests.clear();
        try {
            client(requests,toolOnly).web(config,turns,new NotebookAiClient.Cancellation(),text->{},
                (query,cancel)->{cancel.cancel();return found();},(status,evidence)->{});
            throw new AssertionError("Cancelled search continued");
        }catch(InterruptedIOException expected){
            check(requests.size()==1,"cancelling a lookup prevents another paid model request");
        }
    }
    private static void otherProviders()throws Exception{
        List<NotebookAiConversation.Message> turns=new NotebookAiConversation().question(QUESTION).messages;
        List<Fixture> requests=new ArrayList<>();
        JSONObject args=new JSONObject().put("query","latest update");
        JSONObject signed=new JSONObject().put("type","thinking").put("thinking","search needed").put("signature","original");
        JSONArray claudeBlocks=new JSONArray().put(signed).put(new JSONObject().put("type","tool_use").put("id","ant-call")
            .put("name",TOOL).put("input",args));
        JSONObject claudeReply=new JSONObject().put("content",new JSONArray().put(new JSONObject().put("type","text").put("text","Claude answer")));
        NotebookAiConfig claude=new NotebookAiConfig(NotebookAiConfig.Provider.ANTHROPIC,"https://api.anthropic.com/v1","claude-test","model-key");
        client(requests,new JSONObject().put("content",claudeBlocks).toString(),claudeReply.toString()).web(claude,turns,
            new NotebookAiClient.Cancellation(),text->{},(q,c)->found(),(s,e)->{});
        JSONArray messages=posted(requests.get(1)).getJSONArray("messages");
        check(messages.getJSONObject(1).getJSONArray("content").getJSONObject(0).getString("signature").equals("original")
            &&messages.getJSONObject(2).getJSONArray("content").getJSONObject(0).getString("tool_use_id").equals("ant-call"),
            "Messages requests preserve thinking blocks and pair native tool results");
        requests.clear();
        JSONObject geminiCall=new JSONObject().put("thoughtSignature","gemini-original").put("functionCall",
            new JSONObject().put("id","google-call").put("name",TOOL).put("args",args));
        String googleStart=gemini(new JSONArray().put(geminiCall));
        String googleFinal=gemini(new JSONArray().put(new JSONObject().put("text","Gemini answer")));
        NotebookAiConfig google=new NotebookAiConfig(NotebookAiConfig.Provider.GEMINI,NotebookAiConfig.Provider.GEMINI.baseUrl,"gemini-test","model-key");
        client(requests,googleStart,googleFinal).web(google,turns,new NotebookAiClient.Cancellation(),text->{},(q,c)->found(),(s,e)->{});
        JSONArray contents=posted(requests.get(1)).getJSONArray("contents");
        check(requests.get(0).getURL().getPath().endsWith(":generateContent")
            &&contents.getJSONObject(1).getJSONArray("parts").getJSONObject(0).getString("thoughtSignature").equals("gemini-original")
            &&contents.getJSONObject(2).getJSONArray("parts").getJSONObject(0).getJSONObject("functionResponse").getString("id").equals("google-call"),
            "Gemini requests preserve thought signatures and native function call IDs");
    }
    private static String gemini(JSONArray parts){
        JSONObject model=new JSONObject().put("role","model").put("parts",parts);
        return new JSONObject().put("candidates",new JSONArray().put(new JSONObject().put("content",model))).toString();
    }
    public static void main(String[] args)throws Exception{
        tools();history();nativeSearch();externalSearch();otherProviders();
        System.out.println("NotebookAiUnified: "+checks+" assertions passed (DeepSeek tools, automatic search, limits, provenance and history).");
    }
}
