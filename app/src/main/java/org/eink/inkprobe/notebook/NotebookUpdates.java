package org.eink.inkprobe.notebook;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import javax.net.ssl.HttpsURLConnection;
import org.eink.inkprobe.notebook.NotebookUpdateSource.Apk;

/** Public GitHub release checks and individually verified, private installer downloads. */
final class NotebookUpdates {
    enum Phase { IDLE, CHECKING, AVAILABLE, DOWNLOADING, VERIFYING, ERROR }
    static final class Snapshot {
        final Phase phase; final String message,available,ready; final long bytes,total,readyCode;
        Snapshot(Phase p,String m,String a,String r,long b,long t,long code){phase=p;message=m;available=a;ready=r;bytes=b;total=t;readyCode=code;}
    }
    private static final class Release {
        final NotebookReleaseVersion version;
        final Apk apk;
        final String digest;
        final long size;

        Release(NotebookReleaseVersion version, Apk apk, String digest, long size) {
            this.version = version;
            this.apk = apk;
            this.digest = digest;
            this.size = size;
        }
    }
    private static final long MAX_APK=1024L*1024*1024;
    private static NotebookUpdates instance;
    static synchronized NotebookUpdates get(Context context){if(instance==null)instance=new NotebookUpdates(context.getApplicationContext());return instance;}
    private final Context context; private final SharedPreferences preferences; private final File directory;
    private final ExecutorService worker=Executors.newSingleThreadExecutor(r->new Thread(r,"scriflow-update"));
    private final Handler main=new Handler(Looper.getMainLooper()); private final CopyOnWriteArraySet<Runnable> listeners=new CopyOnWriteArraySet<>();
    private final Object lock=new Object();
    private Phase phase=Phase.IDLE; private String message="",ready=""; private Release available;
    private volatile long bytes; private long total,readyCode; private volatile boolean cancel;

    private NotebookUpdates(Context application){
        context=application;preferences=context.getSharedPreferences("app-updates",Context.MODE_PRIVATE);directory=new File(context.getFilesDir(),"updates");
        ready=preferences.getString("readyVersion","");readyCode=preferences.getLong("readyCode",0);
        worker.execute(this::recoverAndCleanup);
    }
    String currentVersion(){try{return context.getPackageManager().getPackageInfo(context.getPackageName(),0).versionName;}catch(PackageManager.NameNotFoundException error){return "unknown";}}
    long currentCode(){try{return context.getPackageManager().getPackageInfo(context.getPackageName(),0).getLongVersionCode();}catch(PackageManager.NameNotFoundException error){return 0;}}
    boolean includePreviews(){return preferences.getBoolean("includePreviews",currentVersion().contains("-"));}
    void includePreviews(boolean value){
        preferences.edit().putBoolean("includePreviews",value).apply();
        synchronized(lock){if(phase==Phase.AVAILABLE){available=null;phase=Phase.IDLE;message="Update preference changed. Check again.";}}
        changed();
    }
    boolean autoDelete(){return preferences.getBoolean("autoDelete",true);}
    void autoDelete(boolean value){preferences.edit().putBoolean("autoDelete",value).apply();worker.execute(this::cleanInstalled);}
    Snapshot snapshot(){synchronized(lock){return new Snapshot(phase,message,available==null?"":available.version.value,ready,bytes,total,readyCode);}}
    boolean transferring(){synchronized(lock){return phase==Phase.DOWNLOADING||phase==Phase.VERIFYING;}}
    void observe(Runnable listener){listeners.add(listener);}
    void removeObserver(Runnable listener){listeners.remove(listener);}
    private void changed(){main.post(()->{for(Runnable listener:listeners)listener.run();});}

