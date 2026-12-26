package org.eink.inkprobe.notebook;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.security.interfaces.RSAPublicKey;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;
import static org.eink.inkprobe.notebook.NotebookAiClient.Cancellation;
import static org.eink.inkprobe.notebook.NotebookAiConfig.Provider.CHATGPT;
import static org.eink.inkprobe.notebook.ChatGptHttp.Route;

/** Real loopback, PKCE, signed test identities and Android Keystore fixture. All external HTTP is simulated. */
public final class ChatGptTest {
    private static int checks;
    private static void check(boolean condition,String message) {
        if (!condition) throw new AssertionError(message);
        checks++;
    }
    interface Checked { void run() throws Exception; }
    private static void fails(Checked task,String description) throws Exception {
        try { task.run(); } catch (IOException | IllegalArgumentException e) {
            check(!String.valueOf(e.getMessage()).contains("TEST-SECRET"),description);
            return;
        }
        throw new AssertionError(description);
    }

    private static String base(byte[] data) { return Base64.getUrlEncoder().withoutPadding().encodeToString(data); }
    private static byte[] bytes(String text) { return text.getBytes(StandardCharsets.UTF_8); }
    private static InputStream stream(String text) { return new ByteArrayInputStream(bytes(text)); }
    private static Map<String,String> fields(String raw) throws IOException {
        Map<String,String> result=new HashMap<>();
        for(String part:raw.split("&")){
            int pos=part.indexOf('=');
            result.put(part.substring(0,pos),URLDecoder.decode(part.substring(pos+1),"UTF-8"));
        }
        return result;
    }
    private static final String CLIENT="oaiapp_test";
    private static final String SCOPE="openid profile email offline_access resource.invoke chatgpt.tokens.use.direct";
    private static final String CATALOG="{\"models\":[{\"visibility\":\"hide\",\"slug\":\"hidden\"},"
        +"{\"visibility\":\"list\",\"slug\":\"z-model\",\"display_name\":\"Chat Test\",\"input_modalities\":[\"text\",\"image\"],"
        +"\"supported_reasoning_levels\":[{\"effort\":\"high\"},{\"effort\":\"low\"}]},{\"visibility\":\"list\",\"slug\":\"a-model\"}]}";
    private static final String DELTA="data: {\"type\":\"response.output_text.delta\",\"delta\":\"Hello\"}\n\n";
    private static final String DONE="data: {\"type\":\"response.completed\",\"response\":{\"status\":\"completed\"}}\n\n";

    static final class Fake extends HttpURLConnection {
        final ByteArrayOutputStream body=new ByteArrayOutputStream();
        final String content;
        final int status;
        boolean closed;
        Fake(String url,int status,String content)throws IOException{
            super(new URL(url));
            this.status=status;
            this.content=content;
        }
        public void disconnect(){closed=true;}
        public boolean usingProxy(){return false;}
        public void connect(){}
        public OutputStream getOutputStream(){return body;}
        public int getResponseCode(){return status;}
        public InputStream getInputStream(){return stream(content);}
        public InputStream getErrorStream(){return stream(content);}
    }

    private static final class Server implements NotebookAiClient.Connections {
        final KeyPair key;
        final JSONObject keys;
        final List<Fake> log=new ArrayList<>();
        Map<String,String> auth;
        String host="", scope=SCOPE, subject="signed-user", answer=DELTA+DONE;
        int lifetime=3600, refreshes, keyStatus=200, apiStatus=200, revokeStatus=200;
        boolean invalidRefresh;
        Server() throws Exception {
            KeyPairGenerator generator=KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            key=generator.generateKeyPair();
            RSAPublicKey publicKey=(RSAPublicKey)key.getPublic();
            keys=new JSONObject().put("keys",new JSONArray().put(new JSONObject().put("kid","test")
                .put("kty","RSA").put("n",base(publicKey.getModulus().toByteArray())).put("e",base(publicKey.getPublicExponent().toByteArray()))));
        }

        JSONObject claims(String nonce) {
            long now=System.currentTimeMillis()/1000;
            return new JSONObject().put("iss",ChatGptHttp.AUTH).put("aud",CLIENT).put("sub",subject)
                .put("email","private@example.org").put("iat",now).put("exp",now+3600).put("nonce",nonce);
        }

