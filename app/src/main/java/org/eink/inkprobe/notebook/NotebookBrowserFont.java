package org.eink.inkprobe.notebook;

import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.net.Uri;
import android.text.TextUtils;
import android.util.Base64;
import android.widget.LinearLayout;
import android.widget.Toast;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.util.UUID;
import java.util.ArrayList;
import java.util.List;
import static org.eink.inkprobe.notebook.NotebookBrowserUi.*;

/** Private browser faces with a shared folder catalog and independent language preferences. */
final class NotebookBrowserFont {
    static final int PICK = 6816, PICK_CHINESE = 6817;
    static final String KEY = "pageFont", CHINESE = "pageFontChinese";
    private static final String FILE = "pageFontFile", NAME = "pageFontName";
    private static final String SITE = "site", SERIF = "serif", SANS = "sans-serif";
    private static final int MAX_MIB = 32;
    private static final int CHUNK = 192 * 1024;

    private static String key(boolean zh){return zh?CHINESE:KEY;}
    private static String fileKey(boolean zh){return zh?FILE+"Chinese":FILE;}
    private static String nameKey(boolean zh){return zh?NAME+"Chinese":NAME;}

    static String selection(Context context, boolean zh) {
        SharedPreferences prefs = NotebookBrowserDisplay.preferences(context);
        // Until the first separate choice, retain the old browser font for both scripts.
        if(zh&&!prefs.contains(CHINESE))zh=false;
        String selected = prefs.getString(key(zh), SITE);
        if (SERIF.equals(selected) || SANS.equals(selected)) return selected;
        return custom(selected) && selected.equals(prefs.getString(fileKey(zh), "")) ? selected : SITE;
    }
    private static void migrate(SharedPreferences prefs){
        if(!prefs.contains(CHINESE))prefs.edit().putString(CHINESE,prefs.getString(KEY,SITE))
            .putString(fileKey(true),prefs.getString(FILE,"")).putString(nameKey(true),prefs.getString(NAME,"")).apply();
    }
    static boolean custom(String value) { return value.matches("font-[0-9a-f-]{36}"); }
    private static File directory(Context context) { return new File(context.getFilesDir(), "browser-fonts"); }

    static void controls(NotebookActivity host, AlertDialog dialog, LinearLayout content) {
        migrate(NotebookBrowserDisplay.preferences(host));
        space(content, dp(host, 12));
        language(host,dialog,content,false);
        language(host,dialog,content,true);
        content.addView(label(host, "Choose a family from Fonts or import a TTF or OTF file.", 12));
    }

    private static void language(NotebookActivity host,AlertDialog dialog,LinearLayout content,boolean zh){
        LinearLayout line=row(host);
        String title=zh?"Chinese font":"English font";
        line.addView(label(host,title,14),new LinearLayout.LayoutParams(dp(host,104),-2));
        NotebookButton item=new NotebookButton(host);
        item.setTextSize(13);NotebookUi.action(item,null);
        item.setSingleLine(true);
        item.setEllipsize(TextUtils.TruncateAt.END);
        Runnable refresh=()->{
            String id=selection(host,zh);
            String name=custom(id)?NotebookBrowserDisplay.preferences(host).getString(nameKey(zh),"Custom font"):
                SERIF.equals(id)?"Serif":SANS.equals(id)?"Sans serif":"Website";
            item.setText(name+"  ▾");item.setContentDescription(title+", "+name);
        };
        refresh.run();
        item.setOnClickListener(v->{
            item.setEnabled(false);
            NotebookWebsiteTasks.run(()->NotebookEbookFonts.choices(host.getApplicationContext()),(found,error)->{
                item.setEnabled(true);
                if(!dialog.isShowing()||host.isFinishing()||host.isDestroyed())return;
                if(error!=null)notice(host,error.getMessage());
                choose(host,dialog,title,zh,found==null?java.util.Collections.emptyList():found,refresh);
            });
        });
        line.addView(item,new LinearLayout.LayoutParams(0,dp(host,44),1));
        content.addView(line);
    }

