package org.eink.inkprobe.notebook;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import java.io.InputStream;
import java.io.OutputStream;
import java.security.*;
import java.security.cert.Certificate;
import java.security.spec.AlgorithmParameterSpec;
import java.util.*;
import javax.crypto.KeyGeneratorSpi;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

/** Real settings and AES/GCM with an in-memory Android-Keystore substitute; no network. */
public final class NotebookAiSettingsTest {
    private static int checks;
    public static void main(String[] args) throws Exception {
        Security.addProvider(new FakeAndroidProvider());
        composerEffort();
        FakeContext context=new FakeContext();
        NotebookAiSettings.Profile legacy=NotebookAiSettings.profile(context,"OPENAI");
        NotebookAiModel oldModel=new NotebookAiModel("legacy-model");
        NotebookAiSettings.save(context,legacy,"OpenAI",legacy.provider.baseUrl,oldModel.id,"legacy-secret",Collections.singletonList(oldModel),null);
        check(NotebookAiSettings.apiKey(context,legacy).equals("legacy-secret"),"legacy provider credentials remain readable");
        check(!context.preferences.values.toString().contains("legacy-secret"),"preferences do not contain the plaintext credential");
        NotebookCredentials papers = new NotebookCredentials("scriflow-alphaxiv-v1");
        String encrypted = papers.encrypt("mcp", "alpha-secret");
        check(!encrypted.contains("alpha-secret") && papers.decrypt("mcp", encrypted).equals("alpha-secret"),
            "alphaXiv key is encrypted and can be reopened");
        try {
            new NotebookCredentials("scriflow-ai-credentials-v1").decrypt("mcp", encrypted);
            throw new AssertionError("credential moved between services");
        } catch (GeneralSecurityException expected) { /* separate Keystore aliases */ }
        NotebookAiSettings.Profile one=NotebookAiSettings.addProfile(context,NotebookAiConfig.Provider.CUSTOM,"Institute A");
        NotebookAiSettings.Profile two=NotebookAiSettings.addProfile(context,NotebookAiConfig.Provider.CUSTOM,"Institute B");
        String url="https://ai.example/v1";NotebookAiModel modelA=new NotebookAiModel("model-a"),modelB=new NotebookAiModel("model-b");
        NotebookAiSettings.save(context,one,"Institute A",url,modelA.id,"key-for-a",Collections.singletonList(modelA),null);
        NotebookAiSettings.save(context,two,"Institute B",url,modelB.id,"key-for-b",Collections.singletonList(modelB),null);
        check(!one.id.equals(two.id)&&NotebookAiSettings.profiles(context).size()==4,"multiple custom providers keep distinct stable identities");
        check(NotebookAiSettings.apiKey(context,one).equals("key-for-a")&&NotebookAiSettings.apiKey(context,two).equals("key-for-b"),"same-endpoint providers retain independent encrypted keys");
        check(NotebookAiSettings.models(context,one,url).get(0).id.equals("model-a")&&NotebookAiSettings.models(context,two,url).get(0).id.equals("model-b"),"same-endpoint model selections stay isolated");
        NotebookAiConfig first=NotebookAiSettings.savedModels(context).stream().filter(value->value.providerId.equals(one.id)).findFirst().get();
        NotebookAiSettings.selectModel(context,first);
        check(NotebookAiSettings.publicConfig(context).providerId.equals(one.id)&&NotebookAiSettings.read(context).apiKey.equals("key-for-a"),"switching models selects the correct provider and credential");
        NotebookAiSettings.Profile deep = NotebookAiSettings.profiles(context).get(0);
        check(deep.provider == NotebookAiConfig.Provider.DEEPSEEK && !NotebookAiSettings.fullAiAvailable(context,deep),
            "DeepSeek is listed first and requires its own key");
        NotebookAiSettings.save(context,deep,deep.name,deep.provider.baseUrl,"","deep-key",null,null);
        check(NotebookAiSettings.fullAiAvailable(context,deep) && !NotebookAiSettings.fullAiAvailable(context,one),
            "only an official DeepSeek profile unlocks advanced features");
        check(NotebookAiSettings.read(context).apiKey.equals("key-for-a"),"adding a Full AI key preserves selected basic billing");
        NotebookAiSettings.save(context,deep,deep.name,"https://proxy.example/v1","","proxy-key",null,null);
        check(!NotebookAiSettings.fullAiAvailable(context,deep),"a proxy credential cannot unlock official services");
        NotebookAiSettings.save(context,deep,deep.name,"https://api.deepseek.com/v1/","","deep-key",null,null);
        NotebookAiSettings.removeKey(context,deep);
        check(!NotebookAiSettings.fullAiAvailable(context,deep),"removing the official key locks Full AI");
        NotebookAiSettings.save(context,one,"Renamed institute",url,modelA.id,"",Collections.singletonList(modelA),null);
        check(NotebookAiSettings.name(context,one.id,one.provider).equals("Renamed institute")&&NotebookAiSettings.apiKey(context,one).equals("key-for-a"),"renaming preserves the profile and its credential");
        try { NotebookAiSettings.connection(context,one,"https://other.example/v1","model-a",""); throw new AssertionError("old key reused on changed endpoint"); }
        catch(IllegalArgumentException expected){checks++;}
        check(NotebookAiSettings.apiKey(context,one).equals("key-for-a"),"rejecting a changed endpoint leaves the original key intact");
        check(NotebookAiSettings.connection(context,one,"https://other.example/v1","model-a","explicit-new-key").apiKey.equals("explicit-new-key"),"a replacement key can explicitly configure a new endpoint");
        String aKey="profile."+one.id+".key",bKey="profile."+two.id+".key";
        Object original=context.preferences.values.get(bKey);context.preferences.values.put(bKey,context.preferences.values.get(aKey));
        try {NotebookAiSettings.apiKey(context,two);throw new AssertionError("credential moved between profiles");}
        catch(GeneralSecurityException expected){checks++;}
        context.preferences.values.put(bKey,original);
        check(NotebookAiSettings.apiKey(context,two).equals("key-for-b"),"authenticated provider identity rejects key substitution without corrupting the original");
        NotebookAiSettings.save(context,two,two.name,url,modelB.id,"",Collections.singletonList(modelB),null,false);
        check(NotebookAiSettings.activeProfile(context).id.equals(one.id),"editing another provider keeps the existing default");
        NotebookAiSettings.save(context,two,two.name,url,"","",Collections.emptyList(),null,false);
        check(NotebookAiSettings.savedModels(context).stream().noneMatch(config->config.providerId.equals(two.id)),"removing the last model clears it from the model picker");
        NotebookAiSettings.deleteProfile(context,one);
        check(NotebookAiSettings.profile(context,one.id)==null&&!context.preferences.contains(aKey)
            &&NotebookAiSettings.models(context,one,url).isEmpty(),"provider deletion removes the account key and model selections");
        check(NotebookAiSettings.activeProfile(context).id.equals(legacy.id)&&NotebookAiSettings.apiKey(context,two).equals("key-for-b"),
            "deleting the default picks another usable provider and leaves other credentials intact");
        NotebookAiSettings.deleteProfile(context,legacy);
        check(NotebookAiSettings.profile(context,legacy.id)==null&&!NotebookAiSettings.hasKey(context,legacy)
            &&NotebookAiSettings.profiles(context).stream().noneMatch(choice->choice.id.equals(legacy.id)),
            "a removed legacy provider no longer appears under its old identity");
        System.out.println("NotebookAiSettings: "+checks+" assertions passed (legacy migration, provider names, encrypted key and model isolation). No live API calls.");
    }
    private static void check(boolean value,String message){checks++;if(!value)throw new AssertionError(message);}