        String signed(JSONObject claims) {
            String message=base(bytes("{\"alg\":\"RS256\",\"kid\":\"test\"}"))+"."+base(bytes(claims.toString()));
            try {
                Signature signature=Signature.getInstance("SHA256withRSA");
                signature.initSign(key.getPrivate());signature.update(bytes(message));
                return message+"."+base(signature.sign());
            }catch(GeneralSecurityException e){throw new AssertionError(e);}
        }

        public synchronized HttpURLConnection open(URL url)throws IOException {
            String target=url.toString();
            Fake value;
            if(target.equals(Route.KEYS.url))value=new Fake(target,keyStatus,keys.toString());
            else if(target.equals(Route.REVOKE.url))value=new Fake(target,revokeStatus,"");
            else if(target.equals(Route.MODELS.url))value=new Fake(target,apiStatus,CATALOG);
            else if(target.equals(Route.RESPONSES.url))value=new Fake(target,apiStatus,answer);
            else if(target.equals(Route.TOKEN.url)){
                boolean refresh=auth==null;
                if(refresh)refreshes++;
                String identity=signed(claims(refresh?null:auth.get("nonce")));
                auth=null;
                value=refresh&&invalidRefresh?new Fake(target,400,"{\"error\":\"invalid_grant\"}"):
                    new Fake(target,200,new JSONObject().put("scope",scope).put("id_token",identity).put("token_type","Bearer")
                    .put("access_token","access-TEST-SECRET-"+refreshes).put("refresh_token","renew-TEST-SECRET-"+refreshes)
                    .put("expires_in",lifetime).toString());
            }else throw new AssertionError(target);
            log.add(value);
            return value;
        }
        Fake last(){return log.get(log.size()-1);}
        void login(ChatGptAccount account,boolean first)throws Exception{
            int start=log.size();
            List<Map<String,String>> requests=new ArrayList<>();
            List<FutureTask<Void>> attempts=new ArrayList<>();
            account.signIn(address->{
                URI uri=URI.create(address);
                check(uri.getScheme().equals("https")&&uri.getHost().equals("auth.openai.com")
                    &&uri.getPath().equals("/api/accounts/authorize"),"fixed browser authorization route");
                auth=fields(uri.getRawQuery());requests.add(auth);
                check(auth.get("client_id").equals(first?"dynamic_agent_client":CLIENT),"dynamic registration used only once");
                check(first?"Scriflow".equals(auth.get("agent_name_hint")):!auth.containsKey("agent_name_hint"),"own application name");
                check(SCOPE.equals(auth.get("scope")) && ChatGptHttp.API.equals(auth.get("resource")),"plan permission and audience requested");
                String current=auth.get("ext_agent_host_id");
                check(current.startsWith("urn:uuid:")&&(host.isEmpty()||host.equals(current)),"stable opaque installation ID");
                host=current;
                check(!address.contains("TEST-SECRET")&&!auth.containsKey("code_verifier"),"no credentials sent via browser");
                Map<String,String> params=auth;
                FutureTask<Void> callback=new FutureTask<>(()->{
                    String redirect=params.get("redirect_uri");
                    check(redirect.matches("http://127\\.0\\.0\\.1:[0-9]+/auth/callback"),"loopback only");
                    String suffix="?code=code%2Bvalue&state="+params.get("state");
                    callback(redirect+"?code=bad&state=ignored&client_id=wrong",400);
                    callback(redirect+suffix+"&state=duplicate",400);
                    callback(redirect+suffix+"&iss=https://wrong.example",400);
                    callback(redirect+suffix+(first?"":"&client_id=wrong"),400);
                    callback(redirect+suffix+(first?"&client_id="+CLIENT:""),200);
                    return null;
                });
                attempts.add(callback);new Thread(callback).start();
            },new Cancellation());
            attempts.get(0).get(5,TimeUnit.SECONDS);
            Fake exchange=log.get(start);
            Map<String,String> post=fields(exchange.body.toString("UTF-8"));
            check(exchange.getURL().toString().equals(Route.TOKEN.url)&&CLIENT.equals(post.get("client_id"))
                &&"code+value".equals(post.get("code"))&&!post.containsKey("client_secret"),"exchange uses issued ID and decoded code");
            check(exchange.getRequestProperty("Authorization")==null&&!exchange.getInstanceFollowRedirects(),"exchange sends no bearer or redirects");
            check(post.get("redirect_uri").equals(requests.get(0).get("redirect_uri")),"identical callback in exchange");
            check(base(MessageDigest.getInstance("SHA-256").digest(bytes(post.get("code_verifier")))).equals(requests.get(0).get("code_challenge")),"PKCE challenge matches verifier");
        }

