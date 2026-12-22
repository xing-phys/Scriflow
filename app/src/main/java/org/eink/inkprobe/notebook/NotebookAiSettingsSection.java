package org.eink.inkprobe.notebook;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Color;
import android.graphics.Typeface;
import android.text.*;
import android.view.*;
import android.view.inputmethod.EditorInfo;
import android.widget.*;
import org.eink.inkprobe.R;
import java.io.IOException;
import java.security.GeneralSecurityException;
import java.util.*;
import java.util.function.Consumer;

/** Provider list, with one connection and its models edited at a time. */
final class NotebookAiSettingsSection {
    private final Activity activity;
    private final LinearLayout providers;
    private AlertDialog secondary;
    private ProviderEditor editor;

    NotebookAiSettingsSection(Activity activity,LinearLayout body) {
        this.activity=activity;
        LinearLayout heading=new LinearLayout(activity);
        heading.setGravity(Gravity.CENTER_VERTICAL);
        TextView title=heading("AI providers");
        heading.addView(title,new LinearLayout.LayoutParams(0,dp(48),1));
        heading.addView(action("Add provider",this::addProvider),new LinearLayout.LayoutParams(-2,dp(38)));
        LinearLayout.LayoutParams space=new LinearLayout.LayoutParams(-1,-2);
        space.topMargin=dp(18);
        body.addView(heading,space);
        providers=column();
        body.addView(providers,new LinearLayout.LayoutParams(-1,-2));
        TextView hint=label("Connect ChatGPT to use an eligible plan. A DeepSeek key enables speech, link reading and file recognition. Tap a provider to manage its connection and models.",13);
        hint.setPadding(0,dp(10),0,dp(12));
        body.addView(hint);
        showProviders();
    }

    private void showProviders() {
        providers.removeAllViews();
        String active=NotebookAiSettings.activeProfile(activity).id;
        for(NotebookAiSettings.Profile profile:NotebookAiSettings.profiles(activity)){
            List<NotebookAiModel> models=NotebookAiSettings.models(activity,profile,NotebookAiSettings.baseUrl(activity,profile));
            int count=models.size();
            if(count==0&&(NotebookAiSettings.configured(activity,profile)||NotebookAiSettings.suggestedDeepSeekModel(activity,profile)))count=1;
            String detail=(profile.name.equals(profile.provider.label)?"":profile.provider.label+" · ")
                +(count==0?"No models":count==1?"1 model":count+" models");
            if(profile.id.equals(active)&&NotebookAiSettings.configured(activity,profile))detail+=" · Default";
            if(profile.provider==NotebookAiConfig.Provider.CHATGPT){
                ChatGptAccount account=new ChatGptAccount(activity,profile.id);
                detail+=account.enabled()?" · Plan connected":account.signedIn()?" · Plan access off":" · Sign in";
            }else if(profile.provider!=NotebookAiConfig.Provider.CUSTOM&&!NotebookAiSettings.hasKey(activity,profile))detail+=" · API key needed";
            divider(providers);
            providers.addView(entry(profile.name,detail,()->open(profile,false)),new LinearLayout.LayoutParams(-1,dp(59)));
        }
        divider(providers);
    }

    private void open(NotebookAiSettings.Profile profile,boolean fresh) {
        if(editor!=null)return;
        editor=new ProviderEditor(profile,fresh);
        editor.show();
    }

