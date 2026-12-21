package org.eink.inkprobe.notebook;

import android.content.Context;
import android.content.SharedPreferences;
import java.io.*;
import java.net.HttpURLConnection;
import java.security.GeneralSecurityException;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import org.json.*;
import static org.eink.inkprobe.notebook.ChatGptHttp.Route;
import static org.eink.inkprobe.notebook.ChatGptLoopback.form;
import static org.eink.inkprobe.notebook.NotebookAiClient.Cancellation;

/** Only the profile handle travels with a chat. Resolve the current access token on the network worker. */
final class ChatGptAccount {
    static final String SIGN_IN = "Connect ChatGPT and allow plan usage in Settings → AI providers.";
    private static final NotebookCredentials KEYS = new NotebookCredentials("scriflow-chatgpt-v1");
    private static final Map<String,Session> SESSIONS = new ConcurrentHashMap<>();

    private static final class Session {
        final Set<Cancellation> requests = new HashSet<>();
        int revision;
    }
    private final Context context;
    private final Session session;
    private final String id;
    private final SharedPreferences prefs;
    private final ChatGptHttp http;

    ChatGptAccount(Context context, String id) {
        this(context, id, new ChatGptHttp(url -> (HttpURLConnection)url.openConnection()));
    }

    ChatGptAccount(Context context, String id, ChatGptHttp http) {
        this.context = context.getApplicationContext();
        this.id = id;
        this.http = http;
        prefs = this.context.getSharedPreferences("chatgpt", Context.MODE_PRIVATE);
        session = SESSIONS.computeIfAbsent(id, ignored -> new Session());
    }

    boolean matches(String profileId) { return id.equals(profileId); }
    boolean enabled() { return prefs.getBoolean(id+".plan",false); }
    boolean signedIn() { return prefs.getBoolean(id+".signed",false); }
    boolean registered() { return prefs.contains(id); }

    private static synchronized String host(SharedPreferences prefs) throws IOException {
        String host = prefs.getString("installation","");
        if (host.isEmpty()) {
            host = "urn:uuid:" + UUID.randomUUID();
            if (!prefs.edit().putString("installation",host).commit()) throw storageError();
        }
        return host;
    }

    private JSONObject read() throws IOException {
        String saved = prefs.getString(id,"");
        if (saved.isEmpty()) return new JSONObject();
        try { return new JSONObject(KEYS.decrypt(id,saved)); }
        catch (Exception e) {
            throw new IOException("Cannot unlock this ChatGPT account. Reconnect using a new provider.");
        }
    }

    private void save(JSONObject value) throws IOException {
        synchronized (NotebookAiSettings.class) {
            NotebookAiSettings.Profile profile = NotebookAiSettings.profile(context,id);
            if (profile == null || profile.provider != NotebookAiConfig.Provider.CHATGPT) throw new IOException("ChatGPT provider was removed.");
            try {
                if (!prefs.edit().putString(id, KEYS.encrypt(id,value.toString()))
                        .putBoolean(id+".plan", allowed(value)).putBoolean(id+".signed",value.has("identity")).commit())
                    throw storageError();
            } catch (GeneralSecurityException | RuntimeException e) { throw storageError(); }
        }
    }

    private static IOException storageError() { return new IOException("Could not securely save the ChatGPT connection."); }

    private static boolean allowed(JSONObject value) {
        return value.has("access") && value.has("identity") &&
            Arrays.asList(value.optString("scope").split("\\s+")).contains("chatgpt.tokens.use.direct");
    }

    String label() throws IOException {
        JSONObject value = read();
        return value.optString("email","ChatGPT account");
    }

    boolean firstWelcome() {
        return enabled() && !prefs.getBoolean("welcomed",false) && prefs.edit().putBoolean("welcomed",true).commit();
    }

    interface Browser { void open(String url) throws IOException; }

    void signIn(Browser browser, Cancellation cancel) throws IOException {
        final JSONObject before;
        final int revision;
        synchronized (session) {
            before = read();
            revision = session.revision;
        }
        String client = before.optString("client");
        try (ChatGptLoopback attempt = new ChatGptLoopback(client)) {
            cancel.check();
            browser.open(attempt.authorize(host(prefs), before.has("identity") && !allowed(before)));
            ChatGptLoopback.Grant grant = attempt.await(cancel);
            synchronized (session) {
                cancel.check();
                JSONObject saved = read();
                if (revision != session.revision || !client.equals(saved.optString("client"))
                        || !before.optString("subject").equals(saved.optString("subject")))
                    throw new IOException("ChatGPT registration changed. Sign in again.");
                if (client.isEmpty()) {
                    saved.put("client",grant.client);
                    save(saved);
                }
                JSONObject result = http.json(Route.TOKEN, form("grant_type","authorization_code","client_id",grant.client,
                    "code",grant.code,"redirect_uri",attempt.redirect,"code_verifier",attempt.verifier,"resource",ChatGptHttp.API),null,cancel);
                String identity = result.getString("id_token");
                JSONObject claims = verify(identity,saved,attempt.nonce,cancel);
                JSONObject connection = new JSONObject().put("subject",claims.getString("sub"))
                    .put("client",grant.client).put("identity",identity);
                String email = claims.optString("email","");
                if (!email.isEmpty() && email.length() <= 254 && !email.matches("(?s).*\\p{Cntrl}.*")) connection.put("email",email);
                update(connection,result);
                cancel.check();
                save(connection);
                session.revision++;
            }
        } catch (JSONException e) { throw invalid(); }
    }

