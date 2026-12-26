package org.eink.inkprobe.notebook;

import android.app.AlertDialog;
import android.content.Intent;
import android.database.Cursor;
import android.media.MediaPlayer;
import android.net.Uri;
import android.provider.OpenableColumns;
import android.widget.Toast;
import java.io.*;
import java.nio.file.Files;
import java.util.*;
import java.util.function.Consumer;

/** Each floating conversation owns its requests, recorder, dialogs and playback. */
final class NotebookAiToolActions {
    interface Host {
        boolean chatGpt();
        void attach(NotebookAiAttachment file);
        void transcript(String text,String service);
        void evidence(String text);
        void spoken(int index,String service);
        void changed();
        void showDialog(AlertDialog dialog);
        String sessionId();
    }
    private final NotebookActivity activity;
    private final Host host;
    private final NotebookAiTools client=new NotebookAiTools();
    private final NotebookDeepSeekRecorder recorder=new NotebookDeepSeekRecorder();
    private String account, recording;
    private ByteArrayOutputStream samples;
    private NotebookAiClient.Cancellation request;
    private MediaPlayer player;
    private int speaking=-1;
    private boolean closed,transcribing;
    private List<Double> levels=Collections.emptyList();
    String status="";
    NotebookAiToolActions(NotebookActivity activity,Host host){this.activity=activity;this.host=host;}
    boolean running(){return request!=null||recording!=null;}
    boolean playing(){return player!=null;}
    boolean recording(){return recording!=null;}
    int speaking(){return speaking;}
    String voice(){return recording()?"recording":transcribing?"transcribing":"idle";}
    List<Double> levels(){return levels;}
    int seconds(){return samples==null?0:samples.size()/32000;}
    boolean available(){
        for(NotebookAiSettings.Profile p:NotebookAiSettings.profiles(activity))if(NotebookAiSettings.fullAiAvailable(activity,p))return true;
        return false;
    }
    private void select(Consumer<NotebookAiSettings.Profile> action){
        select(null,action);
    }
    private enum Speech { DICTATION, READ_ALOUD }
    private void select(Speech speech,Consumer<NotebookAiSettings.Profile> action){
        if(closed||running())return;
        if(playing())cancel();
        List<NotebookAiSettings.Profile> profiles=new ArrayList<>();
        for(NotebookAiSettings.Profile p:NotebookAiSettings.profiles(activity))if(NotebookAiSettings.fullAiAvailable(activity,p))profiles.add(p);
        boolean chatGpt=host.chatGpt(),dictation=chatGpt&&speech==Speech.DICTATION;
        if(chatGpt&&speech==null)return;
        if(profiles.isEmpty()){
            if(!chatGpt){notice("Save an official DeepSeek key in Settings → AI providers.");return;}
            show(new AlertDialog.Builder(activity).setTitle("Set up DeepSeek speech")
                .setMessage("Dictation sends your recording to DeepSeek. Read aloud sends the selected reply. Both use your DeepSeek API balance. Save an official DeepSeek key in AI providers, then try again.")
                .setPositiveButton("AI providers",(d,w)->activity.startActivity(new Intent(activity,NotebookSettingsActivity.class)
                    .putExtra("showAiProviders",true))).setNegativeButton("Cancel",null));
            return;
        }
        if(profiles.size()==1){
            NotebookAiSettings.Profile profile=profiles.get(0);
            if(!chatGpt||dictation){action.accept(profile);return;}
            show(new AlertDialog.Builder(activity).setTitle("Send this reply to DeepSeek?")
                .setMessage("This uses the DeepSeek API balance for "+profile.name+". Chat replies stay on your ChatGPT plan.")
                .setPositiveButton("Continue",(d,w)->action.accept(profile)).setNegativeButton("Cancel",null));
            return;
        }
        if(dictation){
            String saved=NotebookAiSettings.dictationProfile(activity);
            for(NotebookAiSettings.Profile profile:profiles)if(profile.id.equals(saved)){action.accept(profile);return;}
        }
        String title=dictation?"Choose the DeepSeek account for dictation"
            :chatGpt?"Send this reply to DeepSeek? Choose the account to charge.":"DeepSeek account for this tool";
        String[] names=profiles.stream().map(p->p.name).toArray(String[]::new);
        show(new AlertDialog.Builder(activity).setTitle(title).setItems(names,(d,i)->{
            NotebookAiSettings.Profile profile=profiles.get(i);
            if(dictation)NotebookAiSettings.dictationProfile(activity,profile.id);
            action.accept(profile);
        }).setNegativeButton("Cancel",null));
    }
    void chooseWebSearch(NotebookAiConfig model,Consumer<NotebookAiSearch.Lookup> enabled){
        NotebookAiSettings.Profile profile=NotebookAiSettings.profile(activity,model.providerId);
        if(NotebookAiSearch.nativeSearch(model)&&NotebookAiSettings.fullAiAvailable(activity,profile))
            enabled.accept(lookup(profile.id));
        else select(account->enabled.accept(lookup(account.id)));
    }
    private NotebookAiSearch.Lookup lookup(String id){
        // A web-enabled reply can outlive the window that started it.
        android.content.Context context=activity.getApplicationContext();
        NotebookAiTools searchClient=client;
        return (query,cancel)->{
            cancel.check();
            NotebookAiSettings.Profile profile=NotebookAiSettings.profile(context,id);
            if(!NotebookAiSettings.fullAiAvailable(context,profile))
                throw new IOException("This DeepSeek search account is no longer available. Turn Web search off and on to choose it again.");
            try{
                return searchClient.search(query,NotebookAiSettings.apiKey(context,profile),cancel);
            }catch(java.security.GeneralSecurityException error){
                throw new IOException("Could not unlock the DeepSeek search key. Enter it again in AI chat settings.",error);
            }
        };
    }
    void recognizeFile(){
        if(!host.chatGpt())select(p->activity.pickAiDocument(host.sessionId(),p.id));
    }
    // A null profile always means local import. Never redirect a picker result to another service.
    void file(String profileId,Uri uri){
        if(profileId==null){
            boolean chatGpt=host.chatGpt();
            runLocal("Attaching file…",cancel->{
                String name=fileName(uri);
                byte[] data=readFile(uri,NotebookAiAttachment.MAX_PDF_BYTES,cancel);
                return NotebookAiSelection.file(name,data,chatGpt);
            },host::attach);
        }else if(!host.chatGpt()){
            NotebookAiSettings.Profile p=NotebookAiSettings.profile(activity,profileId);
            run(p,"Reading with DeepSeek…",(key,cancel)->{
                String name=fileName(uri);
                byte[] data=readFile(uri,16*1024*1024,cancel);
                return "File reading · DeepSeek · "+p.name+"\n"+name+"\n"+client.recognize(name,data,key,cancel);
            },host::evidence);
        }
    }
    private String fileName(Uri uri){
        try(Cursor c=activity.getContentResolver().query(uri,new String[]{OpenableColumns.DISPLAY_NAME},null,null,null)){
            if(c!=null&&c.moveToFirst())return NotebookDownloadName.clean(c.getString(0));
        }
        return "document";
    }
    private byte[] readFile(Uri uri,int limit,NotebookAiClient.Cancellation cancel)throws IOException{
        try(InputStream in=activity.getContentResolver().openInputStream(uri)){
            if(in==null)throw new IOException("Could not open this file.");
            return NotebookAiTools.read(in,limit,cancel);
        }
    }
    void dictate(){
        if(recording!=null){finishRecording();return;}
        select(Speech.DICTATION,p->activity.requestAiDictation(host.sessionId(),p.id));
    }
    void beginRecording(String profileId){
        if(closed||running())return;
        NotebookAiSettings.Profile p=NotebookAiSettings.profile(activity,profileId);
        if(!NotebookAiSettings.fullAiAvailable(activity,p)){notice("DeepSeek key unavailable.");return;}
        try{
            account=p.id;recording=recorder.start(activity);samples=new ByteArrayOutputStream();
            status="Recording · DeepSeek · "+p.name+" · tap the microphone to finish";host.changed();read(recording);
        }catch(RuntimeException e){notice("Could not start the microphone.");}
    }
    private void read(String token){
        recorder.read(token,chunk->{
            if(!token.equals(recording))return;
            if(chunk==null){cancel();notice("Microphone recording stopped.");return;}
            samples.write(chunk,0,chunk.length);
            if(samples.size()>=16000*2*120)finishRecording();
            else {
                levels=levels(chunk);
                host.changed();
                read(token);
            }
        });
    }
    private static List<Double> levels(byte[] pcm){
        List<Double> result=new ArrayList<>(20);
        int samples=pcm.length/2;
        for(int band=0;band<20;band++){
            int max=0;
            for(int sample=band*samples/20;sample<(band+1)*samples/20;sample++){
                int value=(short)((pcm[2*sample]&255)|(pcm[2*sample+1]<<8));
                max=Math.max(max,Math.abs(value));
            }
            result.add(Math.round(Math.sqrt(max/32768.0)*10)/10.0);
        }
        return result;
    }
    private void finishRecording(){
        recorder.stop();recording=null;
        byte[] pcm=samples.toByteArray();samples=null;levels=Collections.emptyList();
        NotebookAiSettings.Profile p=NotebookAiSettings.profile(activity,account);
        transcribing=true;
        run(p,"Transcribing…",(key,cancel)->client.transcribe(pcm,key,cancel),text->host.transcript(text,"Dictation · DeepSeek · "+p.name));
    }
    void speak(int index,String text){
        boolean wasSpeaking=speaking==index;
        stopPlayback();
        if(wasSpeaking)return;
        if(text.isEmpty()){notice("No reply to read aloud.");return;}
        select(Speech.READ_ALOUD,p->{
            speaking=index;
            run(p,"Preparing speech…",(key,cancel)->client.speak(text,key,cancel),audio->{
                File file=null;
                try{
                    file=File.createTempFile("ai-speech-", ".wav",activity.getCacheDir());
                    Files.write(file.toPath(),audio);
                    player=new MediaPlayer();
                    try(FileInputStream in=new FileInputStream(file)){player.setDataSource(in.getFD());}
                    player.setOnPreparedListener(prepared->{if(player==prepared)prepared.start();});
                    player.setOnCompletionListener(done->{if(player==done)cancel();});
                    player.setOnErrorListener((mp,what,extra)->{
                        if(player==mp){cancel();notice("Could not play this reply.");}
                        return true;
                    });
                    player.prepareAsync();
                    status="Reading aloud · DeepSeek · "+p.name;
                    host.spoken(index,"Read aloud · DeepSeek · "+p.name);
                    host.changed();
                }catch(IOException|RuntimeException e){cancel();notice("Could not play this reply.");}
                finally{if(file!=null)file.delete();}
            });
        });
    }
    void stopPlayback(){if(speaking>=0)cancel();}
    interface Work<T>{T execute(String key,NotebookAiClient.Cancellation cancel)throws Exception;}
    private <T> void run(NotebookAiSettings.Profile p,String message,Work<T> work,Consumer<T> done){
        if(closed||request!=null)return;
        if(!NotebookAiSettings.fullAiAvailable(activity,p)){cancel();notice("Save an official DeepSeek key in AI settings.");return;}
        runLocal(message,task->{
            if(!NotebookAiSettings.fullAiAvailable(activity,p))throw new IOException("The DeepSeek account changed. Choose it again.");
            return work.execute(NotebookAiSettings.apiKey(activity,p),task);
        },done);
    }
    interface LocalWork<T>{T execute(NotebookAiClient.Cancellation cancel)throws Exception;}
    private <T> void runLocal(String message,LocalWork<T> work,Consumer<T> done){
        if(closed||request!=null)return;
        NotebookAiClient.Cancellation task=new NotebookAiClient.Cancellation();request=task;status=message;host.changed();
        new Thread(()->{
            try{
                task.check();
                T result=work.execute(task);
                activity.runOnUiThread(()->{
                    if(request!=task)return;request=null;status="";transcribing=false;
                    try{done.accept(result);}catch(IllegalArgumentException e){notice(e.getMessage());}
                    host.changed();
                });
            }catch(Exception e){
                activity.runOnUiThread(()->{if(request==task){cancel();notice(e instanceof IOException?e.getMessage():"Could not complete the chat action.");}});
            }
        },"ai-chat-tool").start();
    }
    void cancel(){
        if(request!=null){request.cancel();request=null;}
        recorder.stop();recording=null;samples=null;transcribing=false;levels=Collections.emptyList();speaking=-1;
        if(player!=null){player.release();player=null;}
        status="";if(!closed)host.changed();
    }
    void close(){closed=true;cancel();recorder.close();}
    private void notice(String message){Toast.makeText(activity,message,Toast.LENGTH_LONG).show();}
    private void show(AlertDialog.Builder builder){host.showDialog(builder.create());}
}