    void check(){
        synchronized(lock){if(phase==Phase.CHECKING||phase==Phase.DOWNLOADING||phase==Phase.VERIFYING)return;phase=Phase.CHECKING;message="Checking for updates…";available=null;}
        changed();boolean previews=includePreviews();
        worker.execute(()->{
            try {
                NotebookReleaseVersion current=NotebookReleaseVersion.parse(currentVersion());
                if(current==null)throw new IOException("The installed version cannot be compared.");
                Release best=findUpdate(current, previews);
                synchronized(lock){
                    if(previews != includePreviews()){phase=Phase.IDLE;message="Update preference changed. Check again.";}
                    else if(best!=null){available=best;phase=Phase.AVAILABLE;message="Update "+best.version.value+" is available.";}
                    else{phase=Phase.IDLE;message="Scriflow is up to date"+(previews?" (including previews).":".");}
                }
            } catch(IOException|RuntimeException failure){synchronized(lock){phase=Phase.ERROR;message=networkError(failure);}}
            changed();
        });
    }
    private static Release findUpdate(NotebookReleaseVersion installed, boolean previews) throws IOException {
        TreeSet<NotebookReleaseVersion> candidates = new TreeSet<>(Collections.reverseOrder());
        IOException feedFailure = null, stableFailure = null;
        if (previews) {
            try { candidates.addAll(NotebookUpdateSource.feed(readText(NotebookUpdateSource.FEED, 2 * 1024 * 1024))); }
            catch (IOException error) { feedFailure = error; }
        }
        try {
            NotebookReleaseVersion stable = stableRelease();
            if (stable != null) candidates.add(stable);
        } catch (IOException error) {
            if (!previews) throw error;
            stableFailure = error;
        }
        Apk[] choices = NotebookUpdateSource.apkChoices(Build.SUPPORTED_ABIS);
        for (NotebookReleaseVersion version : candidates) {
            if (version.compareTo(installed) <= 0) break;
            for (Apk apk : choices) {
                try {
                    return probeInstaller(version, apk);
                } catch (HttpStatus unavailable) {
                    if (unavailable.code != 404) throw unavailable;
                    // Try the next compatible package if either asset is missing.
                }
            }
        }
        if (feedFailure != null) throw feedFailure;
        if (stableFailure != null) throw stableFailure;
        return null;
    }

    private static Release probeInstaller(NotebookReleaseVersion version, Apk apk) throws IOException {
        String digest = apk.checksum(readText(apk.asset(version, true), 1024), version);
        if (digest == null) throw new IOException("The release checksum is invalid.");
        HttpURLConnection connection = open(apk.asset(version, false), "HEAD");
        try {
            long size = connection.getContentLengthLong();
            if (size == 0 || size > MAX_APK) throw new IOException("The installer size is invalid.");
            return new Release(version, apk, digest, size);
        } finally {
            connection.disconnect();
        }
    }

    private static NotebookReleaseVersion stableRelease() throws IOException {
        HttpURLConnection connection = connection(NotebookUpdateSource.STABLE, "HEAD");
        try {
            int status = connection.getResponseCode();
            if (status == 404) return null;
            if (status < 300 || status >= 400) throw new HttpStatus(status);
            String location = connection.getHeaderField("Location");
            NotebookReleaseVersion release = location == null ? null
                : NotebookUpdateSource.tag(new URL(connection.getURL(), location).toString());
            if (release == null || release.preview) throw new IOException("Could not identify the latest stable release.");
            return release;
        } finally {
            connection.disconnect();
        }
    }