    private JSONObject verify(String token, JSONObject saved, String nonce, Cancellation cancel) throws IOException {
        return ChatGptIdentity.verify(token,http.json(Route.KEYS,null,null,cancel),
            saved.optString("client"),nonce,saved.optString("subject"));
    }

    private static IOException invalid() { return new IOException("Invalid ChatGPT token response. Sign in again."); }

    private static void update(JSONObject connection, JSONObject result) throws JSONException, IOException {
        if (!result.isNull("scope")) connection.put("scope", result.getString("scope"));
        if (!result.isNull("refresh_token")) connection.put("refresh",result.getString("refresh_token"));
        if (result.isNull("access_token")) {
            if (!connection.has("access") && !connection.optString("scope").contains("chatgpt.tokens.use.direct")) return;
            throw invalid();
        }
        String access = result.getString("access_token");
        long lifetime = result.getLong("expires_in");
        if (!"Bearer".equalsIgnoreCase(result.getString("token_type")) || !access.matches("[!-~]{1,65536}")
                || lifetime <= 0 || lifetime > 86400) throw invalid();
        connection.put("access",access).put("expires",System.currentTimeMillis()+lifetime*1000L);
    }

    private static JSONObject registration(JSONObject value) throws JSONException {
        JSONObject record = new JSONObject().put("client",value.getString("client"));
        if (value.has("subject")) record.put("subject",value.getString("subject"));
        return record;
    }

    private String access(Cancellation cancel) throws IOException {
        JSONObject value = read();
        if (!allowed(value)) throw new IOException(SIGN_IN);
        try {
            if (System.currentTimeMillis()+60000 >= value.getLong("expires")) {
                if (value.optString("refresh").isEmpty()) {
                    save(registration(value));
                    throw new IOException(SIGN_IN);
                }
                // Do not let stopping one window abandon an already rotating refresh token.
                JSONObject result;
                try {
                    result = http.json(Route.TOKEN,form("grant_type","refresh_token","client_id",value.getString("client"),
                        "refresh_token",value.getString("refresh"),"resource",ChatGptHttp.API),null,new Cancellation());
                } catch (ChatGptHttp.Failure e) {
                    if (e.expired) save(registration(value));
                    throw e;
                }
                update(value,result);
                if (!result.isNull("id_token")) value.put("pending",result.getString("id_token"));
                save(value);
            }
            // Persist the replacement before fetching signing keys. A temporary outage must
            // neither reuse a consumed refresh token nor release an unvalidated credential.
            if (value.has("pending")) {
                verify(value.getString("pending"),value,null,cancel);
                value.put("identity",value.remove("pending"));
                save(value);
            }
            if (!allowed(value)) throw new IOException(SIGN_IN);
            return value.getString("access");
        } catch (JSONException e) { throw invalid(); }
    }

    interface Authorized<T> { T run(String token) throws IOException; }

    <T> T authorized(Cancellation cancel, Authorized<T> request) throws IOException {
        String token;
        synchronized (session) {
            cancel.check();
            token = access(cancel);
            cancel.check();
            session.requests.add(cancel);
        }
        try {
            T result = request.run(token);
            cancel.check();
            return result;
        }
        finally { synchronized (session) { session.requests.remove(cancel); } }
    }

    /** Returns false when only local sign-out could be confirmed. */
    boolean signOut(boolean remove) throws IOException {
        String body = null;
        boolean confirmed = true;
        synchronized (session) {
            session.revision++;
            for (Cancellation request : session.requests) request.cancel();
            try {
                JSONObject saved = read();
                if (!saved.optString("refresh").isEmpty()) {
                    body = form("token",saved.getString("refresh"),"token_type_hint","refresh_token",
                        "client_id",saved.getString("client"));
                }
                if (!remove && saved.has("client")) save(registration(saved));
            } catch (IOException | JSONException e) {
                if (!remove) throw new IOException("Could not clear ChatGPT credentials. Disconnect in ChatGPT settings.");
                confirmed = false;
            }
            if (remove && !prefs.edit().remove(id).remove(id+".signed").remove(id+".plan").commit()) throw storageError();
        }
        // Always clear local access first, including when the device goes offline mid-revocation.
        return confirmed && (body == null || revoke(body));
    }

    private boolean revoke(String body) {
        for (int attempt=0; attempt<2; attempt++) {
            try { http.json(Route.REVOKE,body,null,new Cancellation()); return true; }
            catch (ChatGptHttp.Failure e) { if (e.status < 500) return false; }
            catch (IOException ignored) { /* One bounded retry on a transport failure. */ }
            if (attempt == 0) try { Thread.sleep(400); }
            catch (InterruptedException e) { Thread.currentThread().interrupt(); return false; }
        }
        return false;
    }
}