    private static void composerEffort()throws Exception{
        FakeContext context=new FakeContext();
        NotebookAiSettings.Profile deep=NotebookAiSettings.profile(context,"DEEPSEEK");
        String official=deep.provider.baseUrl;
        NotebookAiSettings.save(context,deep,deep.name,official,"","speech-key",null,null);
        NotebookAiConfig initial=NotebookAiSettings.configuration(context,deep,official,deep.provider.model,"speech-key");
        check(initial.specs.efforts.equals(Arrays.asList("low","high","max")),"initial official Flash offers documented effort before fetching");
        NotebookAiConfig flash=NotebookAiSettings.selectEffort(context,initial,"max");
        check(flash.apiKey.equals(initial.apiKey)&&NotebookAiSettings.publicConfig(context).model.equals(initial.model)
            &&NotebookAiSettings.model(context,deep,official,initial.model).effort.equals("max"),
            "the implicit Flash model keeps its effort on reopen");
        check(NotebookAiSettings.model(context,deep,"https://proxy.example",initial.model).efforts.isEmpty(),
            "similar IDs on another endpoint never inherit official defaults");
        String url="https://ai.example/v1";
        NotebookAiSettings.Profile a=NotebookAiSettings.addProfile(context,NotebookAiConfig.Provider.CUSTOM,"Work");
        NotebookAiSettings.Profile b=NotebookAiSettings.addProfile(context,NotebookAiConfig.Provider.CUSTOM,"Home");
        NotebookAiModel model=new NotebookAiModel("same").edit(40000,0,8000,4096,1,"low,high","low");
        NotebookAiModel other=new NotebookAiModel("other").edit(0,0,0,0,-1,"low,high","low");
        NotebookAiSettings.save(context,a,a.name,url,other.id,"work-key",Arrays.asList(other,model),null);
        NotebookAiSettings.save(context,b,b.name,url,model.id,"home-key",Collections.singletonList(model),null);
        NotebookAiConfig current=NotebookAiSettings.configuration(context,a,url,model.id,"work-key");
        NotebookAiConfig high=NotebookAiSettings.selectEffort(context,current,"high");
        check(high.specs.effort.equals("high")&&high.specs.reply==4096&&high.specs.vision==1&&high.apiKey.equals("work-key")
            &&NotebookAiSettings.model(context,a,url,model.id).effort.equals("high"),"effort persists without overwriting overrides or keys");
        check(NotebookAiSettings.read(context).providerId.equals(b.id)&&NotebookAiSettings.read(context).specs.effort.equals("low")
            &&NotebookAiSettings.model(context,a).equals(other.id)&&NotebookAiSettings.model(context,a,url,other.id).effort.equals("low"),
            "same-model profiles and neighboring models retain their own effort and default selection");
        NotebookAiSettings.save(context,a,a.name,url,other.id,"",Collections.singletonList(other),Collections.singletonList(model),false);
        check(NotebookAiSettings.selectEffort(context,current,"high").specs.effort.equals("high")
            &&NotebookAiSettings.models(context,a,url).size()==1,"archived-only model is not restored to the picker");
        NotebookAiSettings.deleteProfile(context,a);
        try{NotebookAiSettings.selectEffort(context,current,"low");throw new AssertionError("deleted provider restored");}
        catch(java.io.IOException expected){checks++;}
    }