    private static void choose(NotebookActivity host,AlertDialog parent,String title,boolean zh,
                               List<NotebookEbookFonts.Family> families,Runnable refresh){
        SharedPreferences prefs=NotebookBrowserDisplay.preferences(host);
        String id=prefs.getString(fileKey(zh),""),selected=selection(host,zh);
        String[] builtIns={SITE,SERIF,SANS};
        List<String> names=new ArrayList<>(java.util.Arrays.asList("Website","Serif","Sans serif","Choose font file…"));
        int checked=java.util.Arrays.asList(builtIns).indexOf(selected);
        String saved=prefs.getString(nameKey(zh),"Custom font");
        if(custom(id)){
            if(selected.equals(id))checked=names.size();
            names.add(saved);
            names.add("Remove imported font");
        }
        int chooseFile=builtIns.length,remove=custom(id)?names.size()-1:-1;
        List<NotebookEbookFonts.Family> choices=new ArrayList<>();
        int first=names.size();
        for(NotebookEbookFonts.Family family:families){
            if(custom(id)&&saved.equals(family.name)&&family.faces.size()==1)continue;
            names.add(family.label());choices.add(family);
        }
        AlertDialog picker=new AlertDialog.Builder(host).setTitle(title)
            .setSingleChoiceItems(names.toArray(new String[0]),checked,(dialog,index)->{
                dialog.dismiss();
                if(index==chooseFile){
                    parent.dismiss();
                    host.startActivityForResult(NotebookFilePicker.open(host,"font"),zh?PICK_CHINESE:PICK);
                }else if(index>=first){
                    choices.get(index-first).choose(host,saved,face->install(host.getApplicationContext(),zh,face,refresh));
                }else if(index==remove){
                    NotebookWebsiteTasks.run(()->{
                        if(id.equals(prefs.getString(fileKey(zh),""))){
                            SharedPreferences.Editor edit=prefs.edit().remove(fileKey(zh)).remove(nameKey(zh));
                            if(id.equals(prefs.getString(key(zh),"")))edit.putString(key(zh),SITE);
                            if(!edit.commit())throw new IOException("Could not clear the browser font.");
                            clean(host,prefs);
                        }
                        return null;
                    },(value,error)->{refresh.run();if(error!=null)notice(host,error.getMessage());});
                }else{
                    prefs.edit().putString(key(zh),index<3?builtIns[index]:id).apply();
                    refresh.run();
                }
            }).create();
        NotebookUi.show(picker);
    }

    static void picked(Context context, Uri uri, boolean zh) {
        Context app = context.getApplicationContext();
        if (uri == null || !"content".equals(uri.getScheme()) || !(app.getPackageName() + ".transfers").equals(uri.getAuthority())
                || uri.getLastPathSegment() == null) return;
        String name = new File(uri.getLastPathSegment()).getName();
        install(app,zh,new NotebookEbookFonts.Choice(name,null,uri),()->{});
    }

    private static void install(Context app,boolean zh,NotebookEbookFonts.Choice choice,Runnable refresh){
        NotebookWebsiteTasks.run(() -> {
            File folder = directory(app);
            if (!folder.isDirectory() && !folder.mkdirs()) throw new IOException("Could not create the browser font folder.");
            String id = "font-" + UUID.randomUUID();
            File file = new File(folder, id);
            SharedPreferences prefs = NotebookBrowserDisplay.preferences(app);
            boolean saved = false;
            try {
                try (InputStream input = choice.open(app)) {
                    NotebookEbookStore.writeFont(file, input, MAX_MIB);
                }
                Typeface.createFromFile(file);
                saved = prefs.edit().putString(fileKey(zh),id).putString(nameKey(zh),choice.name).putString(key(zh),id).commit();
                if (!saved) throw new IOException("Could not save the browser font.");
            } catch (RuntimeException invalid) {
                throw new IOException("Could not load this TrueType or OpenType font.", invalid);
            } finally {
                if (!saved) file.delete();
            }
            clean(app,prefs);
            return choice.name;
        }, (value,error)->{
            refresh.run();
            notice(app,error==null?(zh?"Chinese font · ":"English font · ")+value:error.getMessage());
        });
    }

    private static void clean(Context app,SharedPreferences prefs){
        File[] files=directory(app).listFiles();
        if(files!=null)for(File old:files){
            String id=old.getName();
            if(custom(id)&&!id.equals(prefs.getString(FILE,""))&&!id.equals(prefs.getString(fileKey(true),"")))old.delete();
        }
    }

    private static void notice(Context context, String text) {
        Toast.makeText(context, text, Toast.LENGTH_LONG).show();
    }

    static File selectedFile(Context context,String id)throws IOException{
        if(!custom(id))return null;
        if(!id.equals(selection(context,false))&&!id.equals(selection(context,true)))throw new IOException("Browser font changed.");
        File file=new File(directory(context),id);
        if(file.length()<1||file.length()>MAX_MIB*1024L*1024)throw new IOException("Invalid browser font data.");
        return file;
    }

    // Only the two selected private fonts can be read. The extension never receives a file path.
    static final class Chunk {
        final int size;
        final String data;
        Chunk(int size, String data) { this.size = size; this.data = data; }
    }
    static Chunk read(Context context, String id, int offset) throws IOException {
        File selected=selectedFile(context,id);
        if(selected==null)throw new IOException("Browser font changed.");
        try (RandomAccessFile file = new RandomAccessFile(selected, "r")) {
            long size = file.length();
            if (size > MAX_MIB * 1024L * 1024 || offset < 0 || offset >= size || offset % CHUNK != 0)
                throw new IOException("Invalid browser font data.");
            file.seek(offset);
            byte[] bytes = new byte[Math.min(CHUNK, (int)size - offset)];
            file.readFully(bytes);
            return new Chunk((int)size, Base64.encodeToString(bytes, Base64.NO_WRAP));
        }
    }
    private NotebookBrowserFont() { }
}