        private static void callback(String destination,int status)throws Exception{
            HttpURLConnection con=(HttpURLConnection)new URL(destination).openConnection(Proxy.NO_PROXY);
            con.setConnectTimeout(2000);con.setReadTimeout(3000);
            try {
                check(con.getResponseCode()==status,"callback status "+status);
                check("no-store".equals(con.getHeaderField("Cache-Control")),"callback cannot be cached");
            } finally {con.disconnect();}
        }
    }

    public static void main(String[] args)throws Exception {
        Security.addProvider(new NotebookAiSettingsTest.FakeAndroidProvider());
        Server server=new Server();
        verifyIdentities(server);
        NotebookAiSettingsTest.FakeContext context=new NotebookAiSettingsTest.FakeContext();
        NotebookAiSettings.Profile profile=NotebookAiSettings.addProfile(context,CHATGPT,"ChatGPT");
        ChatGptAccount account=new ChatGptAccount(context,profile.id,new ChatGptHttp(server));
        NotebookAiConfig connection=new NotebookAiConfig(CHATGPT,profile.id,ChatGptHttp.API,"","",null,account);
        NotebookAiClient client=new NotebookAiClient(server);
        fails(()->new NotebookAiConfig(CHATGPT,"https://proxy.example","model","").validate(),"no custom destination");
        fails(()->new NotebookAiConfig(CHATGPT,ChatGptHttp.API,"model","key").validate(),"no API key for ChatGPT");
        fails(()->client.catalog(connection,new Cancellation()),"no network before approval");
        check(server.log.isEmpty()&&!account.signedIn(),"new provider issues no requests");

        server.scope="openid email profile offline_access";
        server.login(account,true);
        check(!account.enabled()&&account.signedIn(),"identity alone grants no inference");
        int calls=server.log.size();
        fails(()->client.catalog(connection,new Cancellation()),"deny use after missing scope");
        check(server.log.size()==calls,"no access without consent");
        server.scope=SCOPE;
        server.lifetime=10;
        server.login(account,false);
        check(account.signedIn()&&account.enabled()&&account.label().equals("private@example.org"),"verified account label");
        check(account.firstWelcome()&&!account.firstWelcome(),"first-use message appears once");
        String stored=context.getSharedPreferences("chatgpt",0).getAll().toString();
        check(!stored.contains("TEST-SECRET")&&!stored.contains(CLIENT)&&!stored.contains("private@example.org"),"all account data encrypted");
        server.lifetime=3600;
        server.keyStatus=503;
        fails(()->client.catalog(connection,new Cancellation()),"signing key outage blocks refreshed credentials");
        check(server.refreshes==1&&account.signedIn(),"refresh saved across key service failure");
        server.keyStatus=200;
        List<NotebookAiModel> catalog=client.catalog(connection,new Cancellation());
        check(catalog.size()==2&&catalog.get(0).id.equals("z-model")&&catalog.get(0).vision==1
            &&catalog.get(0).name.equals("Chat Test")&&catalog.get(1).id.equals("a-model"),"only visible models, in provider order");
        check(server.refreshes==1&&server.last().getRequestProperty("Authorization").equals("Bearer access-TEST-SECRET-1"),
            "resume verification without reusing consumed token");
        NotebookAiModel model=catalog.get(0).withEffort("high");
        NotebookAiSettings.save(context,profile,profile.name,ChatGptHttp.API,model.id,"",Collections.singletonList(model),catalog,false);
        check(!NotebookAiSettings.activeProfile(context).id.equals(profile.id),"adding a ChatGPT account preserves default");
        NotebookAiSettings.selectModel(context,NotebookAiSettings.savedModels(context).get(0));
        NotebookAiConfig config=NotebookAiSettings.read(context);
        check(config.apiKey.isEmpty()&&config.account!=null&&config.specs.effort.equals("high")
            &&config.provider==CHATGPT&&NotebookAiSettings.configured(context),"selected provider has a handle and no API key");
        int beforeEffort=server.log.size();
        NotebookAiConfig low=NotebookAiSettings.selectEffort(context,config,"low");
        check(low.account==config.account&&low.apiKey.isEmpty()&&low.profile().equals(config.profile())
            &&NotebookAiSettings.read(context).specs.effort.equals("low"),"composer choice keeps the authorized account and reopens offline");
        NotebookAiConfig auto=NotebookAiSettings.selectEffort(context,low,"");
        check(!ChatGptResponses.request(auto,new NotebookAiConversation().question("Question").messages,false).has("reasoning"),
            "Automatic removes the ChatGPT effort override");
        fails(()->NotebookAiSettings.selectEffort(context,auto,"max"),"ChatGPT rejects unlisted effort levels");
        check(server.log.size()==beforeEffort&&NotebookAiSettings.read(context).specs.effort.isEmpty(),"local preference changes never call the account");
        testReply(NotebookAiSettings.selectEffort(context,auto,"high"),client,server);
        server.subject="somebody-else";
        fails(()->server.login(account,false),"reject changed account");
        server.subject="signed-user";
        check(account.enabled()&&account.label().equals("private@example.org"),"failed replacement retains original grant");
        server.apiStatus=307;
        fails(()->client.catalog(connection,new Cancellation()),"no redirects");
        check(!server.last().getInstanceFollowRedirects()&&server.last().closed,"close failed connections");
        server.apiStatus=200;
        CountDownLatch started=new CountDownLatch(1),finished=new CountDownLatch(1);
        FutureTask<String> outstanding=new FutureTask<>(()->account.authorized(new Cancellation(),token->{
            started.countDown();
            try{finished.await(5,TimeUnit.SECONDS);}catch(InterruptedException e){throw new IOException(e);}
            return "late reply";
        }));
        new Thread(outstanding).start();
        check(started.await(5,TimeUnit.SECONDS),"in-flight request started");
        check(account.signOut(false)&&account.registered()&&!account.enabled()&&!account.signedIn(),"revoke session and retain registration");
        finished.countDown();
        try{outstanding.get(5,TimeUnit.SECONDS);throw new AssertionError("late reply delivered after sign-out");}
        catch(ExecutionException e){check(e.getCause() instanceof InterruptedIOException,"sign-out stops active replies");}
        check(server.last().getURL().toString().equals(Route.REVOKE.url)
            &&fields(server.last().body.toString("UTF-8")).get("token").equals("renew-TEST-SECRET-1"),"revoke the latest token");
        calls=server.log.size();
        fails(()->client.catalog(config,new Cancellation()),"old handles cannot send after sign-out");
        check(server.log.size()==calls&&!NotebookAiSettings.configured(context)&&NotebookAiSettings.savedModels(context).isEmpty(),
            "signed-out profile cannot send or be picked");
        NotebookAiSession stale=new NotebookAiSession(Files.createTempDirectory("stale-plan").toFile(),config,Runnable::run,
            ()->{},Runnable::run,Runnable::run,(c,h,k)->{throw new AssertionError("sent after sign-out");});
        stale.load();
        stale.updateChat(stale.chat.draft("still editable"));
        stale.send("still editable");
        check(stale.chat.draft.equals("still editable")&&!stale.chat.awaitingReply()&&!stale.busy,"signed-out drafts stay editable");
        stale.close();
        server.lifetime=10;
        server.login(account,false);
        server.lifetime=3600;
        int count=server.refreshes;
        ExecutorService pool=Executors.newFixedThreadPool(2);
        try {
            Callable<String> get=()->account.authorized(new Cancellation(),token->token);
            Future<String> first=pool.submit(get),second=pool.submit(get);
            check(first.get().equals(second.get())&&server.refreshes==count+1,"simultaneous windows rotate a refresh token once");
        }finally{pool.shutdownNow();}
        server.lifetime=10;
        server.login(account,false);
        server.invalidRefresh=true;
        fails(()->client.catalog(connection,new Cancellation()),"invalid refresh blocks use");
        check(!account.signedIn()&&account.registered(),"terminal refresh expiry clears tokens but preserves client ID");
        server.invalidRefresh=false;
        server.login(account,false);
        server.revokeStatus=400;
        check(!account.signOut(true)&&!account.registered()&&!account.enabled(),"remote revocation failure still clears local credentials");
        NotebookAiSettings.deleteProfile(context,profile);
        check(NotebookAiSettings.profile(context,profile.id)==null,"profile deletion");
        System.out.println("ChatGPT: "+checks+" assertions passed (real loopback and signed test identity, consent, refresh, storage, Responses, search, usage and sign-out). No external requests.");
    }