    void download(){
        final Release release;
        synchronized(lock){if(phase!=Phase.AVAILABLE||available==null)return;release=available;phase=Phase.DOWNLOADING;message="Downloading "+release.version.value+"…";bytes=0;total=release.size;cancel=false;}
        changed();
        try{context.startForegroundService(new Intent(context,NotebookUpdateService.class));}catch(RuntimeException ignored) { }
        worker.execute(()->download(release));
    }
    void cancel(){cancel=true;}
    private void download(Release release){
        File partial=null;
        try {
            if(!directory.isDirectory()&&!directory.mkdirs())throw new IOException("Cannot create the update folder.");
            // PackageManager inspects only paths ending in .apk, even before publication.
            partial=new File(directory,"partial-"+release.version.value+".apk");
            if(!preferences.edit().putString("partial",partial.getName()).commit())throw new IOException("Cannot record the update download.");
            String expected = release.apk.checksum(readText(release.apk.asset(release.version, true), 1024), release.version);
            if(expected==null||!release.digest.equals(expected))throw new IOException("The release checksum is invalid.");
            MessageDigest digest=sha256();long count=0,last=0;
            HttpURLConnection connection=open(release.apk.asset(release.version, false));
            try(InputStream in=connection.getInputStream();FileOutputStream out=new FileOutputStream(partial)){
                long responseSize = connection.getContentLengthLong();
                long expectedSize = release.size > 0 ? release.size : responseSize;
                if (expectedSize > MAX_APK) throw new IOException("Update is larger than its published size.");
                synchronized (lock) { total = expectedSize; }
                long limit = expectedSize > 0 ? expectedSize : MAX_APK;
                byte[] buffer=new byte[65536];int read;
                while((read=in.read(buffer))!=-1){
                    if(cancel)throw new InterruptedIOException("Canceled.");
                    if(read==0)continue;if(count>limit-read)throw new IOException("Update is larger than its published size.");
                    out.write(buffer,0,read);digest.update(buffer,0,read);count+=read;bytes=count;
                    long now=SystemClock.uptimeMillis();if(now-last>=2000){last=now;changed();}
                }
                if(cancel)throw new InterruptedIOException("Canceled.");
                if (expectedSize > 0 && count != expectedSize) throw new IOException("The downloaded update has an unexpected size.");
                out.getFD().sync();
            } finally {connection.disconnect();}
            if(!hex(digest.digest()).equals(expected))throw new IOException("The downloaded update did not match its checksum.");
            synchronized(lock){phase=Phase.VERIFYING;message="Verifying the installer…";}changed();
            long code=verifyArchive(partial,release.version.value,true);
            if(cancel)throw new InterruptedIOException("Canceled.");
            // Use the same private filename for either download so recovery can find it.
            File destination=new File(directory,Apk.UNIVERSAL.fileName(release.version.value));
            Files.move(partial.toPath(),destination.toPath(),StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);partial=null;
            if(!preferences.edit().putString("readyVersion",release.version.value).putLong("readyCode",code).putString("readySha256",expected).remove("partial").commit())
                throw new IOException("Could not save the installer record.");
            synchronized(lock){ready=release.version.value;readyCode=code;phase=Phase.IDLE;message="Update "+ready+" is ready to install.";available=null;}
        } catch(IOException|RuntimeException failure){
            android.util.Log.w("ScriflowUpdate", "Update transfer failed: " + failure.getClass().getSimpleName());
            if(partial!=null&&partial.isFile())partial.delete();preferences.edit().remove("partial").apply();
            synchronized(lock){phase=Phase.ERROR;message=cancel?"Update download canceled.":networkError(failure);}
        }
        changed();
    }