    private void addProvider() {
        if(secondary!=null||editor!=null)return;
        NotebookAiConfig.Provider[] types=NotebookAiConfig.Provider.values();
        String[] names=new String[types.length];
        for(int i=0;i<types.length;i++)names[i]=types[i]==NotebookAiConfig.Provider.OPENAI?"OpenAI (API key)":types[i].label;
        showSecondary(new AlertDialog.Builder(activity).setTitle("Add AI provider")
            .setItems(names,(dialog,which)->{
                NotebookAiConfig.Provider type=types[which];
                try{
                    String label=type.label;
                    if(type==NotebookAiConfig.Provider.CHATGPT){
                        Set<String> used=new HashSet<>();
                        for(NotebookAiSettings.Profile item:NotebookAiSettings.profiles(activity))used.add(item.name);
                        for(int i=2;used.contains(label);i++)label=type.label+" "+i;
                    }
                    NotebookAiSettings.Profile created=NotebookAiSettings.addProfile(activity,type,label);
                    showProviders();
                    open(created,true);
                }catch(IOException error){toast(error.getMessage());}
            }).setNegativeButton("Cancel",null).create());
    }

    private final class ProviderEditor {
        final NotebookAiSettings.Profile profile;
        final LinearLayout models;
        final TextView status;
        final EditText name,url,key;
        final ChatGptAccount account;
        final TextView identity;
        final NotebookButton connect,usage;
        final NotebookButton fetch,add,makeDefault,removeKey,delete;
        final AlertDialog dialog;
        final LinkedHashMap<String,NotebookAiModel> selected=new LinkedHashMap<>();
        List<NotebookAiModel> catalog;
        String defaultModel="", modelEndpoint="";
        boolean preferDefault,authorizing;
        NotebookAiClient.Cancellation pending;

        ProviderEditor(NotebookAiSettings.Profile profile,boolean fresh) {
            this.profile=profile;
            LinearLayout body=column();
            body.setPadding(dp(20),dp(5),dp(20),dp(16));
            name=field(body,"Provider name","",InputType.TYPE_CLASS_TEXT);
            name.setText(profile.name);
            status=label("",13);
            status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
            status.setPadding(0,dp(10),0,0);
            if(profile.provider==NotebookAiConfig.Provider.CHATGPT){
                account=new ChatGptAccount(activity,profile.id);
                url=null;key=null;
                identity=label("",15);
                identity.setPadding(0,dp(12),0,dp(6));
                body.addView(identity);
                body.addView(label(activity.getString(R.string.chatgpt_privacy),13));
                connect=action(activity.getString(R.string.chatgpt_connect),this::signIn);
                usage=action("Manage usage",()->NotebookChatGptBrowser.usage(activity));
                body.addView(singleAction(connect));
                body.addView(singleAction(usage));
                body.addView(status);
            }else{
                account=null;identity=null;connect=null;usage=null;
                url=field(body,"API base URL","https://…",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI);
                url.setText(NotebookAiSettings.baseUrl(activity,profile));
                key=field(body,"API key","",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);
                key.setSaveEnabled(false);
                key.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
                keyHint();
            }
            TextView modelHeading=heading("Models");
            modelHeading.setPadding(0,dp(16),0,dp(4));
            body.addView(modelHeading);
            models=column();
            body.addView(models);
            fetch=action("Fetch models",this::fetch);
            add=action("Add model",this::addModel);
            body.addView(account==null?buttonRow(fetch,add):singleAction(fetch));
            makeDefault=action("",()->{
                preferDefault=!preferDefault;
                updateControls();
            });
            body.addView(singleAction(makeDefault));
            removeKey=account==null?action("Remove saved key",this::removeKey):action("Sign out",this::signOut);
            delete=action("Delete provider",this::delete);
            body.addView(buttonRow(removeKey,delete));
            if(account==null)body.addView(status);
            ScrollView scroll=new ScrollView(activity);
            scroll.setVerticalScrollBarEnabled(false);
            scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
            scroll.addView(body);
            dialog=new AlertDialog.Builder(activity).setTitle(profile.name).setView(scroll)
                .setNegativeButton(account==null?"Cancel":"Close",null).setPositiveButton("Save",null).create();
            loadModels(fresh);
            if(url!=null)url.addTextChangedListener(watch(()->{
                if(!modelEndpoint.equals(endpoint()))loadModels(false);
            }));
        }

