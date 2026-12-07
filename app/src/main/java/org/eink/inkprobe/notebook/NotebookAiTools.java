package org.eink.inkprobe.notebook;

import java.io.*;
import java.net.*;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.json.*;

/** DeepSeek tool transport, independent of the conversation's model connection. */
final class NotebookAiTools {
    static final class SearchResult {
        final String title,url,summary;
        SearchResult(String title,String url,String summary){this.title=title;this.url=url;this.summary=summary;}
    }
    private final NotebookAiClient.Connections connections;
    NotebookAiTools() { this(url -> (HttpURLConnection)url.openConnection()); }
    NotebookAiTools(NotebookAiClient.Connections connections) { this.connections=connections; }

    String retrieve(boolean search,String query,String key,NotebookAiClient.Cancellation cancel)throws Exception {
        if(search){
            String result=format(search(query,key,cancel));
            if(result.isEmpty())throw new IOException("DeepSeek found no results. Try a different query.");
            return result;
        }
        URI url=new URI(query);
        if(!("https".equalsIgnoreCase(url.getScheme())||"http".equalsIgnoreCase(url.getScheme()))||url.getHost()==null||url.getUserInfo()!=null)
            throw new IOException("Enter a complete HTTP or HTTPS page URL.");
        JSONObject payload=new JSONObject().put("url",query);
        JSONObject data=json(post("fetch",key,"application/json",bytes(payload.toString()),cancel,2*1024*1024));
        return data.getString("title")+"\n"+query+"\n"+excerpt(data.getString("content"),20000);
    }
    List<SearchResult> search(String query,String key,NotebookAiClient.Cancellation cancel)throws IOException {
        if(query.isEmpty()||query.codePointCount(0,query.length())>128)
            throw new IOException("Enter a search query of 1 to 128 characters.");
        try {
            JSONObject payload=new JSONObject().put("query",query).put("count",6);
            return searchResults(json(post("search",key,"application/json",bytes(payload.toString()),cancel,2*1024*1024)));
        } catch(JSONException error){
            throw new IOException("DeepSeek returned an invalid web search result.",error);
        }
    }
    private static List<SearchResult> searchResults(JSONObject data)throws JSONException {
        JSONArray results=data.getJSONArray("results");
        List<SearchResult> found=new ArrayList<>();
        for(int i=0;i<Math.min(results.length(),6);i++){
            JSONObject item=results.getJSONObject(i);
            String date=item.isNull("date")?"":item.optString("date");
            String summary=excerpt(item.optString("summary",item.optString("snippet")),1500);
            if(!date.isEmpty())summary="Published: "+excerpt(date,80)+"\n"+summary;
            found.add(new SearchResult(item.optString("title"),item.getString("url"),summary));
        }
        return found;
    }
    static String format(List<SearchResult> found) {
        StringBuilder out=new StringBuilder();
        for(SearchResult result:found)out.append(result.title).append("\n").append(result.url)
            .append("\n").append(result.summary).append("\n\n");
        return out.toString().trim();
    }
    String transcribe(byte[] pcm,String key,NotebookAiClient.Cancellation cancel)throws Exception {
        String text=json(upload("asr","recording.wav","audio/wav",wav(pcm,16000),key,cancel)).getString("text").trim();
        if(text.isEmpty())throw new IOException("No speech recognized.");
        return text;
    }
    String recognize(String name,byte[] file,String key,NotebookAiClient.Cancellation cancel)throws Exception {
        JSONArray pages=json(upload("ocr",name,"application/octet-stream",file,key,cancel)).getJSONArray("pages");
        StringBuilder out=new StringBuilder();
        for(int i=0;i<pages.length();i++) out.append("Page ").append(i+1).append("\n").append(pages.getJSONObject(i).getString("text")).append("\n\n");
        if(out.length()==0)throw new IOException("DeepSeek returned no document text.");
        return excerpt(out.toString().trim(),24000);
    }
    byte[] speak(String text,String key,NotebookAiClient.Cancellation cancel)throws Exception {
        JSONObject payload=new JSONObject().put("text",text).put("format","pcm").put("voice_id","stella").put("filter_markdown",true);
        return wav(post("tts",key,"application/json",bytes(payload.toString()),cancel,24*1024*1024),24000);
    }
    private byte[] upload(String path,String name,String mime,byte[] data,String key,NotebookAiClient.Cancellation cancel)throws IOException {
        String boundary="Scriflow-"+UUID.randomUUID();
        ByteArrayOutputStream form=new ByteArrayOutputStream();
        if(path.equals("ocr")) form.write(bytes("--"+boundary+"\r\nContent-Disposition: form-data; name=\"purpose\"\r\n\r\ntext_recognition\r\n"));
        String filename=name.replaceAll("[\\p{Cntrl}\"\\\\/]","_");
        form.write(bytes("--"+boundary+"\r\nContent-Disposition: form-data; name=\"file\"; filename=\""+filename+"\"\r\nContent-Type: "+mime+"\r\n\r\n"));
        form.write(data);form.write(bytes("\r\n--"+boundary+"--\r\n"));
        return post(path,key,"multipart/form-data; boundary="+boundary,form.toByteArray(),cancel,2*1024*1024);
    }
    private byte[] post(String path,String key,String type,byte[] body,NotebookAiClient.Cancellation cancel,int limit)throws IOException {
        if(key.isEmpty())throw new IOException("Save an official DeepSeek key in AI chat settings.");
        HttpURLConnection con=connections.open(new URL("https://api.deepseek.com/v1/tools/"+path));
        try {
            cancel.attach(con);con.setInstanceFollowRedirects(false);con.setRequestMethod("POST");
            con.setConnectTimeout(20000);con.setReadTimeout(180000);con.setUseCaches(false);con.setDoOutput(true);
            con.setRequestProperty("Authorization","Bearer "+key);con.setRequestProperty("Content-Type",type);
            con.setFixedLengthStreamingMode(body.length);
            try(OutputStream out=con.getOutputStream()){out.write(body);}
            int status=con.getResponseCode();
            if(status!=200)throw new IOException("DeepSeek "+path+" returned HTTP "+status+(status==401||status==403?". Check the saved DeepSeek key.":status==402?". Check the DeepSeek balance.":"."));
            try(InputStream in=con.getInputStream()){return read(in,limit,cancel);}
        } finally {cancel.release();con.disconnect();}
    }
    static byte[] read(InputStream in,int limit,NotebookAiClient.Cancellation cancel)throws IOException {
        ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] buf=new byte[8192];
        for(int n;(n=in.read(buf))!=-1;){cancel.check();if(n>limit-out.size())throw new IOException("File or response exceeds the chat size limit.");out.write(buf,0,n);}
        return out.toByteArray();
    }
    static byte[] wav(byte[] pcm,int rate)throws IOException {
        if(pcm.length<2||pcm.length%2!=0)throw new IOException("Incomplete audio recording.");
        ByteBuffer b=ByteBuffer.allocate(44+pcm.length).order(ByteOrder.LITTLE_ENDIAN);
        b.put(bytes("RIFF")).putInt(36+pcm.length).put(bytes("WAVEfmt ")).putInt(16).putShort((short)1).putShort((short)1);
        b.putInt(rate).putInt(rate*2).putShort((short)2).putShort((short)16).put(bytes("data")).putInt(pcm.length).put(pcm);
        return b.array();
    }
    private static byte[] bytes(String text){return text.getBytes(StandardCharsets.UTF_8);}
    private static JSONObject json(byte[] bytes)throws JSONException{return new JSONObject(new String(bytes,StandardCharsets.UTF_8));}
    private static String excerpt(String text,int max){return text.length()<=max?text:text.substring(0,max)+"\n[Excerpt ends]";}
}
