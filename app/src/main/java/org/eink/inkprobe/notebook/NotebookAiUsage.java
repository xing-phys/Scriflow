package org.eink.inkprobe.notebook;

import java.io.*;
import org.json.JSONObject;

/** Provider-reported tokens for one reply, including all model calls in a tool loop.
 * Missing counters are unknown (-1), never inferred from a prompt estimate. */
final class NotebookAiUsage {
    static final NotebookAiUsage UNKNOWN=new NotebookAiUsage(-1,-1,-1,-1);
    final int input,output,cached,written;

    NotebookAiUsage(int input,int output,int cached,int written) {
        this.input=input;
        this.output=output;
        this.cached=cached>input&&input>=0?-1:cached;
        this.written=written;
    }
    boolean reported(){return input>=0||output>=0||cached>=0||written>=0;}

    private static int sum(int a,int b){
        return a<0||b<0||a>Integer.MAX_VALUE-b?-1:a+b;
    }
    NotebookAiUsage plus(NotebookAiUsage other){
        return new NotebookAiUsage(sum(input,other.input),sum(output,other.output),
            sum(cached,other.cached),sum(written,other.written));
    }
    private static int count(JSONObject data,String name){
        if(data==null)return -1;
        Object value=data.opt(name);
        if(!(value instanceof Number))return -1;
        double n=((Number)value).doubleValue();
        return n>=0&&n==(int)n?(int)n:-1;
    }
    private static int or(int value,int fallback){return value<0?fallback:value;}

    /** Stream metadata is cumulative. Claude splits its input and output counters over two events. */
    static final class Reader {
        private int input=-1,output=-1,cached=-1,written=-1;
        private boolean claude;
        void accept(JSONObject packet,boolean anthropic){
            if(packet==null)return;
            JSONObject gemini=packet.optJSONObject("usageMetadata");
            if(gemini!=null){
                input=or(count(gemini,"promptTokenCount"),input);
                cached=or(count(gemini,"cachedContentTokenCount"),cached);
                int candidates=count(gemini,"candidatesTokenCount");
                if(candidates>=0)output=sum(candidates,or(count(gemini,"thoughtsTokenCount"),0));
                return;
            }
            JSONObject message=packet.optJSONObject("message");
            JSONObject usage=anthropic&&message!=null?message.optJSONObject("usage"):packet.optJSONObject("usage");
            if(usage==null)return;
            input=or(count(usage,"input_tokens"),or(count(usage,"prompt_tokens"),input));
            output=or(count(usage,"output_tokens"),or(count(usage,"completion_tokens"),output));
            if(anthropic){
                claude=true;
                cached=or(count(usage,"cache_read_input_tokens"),cached);
                written=or(count(usage,"cache_creation_input_tokens"),written);
            }else{
                JSONObject responses=usage.optJSONObject("input_tokens_details");
                JSONObject completions=usage.optJSONObject("prompt_tokens_details");
                int hits=count(usage,"prompt_cache_hit_tokens"),misses=count(usage,"prompt_cache_miss_tokens");
                // DeepSeek partitions prompt tokens into hits and misses. A miss
                // is not a confirmed cache write. Never use estimated token counts.
                if(input<0)input=sum(hits,misses);
                int read=or(hits,or(count(responses,"cached_tokens"),count(completions,"cached_tokens")));
                if(read<0&&misses>=0&&misses<=input)read=input-misses;
                cached=or(read,cached);
                written=or(count(responses,"cache_write_tokens"),or(count(completions,"cache_write_tokens"),written));
            }
        }
        NotebookAiUsage result(){
            int total=claude?sum(sum(input,or(cached,0)),or(written,0)):input;
            return new NotebookAiUsage(total,output,cached,written);
        }
    }
    static NotebookAiUsage parse(JSONObject packet,boolean anthropic){
        Reader reader=new Reader();
        reader.accept(packet,anthropic);
        return reader.result();
    }
    void write(DataOutputStream out)throws IOException{
        out.writeInt(input);out.writeInt(output);out.writeInt(cached);out.writeInt(written);
    }
    static NotebookAiUsage read(DataInputStream in)throws IOException{
        int input=in.readInt(),output=in.readInt(),cached=in.readInt(),written=in.readInt();
        if(Math.min(Math.min(input,output),Math.min(cached,written)) < -1 || input>=0&&cached>input)
            throw new IOException("Invalid chat usage");
        return new NotebookAiUsage(input,output,cached,written);
    }
}
