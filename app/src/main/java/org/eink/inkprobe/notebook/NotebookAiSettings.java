package org.eink.inkprobe.notebook;

import android.content.Context;
import android.content.SharedPreferences;
import java.io.IOException;
import java.security.GeneralSecurityException;
import java.util.*;

/** Credentials stay encrypted with an app-owned Android Keystore key, outside note backups. */
final class NotebookAiSettings {
    private static final NotebookCredentials KEYS = new NotebookCredentials("scriflow-ai-credentials-v1");
    static final class Profile {
        final String id, name;
        final NotebookAiConfig.Provider provider;
        Profile(String id,String name,NotebookAiConfig.Provider provider){this.id=id;this.name=name;this.provider=provider;}
        @Override public String toString(){return name;}
    }
    private NotebookAiSettings() { }
    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences("aiSettings",Context.MODE_PRIVATE);
    }
    static String dictationProfile(Context context){return prefs(context).getString("chatGptDictationProfile","");}
    static void dictationProfile(Context context,String id){prefs(context).edit().putString("chatGptDictationProfile",id).apply();}
    private static String prefix(Profile profile){return profile.id.equals(profile.provider.name())?profile.id:"profile."+profile.id;}
    private static String checkedName(String value){
        String name=value==null?"":value.trim();
        if(name.isEmpty()||name.length()>80)throw new IllegalArgumentException("Enter a provider name of at most 80 characters");
        for(int i=0;i<name.length();i++)if(Character.isISOControl(name.charAt(i)))throw new IllegalArgumentException("Enter a valid provider name");
        return name;
    }
    private static Profile legacy(Context context,NotebookAiConfig.Provider provider){
        return new Profile(provider.name(),prefs(context).getString("profile."+provider.name()+".name",provider.label),provider);
    }
    static Profile profile(Context context,String id){
        if(id==null||prefs(context).getBoolean("profile."+id+".deleted",false))return null;
        try{return legacy(context,NotebookAiConfig.Provider.valueOf(id));}catch(IllegalArgumentException ignored){}
        String raw=prefs(context).getString("profile."+id+".type","");
        try{
            NotebookAiConfig.Provider provider=NotebookAiConfig.Provider.valueOf(raw);
            if(!NotebookAiConfig.validProviderId(provider,id))return null;
            return new Profile(id,checkedName(prefs(context).getString("profile."+id+".name",provider.label)),provider);
        }catch(IllegalArgumentException ignored){return null;}
    }
    static java.util.List<Profile> profiles(Context context){
        SharedPreferences p=prefs(context);java.util.List<Profile> result=new java.util.ArrayList<>();
        String active=p.getString("activeProfile",p.getString("provider","DEEPSEEK"));
        for(NotebookAiConfig.Provider provider:NotebookAiConfig.Provider.values())if(!p.getBoolean("profile."+provider.name()+".deleted",false)
                &&(provider==NotebookAiConfig.Provider.DEEPSEEK||provider.name().equals(active)
                ||p.contains(provider.name()+".url")||p.contains(provider.name()+".model")||p.contains(provider.name()+".key")))
            result.add(legacy(context,provider));
        for(String id:p.getString("profiles.ids","").split("\n")){Profile profile=profile(context,id);if(profile!=null&&!id.equals(profile.provider.name()))result.add(profile);}
        result.sort(java.util.Comparator.comparing(profile -> profile.provider != NotebookAiConfig.Provider.DEEPSEEK));
        return result;
    }
    static boolean fullAiAvailable(Context context, Profile profile) {
        if (profile == null || profile.provider != NotebookAiConfig.Provider.DEEPSEEK || !hasKey(context, profile)) return false;
        String base = baseUrl(context, profile);
        return base.matches("https://api\\.deepseek\\.com(?:/v1)?(?:/chat/completions)?/?");
    }

    static Profile activeProfile(Context context){
        SharedPreferences p=prefs(context);String id=p.getString("activeProfile",p.getString("provider","DEEPSEEK"));
        Profile profile=profile(context,id);
        if(profile!=null)return profile;
        for(Profile choice:profiles(context))if(configured(context,choice))return choice;
        return legacy(context,NotebookAiConfig.Provider.DEEPSEEK);
    }
    static synchronized Profile addProfile(Context context,NotebookAiConfig.Provider provider,String name)throws IOException{
        if(provider==null)throw new IllegalArgumentException("Choose a provider type");
        if(profiles(context).size()>=64)throw new IOException("This device supports up to 64 AI providers");
        String label=checkedName(name);String id="p-"+java.util.UUID.randomUUID();SharedPreferences p=prefs(context);
        String ids=p.getString("profiles.ids","");
        if(!p.edit().putString("profiles.ids",ids.isEmpty()?id:ids+"\n"+id)
                .putString("profile."+id+".type",provider.name()).putString("profile."+id+".name",label)
                .putString("profile."+id+".url",provider.baseUrl).putString("profile."+id+".model","").commit())
            throw new IOException("Could not add the provider. Try again.");
        return new Profile(id,label,provider);
    }
    static boolean deleteProfile(Context context,Profile profile)throws IOException{
        // Revocation may take time. Never hold the shared settings lock during network I/O.
        boolean confirmed=profile.provider!=NotebookAiConfig.Provider.CHATGPT||new ChatGptAccount(context,profile.id).signOut(true);
        removeProfile(context,profile);
        return confirmed;
    }
    private static synchronized void removeProfile(Context context,Profile profile)throws IOException{
        SharedPreferences p=prefs(context);
        if(profile(context,profile.id)==null)return;
        boolean active=activeProfile(context).id.equals(profile.id);
        String root=prefix(profile), library=libraryKey(profile,baseUrl(context,profile));
        List<String> ids=new ArrayList<>(Arrays.asList(p.getString("profiles.ids","").split("\n")));
        ids.remove(profile.id);ids.remove("");
        SharedPreferences.Editor editor=p.edit().putString("profiles.ids",String.join("\n",ids));
        for(String suffix:Arrays.asList(".url",".model",".key",".configured"))editor.remove(root+suffix);
        editor.remove("profile."+profile.id+".name").remove("profile."+profile.id+".type");
        editor.remove(library).remove("catalog."+library);
        if(profile.id.equals(profile.provider.name())) {
            // Old chats retain their identity and can be opened with a different model.
            editor.putBoolean("profile."+profile.id+".deleted",true);
        } else {
            for(String key:p.getAll().keySet())if((key.startsWith("models.")||key.startsWith("catalog.models."))
                &&key.endsWith("."+profile.id))editor.remove(key);
        }
        if(active){
            Profile next=null;
            for(Profile choice:profiles(context))if(!choice.id.equals(profile.id)){
                if(next==null)next=choice;
                if(configured(context,choice)){next=choice;break;}
            }
            if(next==null) editor.remove("activeProfile").remove("provider").remove("configured");
            else editor.putString("activeProfile",next.id).putString("provider",next.provider.name())
                .putBoolean("configured",configured(context,next));
        }
        if(!editor.commit())throw new IOException("Could not delete the provider. Try again.");
    }
    static String baseUrl(Context context,Profile profile){return prefs(context).getString(prefix(profile)+".url",profile.provider.baseUrl);}
    static String model(Context context,Profile profile){return prefs(context).getString(prefix(profile)+".model",profile.provider.model);}
    static boolean hasKey(Context context,Profile profile){return prefs(context).contains(prefix(profile)+".key");}
    static boolean configured(Context context,Profile profile){
        if(profile.provider==NotebookAiConfig.Provider.CHATGPT)
            return !model(context,profile).isEmpty()&&new ChatGptAccount(context,profile.id).enabled();
        SharedPreferences p=prefs(context);String flag=prefix(profile)+".configured";
        if(p.contains(flag))return p.getBoolean(flag,false);
        return !model(context,profile).isEmpty()&&(hasKey(context,profile)||profile.provider==NotebookAiConfig.Provider.CUSTOM&&p.contains(prefix(profile)+".url"));
    }
    static String name(Context context,String id,NotebookAiConfig.Provider provider){Profile profile=profile(context,id);return profile==null||profile.provider!=provider?provider.label:profile.name;}
    static NotebookAiConfig.Provider provider(Context context) {
        try { return NotebookAiConfig.Provider.valueOf(prefs(context).getString("provider","DEEPSEEK")); }
        catch (IllegalArgumentException error) { return NotebookAiConfig.Provider.DEEPSEEK; }
    }
    static String baseUrl(Context context,NotebookAiConfig.Provider provider) {
        return prefs(context).getString(provider.name()+".url",provider.baseUrl);
    }
    static String model(Context context,NotebookAiConfig.Provider provider) {
        return prefs(context).getString(provider.name()+".model",provider.model);
    }
    static boolean hasKey(Context context,NotebookAiConfig.Provider provider) {
        return prefs(context).contains(provider.name()+".key");
    }
    static boolean configured(Context context) { return configured(context,activeProfile(context)); }
    static NotebookAiConfig publicConfig(Context context) {
        Profile profile=activeProfile(context);
        String current=model(context,profile);
        if(current.isEmpty()&&suggestedDeepSeekModel(context,profile))current=profile.provider.model;
        return configuration(context,profile,baseUrl(context,profile),current,"");
    }
    static NotebookAiConfig configuration(Context context,NotebookAiConfig.Provider provider,String url,String model,String key) {
        NotebookAiModel specs=model(context,provider,url,model);
        return new NotebookAiConfig(provider,url,model,key,specs);
    }
    static NotebookAiConfig configuration(Context context,Profile profile,String url,String model,String key) {
        return new NotebookAiConfig(profile.provider,profile.id,url,model,key,model(context,profile,url,model),
            profile.provider==NotebookAiConfig.Provider.CHATGPT?new ChatGptAccount(context,profile.id):null);
    }
    private static String libraryKey(NotebookAiConfig.Provider provider,String url) {
        return "models."+new NotebookAiConfig(provider,url,"","").profile();
    }
    private static String libraryKey(Profile profile,String url){
        String key=libraryKey(profile.provider,url);return profile.id.equals(profile.provider.name())?key:key+"."+profile.id;
    }
    static boolean suggestedDeepSeekModel(Context context,Profile profile){
        return fullAiAvailable(context,profile)&&!hasSavedModels(context,profile,baseUrl(context,profile));
    }
    static boolean hasSavedModels(Context context,Profile profile,String url){
        return prefs(context).contains(libraryKey(profile,url));
    }
    static java.util.List<NotebookAiModel> models(Context context,NotebookAiConfig.Provider provider,String url) {
        return NotebookAiModelLibrary.decode(prefs(context).getString(libraryKey(provider,url),"[]"));
    }
    static NotebookAiModel model(Context context,NotebookAiConfig.Provider provider,String url,String id) {
        for(NotebookAiModel value:catalog(context,provider,url))if(value.id.equals(id))return value;
        return id.isEmpty()?null:new NotebookAiModel(id);
    }
    static void saveModels(Context context,NotebookAiConfig.Provider provider,String url,java.util.List<NotebookAiModel> models)throws IOException {
        String encoded=NotebookAiModelLibrary.encode(models);
        if(!prefs(context).edit().putString(libraryKey(provider,url),encoded).commit())throw new IOException("Could not save selected models. Check storage and retry.");
    }
    static java.util.List<NotebookAiModel> catalog(Context context,NotebookAiConfig.Provider provider,String url){
        java.util.List<NotebookAiModel> cached=NotebookAiModelLibrary.catalog(prefs(context).getString("catalog."+libraryKey(provider,url),"[]"));
        java.util.LinkedHashMap<String,NotebookAiModel> values=new java.util.LinkedHashMap<>();for(NotebookAiModel model:cached)values.put(model.id,model);
        for(NotebookAiModel model:models(context,provider,url)){
            NotebookAiModel latest=values.get(model.id);values.put(model.id,latest==null||!latest.known()?model:latest.refreshed(model));
        }
        return new java.util.ArrayList<>(values.values());
    }
    static void saveCatalog(Context context,NotebookAiConfig.Provider provider,String url,java.util.List<NotebookAiModel> models)throws IOException{
        if(!prefs(context).edit().putString("catalog."+libraryKey(provider,url),NotebookAiModelLibrary.encodeCatalog(models)).commit())throw new IOException("Could not save the model list. Check storage and retry.");
    }
    static java.util.List<NotebookAiModel> models(Context context,Profile profile,String url){
        return NotebookAiModelLibrary.decode(prefs(context).getString(libraryKey(profile,url),"[]"));
    }
    static java.util.List<NotebookAiModel> catalog(Context context,Profile profile,String url){
        return NotebookAiModelLibrary.catalog(prefs(context).getString("catalog."+libraryKey(profile,url),"[]"));
    }
    static NotebookAiModel model(Context context,Profile profile,String url,String id){
        if(id.isEmpty())return null;
        NotebookAiModel latest=NotebookAiModelLibrary.find(catalog(context,profile,url),id);
        NotebookAiModel saved=NotebookAiModelLibrary.find(models(context,profile,url),id);
        String endpoint=new NotebookAiConfig(profile.provider,url,"","").endpoint();
        if(latest!=null&&latest.known())return latest.withDocumentedEfforts(profile.provider,endpoint).refreshed(saved);
        return (saved==null?new NotebookAiModel(id):saved).withDocumentedEfforts(profile.provider,endpoint);
    }
    /** Update only this model. Keep the live credential, default provider and conversation intact. */
    static synchronized NotebookAiConfig selectEffort(Context context,NotebookAiConfig current,String effort)throws IOException{
        Profile profile=profile(context,current.providerId);
        if(profile==null||profile.provider!=current.provider||
                !new NotebookAiConfig(profile.provider,baseUrl(context,profile),"","").sameEndpoint(current))
            throw new IOException("The provider changed. Choose the model again.");
        NotebookAiModel specs=model(context,profile,current.baseUrl,current.model);
        if(specs==null||specs.efforts.isEmpty()||!effort.isEmpty()&&!specs.efforts.contains(effort))
            throw new IOException("Reasoning options changed. Choose the model again.");
        NotebookAiModel updated=specs.withEffort(effort);
        List<NotebookAiModel> selected=models(context,profile,current.baseUrl);
        NotebookAiModel previous=NotebookAiModelLibrary.find(selected,current.model);
        // An archived chat can still use a catalog model removed from the picker.
        // Don't re-add it or change the active model on the user's behalf.
        String preferred=model(context,profile);
        boolean suggested=preferred.isEmpty()&&current.model.equals(profile.provider.model)&&suggestedDeepSeekModel(context,profile);
        boolean implicit=suggested||!hasSavedModels(context,profile,current.baseUrl)&&current.model.equals(preferred);
        if(previous!=null||implicit){
            if(previous==null)selected.add(updated);
            else selected.set(selected.indexOf(previous),updated);
            SharedPreferences.Editor editor=prefs(context).edit().putString(libraryKey(profile,current.baseUrl),NotebookAiModelLibrary.encode(selected));
            if(suggested)editor.putString(prefix(profile)+".model",current.model);
            if(!editor.commit())
                throw new IOException("Could not save reasoning effort. Check storage and retry.");
        }
        return new NotebookAiConfig(current.provider,current.providerId,current.baseUrl,current.model,current.apiKey,updated,current.account);
    }
    static void saveCatalog(Context context,Profile profile,String url,java.util.List<NotebookAiModel> models)throws IOException{
        if(!prefs(context).edit().putString("catalog."+libraryKey(profile,url),NotebookAiModelLibrary.encodeCatalog(models)).commit())
            throw new IOException("Could not save the model list. Check storage and retry.");
    }
    static java.util.List<NotebookAiConfig> publicConfigs(Context context) {
        java.util.List<NotebookAiConfig> configs=new java.util.ArrayList<>();
        for(Profile profile:profiles(context)) {
            NotebookAiConfig config=configuration(context,profile,baseUrl(context,profile),model(context,profile),"");
            try {config.validatePublic();configs.add(config);}
            catch(IllegalArgumentException ignored){/* An unused custom provider has no endpoint. */}
            for(NotebookAiModel model:models(context,profile,config.baseUrl))if(!model.id.equals(config.model)){
                NotebookAiConfig added=new NotebookAiConfig(profile.provider,profile.id,config.baseUrl,model.id,"",model);
                try{added.validatePublic();configs.add(added);}catch(IllegalArgumentException ignored){}
            }
        }
        return configs;
    }
    static java.util.List<NotebookAiConfig> savedModels(Context context) {
        java.util.List<NotebookAiConfig> configs=new java.util.ArrayList<>();
        for(Profile profile:profiles(context)){
            if(profile.provider==NotebookAiConfig.Provider.CHATGPT&&!configured(context,profile))continue;
            String url=baseUrl(context,profile);
            java.util.List<NotebookAiModel> saved=models(context,profile,url);
            if(saved.isEmpty()&&suggestedDeepSeekModel(context,profile))saved=java.util.Collections.singletonList(new NotebookAiModel(profile.provider.model));
            for(NotebookAiModel model:saved)if(model.chat!=0)configs.add(new NotebookAiConfig(profile.provider,profile.id,url,model.id,"",model));
        }
        return configs;
    }
    static void selectModel(Context context,NotebookAiConfig config)throws IOException {
        // Model switching reuses the selected provider's existing key; it never copies a credential.
        config.validatePublic();
        Profile profile=profile(context,config.providerId);
        if(profile==null||profile.provider!=config.provider||!new NotebookAiConfig(config.provider,baseUrl(context,profile),config.model,"").sameEndpoint(config))
            throw new IOException("This provider or endpoint is no longer configured. Open AI settings.");
        boolean ready=config.provider==NotebookAiConfig.Provider.CUSTOM||hasKey(context,profile);
        if(config.provider==NotebookAiConfig.Provider.CHATGPT){
            if(!configured(context,profile))throw new IOException(ChatGptAccount.SIGN_IN);
            ready=true;
        }
        if(!prefs(context).edit().putString("provider",config.provider.name()).putString("activeProfile",profile.id)
                .putString(prefix(profile)+".model",config.model).putBoolean(prefix(profile)+".configured",ready).putBoolean("configured",ready).commit())
            throw new IOException("Could not save the selected model. Check storage and retry.");
    }
    static String apiKey(Context context,NotebookAiConfig.Provider provider) throws GeneralSecurityException,IOException { return decrypt(context,legacy(context,provider)); }
    static String apiKey(Context context,Profile profile) throws GeneralSecurityException,IOException { return decrypt(context,profile); }
    static NotebookAiConfig read(Context context) throws GeneralSecurityException,IOException {
        Profile profile=activeProfile(context);
        return configuration(context,profile,baseUrl(context,profile),model(context,profile),decrypt(context,profile));
    }
    static NotebookAiConfig connection(Context context,NotebookAiConfig.Provider provider,String url,String model,String replacementKey)
            throws GeneralSecurityException,IOException {
        return connection(context,legacy(context,provider),url,model,replacementKey);
    }
    static NotebookAiConfig connection(Context context,Profile profile,String url,String model,String replacementKey)
            throws GeneralSecurityException,IOException {
        if(profile.provider==NotebookAiConfig.Provider.CHATGPT){
            NotebookAiConfig config=configuration(context,profile,url,model,replacementKey);
            config.validateConnection();
            if(!config.account.enabled())throw new IOException(ChatGptAccount.SIGN_IN);
            return config;
        }
        String credential=replacementKey.trim();
        if(credential.isEmpty()&&hasKey(context,profile)){
            NotebookAiConfig saved=new NotebookAiConfig(profile.provider,baseUrl(context,profile),"","");
            NotebookAiConfig requested=new NotebookAiConfig(profile.provider,url,"","");
            if(!saved.sameEndpoint(requested))throw new IllegalArgumentException("Enter the API key again when changing a saved endpoint");
            credential=decrypt(context,profile);
        }
        NotebookAiConfig config=new NotebookAiConfig(profile.provider,profile.id,url,model,credential,null);config.validateConnection();return config;
    }
    static void save(Context context,NotebookAiConfig.Provider provider,String baseUrl,String model,String replacementKey)
            throws GeneralSecurityException,IOException {
        save(context,provider,baseUrl,model,replacementKey,null,null);
    }
    static void save(Context context,NotebookAiConfig.Provider provider,String baseUrl,String model,String replacementKey,
            java.util.List<NotebookAiModel> selected,java.util.List<NotebookAiModel> catalog)throws GeneralSecurityException,IOException {
        Profile profile=legacy(context,provider);
        save(context,profile,profile.name,baseUrl,model,replacementKey,selected,catalog);
    }
    static void save(Context context,Profile profile,String name,String baseUrl,String model,String replacementKey,
            java.util.List<NotebookAiModel> selected,java.util.List<NotebookAiModel> catalog)throws GeneralSecurityException,IOException {
        save(context,profile,name,baseUrl,model,replacementKey,selected,catalog,true);
    }
    static synchronized void save(Context context,Profile profile,String name,String baseUrl,String model,String replacementKey,
            java.util.List<NotebookAiModel> selected,java.util.List<NotebookAiModel> catalog,boolean chooseDefault)
            throws GeneralSecurityException,IOException {
        if(profile(context,profile.id)==null)throw new IOException("This provider was deleted. Add it again in AI settings.");
        String label=checkedName(name);
        NotebookAiConfig config=connection(context,profile,baseUrl,model,replacementKey);
        if(!config.model.isEmpty())config.validate();
        SharedPreferences.Editor editor=prefs(context).edit()
            .putString("profile."+profile.id+".name",label)
            .putString(prefix(profile)+".url",config.baseUrl).putString(prefix(profile)+".model",config.model)
            .putBoolean(prefix(profile)+".configured",!config.model.isEmpty());
        if (activeProfile(context).id.equals(profile.id) || chooseDefault
                && (profile.provider != NotebookAiConfig.Provider.DEEPSEEK || !config.model.isEmpty()))
            editor.putString("provider",profile.provider.name()).putString("activeProfile",profile.id).putBoolean("configured",!config.model.isEmpty());
        if (config.model.isEmpty() && activeProfile(context).id.equals(profile.id)) {
            for(Profile other:profiles(context)){
                if(other.id.equals(profile.id)||!configured(context,other))continue;
                editor.putString("provider",other.provider.name()).putString("activeProfile",other.id).putBoolean("configured",true);
                break;
            }
        }
        if(selected!=null)editor.putString(libraryKey(profile,config.baseUrl),NotebookAiModelLibrary.encode(selected));
        if(catalog!=null)editor.putString("catalog."+libraryKey(profile,config.baseUrl),NotebookAiModelLibrary.encodeCatalog(catalog));
        if (!config.apiKey.isEmpty()) {
            editor.putString(prefix(profile)+".key", KEYS.encrypt(profile.id, config.apiKey));
        }
        if (!editor.commit()) throw new IOException("Could not save AI settings. Try again.");
    }
    static void removeKey(Context context,NotebookAiConfig.Provider provider) throws IOException {
        removeKey(context,legacy(context,provider));
    }
    static void removeKey(Context context,Profile profile) throws IOException {
        SharedPreferences.Editor editor=prefs(context).edit().remove(prefix(profile)+".key").putBoolean(prefix(profile)+".configured",false);
        if (profile.id.equals(activeProfile(context).id)) editor.putBoolean("configured",false);
        if (!editor.commit()) throw new IOException("Could not remove the saved API key");
    }
    private static String decrypt(Context context,Profile profile) throws GeneralSecurityException,IOException {
        return KEYS.decrypt(profile.id, prefs(context).getString(prefix(profile)+".key",""));
    }
}