    private static void verifyIdentities(Server s)throws Exception {
        JSONObject claims=s.claims("nonce");
        String jwt=s.signed(claims);
        ChatGptIdentity.verify(jwt,s.keys,CLIENT,"nonce","signed-user");
        fails(()->ChatGptIdentity.verify(jwt,s.keys,CLIENT,"other",""),"wrong nonce");
        fails(()->ChatGptIdentity.verify(jwt,s.keys,"bad-client","nonce",""),"wrong audience");
        fails(()->ChatGptIdentity.verify(s.signed(s.claims("nonce").put("iss","https://invalid.example")),s.keys,CLIENT,"nonce",""),"wrong issuer");
        fails(()->ChatGptIdentity.verify(s.signed(s.claims("nonce").put("exp",0)),s.keys,CLIENT,"nonce",""),"expired identity");
        String altered=jwt.substring(0,jwt.indexOf('.')+1)+base(bytes(s.claims("nonce").put("sub","wrong").toString()))+jwt.substring(jwt.lastIndexOf('.'));
        fails(()->ChatGptIdentity.verify(altered,s.keys,CLIENT,"nonce",""),"invalid signature");
        try(ChatGptLoopback listener=new ChatGptLoopback("")){
            Cancellation cancel=new Cancellation();cancel.cancel();
            fails(()->listener.await(cancel),"listener cancellation");
        }
    }

