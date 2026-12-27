package org.eink.inkprobe.notebook;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.*;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import org.json.*;

/** Direct HTTPS requests; only explicitly appended selections are included with chat text. */
final class NotebookAiClient {
    static final String NOTE_MARKER = "<!--scriflow-note-->";
    static final String SYSTEM="You are a helpful assistant in Scriflow, a notebook app. Answer in well-structured Markdown. "
        +"Use headings, lists, tables and fenced code blocks where useful. Use $...$ for inline math and $$...$$ for display math. "
        +"When the user explicitly asks to add or write a reply or derivation to their notes, start the reply with "
        +NOTE_MARKER+" on its own line. Then give only the requested note as a few short, self-contained Markdown "
        +"sections with ## headings, one per editable box. Keep each equation with its explanation. "
        +"Scriflow handles placement after the user reviews it. Never claim a note was saved. "
        +"Match the user's language. You can see this chat and explicitly attached selections or notebooks, but cannot see other notebooks or PDFs.";
    interface Connections { HttpURLConnection open(URL url) throws IOException; }
    static final class Cancellation {
        private volatile boolean cancelled;
        private HttpURLConnection connection;
        synchronized void attach(HttpURLConnection value) throws IOException {
            if (cancelled) { value.disconnect(); throw new InterruptedIOException("AI request stopped"); }
            connection=value;
        }
        void cancel() {
            cancelled=true;
            final HttpURLConnection value;
            synchronized (this) { value=connection; connection=null; }
            if (value!=null) new Thread(value::disconnect,"ai-disconnect").start();
        }
        void check() throws InterruptedIOException { if (cancelled) throw new InterruptedIOException("AI request stopped"); }
        synchronized void release() { connection=null; }
    }
    static final class Reply {
        final String text,evidence;
        final boolean truncated;
        final NotebookAiUsage usage;
        Reply(String text,boolean truncated) { this(text,truncated,""); }
        Reply(String text,boolean truncated,String evidence) { this(text,truncated,evidence,NotebookAiUsage.UNKNOWN); }
        Reply(String text,boolean truncated,String evidence,NotebookAiUsage usage) {
            this.text=text; this.truncated=truncated; this.evidence=evidence; this.usage=usage;
        }
        Reply withEvidence(String value) { return new Reply(text,truncated,value,usage); }
        Reply withUsage(NotebookAiUsage value) { return new Reply(text,truncated,evidence,value); }
    }
    private final Connections connections;
    NotebookAiClient() { this(url->(HttpURLConnection)url.openConnection()); }
    NotebookAiClient(Connections connections) { this.connections=connections; }