        void show() {
            dialog.setOnDismissListener(d->{
                cancel();
                if(editor==this)editor=null;
                showProviders();
            });
            dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
            NotebookUi.show(dialog);
            dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                |WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->save());
            updateControls();
            if(account!=null&&account.signedIn())
                work("Reading account…",cancel->account.label(),label->{showIdentity(label);status.setText("");});
        }

        private String baseUrl(){return url==null?ChatGptHttp.API:url.getText().toString();}
        private String apiKey(){return key==null?"":key.getText().toString();}
        private String endpoint() {
            return new NotebookAiConfig(profile.provider,baseUrl(),"","").endpoint();
        }

        private void loadModels(boolean fresh) {
            String base=baseUrl();
            modelEndpoint=endpoint();
            catalog=NotebookAiSettings.catalog(activity,profile,base);
            selected.clear();
            for(NotebookAiModel model:NotebookAiSettings.models(activity,profile,base)){
                if(model.chat!=0)selected.put(model.id,model);
            }
            boolean saved=modelEndpoint.equals(new NotebookAiConfig(profile.provider,NotebookAiSettings.baseUrl(activity,profile),"","").endpoint());
            defaultModel=saved?NotebookAiSettings.model(activity,profile):"";
            if(selected.isEmpty()&&(fresh||saved&&(NotebookAiSettings.configured(activity,profile)
                    ||NotebookAiSettings.suggestedDeepSeekModel(activity,profile)
                    ||profile.id.equals("DEEPSEEK")&&!NotebookAiSettings.hasKey(activity,profile)&&!NotebookAiSettings.hasSavedModels(activity,profile,base)))){
                if(defaultModel.isEmpty())defaultModel=profile.provider.model;
                if(!defaultModel.isEmpty()){
                    NotebookAiModel model=NotebookAiModelLibrary.find(catalog,defaultModel);
                    selected.put(defaultModel,model==null?new NotebookAiModel(defaultModel):model);
                }
            }
            renderModels();
        }

        private void renderModels() {
            models.removeAllViews();
            if(selected.isEmpty()){
                TextView empty=label(account==null?"Add a model to use this provider for replies."
                    :account.enabled()?"Fetch models to choose a model.":"Models become available after you allow ChatGPT plan usage.",13);
                empty.setPadding(0,dp(6),0,dp(6));
                models.addView(empty);
            }
            for(NotebookAiModel model:selected.values()){
                divider(models);
                LinearLayout row=new LinearLayout(activity);
                row.setGravity(Gravity.CENTER_VERTICAL);
                String detail=account!=null&&!model.efforts.isEmpty()?"Effort · "+NotebookAiModel.effortLabel(model.effort)
                    :model.name.equals(model.id)?"Model settings":model.id;
                if(model.id.equals(defaultModel))detail+=" · Preferred";
                View open=entry(model.name,detail,()->editModel(model,row));
                open.setContentDescription("Settings for "+model.name);
                row.addView(open,new LinearLayout.LayoutParams(0,dp(55),1));
                NotebookIconButton remove=new NotebookIconButton(activity,NotebookIconDrawable.Icon.DELETE,"Remove model "+model.name);
                remove.setCircleVisible(false);
                remove.setTooltipText("Remove model "+model.name);
                remove.setOnClickListener(v->{
                    if(pending!=null)return;
                    selected.remove(model.id);
                    if(defaultModel.equals(model.id))defaultModel=selected.isEmpty()?"":selected.keySet().iterator().next();
                    renderModels();
                    status.setText("Save to apply model changes.");
                });
                row.addView(remove,new LinearLayout.LayoutParams(dp(44),dp(44)));
                models.addView(row);
            }
            if(!selected.isEmpty())divider(models);
            updateControls();
        }