    static final class FakeContext extends Context {
        final FakePreferences preferences=new FakePreferences();
        @Override public SharedPreferences getSharedPreferences(String name,int mode){return preferences;}
    }
    private static final class FakePreferences implements SharedPreferences {
        final Map<String,Object> values=new HashMap<>();
        public Map<String,?> getAll(){return new HashMap<>(values);}
        public String getString(String key,String fallback){Object v=values.get(key);return v instanceof String?(String)v:fallback;}
        public boolean getBoolean(String key,boolean fallback){Object v=values.get(key);return v instanceof Boolean?(Boolean)v:fallback;}
        public boolean contains(String key){return values.containsKey(key);}
        public Editor edit(){return new Editor(){final Map<String,Object> pending=new HashMap<>();final Set<String> removed=new HashSet<>();
            public Editor putString(String k,String v){pending.put(k,v);return this;}public Editor putBoolean(String k,boolean v){pending.put(k,v);return this;}
            public Editor remove(String k){removed.add(k);return this;}public boolean commit(){for(String k:removed)values.remove(k);values.putAll(pending);return true;}};}
    }
    public static final class FakeAndroidProvider extends Provider {
        public FakeAndroidProvider(){super("AndroidKeyStore",1.0,"Test-only in-memory key store");put("KeyStore.AndroidKeyStore",MemoryKeyStore.class.getName());put("KeyGenerator.AES",MemoryGenerator.class.getName());}
    }
    public static final class MemoryGenerator extends KeyGeneratorSpi {
        private String alias;
        protected void engineInit(SecureRandom random){}
        protected void engineInit(int size,SecureRandom random){}
        protected void engineInit(AlgorithmParameterSpec spec,SecureRandom random){alias=((KeyGenParameterSpec)spec).alias;}
        protected SecretKey engineGenerateKey(){byte[] bytes=new byte[32];new SecureRandom().nextBytes(bytes);SecretKey key=new SecretKeySpec(bytes,"AES");MemoryKeyStore.keys.put(alias,key);return key;}
    }
    public static final class MemoryKeyStore extends KeyStoreSpi {
        static final Map<String,Key> keys=new HashMap<>();
        public Key engineGetKey(String alias,char[] password){return keys.get(alias);}
        public Certificate[] engineGetCertificateChain(String alias){return null;}
        public Certificate engineGetCertificate(String alias){return null;}
        public Date engineGetCreationDate(String alias){return new Date(1);}
        public void engineSetKeyEntry(String alias,Key key,char[] password,Certificate[] chain){keys.put(alias,key);}
        public void engineSetKeyEntry(String alias,byte[] key,Certificate[] chain){}
        public void engineSetCertificateEntry(String alias,Certificate certificate){}
        public void engineDeleteEntry(String alias){keys.remove(alias);}
        public Enumeration<String> engineAliases(){return Collections.enumeration(keys.keySet());}
        public boolean engineContainsAlias(String alias){return keys.containsKey(alias);}
        public int engineSize(){return keys.size();}
        public boolean engineIsKeyEntry(String alias){return keys.containsKey(alias);}
        public boolean engineIsCertificateEntry(String alias){return false;}
        public String engineGetCertificateAlias(Certificate certificate){return null;}
        public void engineStore(OutputStream stream,char[] password){}
        public void engineLoad(InputStream stream,char[] password){}
    }
}