    List<String> models(NotebookAiConfig config,Cancellation cancellation) throws IOException {
        List<NotebookAiModel> available=catalog(config,cancellation,false);
        if(available.isEmpty())throw new IOException("No available models were returned for this key");
        List<String> ids=new ArrayList<>();for(NotebookAiModel model:available)ids.add(model.id);return ids;
    }
    List<NotebookAiModel> catalog(NotebookAiConfig config,Cancellation cancellation)throws IOException{return catalog(config,cancellation,true);}
    private List<NotebookAiModel> catalog(NotebookAiConfig config,Cancellation cancellation,boolean nativeMetadata) throws IOException {
        if(config.provider==NotebookAiConfig.Provider.CHATGPT)
            return new ChatGptResponses(config,connections).models(cancellation);
        config.validateConnection(); TreeMap<String,NotebookAiModel> result=new TreeMap<>(); String cursor="";
        boolean gemini=nativeMetadata&&config.provider==NotebookAiConfig.Provider.GEMINI&&config.modelsEndpoint().equals("https://generativelanguage.googleapis.com/v1beta/openai/models");
        for (int page=0;page<10;page++) {
            cancellation.check();
            String query=cursor.isEmpty()?"":"?"+(gemini?"pageToken":config.provider==NotebookAiConfig.Provider.ANTHROPIC?"after_id":"after")+"="+URLEncoder.encode(cursor,"UTF-8");
            HttpURLConnection connection=connections.open(new URL((gemini?"https://generativelanguage.googleapis.com/v1beta/models":config.modelsEndpoint())+query));
            try {
                cancellation.attach(connection); connection.setRequestMethod("GET"); connection.setUseCaches(false);
                connection.setInstanceFollowRedirects(false); connection.setConnectTimeout(20000); connection.setReadTimeout(20000);
                connection.setRequestProperty("Accept","application/json");
                connection.setRequestProperty("Cache-Control","no-cache");
                if (!config.apiKey.isEmpty()) connection.setRequestProperty(gemini?"x-goog-api-key":"Authorization",gemini?config.apiKey:"Bearer "+config.apiKey);
                if (config.provider==NotebookAiConfig.Provider.ANTHROPIC) connection.setRequestProperty("anthropic-version","2026-10-21");
                int status=connection.getResponseCode();
                if (status>=300&&status<400) throw new IOException("Model list redirected. Enter the final API base URL.");
                if (status!=200) throw new IOException("Model fetch returned HTTP "+status+". Check your key and URL; you can also enter a model ID manually.");
                JSONObject response;
                try (InputStream in=connection.getInputStream()) { response=new JSONObject(read(in,cancellation)); }
                JSONArray data=response.getJSONArray(gemini?"models":"data");
                for (int i=0;i<data.length();i++) {
                    NotebookAiModel model=NotebookAiModel.provider(config.provider,data.getJSONObject(i));
                    result.put(model.id,model.withDocumentedEfforts(config.provider,config.endpoint()));
                    if (result.size()>1000) throw new IOException("Provider lists too many models. Enter a model ID manually.");
                }
                if (gemini?response.optString("nextPageToken","").isEmpty():!response.optBoolean("has_more",false))
                    return new ArrayList<>(result.values());
                String next=gemini?response.getString("nextPageToken"):response.optString("last_id",data.length()==0?"":data.getJSONObject(data.length()-1).getString("id"));
                if (next.isEmpty()||next.equals(cursor)) throw new IOException("Provider returned an invalid model-list cursor");
                cursor=next;
            } catch (JSONException|IllegalArgumentException error) { throw new IOException("Provider returned an invalid model list. Enter a model ID manually.",error); }
            finally { cancellation.release(); connection.disconnect(); }
        }
        throw new IOException("Model list exceeded its page limit. Enter a model ID manually.");
    }

    /** OpenAI's authenticated model list has no limits. Read its public documentation without the API key. */
    NotebookAiModel specifications(NotebookAiConfig config,NotebookAiModel model,Cancellation cancel)throws IOException {
        cancel.check();
        if(config.provider!=NotebookAiConfig.Provider.OPENAI||!config.modelsEndpoint().equals("https://api.openai.com/v1/models")||!model.id.matches("[a-zA-Z0-9._-]{1,120}"))return model;
        if(model.source.equals("OpenAI documentation")&&model.fetched>System.currentTimeMillis()-600000)return model;
        String id=model.id;
        for(int attempt=0;attempt<2;attempt++){
            cancel.check();HttpURLConnection connection=connections.open(new URL("https://developers.openai.com/api/docs/models/"+id+".md"));
            try {
                cancel.attach(connection);connection.setRequestMethod("GET");connection.setUseCaches(false);connection.setInstanceFollowRedirects(false);
                connection.setConnectTimeout(10000);connection.setReadTimeout(10000);connection.setRequestProperty("Accept","text/markdown");
                int status=connection.getResponseCode();
                if(status==200)try(InputStream in=connection.getInputStream()){return NotebookAiModel.openAiDocument(model.id,read(in,cancel));}
                String alias=id.replaceFirst("-\\d{4}-\\d{2}-\\d{2}$","");
                if(status!=404||alias.equals(id))throw new IOException("Official specifications are unavailable for "+model.id);
                id=alias;
            } finally {cancel.release();connection.disconnect();}
        }
        return model;
    }

