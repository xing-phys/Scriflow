package org.eink.inkprobe.notebook;

import java.io.*;
import java.util.*;
import java.util.function.*;
import org.json.*;
import static org.eink.inkprobe.notebook.ChatGptHttp.Route;
import static org.eink.inkprobe.notebook.NotebookAiClient.Cancellation;
import static org.eink.inkprobe.notebook.NotebookAiClient.Reply;

/** Account-specific catalog and stateless streaming Responses for authorized ChatGPT plan use. */
final class ChatGptResponses {
    private final NotebookAiConfig config;
    private final ChatGptHttp http;

    ChatGptResponses(NotebookAiConfig config, NotebookAiClient.Connections connections) throws IOException {
        config.validateConnection();
        if (config.account == null || !config.account.matches(config.providerId)) throw new IOException(ChatGptAccount.SIGN_IN);
        this.config = config;
        http = new ChatGptHttp(connections);
    }

    List<NotebookAiModel> models(Cancellation cancel) throws IOException {
        JSONObject data = config.account.authorized(cancel, token -> http.json(Route.MODELS,null,token,cancel));
        LinkedHashMap<String,NotebookAiModel> catalog = new LinkedHashMap<>();
        try {
            JSONArray models = data.getJSONArray("models");
            for (int i=0; i<models.length() && catalog.size()<1000; i++) {
                JSONObject row = models.getJSONObject(i);
                if (!"list".equals(row.optString("visibility")) || row.optString("slug","").isEmpty()) continue;
                row.put("id",row.getString("slug"));
                JSONArray efforts = row.optJSONArray("supported_reasoning_levels");
                if (efforts == null) efforts = row.optJSONArray("supported_reasoning_efforts");
                if (efforts != null) {
                    JSONArray levels = new JSONArray();
                    for (int j=0; j<efforts.length(); j++) {
                        JSONObject choice = efforts.optJSONObject(j);
                        levels.put(choice == null ? efforts.optString(j) : choice.optString("effort"));
                    }
                    row.put("reasoning_efforts",levels);
                }
                NotebookAiModel model = NotebookAiModel.provider(config.provider,row);
                if (model.chat != 0) catalog.put(model.id,model);
            }
        } catch (JSONException | IllegalArgumentException e) { throw new IOException("Invalid ChatGPT model list."); }
        if (catalog.isEmpty()) throw new IOException("No chat models are available to this ChatGPT account.");
        return new ArrayList<>(catalog.values());
    }

    Reply reply(List<NotebookAiConversation.Message> history, Cancellation cancel, Consumer<String> progress,
                BiConsumer<String,String> update) throws IOException {
        try {
            String payload = request(config,history,update != null).toString();
            return config.account.authorized(cancel, token -> http.request(Route.RESPONSES,payload,token,cancel,
                input -> read(input,cancel,progress,update)));
        } catch (JSONException e) { throw new IOException("Could not prepare the ChatGPT request."); }
    }

    static JSONObject request(NotebookAiConfig config, List<NotebookAiConversation.Message> history, boolean web) throws JSONException {
        JSONArray input = new JSONArray();
        JSONObject payload = new JSONObject().put("model",config.model).put("store",false).put("stream",true)
            .put("instructions",NotebookAiClient.SYSTEM).put("input",input);
        if (!config.specs.effort.isEmpty()) payload.put("reasoning",new JSONObject().put("effort",config.specs.effort));
        if (web) payload.put("tools",new JSONArray().put(new JSONObject().put("type","web_search")));
        for (NotebookAiConversation.Message message : history) {
            JSONObject item = new JSONObject().put("role",message.role);
            if (message.images.isEmpty()) item.put("content",message.content);
            else {
                JSONArray parts = new JSONArray().put(new JSONObject().put("type","input_text").put("text",message.content));
                for (NotebookAiAttachment file : message.images) {
                    if (file.isPdf()) parts.put(new JSONObject().put("type","input_file")
                        .put("filename",file.name.toLowerCase(Locale.ROOT).endsWith(".pdf") ? file.name : file.name+".pdf")
                        .put("file_data",file.dataUrl()));
                    else parts.put(new JSONObject().put("type","input_image").put("image_url",file.dataUrl()));
                }
                item.put("content",parts);
            }
            input.put(item);
        }
        return payload;
    }

