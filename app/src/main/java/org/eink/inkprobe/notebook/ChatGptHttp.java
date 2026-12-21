package org.eink.inkprobe.notebook;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import org.json.*;
import static org.eink.inkprobe.notebook.NotebookAiClient.Cancellation;

/** Fixed production destinations. Neither provider settings nor a callback can supply a token destination. */
final class ChatGptHttp {
    static final String AUTH = "https://auth.openai.com", API = "https://api.openai.com/v1";
    enum Route {
        KEYS(AUTH + "/.well-known/jwks.json"),
        TOKEN(AUTH + "/api/accounts/oauth/token"),
        REVOKE(AUTH + "/api/accounts/oauth/revoke"),
        MODELS(API + "/models"),
        RESPONSES(API + "/responses");
        final String url;
        Route(String url) { this.url = url; }
    }
    private final NotebookAiClient.Connections connections;
    ChatGptHttp(NotebookAiClient.Connections connections) { this.connections = connections; }

    interface Reader<T> { T read(InputStream in) throws IOException, JSONException; }

    JSONObject json(Route route, String form, String token, Cancellation cancel) throws IOException {
        return request(route, form, token, cancel, in -> route == Route.REVOKE ? new JSONObject()
            : new JSONObject(NotebookAiClient.read(in, cancel)));
    }

    <T> T request(Route route, String body, String token, Cancellation cancel, Reader<T> reader) throws IOException {
        cancel.check();
        boolean api = route == Route.MODELS || route == Route.RESPONSES;
        if (api != (token != null && !token.isEmpty())) throw new IOException("Check your ChatGPT connection.");
        HttpURLConnection connection = connections.open(new URL(route.url));
        try {
            cancel.attach(connection);
            connection.setUseCaches(false);
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(20000);
            connection.setReadTimeout(route == Route.RESPONSES ? 180000 : 20000);
            connection.setRequestProperty("Cache-Control", "no-store");
            connection.setRequestProperty("Accept", route == Route.RESPONSES ? "text/event-stream" : "application/json");
            if (api) connection.setRequestProperty("Authorization", "Bearer " + token);
            if (body != null) {
                byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
                connection.setRequestMethod("POST");
                connection.setRequestProperty("Content-Type", api ? "application/json" : "application/x-www-form-urlencoded");
                connection.setDoOutput(true);
                connection.setFixedLengthStreamingMode(bytes.length);
                cancel.check();
                try (OutputStream out = connection.getOutputStream()) { out.write(bytes); }
            }
            int status = connection.getResponseCode();
            if (status != 200) {
                JSONObject error = null;
                try (InputStream in = connection.getErrorStream()) {
                    if (in != null) error = new JSONObject(NotebookAiClient.read(in, cancel));
                } catch (IOException | JSONException ignored) { cancel.check(); }
                throw failure(status, error);
            }
            try (InputStream in = connection.getInputStream()) { return reader.read(in); }
        } catch (JSONException | IllegalArgumentException invalid) {
            throw new IOException("ChatGPT returned an invalid response.");
        } finally {
            cancel.release();
            connection.disconnect();
        }
    }

    static final class Failure extends IOException {
        final int status;
        final boolean expired;
        Failure(int status, String message, boolean expired) {
            super(message);
            this.status = status;
            this.expired = expired;
        }
    }

    // Never expose response bodies, callback URLs or credential-bearing diagnostics in a chat.
    static Failure failure(int status, JSONObject data) {
        JSONObject error = data == null ? null : data.optJSONObject("error");
        String code = error != null ? error.optString("code") : data == null ? "" : data.optString("code",data.optString("error"));
        String message;
        boolean expired = false;
        switch (code) {
            case "subscription_sharing_usage_limit_exceeded":
                message = "ChatGPT plan or app limit reached. Open Manage usage to review limits."; break;
            case "subscription_sharing_user_not_eligible":
                message = "This ChatGPT account or workspace is ineligible for plan usage."; break;
            case "subscription_sharing_usage_unavailable":
                message = "ChatGPT could not check usage. Try again later."; break;
            case "subscription_sharing_unsupported_capability":
                message = "Unsupported ChatGPT feature. Check the model, attachments or web search setting."; break;
            case "invalid_grant": case "invalid_refresh_token": case "token_expired": case "refresh_token_expired":
            case "refresh_token_invalidated": case "refresh_token_reused":
                expired = true;
                message = "ChatGPT authorization expired. Sign in again in AI providers."; break;
            default:
                message = status == 401 ? "Check plan access and reconnect ChatGPT in AI providers."
                    : status == 403 ? "ChatGPT access denied. Check your account, workspace and region."
                    : status == 429 ? "ChatGPT is rate limited. Check Manage usage or try later."
                    : status >= 300 && status < 400 ? "ChatGPT redirected the request. Redirects are blocked."
                    : "ChatGPT request failed" + (status > 0 ? " (HTTP " + status + ")" : "") + ".";
        }
        return new Failure(status, message, expired);
    }
}