    Reply complete(NotebookAiConfig config,List<NotebookAiConversation.Message> history,Cancellation cancellation) throws IOException {
        return complete(config,history,cancellation,null);
    }
    Reply stream(NotebookAiConfig config,List<NotebookAiConversation.Message> history,Cancellation cancellation,Consumer<String> progress) throws IOException {
        if(progress==null)throw new IllegalArgumentException("Missing stream listener");
        return complete(config,history,cancellation,progress);
    }
    private Reply complete(NotebookAiConfig config,List<NotebookAiConversation.Message> history,Cancellation cancel,Consumer<String> progress) throws IOException {
        validate(config,history,cancel);
        if(config.provider==NotebookAiConfig.Provider.CHATGPT)
            return new ChatGptResponses(config,connections).reply(history,cancel,progress,null);
        boolean gemini=usesNativeGemini(config,history);
        try {
            JSONObject payload=gemini?geminiRequest(config,history):request(config,history);
            WireReply wire=exchange(config,history,gemini,payload,cancel,progress,null);
            return decode(config,gemini,wire,progress);
        } catch(JSONException error){throw new IOException("Provider returned an invalid chat response",error);}
    }
    Reply web(NotebookAiConfig config,List<NotebookAiConversation.Message> history,Cancellation cancel,
              Consumer<String> progress,NotebookAiSearch.Lookup lookup,BiConsumer<String,String> update) throws IOException {
        validate(config,history,cancel);
        if(config.provider==NotebookAiConfig.Provider.CHATGPT)
            return new ChatGptResponses(config,connections).reply(history,cancel,progress,update);
        boolean nativeDeepSeek=NotebookAiSearch.nativeSearch(config);
        boolean gemini=usesNativeGemini(config,history)||officialGemini(config);
        NotebookAiSearch search=new NotebookAiSearch(lookup,update);
        try {
            JSONObject payload=gemini?geminiRequest(config,history):request(config,history);
            if(nativeDeepSeek){
                NotebookAiSearch.enableNative(payload);
                WireReply wire=exchange(config,history,false,payload,cancel,progress,search);
                if(wire.data!=null){
                    JSONObject choice=NotebookAiSearch.first(new JSONObject(wire.data),"choices");
                    search.nativeEvent(choice,choice.optJSONObject("message"));
                }
                return decode(config,false,wire,progress).withEvidence(search.evidence());
            }
            if(config.provider==NotebookAiConfig.Provider.DEEPSEEK)NotebookAiSearch.deepSeekSearchMode(payload);
            NotebookAiSearch.Protocol protocol=gemini?NotebookAiSearch.Protocol.GEMINI
                :config.provider==NotebookAiConfig.Provider.ANTHROPIC?NotebookAiSearch.Protocol.MESSAGES:NotebookAiSearch.Protocol.CHAT;
            NotebookAiSearch.enableFunction(payload,protocol);
            NotebookAiUsage previous=null;
            for(int round=0;;round++){
                boolean last=round==NotebookAiSearch.MAX_SEARCHES||search.atLimit();
                if(last) NotebookAiSearch.stopOfferingTools(payload,protocol);
                WireReply wire=exchange(config,history,gemini,payload,cancel,null,null);
                if(search.resolve(payload,protocol,wire.data,cancel,last)){
                    NotebookAiUsage step=NotebookAiUsage.parse(new JSONObject(wire.data),protocol==NotebookAiSearch.Protocol.MESSAGES);
                    previous=previous==null?step:previous.plus(step);
                    continue;
                }
                Reply answer=decode(config,gemini,wire,progress).withEvidence(search.evidence());
                return previous==null?answer:answer.withUsage(previous.plus(answer.usage));
            }
        } catch(JSONException error){throw new IOException("Provider returned an invalid web search response.",error);}
    }
    private static void validate(NotebookAiConfig config,List<NotebookAiConversation.Message> history,Cancellation cancel) throws IOException {
        config.validate(); cancel.check();
        if(history.isEmpty()||!history.get(history.size()-1).role.equals("user"))throw new IOException("No message to send");
        config.specs.validateRequest(history,config.specs.replyBudget(config.provider));validateAttachments(config,history);
    }
    private static boolean officialGemini(NotebookAiConfig config) {
        return config.provider==NotebookAiConfig.Provider.GEMINI
            && config.endpoint().equals(NotebookAiConfig.Provider.GEMINI.baseUrl+"/chat/completions")
            && config.model.matches("[A-Za-z0-9._-]{1,200}");
    }
    private static final class WireReply {
        final String data;
        final Reply streamed;
        WireReply(String data,Reply streamed){this.data=data;this.streamed=streamed;}
    }
    private static Reply decode(NotebookAiConfig config,boolean gemini,WireReply wire,Consumer<String> progress)
            throws IOException,JSONException {
        if(wire.streamed!=null)return wire.streamed;
        Reply answer=gemini?geminiResponse(wire.data):response(config,wire.data);
        if(progress!=null)progress.accept(answer.text);
        return answer;
    }
    private WireReply exchange(NotebookAiConfig config,List<NotebookAiConversation.Message> history,boolean gemini,
            JSONObject payload,Cancellation cancellation,Consumer<String> progress,NotebookAiSearch search) throws IOException,JSONException {
        cancellation.check();
        boolean streaming=progress!=null;
        String endpoint=gemini?"https://generativelanguage.googleapis.com/v1beta/models/"+config.model+(streaming?":streamGenerateContent?alt=sse":":generateContent"):config.endpoint();
        HttpURLConnection connection=connections.open(new URL(endpoint));
        try {
            cancellation.attach(connection);
            connection.setInstanceFollowRedirects(false); connection.setConnectTimeout(20000); connection.setReadTimeout(180000);
            connection.setUseCaches(false); connection.setRequestMethod("POST"); connection.setDoOutput(true);
            connection.setRequestProperty("Content-Type","application/json; charset=utf-8");
            connection.setRequestProperty("Accept",streaming?"text/event-stream, application/json":"application/json");
            if (config.provider==NotebookAiConfig.Provider.ANTHROPIC) {
                connection.setRequestProperty("Authorization","Bearer "+config.apiKey);
                connection.setRequestProperty("anthropic-version","2026-10-21");
            } else if(gemini)connection.setRequestProperty("x-goog-api-key",config.apiKey);
            else if (!config.apiKey.isEmpty()) connection.setRequestProperty("Authorization","Bearer "+config.apiKey);
            if(streaming&&!gemini)payload.put("stream",true);
            // Compatible proxies may reject stream_options. Only request the final usage
            // event from the providers that document it at their standard endpoints.
            boolean usageTail=streaming&&!gemini&&(officialGemini(config)
                ||config.provider==NotebookAiConfig.Provider.OPENAI&&endpoint.equals(config.provider.baseUrl+"/chat/completions")
                ||config.provider==NotebookAiConfig.Provider.DEEPSEEK&&endpoint.matches("https://api\\.deepseek\\.com(?:/v1)?/chat/completions"));
            if(usageTail)payload.put("stream_options",new JSONObject().put("include_usage",true));
            byte[] body=NotebookAiConversation.bytes(payload.toString());
            connection.setFixedLengthStreamingMode(body.length);
            try (OutputStream out=connection.getOutputStream()) { cancellation.check(); out.write(body); }
            cancellation.check(); int status=connection.getResponseCode();
            if (status>=300 && status<400) throw new IOException("Provider redirected the request. Update the API base URL in Settings.");
            if (status<200 || status>=300) {
                boolean images=false;
                for (NotebookAiConversation.Message message:history) images|=!message.images.isEmpty();
                // Provider bodies can echo credentials or prompts. Keep failures local and bounded.
                String message=status==401||status==403?"Check your API key and model access in Settings."
                    :status==429?"Provider rate or credit limit reached. Wait, then Retry."
                    :status>=500?"Provider is temporarily unavailable. Try again later."
                    :status==400&&payload.has("tools")?"The model may not support this web search mode. Turn off Web search or choose another model."
                    :status==400&&images?"Check that the selected model supports image input, as well as the API URL and model ID."
                    :"Check the API base URL, model ID, and provider configuration in Settings.";
                throw new IOException("AI provider returned HTTP "+status+". "+message);
            }
            try (BufferedInputStream in=new BufferedInputStream(connection.getInputStream())) {
                String contentType=connection.getContentType();
                boolean json=contentType!=null&&contentType.toLowerCase(Locale.ROOT).startsWith("application/json");
                if(streaming&&!json){
                    // Some compatible servers omit the response type when they ignore stream=true.
                    in.mark(512);int first,seen=0;
                    do{cancellation.check();first=in.read();seen++;}while(first>=0&&first<=32&&seen<256);
                    in.reset();json=first=='{'||first=='[';
                }
                if(streaming&&!json)return new WireReply(null,streamResponse(config,gemini,in,cancellation,progress,search,usageTail));
                return new WireReply(read(in,cancellation),null);
            }
        } finally { cancellation.release(); connection.disconnect(); }
    }
    /** Read bounded SSE lines without buffering the entire response or provider error bodies. */
    static final class EventReader {
        final Reader in;int total;
        EventReader(InputStream input){in=new BufferedReader(new InputStreamReader(input,StandardCharsets.UTF_8));}
        String line(Cancellation cancel)throws IOException{
            StringBuilder line=new StringBuilder();int c;
            while((c=in.read())!=-1){
                cancel.check();if(++total>2*1024*1024||line.length()>256*1024)throw new IOException("AI stream exceeds its size limit");
                if(c=='\n')break;if(c!='\r')line.append((char)c);
            }
            return c==-1&&line.length()==0?null:line.toString();
        }
    }
    static Reply streamResponse(NotebookAiConfig config,boolean gemini,InputStream input,Cancellation cancel,Consumer<String> progress)throws IOException {
        return streamResponse(config,gemini,input,cancel,progress,null,false);
    }
    private static Reply streamResponse(NotebookAiConfig config,boolean gemini,InputStream input,Cancellation cancel,
                                        Consumer<String> progress,NotebookAiSearch search,boolean usageTail)throws IOException {
        NotebookAiUsage.Reader usage=new NotebookAiUsage.Reader();
        EventReader reader=new EventReader(input);StringBuilder data=new StringBuilder(),answer=new StringBuilder();
        String event="",reason="";boolean finished=false,done=false;long lastUpdate=0;int size=0;
        try {
            while(true){
                String line;
                try {line=reader.line(cancel);}
                catch(IOException e){cancel.check();if(finished)break;throw e;}
                if(line!=null&&!line.isEmpty()){
                    if(line.startsWith("data:")){if(data.length()>0)data.append('\n');data.append(line.substring(5).replaceFirst("^ ",""));}
                    else if(line.startsWith("event:"))event=line.substring(6).trim();
                    continue;
                }
                if(data.length()>0){
                    String payload=data.toString();data.setLength(0);
                    if(payload.equals("[DONE]")){done=true;break;}
                    JSONObject item=new JSONObject(payload);String fragment="";
                    usage.accept(item,config.provider==NotebookAiConfig.Provider.ANTHROPIC);
                    if(finished){
                        // Metadata can precede the final usage-only event. Ignore late
                        // content but keep reading a requested tail until usage or DONE.
                        if(!usageTail||item.optJSONObject("usage")!=null)break;
                        event="";
                        if(line==null)break;
                        continue;
                    }
                    if(event.equals("error")||item.has("error"))throw new IOException("AI provider interrupted the response. Try again later.");
                    if(gemini){
                        JSONArray candidates=item.optJSONArray("candidates");
                        if(candidates!=null&&candidates.length()>0){JSONObject candidate=candidates.getJSONObject(0);
                            JSONObject content=candidate.optJSONObject("content");JSONArray parts=content==null?null:content.optJSONArray("parts");
                            StringBuilder text=new StringBuilder();if(parts!=null)for(int i=0;i<parts.length();i++){
                                JSONObject part=parts.getJSONObject(i);if(!part.optBoolean("thought",false))text.append(part.optString("text",""));}
                            fragment=text.toString();reason=candidate.optString("finishReason",reason);finished|=!reason.isEmpty();}
                    }else if(config.provider==NotebookAiConfig.Provider.ANTHROPIC){
                        String type=item.optString("type",event);JSONObject delta=item.optJSONObject("delta");
                        if(type.equals("content_block_delta")&&delta!=null&&delta.optString("type").equals("text_delta"))fragment=delta.optString("text","");
                        if(type.equals("message_delta")&&delta!=null)reason=delta.optString("stop_reason",reason);
                        if(type.equals("message_stop"))finished=true;
                    }else{
                        JSONArray choices=item.optJSONArray("choices");
                        if(choices!=null&&choices.length()>0){JSONObject choice=choices.getJSONObject(0),delta=choice.optJSONObject("delta");
                            if(search!=null)search.nativeEvent(choice,delta);
                            if(delta!=null){Object content=delta.opt("content");fragment=content instanceof String?(String)content:content instanceof JSONArray?textParts((JSONArray)content):"";
                                if(fragment.isEmpty())fragment=delta.optString("refusal","");}
                            if(!choice.isNull("finish_reason")){reason=choice.optString("finish_reason","");finished|=!reason.isEmpty();}}
                    }
                    if(!fragment.isEmpty()){
                        size+=NotebookAiConversation.bytes(fragment).length;if(size>NotebookAiConversation.MAX_MESSAGE_BYTES)throw new IOException("AI reply exceeds 128 KiB. Start a new chat with a shorter request.");
                        answer.append(fragment);long now=System.nanoTime();
                        if(lastUpdate==0||now-lastUpdate>=250_000_000L){progress.accept(answer.toString());lastUpdate=now;}
                    }
                }
                event="";
                if(line==null||finished&&!usageTail&&!reader.in.ready())break;
            }
            cancel.check();
            if(!done&&!finished)throw new IOException("AI response was interrupted. You can retry or continue the partial reply.");
            if(answer.toString().trim().isEmpty())throw new IOException("Provider returned no answer. Retry or choose another model.");
            return new Reply(answer.toString(),reason.equals("length")||reason.equals("max_tokens")||reason.equals("MAX_TOKENS")).withUsage(usage.result());
        }catch(JSONException error){throw new IOException("Provider returned an invalid streamed response",error);}
        finally{if(answer.length()>0)progress.accept(answer.toString());}
    }
    static JSONObject request(NotebookAiConfig config,List<NotebookAiConversation.Message> history) throws JSONException {
        boolean anthropic=config.provider==NotebookAiConfig.Provider.ANTHROPIC;
        JSONObject request=new JSONObject().put("model",config.model).put("stream",false);
        JSONArray messages=new JSONArray();
        NotebookAiModel specs=config.specs;int budget=specs.replyBudget(config.provider);
        if (anthropic) {
            request.put("system",SYSTEM).put("max_tokens",budget);
            if(config.endpoint().equals(config.provider.baseUrl+"/messages"))
                request.put("cache_control",new JSONObject().put("type","ephemeral"));
        }
        else {
            messages.put(new JSONObject().put("role","system").put("content",SYSTEM));
            if (config.provider==NotebookAiConfig.Provider.OPENAI) request.put("store",false);
            request.put(config.provider==NotebookAiConfig.Provider.OPENAI?"max_completion_tokens":specs.outputParameter,budget);
        }
        if(!specs.effort.isEmpty()){
            if(anthropic)request.put("output_config",new JSONObject().put("effort",specs.effort));
            else request.put("reasoning_effort",specs.effort);
            if(config.provider==NotebookAiConfig.Provider.DEEPSEEK)
                request.put("thinking",new JSONObject().put("type",specs.effort.equals("none")?"disabled":"enabled"));
        }
        if(anthropic&&!specs.thinking.isEmpty()&&(specs.thinkingRequired||!specs.effort.isEmpty())){
            JSONObject thinking=new JSONObject().put("type",specs.thinking);
            if(specs.thinking.equals("enabled"))thinking.put("budget_tokens",Math.min(8192,Math.max(1024,budget/2)));
            request.put("thinking",thinking);
        }
        for (NotebookAiConversation.Message message:history) {
            Object content=message.content;
            if (!message.images.isEmpty()) {
                JSONArray parts=new JSONArray().put(new JSONObject().put("type","text").put("text",message.content));
                for (NotebookAiAttachment image:message.images) {
                    if(image.isPdf()&&anthropic)parts.put(new JSONObject().put("type","document").put("title",image.name).put("source",new JSONObject()
                        .put("type","base64").put("media_type","application/pdf").put("data",image.base64())));
                    else if(image.isPdf())parts.put(new JSONObject().put("type","file").put("file",new JSONObject()
                        .put("filename",image.filename()).put("file_data",image.dataUrl())));
                    else if (anthropic) parts.put(new JSONObject().put("type","image").put("source",new JSONObject()
                        .put("type","base64").put("media_type","image/png").put("data",image.base64())));
                    else parts.put(new JSONObject().put("type","image_url").put("image_url",new JSONObject().put("url",image.dataUrl())));
                }
                content=parts;
            }
            messages.put(new JSONObject().put("role",message.role).put("content",content));
        }
        return request.put("messages",messages);
    }
    static boolean nativeFiles(NotebookAiConfig config){
        return config.provider!=NotebookAiConfig.Provider.DEEPSEEK && (config.specs==null||config.specs.vision!=0
            ||config.provider==NotebookAiConfig.Provider.CHATGPT);
    }
    static void validateAttachments(NotebookAiConfig config,List<NotebookAiConversation.Message> history)throws IOException {
        if(config.provider!=NotebookAiConfig.Provider.CHATGPT)
            for(NotebookAiConversation.Message message:history)for(NotebookAiAttachment file:message.images)
                if(file.isOfficeOrText())throw new IOException("This document requires ChatGPT. Switch back to ChatGPT or use a PDF instead.");
        if(!hasPdf(history))return;
        if(config.provider==NotebookAiConfig.Provider.DEEPSEEK)
            throw new IOException("DeepSeek's chat endpoint does not support PDFs. Choose an image-capable provider that supports PDF input.");
        if(config.provider==NotebookAiConfig.Provider.GEMINI) {
            if(!config.endpoint().equals(NotebookAiConfig.Provider.GEMINI.baseUrl+"/chat/completions")||!config.model.matches("[A-Za-z0-9._-]{1,200}"))
                throw new IOException("Notebook PDFs require the standard Gemini endpoint and a valid Gemini model ID.");
        }
    }
    private static boolean hasPdf(List<NotebookAiConversation.Message> history){
        for(NotebookAiConversation.Message message:history)for(NotebookAiAttachment attachment:message.images)if(attachment.isPdf())return true;
        return false;
    }
    private static boolean usesNativeGemini(NotebookAiConfig config,List<NotebookAiConversation.Message> history){
        return config.provider==NotebookAiConfig.Provider.GEMINI&&hasPdf(history);
    }
    /** Notebook PDFs and web search use native Gemini instead of the compatible chat endpoint. */
    static JSONObject geminiRequest(NotebookAiConfig config,List<NotebookAiConversation.Message> history)throws JSONException,IOException {
        JSONArray contents=new JSONArray();
        for(NotebookAiConversation.Message message:history) {
            JSONArray parts=new JSONArray().put(new JSONObject().put("text",message.content));
            for(NotebookAiAttachment attachment:message.images)parts.put(new JSONObject().put("inlineData",new JSONObject()
                .put("mimeType",attachment.isPdf()?"application/pdf":"image/png").put("data",attachment.base64())));
            contents.put(new JSONObject().put("role",message.role.equals("assistant")?"model":"user").put("parts",parts));
        }
        JSONObject generation=new JSONObject().put("maxOutputTokens",config.specs.replyBudget(config.provider));
        String effort=config.specs.effort;
        if(!effort.isEmpty()){
            JSONObject thinking=new JSONObject();
            if(config.model.startsWith("gemini-2.5-")){
                // Match Google's OpenAI-compatible reasoning_effort to thinkingBudget mapping.
                int budget;
                switch(effort){
                    case "none":budget=0;break;
                    case "minimal":case "low":budget=1024;break;
                    case "medium":budget=8192;break;
                    case "high":budget=24576;break;
                    default:throw new IOException("Choose a supported Gemini 2.5 reasoning effort or Automatic.");
                }
                thinking.put("thinkingBudget",budget);
            }else{
                if(!Arrays.asList("minimal","low","medium","high","xhigh").contains(effort))
                    throw new IOException("Choose a supported Gemini reasoning effort or Automatic.");
                thinking.put("thinkingLevel",effort.toUpperCase(Locale.ROOT));
            }
            generation.put("thinkingConfig",thinking);
        }
        return new JSONObject().put("systemInstruction",new JSONObject().put("parts",new JSONArray().put(new JSONObject().put("text",SYSTEM))))
            .put("contents",contents).put("generationConfig",generation);
    }
    static Reply geminiResponse(String data)throws IOException,JSONException {
        JSONObject response=new JSONObject(data);
        JSONArray candidates=response.optJSONArray("candidates");
        if(candidates==null||candidates.length()==0)throw new IOException("Gemini returned no answer. Retry or choose another model.");
        JSONObject candidate=candidates.getJSONObject(0),content=candidate.optJSONObject("content");
        JSONArray parts=content==null?null:content.optJSONArray("parts");StringBuilder answer=new StringBuilder();
        if(parts!=null)for(int i=0;i<parts.length();i++) {
            JSONObject part=parts.getJSONObject(i);if(!part.optBoolean("thought",false))answer.append(part.optString("text",""));
        }
        String text=answer.toString();
        if(text.trim().isEmpty())throw new IOException("Gemini returned no answer. Retry or choose another model.");
        if(NotebookAiConversation.bytes(text).length>NotebookAiConversation.MAX_MESSAGE_BYTES)throw new IOException("AI reply exceeds 128 KiB. Start a new chat with a shorter request.");
        return new Reply(text,candidate.optString("finishReason").equals("MAX_TOKENS")).withUsage(NotebookAiUsage.parse(response,false));
    }
    static Reply response(NotebookAiConfig config,String data) throws IOException,JSONException {
        JSONObject response=new JSONObject(data); String text,reason;
        if (config.provider==NotebookAiConfig.Provider.ANTHROPIC) {
            text=textParts(response.getJSONArray("content")); reason=response.optString("stop_reason");
        } else {
            JSONObject choice=response.getJSONArray("choices").getJSONObject(0), message=choice.getJSONObject("message");
            Object content=message.opt("content");
            text=content instanceof String?(String)content:content instanceof JSONArray?textParts((JSONArray)content):"";
            if (text.trim().isEmpty()) text=message.optString("refusal","");
            reason=choice.optString("finish_reason");
        }
        if (text.trim().isEmpty()) throw new IOException("Provider returned no answer. Retry or choose another model.");
        if (NotebookAiConversation.bytes(text).length>NotebookAiConversation.MAX_MESSAGE_BYTES)
            throw new IOException("AI reply exceeds 128 KiB. Start a new chat with a shorter request.");
        return new Reply(text,reason.equals("length")||reason.equals("max_tokens"))
            .withUsage(NotebookAiUsage.parse(response,config.provider==NotebookAiConfig.Provider.ANTHROPIC));
    }
    private static String textParts(JSONArray blocks) throws JSONException {
        StringBuilder text=new StringBuilder();
        for (int i=0;i<blocks.length();i++) {
            JSONObject block=blocks.getJSONObject(i);
            if (block.optString("type").equals("text")) text.append(block.optString("text"));
        }
        return text.toString();
    }
    static String read(InputStream in,Cancellation cancellation) throws IOException {
        ByteArrayOutputStream out=new ByteArrayOutputStream(); byte[] buffer=new byte[8192]; int count;
        while ((count=in.read(buffer))!=-1) {
            cancellation.check();
            if (out.size()+count>2*1024*1024) throw new IOException("AI response exceeds its size limit");
            out.write(buffer,0,count);
        }
        cancellation.check(); return new String(out.toByteArray(),StandardCharsets.UTF_8);
    }
}