    static Reply read(InputStream input, Cancellation cancel, Consumer<String> progress, BiConsumer<String,String> update)
            throws IOException, JSONException {
        NotebookAiClient.EventReader reader = new NotebookAiClient.EventReader(input);
        NotebookAiSearch search = update == null ? null : new NotebookAiSearch(null,update);
        StringBuilder data = new StringBuilder(), answer = new StringBuilder();
        String event = "";
        int size = 0;
        long last = 0;
        for (;;) {
            String line = reader.line(cancel);
            if (line != null && !line.isEmpty()) {
                if (line.startsWith("event:")) event = line.substring(6).trim();
                if (line.startsWith("data:")) {
                    if (data.length() > 0) data.append('\n');
                    data.append(line.substring(5).trim());
                }
                continue;
            }
            if (data.length() != 0) {
                if ("[DONE]".contentEquals(data)) break;
                JSONObject packet = new JSONObject(data.toString());
                data.setLength(0);
                String type = packet.optString("type",event);
                JSONObject response = packet.optJSONObject("response");
                if ("response.failed".equals(type) || "error".equals(type))
                    throw ChatGptHttp.failure(0,response != null ? response : packet);
                if ("response.incomplete".equals(type) || "response.cancelled".equals(type)) break;
                if (search != null) search.responsesEvent(type,packet);
                if ("response.output_text.delta".equals(type) || "response.refusal.delta".equals(type)) {
                    String delta = packet.getString("delta");
                    size += NotebookAiConversation.bytes(delta).length;
                    if (size > NotebookAiConversation.MAX_MESSAGE_BYTES) throw new IOException("ChatGPT reply exceeds 128 KiB.");
                    answer.append(delta);
                    long now = System.nanoTime();
                    if (progress != null && (last == 0 || now-last >= 250_000_000L)) {
                        progress.accept(answer.toString());
                        last = now;
                    }
                }
                if ("response.completed".equals(type)) {
                    cancel.check();
                    if (response != null && (!"completed".equals(response.optString("status","completed")) || !response.isNull("error")))
                        throw ChatGptHttp.failure(0,response);
                    if (answer.length() == 0 && response != null) appendFinal(answer,response.optJSONArray("output"));
                    if (answer.toString().trim().isEmpty()) throw new IOException("ChatGPT returned no text. Check the selected model.");
                    return new Reply(answer.toString(),false,search == null ? "" : search.evidence());
                }
            }
            if (line == null) break;
            event = "";
        }
        throw new IOException("ChatGPT did not finish the reply. Retry or continue the partial answer.");
    }

    private static void appendFinal(StringBuilder answer, JSONArray output) throws IOException {
        if (output == null) return;
        for (int i=0; i<output.length(); i++) {
            JSONObject item = output.optJSONObject(i);
            if (item == null || !"message".equals(item.optString("type"))) continue;
            JSONArray parts = item.optJSONArray("content");
            if (parts == null) continue;
            for (int j=0; j<parts.length(); j++) {
                JSONObject part = parts.optJSONObject(j);
                if (part == null) continue;
                if ("output_text".equals(part.optString("type"))) answer.append(part.optString("text"));
                if ("refusal".equals(part.optString("type"))) answer.append(part.optString("refusal"));
            }
        }
        if (NotebookAiConversation.bytes(answer.toString()).length > NotebookAiConversation.MAX_MESSAGE_BYTES)
            throw new IOException("ChatGPT reply exceeds 128 KiB.");
    }
}