    void prepareInstall(Consumer<String> callback){
        final File file=readyFile();final String version;final String expected;
        synchronized(lock){if(file==null||phase==Phase.DOWNLOADING||phase==Phase.CHECKING||phase==Phase.VERIFYING){callback.accept("No installer is ready.");return;}version=ready;expected=preferences.getString("readySha256","");phase=Phase.VERIFYING;message="Verifying the installer…";}
        changed();worker.execute(()->{
            String error=null;
            try {
                if(!expected.matches("[0-9a-f]{64}")||!fileHash(file).equals(expected))throw new IOException("The installer no longer matches its checksum.");
                verifyArchive(file,version,true);
            } catch(IOException|RuntimeException failure){error=networkError(failure);}
            synchronized(lock){phase=error==null?Phase.IDLE:Phase.ERROR;message=error==null?"Installer verified.":error;}
            final String result=error;changed();main.post(()->callback.accept(result));
        });
    }
    Uri readyUri(){File file=readyFile();return file==null?null:new Uri.Builder().scheme("content").authority(context.getPackageName()+".updates").appendPath(file.getName()).build();}
    File readyFile(){
        synchronized(lock){
            if(NotebookReleaseVersion.parse(ready)==null||readyCode<=0)return null;
            File file=new File(directory,Apk.UNIVERSAL.fileName(ready));return file.isFile()?file:null;
        }
    }
    void removeInstallers(Consumer<String> callback){
        synchronized(lock){if(phase==Phase.DOWNLOADING||phase==Phase.VERIFYING){callback.accept("Wait for the update to finish.");return;}}
        worker.execute(()->{
            String error=null;File[] files=directory.listFiles();
            if(files!=null)for(File file:files){String name=file.getName();if(name.startsWith("scriflow-")&&name.endsWith(".apk")
                    &&NotebookReleaseVersion.parse(name.substring(9,name.length()-4))!=null&&!file.delete())error="Could not remove every saved installer.";}
            if(error==null){preferences.edit().remove("readyVersion").remove("readyCode").remove("readySha256").apply();synchronized(lock){ready="";readyCode=0;}}
            final String result=error;changed();main.post(()->callback.accept(result));
        });
    }

