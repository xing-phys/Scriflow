package org.eink.inkprobe.notebook;

import android.app.AlertDialog;
import android.database.Cursor;
import android.media.MediaPlayer;
import android.net.Uri;
import android.provider.OpenableColumns;
import android.widget.EditText;
import android.widget.Toast;
import java.io.*;
import java.nio.file.Files;
import java.util.*;
import java.util.function.Consumer;

/** Each floating conversation owns its requests, recorder, dialogs and playback. */
final class NotebookAiToolActions {
    interface Host {
        String draft();
        void transcript(String text,String service);
        void evidence(String text);
        void spoken(String service);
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
    private AlertDialog dialog;
    private boolean closed;
    String status="";
    NotebookAiToolActions(NotebookActivity activity,Host host){this.activity=activity;this.host=host;}
    boolean running(){return request!=null||recording!=null;}
    boolean playing(){return player!=null;}
    boolean recording(){return recording!=null;}
    boolean available(){
        for(NotebookAiSettings.Profile p:NotebookAiSettings.profiles(activity))if(NotebookAiSettings.fullAiAvailable(activity,p))return true;
        return false;
    }
    private void select(Consumer<NotebookAiSettings.Profile> action){
        if(closed||running())return;
        if(playing())cancel();
        List<NotebookAiSettings.Profile> profiles=new ArrayList<>();
        for(NotebookAiSettings.Profile p:NotebookAiSettings.profiles(activity))if(NotebookAiSettings.fullAiAvailable(activity,p))profiles.add(p);
        if(profiles.isEmpty()){notice("Save an official DeepSeek key in Settings → AI chat.");return;}
        if(profiles.size()==1){action.accept(profiles.get(0));return;}
        String[] names=profiles.stream().map(p->p.name).toArray(String[]::new);
        show(new AlertDialog.Builder(activity).setTitle("DeepSeek account for this tool").setItems(names,(d,i)->action.accept(profiles.get(i))));
    }
    void query(boolean search){
        select(p->{
            EditText field=new EditText(activity);field.setText(host.draft());field.selectAll();field.setSingleLine(true);
            field.setHint(search?"Search terms":"https://…");
            show(new AlertDialog.Builder(activity).setTitle(search?"Search the web":"Read a link").setView(field)
                .setPositiveButton("Add sources",(d,w)->{
                    String query=field.getText().toString().trim();if(query.isEmpty())return;
                    run(p,search?"Searching…":"Reading link…",(key,cancel)->client.retrieve(search,query,key,cancel),
                        text->host.evidence((search?"Web search":"Link reading")+" · DeepSeek · "+p.name+"\n"+query+"\n"+text));
                }).setNegativeButton("Cancel",null));
        });
    }
    void file(){select(p->activity.pickAiDocument(host.sessionId(),p.id));}
    void file(String profileId,Uri uri){
        NotebookAiSettings.Profile p=NotebookAiSettings.profile(activity,profileId);
        run(p,"Reading document…",(key,cancel)->{
            String name="document";try(Cursor c=activity.getContentResolver().query(uri,new String[]{OpenableColumns.DISPLAY_NAME},null,null,null)){
                if(c!=null&&c.moveToFirst())name=NotebookDownloadName.clean(c.getString(0));
            }
            try(InputStream in=activity.getContentResolver().openInputStream(uri)){
                if(in==null)throw new IOException("Could not open this file.");
                byte[] data=NotebookAiTools.read(in,16*1024*1024,cancel);
                return "File reading · DeepSeek · "+p.name+"\n"+name+"\n"+client.recognize(name,data,key,cancel);
            }
        },host::evidence);
    }
    void dictate(){
        if(recording!=null){finishRecording();return;}
        select(p->activity.requestAiDictation(host.sessionId(),p.id));
    }
    void beginRecording(String profileId){
        if(closed||running())return;
        NotebookAiSettings.Profile p=NotebookAiSettings.profile(activity,profileId);
        if(!NotebookAiSettings.fullAiAvailable(activity,p)){notice("DeepSeek key unavailable.");return;}
        try{
            account=p.id;recording=recorder.start(activity);samples=new ByteArrayOutputStream();
            status="Recording · tap Finish to transcribe";host.changed();read(recording);
        }catch(RuntimeException e){notice("Could not start the microphone.");}
    }
    private void read(String token){
        recorder.read(token,chunk->{
            if(!token.equals(recording))return;
            if(chunk==null){cancel();notice("Microphone recording stopped.");return;}
            samples.write(chunk,0,chunk.length);
            if(samples.size()>=16000*2*120)finishRecording();
            else read(token);
        });
    }
    private void finishRecording(){
        recorder.stop();recording=null;
        byte[] pcm=samples.toByteArray();samples=null;
        NotebookAiSettings.Profile p=NotebookAiSettings.profile(activity,account);
        run(p,"Transcribing…",(key,cancel)->client.transcribe(pcm,key,cancel),text->host.transcript(text,"Dictation · DeepSeek · "+p.name));
    }
    void speak(String text){
        if(playing()){cancel();return;}
        if(text.isEmpty()){notice("No reply to read aloud.");return;}
        select(p->run(p,"Preparing speech…",(key,cancel)->client.speak(text,key,cancel),audio->{
            File file=null;
            try{
                file=File.createTempFile("ai-speech-", ".wav",activity.getCacheDir());Files.write(file.toPath(),audio);
                player=new MediaPlayer();
                try(FileInputStream in=new FileInputStream(file)){player.setDataSource(in.getFD());}
                player.setOnPreparedListener(MediaPlayer::start);
                player.setOnCompletionListener(done->cancel());
                player.setOnErrorListener((mp,what,extra)->{cancel();notice("Could not play this reply.");return true;});
                player.prepareAsync();status="Reading aloud · DeepSeek · "+p.name;host.spoken("Read aloud · DeepSeek · "+p.name);host.changed();
            }catch(IOException|RuntimeException e){cancel();notice("Could not play this reply.");}
            finally{if(file!=null)file.delete();}
        }));
    }
    interface Work<T>{T execute(String key,NotebookAiClient.Cancellation cancel)throws Exception;}
    private <T> void run(NotebookAiSettings.Profile p,String message,Work<T> work,Consumer<T> done){
        if(closed||request!=null)return;
        if(!NotebookAiSettings.fullAiAvailable(activity,p)){status="";host.changed();notice("Save an official DeepSeek key in AI settings.");return;}
        NotebookAiClient.Cancellation task=new NotebookAiClient.Cancellation();request=task;status=message;host.changed();
        new Thread(()->{
            try{
                task.check();
                if(!NotebookAiSettings.fullAiAvailable(activity,p))throw new IOException("The DeepSeek account changed. Choose it again.");
                String key=NotebookAiSettings.apiKey(activity,p);
                T result=work.execute(key,task);
                activity.runOnUiThread(()->{
                    if(request!=task)return;request=null;status="";
                    try{done.accept(result);}catch(IllegalArgumentException e){notice(e.getMessage());}
                    host.changed();
                });
            }catch(Exception e){
                activity.runOnUiThread(()->{if(request==task){request=null;status="";host.changed();notice(e instanceof IOException?e.getMessage():"Could not complete the DeepSeek tool request.");}});
            }
        },"ai-chat-tool").start();
    }
    void cancel(){
        if(request!=null){request.cancel();request=null;}
        recorder.stop();recording=null;samples=null;
        if(player!=null){player.release();player=null;}
        status="";if(!closed)host.changed();
    }
    void close(){closed=true;cancel();recorder.close();if(dialog!=null)dialog.dismiss();}
    private void notice(String message){Toast.makeText(activity,message,Toast.LENGTH_LONG).show();}
    private void show(AlertDialog.Builder builder){dialog=builder.create();host.showDialog(dialog);}
}