        private void updateControls() {
            boolean active=profile.id.equals(NotebookAiSettings.activeProfile(activity).id)&&NotebookAiSettings.configured(activity,profile);
            makeDefault.setText(active?"Default provider":preferDefault?"Use as default on save ✓":"Use as default provider");
            boolean ready=pending==null;
            boolean connected=account==null||account.enabled();
            makeDefault.setAvailable(ready&&connected&&!active&&!selected.isEmpty());
            makeDefault.setVisibility(selected.isEmpty()?View.GONE:View.VISIBLE);
            removeKey.setVisibility((account==null?NotebookAiSettings.hasKey(activity,profile):account.signedIn())?View.VISIBLE:View.GONE);
            removeKey.setAvailable(ready);
            delete.setAvailable(ready);
            fetch.setAvailable(ready&&connected);
            add.setAvailable(ready);
            name.setEnabled(ready);
            if(account==null){
                url.setEnabled(ready);
                key.setEnabled(ready);
            }else{
                if(!account.signedIn())identity.setText(R.string.chatgpt_browser);
                connect.setText(authorizing?R.string.chatgpt_cancel:account.enabled()?R.string.chatgpt_reconnect:
                    account.signedIn()?R.string.chatgpt_consent:R.string.chatgpt_connect);
                connect.setAvailable(ready||authorizing);
                ((View)usage.getParent()).setVisibility(account.signedIn()?View.VISIBLE:View.GONE);
                usage.setAvailable(ready);
            }
            if(dialog.isShowing())dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(ready&&connected);
        }

        private void keyHint() {
            key.setHint(NotebookAiSettings.hasKey(activity,profile)?"Saved · leave blank to keep":"Enter API key");
        }

        private void showIdentity(String label) {
            identity.setText(activity.getString(account.enabled()?R.string.chatgpt_connected:R.string.chatgpt_disabled,label));
        }

        private void signIn() {
            if(authorizing){
                cancel();
                updateControls();
                status.setText(R.string.chatgpt_cancelled);
                return;
            }
            authorizing=true;
            work("Complete sign-in in your browser, then return to Scriflow.",cancel->{
                account.signIn(url->{
                    java.util.concurrent.FutureTask<Void> open=new java.util.concurrent.FutureTask<>(()->{
                        cancel.check();
                        if(editor!=this||activity.isDestroyed()||activity.isFinishing())throw new IOException("Sign-in stopped.");
                        NotebookChatGptBrowser.open(activity,url);
                        return null;
                    });
                    activity.runOnUiThread(open);
                    try{open.get();}
                    catch(InterruptedException e){Thread.currentThread().interrupt();throw new IOException("Sign-in stopped.");}
                    catch(java.util.concurrent.ExecutionException e){throw new IOException("Enable a system browser to sign in to ChatGPT.");}
                },cancel);
                return account.label();
            },label->{
                showIdentity(label);
                showProviders();
                renderModels();
                if(!account.enabled()){
                    status.setText(R.string.chatgpt_identity_only);
                    return;
                }
                if(account.firstWelcome()){
                    status.setText(R.string.chatgpt_fetch);
                    showSecondary(new AlertDialog.Builder(activity).setTitle("Using your ChatGPT plan")
                        .setMessage("Eligible requests in Scriflow use your ChatGPT allowance or enabled credits. Manage usage opens ChatGPT settings. Other providers keep their own billing.")
                        .setPositiveButton("Fetch models",(d,w)->fetch()).setNegativeButton("Later",null).create());
                }else fetch();
            });
        }

        private void signOut() {
            showSecondary(new AlertDialog.Builder(activity).setTitle("Sign out of ChatGPT?")
                .setMessage("This stops requests for this account and removes its tokens. Your saved chats and model choices stay on this device.")
                .setNegativeButton("Cancel",null).setPositiveButton("Sign out",(d,w)->
                    work("Signing out…",cancel->account.signOut(false),confirmed->{
                        showProviders();
                        renderModels();
                        status.setText(confirmed?"Signed out.":"Signed out on this tablet. Remote sign-out could not be confirmed. Disconnect in ChatGPT settings.");
                    })).create());
        }