    private static void testReply(NotebookAiConfig config, NotebookAiClient client, Server server)throws Exception {
        NotebookAiConversation original=new NotebookAiConversation()
            .attach(new NotebookAiAttachment("ink",new byte[]{(byte)137,80,78,71,13,10,26,10}))
            .attach(new NotebookAiAttachment("Note",bytes("%PDF-1.4\ncontent\n%%EOF")))
            .attach(new NotebookAiAttachment("notes.md",bytes("abc")))
            .question("Check this").answer("Earlier").question("Discuss");
        NotebookAiConversation chat=NotebookAiConversation.fromSnapshot(NotebookAiConversation.snapshot(original));
        check(NotebookAiClient.nativeFiles(config),"local file picker needs no DeepSeek account");
        try{
            NotebookAiClient.validateAttachments(new NotebookAiConfig(NotebookAiConfig.Provider.DEEPSEEK,"https://api.deepseek.com","flash","key"),chat.messages);
            throw new AssertionError("document routed to unsupported provider");
        }catch(IOException expected){check(expected.getMessage().contains("ChatGPT"),"block incompatible documents");}
        String query="data: {\"type\":\"response.output_item.done\",\"item\":{\"type\":\"web_search_call\",\"id\":\"s1\","
            +"\"action\":{\"query\":\"diffusion\"}}}\n\n";
        String source="data: {\"type\":\"response.output_text.annotation.added\","
            +"\"annotation\":{\"type\":\"url_citation\",\"title\":\"Physics\",\"url\":\"https://example.org/paper\"}}\n\n";
        server.answer=query+DELTA+source+DONE.replace("\"status\":\"completed\"",
            "\"status\":\"completed\",\"usage\":{\"input_tokens\":1400,\"input_tokens_details\":{\"cached_tokens\":1024},\"output_tokens\":54}");
        List<String> progress=new ArrayList<>(),events=new ArrayList<>();
        NotebookAiClient.Reply reply=client.web(config,chat.requestMessages(),new Cancellation(),progress::add,
            (q,c)->{throw new AssertionError("ChatGPT must not contact DeepSeek");},(status,evidence)->events.add(evidence));
        check(reply.text.equals("Hello")&&progress.contains("Hello")&&reply.evidence.contains("diffusion")
            &&reply.evidence.contains("https://example.org/paper")&&!events.isEmpty(),"streamed answer with ChatGPT citations");
        check(reply.usage.input==1400&&reply.usage.output==54&&reply.usage.cached==1024,"ChatGPT response usage with web search");
        Fake request=server.last();
        check(request.getURL().toString().equals("https://api.openai.com/v1/responses")&&request.getRequestMethod().equals("POST")
            &&!request.getInstanceFollowRedirects()&&request.getRequestProperty("Authorization").equals("Bearer access-TEST-SECRET-1"),"official authenticated Responses endpoint");
        JSONObject payload=new JSONObject(request.body.toString("UTF-8"));
        check(!payload.getBoolean("store")&&payload.getBoolean("stream")&&!payload.has("instructions")&&!payload.has("messages")
            &&!payload.has("max_output_tokens")&&!payload.has("previous_response_id")&&!payload.has("temperature"),"stateless plan request");
        check(payload.getJSONObject("reasoning").getString("effort").equals("high")
            &&payload.getJSONArray("tools").getJSONObject(0).getString("type").equals("web_search"),"native search and thinking effort");
        JSONArray input=payload.getJSONArray("input"),parts=input.getJSONObject(1).getJSONArray("content");
        check(input.getJSONObject(0).getString("role").equals("developer")
            &&input.getJSONObject(0).getString("content").equals(NotebookAiClient.SYSTEM),"reusable instructions precede the chat");
        check(input.length()==4&&input.getJSONObject(2).getString("role").equals("assistant")&&input.getJSONObject(3).getString("content").equals("Discuss"),"active branch only");
        check(parts.getJSONObject(1).getString("image_url").startsWith("data:image/png;base64,")
            &&parts.getJSONObject(2).getString("file_data").startsWith("data:application/pdf;base64,")
            &&parts.getJSONObject(2).getString("filename").equals("Note.pdf"),"inline image and notebook PDF");
        check(parts.getJSONObject(3).getString("filename").equals("notes.md")
            &&parts.getJSONObject(3).getString("file_data").equals("data:text/markdown;base64,YWJj"),"native document survives reload");
        check(!ChatGptResponses.request(config,chat.messages,false).has("tools"),"no search by default");
        server.answer=DELTA+DONE.replace("\"status\":\"completed\"",
            "\"status\":\"completed\",\"usage\":{\"input_tokens\":1600,\"input_tokens_details\":{\"cached_tokens\":1200,\"cache_write_tokens\":400}}");
        reply=client.stream(config,chat.requestMessages(),new Cancellation(),progress::add);
        check(reply.usage.cached==1200&&reply.usage.written==400&&reply.usage.input==1600,"ordinary ChatGPT reply includes distinct cache reads and writes");
        JSONArray first=new JSONObject(server.last().body.toString("UTF-8")).getJSONArray("input");
        JSONArray second=ChatGptResponses.request(config,chat.answer(reply.text,"model","",reply.usage).question("Next").requestMessages(),false).getJSONArray("input");
        for(int i=0;i<first.length();i++)check(first.getJSONObject(i).similar(second.getJSONObject(i)),"plain follow-up preserves the full request prefix");
        NotebookAiContext.Plan plan=NotebookAiContext.plan(chat,config,true);
        NotebookAiClient.Reply summary=client.complete(config,plan.request.requestMessages(),new Cancellation());
        JSONObject summaryBody=new JSONObject(server.last().body.toString("UTF-8"));
        check(!summaryBody.has("tools")&&summaryBody.getBoolean("stream")&&!summaryBody.getBoolean("store")
            &&server.last().getURL().toString().equals(ChatGptHttp.API+"/responses")&&!summaryBody.toString().contains("Discuss"),
            "compaction stays on ChatGPT without search or the pending question");
        JSONObject followUp=ChatGptResponses.request(config,chat.summarized(plan.result(summary)).requestMessages(),true);
        check(!followUp.toString().contains("file_data")&&followUp.getJSONArray("input").getJSONObject(2).getString("content").equals("Hello")
            &&followUp.has("tools"),"ChatGPT receives the compacted context before resuming web search");
        server.answer=DELTA+"data: {\"type\":\"response.failed\",\"response\":{\"error\":{\"code\":\"subscription_sharing_usage_limit_exceeded\",\"message\":\"TEST-SECRET\"}}}\n\n";
        try{client.stream(config,chat.messages,new Cancellation(),progress::add);throw new AssertionError("accepted failed stream");}
        catch(IOException e){check(e.getMessage().contains("Manage usage")&&!e.getMessage().contains("TEST-SECRET"),"quota errors after text show only safe recovery");}
        server.answer=DELTA+"data: [DONE]\n\n";
        fails(()->client.complete(config,chat.messages,new Cancellation()),"require response.completed");
        server.answer=DELTA+"data: {\"type\":\"response.incomplete\"}\n\n";
        fails(()->client.complete(config,chat.messages,new Cancellation()),"incomplete responses not accepted");
        Cancellation cancelled=new Cancellation();
        server.answer=DELTA+DONE;
        fails(()->client.stream(config,chat.messages,cancelled,t->cancelled.cancel()),"stop during reply");
        File root=Files.createTempDirectory("chatgpt-history").toFile();
        String id=NotebookAiHistory.newId();
        NotebookAiHistory.save(root,id,config,1,chat);
        NotebookAiHistory.Saved saved=NotebookAiHistory.read(root,id);
        check(saved.entry.config.account==null&&saved.entry.config.apiKey.isEmpty()&&saved.entry.config.providerId.equals(config.providerId)
            &&saved.entry.config.provider==CHATGPT,"history keeps only the public destination");
        NotebookAiHistory.delete(root,id);
    }
}