    private void recoverAndCleanup(){
        String part=preferences.getString("partial","");
        if(part.startsWith("partial-")&&part.endsWith(".apk")&&NotebookReleaseVersion.parse(part.substring(8,part.length()-4))!=null){
            File file=new File(directory,part);if(!file.exists()||file.delete())preferences.edit().remove("partial").apply();
            synchronized(lock){message="The previous update download was interrupted. Check for updates to try again.";}
        }
        cleanInstalled();
    }
    void afterPackageReplaced(Runnable finished){worker.execute(()->{try{cleanInstalled();}finally{finished.run();}});}
    private void cleanInstalled(){
        File file=readyFile();long code;
        synchronized(lock){code=readyCode;}
        if(file!=null&&code>0&&currentCode()>=code&&autoDelete()&&file.delete()){
            preferences.edit().remove("readyVersion").remove("readyCode").remove("readySha256").apply();
            synchronized(lock){ready="";readyCode=0;message="The installed update's installer was removed.";}
        }
        changed();
    }
    private long verifyArchive(File file,String version,boolean newer)throws IOException {
        PackageManager pm=context.getPackageManager();
        // Some Android releases collect archive certificates only when the legacy flag is also set.
        PackageInfo apk=pm.getPackageArchiveInfo(file.getAbsolutePath(),PackageManager.GET_SIGNING_CERTIFICATES | PackageManager.GET_SIGNATURES);
        PackageInfo installed;
        try{installed=pm.getPackageInfo(context.getPackageName(),PackageManager.GET_SIGNING_CERTIFICATES);}catch(PackageManager.NameNotFoundException error){throw new IOException("Cannot inspect the installed app.");}
        if(apk==null||!context.getPackageName().equals(apk.packageName)||!version.equals(apk.versionName)
                ||newer&&apk.getLongVersionCode()<=installed.getLongVersionCode())throw new IOException("The installer is not a newer Scriflow release.");
        if(apk.signingInfo==null||installed.signingInfo==null)throw new IOException("The installer has no signing certificate.");
        Set<String> expected=signers(installed.signingInfo.getApkContentsSigners()),actual=signers(apk.signingInfo.getApkContentsSigners());
        if(expected.isEmpty()||!expected.equals(actual))throw new IOException("The installer is signed by a different key.");
        return apk.getLongVersionCode();
    }
    private static Set<String> signers(Signature[] signatures)throws IOException {
        Set<String> result=new HashSet<>();if(signatures!=null)for(Signature signature:signatures)result.add(hex(sha256().digest(signature.toByteArray())));return result;
    }
    private static String fileHash(File file)throws IOException {
        MessageDigest digest=sha256();try(InputStream input=new FileInputStream(file)){byte[] buffer=new byte[65536];int n;while((n=input.read(buffer))!=-1)if(n>0)digest.update(buffer,0,n);}return hex(digest.digest());
    }
    private static MessageDigest sha256()throws IOException {try{return MessageDigest.getInstance("SHA-256");}catch(NoSuchAlgorithmException error){throw new IOException("SHA-256 is unavailable.",error);}}
    private static String hex(byte[] bytes){StringBuilder out=new StringBuilder(bytes.length*2);for(byte b:bytes)out.append(String.format(java.util.Locale.ROOT,"%02x",b&255));return out.toString();}
    private static String readText(String url,int limit)throws IOException {
        HttpURLConnection connection=open(url);try(InputStream input=connection.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
            byte[] buffer=new byte[8192];int n;while((n=input.read(buffer))!=-1){if(n==0)continue;if(out.size()>limit-n)throw new IOException("Update response is too large.");out.write(buffer,0,n);}return new String(out.toByteArray(),StandardCharsets.UTF_8);
        }finally{connection.disconnect();}
    }
    private static final class HttpStatus extends IOException {final int code;HttpStatus(int code){super("Update server returned HTTP "+code+".");this.code=code;}}
    private static HttpURLConnection connection(String value, String method) throws IOException {
        if(!NotebookUpdateSource.trustedHttps(value))throw new IOException("The update server redirected to an untrusted address.");
        HttpURLConnection connection=(HttpsURLConnection)new URL(value).openConnection();
        connection.setInstanceFollowRedirects(false);
        connection.setRequestMethod(method);
        connection.setConnectTimeout(15000);connection.setReadTimeout(45000);
        connection.setRequestProperty("User-Agent","Scriflow-update-check");
        connection.setRequestProperty("Accept-Encoding","identity");
        return connection;
    }
    private static HttpURLConnection open(String value)throws IOException { return open(value, "GET"); }
    private static HttpURLConnection open(String value,String method)throws IOException {
        for(int redirects=0;redirects<=5;redirects++){
            HttpURLConnection connection=connection(value,method);
            int status;
            try { status=connection.getResponseCode(); }
            catch(IOException failure){
                android.util.Log.w("ScriflowUpdate", "Connection to " + new URL(value).getHost() + " failed: " + failure.getClass().getSimpleName());
                connection.disconnect();throw failure;
            }
            if(status>=300&&status<400){String location=connection.getHeaderField("Location");connection.disconnect();if(location==null)throw new IOException("The update redirect is incomplete.");value=new URL(new URL(value),location).toString();continue;}
            if(status!=200){connection.disconnect();throw new HttpStatus(status);}return connection;
        }
        throw new IOException("Too many update redirects.");
    }
    private static String networkError(Throwable error){
        if(error instanceof HttpStatus){int code=((HttpStatus)error).code;return code==429?"GitHub temporarily throttled update checks. Try again later.":"The update server returned HTTP "+code+".";}
        if(error instanceof java.net.SocketTimeoutException)return "The update connection timed out. Try again.";
        if(error instanceof java.net.UnknownHostException)return "Could not find the update server. Check your connection.";
        if(error instanceof javax.net.ssl.SSLException)return "The update server's secure connection could not be verified.";
        if(error instanceof java.net.ConnectException)return "Could not connect to the update server. Try again.";
        if(error instanceof IOException){String message=error.getMessage();if(message!=null&&(message.startsWith("The installer")||message.startsWith("The downloaded update")||message.startsWith("The release checksum")||message.startsWith("Update is larger")||message.startsWith("Cannot ")||message.startsWith("Could not ")))return message;}
        return "Could not check or download the update. Check your connection and try again.";
    }
}