        private void fetch() {
            String base=baseUrl(), credential=apiKey();
            List<NotebookAiModel> previous=new ArrayList<>(catalog);
            previous.addAll(selected.values());
            work("Fetching models…",cancel->{
                NotebookAiConfig config=NotebookAiSettings.connection(activity,profile,base,"",credential);
                List<NotebookAiModel> result=NotebookAiModelLibrary.refreshed(new NotebookAiClient().catalog(config,cancel),previous);
                result.removeIf(model->model.chat==0);
                return result;
            },found->{
                catalog=found;
                if(account!=null){
                    selected.keySet().removeIf(id->NotebookAiModelLibrary.find(found,id)==null);
                    if(selected.isEmpty()&&!found.isEmpty())selected.put(found.get(0).id,found.get(0));
                    if(!selected.containsKey(defaultModel))defaultModel=selected.isEmpty()?"":selected.keySet().iterator().next();
                }
                for(NotebookAiModel model:found)if(selected.containsKey(model.id))selected.put(model.id,model);
                renderModels();
                status.setText(account!=null?"Save to use the selected models.":found.isEmpty()?"No chat models found. You can add a model by ID.":"");
                if(!found.isEmpty())chooseCatalog(found);
            });
        }

        private void chooseCatalog(List<NotebookAiModel> found) {
            LinearLayout body=column();body.setPadding(dp(16),0,dp(16),0);
            EditText filter=field(body,"Filter models","Name or model ID",InputType.TYPE_CLASS_TEXT);
            ListView list=new ListView(activity);
            list.setBackgroundColor(Color.WHITE);
            list.setCacheColorHint(Color.WHITE);
            list.setChoiceMode(ListView.CHOICE_MODE_MULTIPLE);
            list.setOverScrollMode(View.OVER_SCROLL_NEVER);
            body.addView(list,new LinearLayout.LayoutParams(-1,dp(270)));
            LinkedHashMap<String,NotebookAiModel> staged=new LinkedHashMap<>();
            List<NotebookAiModel> visible=new ArrayList<>();
            ArrayAdapter<String> rows=new ArrayAdapter<String>(activity,android.R.layout.simple_list_item_multiple_choice,new ArrayList<>()){
                @Override public View getView(int position,View recycled,ViewGroup parent){
                    CheckedTextView row=(CheckedTextView)super.getView(position,recycled,parent);
                    row.setTextColor(Color.BLACK);
                    row.setBackgroundColor(Color.WHITE);
                    row.setCheckMarkTintList(android.content.res.ColorStateList.valueOf(Color.BLACK));
                    return row;
                }
            };
            list.setAdapter(rows);
            Runnable refresh=()->{
                String needle=filter.getText().toString().trim().toLowerCase(Locale.ROOT);
                visible.clear();
                rows.setNotifyOnChange(false);
                rows.clear();
                for(NotebookAiModel model:found)if(model.id.toLowerCase(Locale.ROOT).contains(needle)||model.name.toLowerCase(Locale.ROOT).contains(needle)){
                    visible.add(model);
                    rows.add(model.name+(selected.containsKey(model.id)?" · Added":""));
                }
                list.clearChoices();
                rows.notifyDataSetChanged();
                for(int i=0;i<visible.size();i++)list.setItemChecked(i,selected.containsKey(visible.get(i).id)||staged.containsKey(visible.get(i).id));
            };
            filter.addTextChangedListener(watch(refresh));
            list.setOnItemClickListener((view,row,index,id)->{
                NotebookAiModel model=visible.get(index);
                if(selected.containsKey(model.id)){list.setItemChecked(index,true);return;}
                if(!list.isItemChecked(index))staged.remove(model.id);
                else if(selected.size()+staged.size()<NotebookAiModelLibrary.MAX_MODELS)staged.put(model.id,model);
                else {list.setItemChecked(index,false);toast("Select up to 64 models per provider.");}
            });
            refresh.run();
            showSecondary(new AlertDialog.Builder(activity).setTitle("Available models").setView(body)
                .setNegativeButton("Cancel",null).setPositiveButton("Add selected",(d,w)->{
                    staged.values().forEach(this::stageModel);
                }).create());
        }

        private void addModel() {
            if(pending!=null||selected.size()>=NotebookAiModelLibrary.MAX_MODELS){toast("Select up to 64 models per provider.");return;}
            LinearLayout body=column();body.setPadding(dp(20),0,dp(20),0);
            EditText id=field(body,"Model ID","Provider's exact model ID",InputType.TYPE_CLASS_TEXT);
            AlertDialog input=new AlertDialog.Builder(activity).setTitle("Add model").setView(body)
                .setNegativeButton("Cancel",null).setPositiveButton("Add",null).create();
            showSecondary(input);
            input.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
                try{
                    String value=id.getText().toString().trim();
                    if(selected.containsKey(value)){id.setError("This model is already added.");return;}
                    NotebookAiModel model=NotebookAiModelLibrary.find(catalog,value);
                    stageModel(model==null?new NotebookAiModel(value):model);
                    input.dismiss();
                }catch(IllegalArgumentException error){id.setError(error.getMessage());}
            });
        }

        private void stageModel(NotebookAiModel model) {
            selected.putIfAbsent(model.id,model);
            if(defaultModel.isEmpty())defaultModel=model.id;
            renderModels();
            status.setText("Save to apply model changes.");
        }

        private void editModel(NotebookAiModel model,View anchor) {
            if(pending!=null)return;
            if(account!=null){
                PopupMenu popup=new PopupMenu(activity,anchor);
                Menu menu=popup.getMenu();
                menu.add(0,0,0,"Prefer this model for new chats");
                if(!model.efforts.isEmpty()){
                    List<String> levels=model.effortLabels();
                    for(int i=0;i<levels.size();i++)
                        menu.add(1,i+1,i+1,"Effort · "+levels.get(i)).setCheckable(true).setChecked(i==model.effortIndex());
                    menu.setGroupCheckable(1,true,true);
                }
                popup.setOnMenuItemClickListener(item->{
                    if(pending!=null||selected.get(model.id)!=model)return true;
                    if(item.getGroupId()==0)defaultModel=model.id;
                    else selected.put(model.id,model.withEffort(model.effortAt(item.getItemId()-1)));
                    renderModels();
                    status.setText("Save to apply model changes.");
                    return true;
                });
                popup.show();
                return;
            }
            showSecondary(new AlertDialog.Builder(activity).setTitle(model.name).setItems(
                new String[]{"Model settings","Prefer this model for new chats"},(d,which)->{
                    if(which==1){defaultModel=model.id;renderModels();status.setText("Save to apply model changes.");}
                    else {
                        d.dismiss();
                        showModelSettings(model);
                    }
                }).setNegativeButton("Cancel",null).create());
        }

        private void showModelSettings(NotebookAiModel selectedModel) {
            NotebookAiModel model=selectedModel.withDocumentedEfforts(profile.provider,endpoint());
            AlertDialog settings=NotebookAiModelDialog.show(activity,model,updated->{
                selected.put(updated.id,updated);
                renderModels();
                status.setText("Save to apply model changes.");
            });
            settings.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
            secondary=settings;
            settings.setOnDismissListener(d->{if(secondary==settings)secondary=null;});
        }

        private void save() {
            String label=name.getText().toString(), base=baseUrl(), credential=apiKey();
            List<NotebookAiModel> chosen=new ArrayList<>(selected.values()), available=new ArrayList<>(catalog);
            String model=selected.containsKey(defaultModel)?defaultModel:chosen.isEmpty()?"":chosen.get(0).id;
            boolean useDefault=preferDefault||!NotebookAiSettings.configured(activity);
            work("Saving provider…",cancel->{
                NotebookAiConfig config=NotebookAiSettings.connection(activity,profile,base,model,credential);
                NotebookAiClient client=new NotebookAiClient();
                List<NotebookAiModel> enriched=new ArrayList<>();
                for(NotebookAiModel entry:chosen){
                    NotebookAiModel result=entry;
                    if(!entry.known()){
                        try{result=client.specifications(config,entry,cancel).refreshed(entry);}
                        catch(IOException error){cancel.check();}
                    }
                    if(result.chat==0)throw new IOException(result.name+" does not support text chat. Remove it and save again.");
                    enriched.add(result);
                }
                cancel.check();
                NotebookAiSettings.save(activity,profile,label,base,model,credential,enriched,available,useDefault);
                return true;
            },saved->dialog.dismiss());
        }

        private void removeKey() {
            showSecondary(new AlertDialog.Builder(activity).setTitle("Remove saved key?")
                .setMessage("Replies and tools that use "+profile.name+" may require a new key.")
                .setNegativeButton("Cancel",null).setPositiveButton("Remove",(d,w)->
                    work("Removing key…",cancel->{
                        cancel.check();NotebookAiSettings.removeKey(activity,profile);return true;
                    },removed->{keyHint();updateControls();showProviders();status.setText("Saved key removed.");})).create());
        }

        private void delete() {
            showSecondary(new AlertDialog.Builder(activity).setTitle("Delete "+profile.name+"?")
                .setMessage(account!=null?"This signs out and removes the ChatGPT connection and its models. Saved chats remain available."
                    :"This removes the provider, its saved key, and its models. Saved chats remain available.")
                .setNegativeButton("Cancel",null).setPositiveButton("Delete",(d,w)->
                    work("Deleting provider…",cancel->{
                        cancel.check();
                        return NotebookAiSettings.deleteProfile(activity,profile);
                    },confirmed->{
                        dialog.dismiss();
                        if(!confirmed)toast("Remote sign-out unconfirmed. Disconnect in ChatGPT settings.");
                    })).create());
        }

        private <T> void work(String message,Work<T> task,Consumer<T> done) {
            if(pending!=null)return;
            NotebookAiClient.Cancellation cancel=new NotebookAiClient.Cancellation();
            pending=cancel;
            status.setText(message);
            updateControls();
            new Thread(()->{
                T data=null;String failure=null;
                try{data=task.run(cancel);}
                catch(GeneralSecurityException e){failure="Cannot unlock the saved key. Enter your API key again.";}
                catch(IOException|IllegalArgumentException e){failure=e.getMessage()==null?"Could not complete this provider action.":e.getMessage();}
                catch(RuntimeException e){failure="Could not complete this provider action.";}
                T result=data;String problem=failure;
                activity.runOnUiThread(()->{
                    if(pending!=cancel||editor!=this||activity.isDestroyed()||activity.isFinishing())return;
                    pending=null;
                    authorizing=false;
                    updateControls();
                    if(problem==null)done.accept(result);
                    else status.setText(problem);
                });
            },"ai-provider-settings").start();
        }

        void cancel() {
            authorizing=false;
            if(pending==null)return;
            pending.cancel();
            pending=null;
        }
    }

    private interface Work<T>{T run(NotebookAiClient.Cancellation cancel)throws IOException,GeneralSecurityException;}

    void pause() {
        // The external browser temporarily covers Settings during ChatGPT authorization.
        if(editor==null||editor.account==null)cancelModels();
    }

    void cancelModels() {
        if(secondary!=null){secondary.dismiss();secondary=null;}
        if(editor!=null)editor.dialog.dismiss();
    }

    private void showSecondary(AlertDialog dialog) {
        AlertDialog previous=secondary;
        secondary=dialog;
        dialog.setOnDismissListener(d->{if(secondary==dialog)secondary=null;});
        dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        NotebookUi.show(dialog);
        if(previous!=null&&previous!=dialog)previous.dismiss();
    }

    private LinearLayout entry(String name,String detail,Runnable open) {
        LinearLayout row=new LinearLayout(activity);row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackgroundColor(Color.WHITE);
        row.setPadding(dp(3),0,dp(4),0);
        LinearLayout text=column();
        TextView title=label(name,16);title.setTypeface(null,Typeface.BOLD);singleLine(title);
        TextView summary=label(detail,12);singleLine(summary);
        text.addView(title);text.addView(summary);
        row.addView(text,new LinearLayout.LayoutParams(0,-2,1));
        TextView chevron=label("›",23);
        chevron.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        row.addView(chevron,new LinearLayout.LayoutParams(dp(18),-2));
        row.setFocusable(true);row.setOnClickListener(v->open.run());
        row.setStateListAnimator(null);
        return row;
    }

    private LinearLayout buttonRow(NotebookButton first,NotebookButton second) {
        LinearLayout row=new LinearLayout(activity);
        row.setPadding(0,dp(8),0,0);
        row.addView(first,new LinearLayout.LayoutParams(0,dp(40),1));
        LinearLayout.LayoutParams next=new LinearLayout.LayoutParams(0,dp(40),1);
        next.leftMargin=dp(6);
        row.addView(second,next);
        return row;
    }

    private LinearLayout singleAction(NotebookButton value) {
        LinearLayout row=new LinearLayout(activity);
        row.setPadding(0,dp(8),0,0);
        row.addView(value,new LinearLayout.LayoutParams(-1,dp(40)));
        return row;
    }
    private void divider(LinearLayout body) {
        View line=new View(activity);line.setBackgroundColor(Color.BLACK);
        body.addView(line,new LinearLayout.LayoutParams(-1,dp(1)));
    }
    private LinearLayout column(){
        LinearLayout body=new LinearLayout(activity);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setBackgroundColor(Color.WHITE);
        return body;
    }
    private TextView heading(String text) {
        TextView view=label(text,18);view.setTypeface(null,Typeface.BOLD);return view;
    }
    private TextView label(String text,int size){
        TextView view=new TextView(activity);view.setText(text);view.setTextColor(Color.BLACK);view.setTextSize(size);
        return view;
    }
    private static void singleLine(TextView view){
        view.setSingleLine(true);view.setEllipsize(TextUtils.TruncateAt.END);
    }
    private NotebookButton action(String text,Runnable task){
        NotebookButton button=new NotebookButton(activity);
        button.setText(text);button.setTextSize(14);
        NotebookUi.action(button,null);
        button.setOnClickListener(v->task.run());
        return button;
    }
    private EditText field(LinearLayout body,String name,String hint,int type) {
        TextView title=label(name,13);title.setPadding(0,dp(8),0,dp(4));body.addView(title);
        EditText field=new NotebookEditText(activity);field.setHint(hint);field.setContentDescription(name);
        field.setSingleLine(true);
        field.setInputType(type|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        field.setTextColor(Color.BLACK);field.setHintTextColor(Color.BLACK);field.setTextSize(15);
        field.setImeOptions(EditorInfo.IME_FLAG_NO_EXTRACT_UI|EditorInfo.IME_FLAG_NO_FULLSCREEN);
        field.setBackgroundTintList(null);
        field.setBackground(NotebookUi.rounded(activity.getResources().getDisplayMetrics().density,5));
        field.setPadding(dp(10),0,dp(10),0);
        body.addView(field,new LinearLayout.LayoutParams(-1,dp(43)));
        return field;
    }
    private static TextWatcher watch(Runnable changed){
        return new TextWatcher(){
            public void beforeTextChanged(CharSequence text,int start,int count,int after){}
            public void onTextChanged(CharSequence text,int start,int before,int count){changed.run();}
            public void afterTextChanged(Editable value){}
        };
    }
    private void toast(String text){Toast.makeText(activity,text,Toast.LENGTH_SHORT).show();}
    private int dp(int n){return Math.round(n*activity.getResources().getDisplayMetrics().density);}
}
