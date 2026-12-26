package org.eink.inkprobe.notebook;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.provider.Settings;
import android.text.format.Formatter;
import android.view.Gravity;
import android.view.View;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/** Version, explicit release checks, and update preferences in the existing Settings screen. */
final class NotebookAboutSection {
    private final Activity activity;private final NotebookUpdates updates;
    private final TextView status;private final NotebookButton check,download,install,cancel,remove;
    private final NotebookProgressLine progress;
    private final CheckBox previews;
    private final Runnable listener=this::render;private boolean active;

    NotebookAboutSection(Activity activity,LinearLayout body){
        this.activity=activity;updates=NotebookUpdates.get(activity);
        NotebookSettingsUi ui = new NotebookSettingsUi(activity);
        LinearLayout identity = ui.column();
        identity.setGravity(Gravity.CENTER_HORIZONTAL);
        identity.setPadding(0, ui.dp(24), 0, ui.dp(16));
        body.addView(identity);
        int referenceHeight = ui.dp(74);
        identity.addView(NotebookDesktopArtwork.title(activity, referenceHeight),
            new LinearLayout.LayoutParams(-2, NotebookDesktopArtwork.wordmarkHeight(referenceHeight)));
        TextView version = ui.text("Version " + updates.currentVersion(), 14);
        version.setTextColor(NotebookDesktopUi.MUTED);
        version.setPadding(0, ui.dp(8), 0, ui.dp(16));
        version.setContentDescription("Installed version " + updates.currentVersion());
        identity.addView(version, new LinearLayout.LayoutParams(-2, -2));

        check = ui.button("Check for updates", NotebookIconDrawable.Icon.RETRY, updates::check);
        download = ui.button("Download update", NotebookIconDrawable.Icon.DOWNLOAD, updates::download);
        install = ui.button("Install update", NotebookIconDrawable.Icon.OPEN_FILE, this::install);
        cancel = ui.button("Cancel download", NotebookIconDrawable.Icon.STOP, updates::cancel);
        for (NotebookButton action : new NotebookButton[]{check, download, install, cancel}) {
            LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(-2, -2);
            size.topMargin = ui.dp(8);
            identity.addView(action, size);
        }
        status = ui.text("", 13);
        status.setGravity(Gravity.CENTER);
        status.setPadding(0, ui.dp(12), 0, ui.dp(8));
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        identity.addView(status);
        progress = new NotebookProgressLine(activity);
        identity.addView(progress, new LinearLayout.LayoutParams(-1, ui.dp(4)));

        ui.section(body, "Update preferences");
        previews = ui.check(body, "Include preview releases", updates.includePreviews(), updates::includePreviews);
        ui.check(body, "Delete installer after a successful update", updates.autoDelete(), updates::autoDelete);
        remove = ui.link(body, "Remove saved installers…", this::confirmRemove);
        render();
    }
    void resume(){active=true;updates.observe(listener);render();}
    void pause(){active=false;updates.removeObserver(listener);}
    private void render(){
        NotebookUpdates.Snapshot state=updates.snapshot();boolean busy=state.phase==NotebookUpdates.Phase.CHECKING||state.phase==NotebookUpdates.Phase.DOWNLOADING||state.phase==NotebookUpdates.Phase.VERIFYING;
        previews.setEnabled(!busy);
        check.setAvailable(!busy);download.setVisibility(state.phase==NotebookUpdates.Phase.AVAILABLE?View.VISIBLE:View.GONE);
        cancel.setVisibility(state.phase==NotebookUpdates.Phase.DOWNLOADING?View.VISIBLE:View.GONE);
        install.setVisibility(!state.ready.isEmpty()&&state.readyCode>updates.currentCode()?View.VISIBLE:View.GONE);
        install.setAvailable(!busy);remove.setAvailable(!busy);
        String message=state.message;
        boolean downloading = state.phase == NotebookUpdates.Phase.DOWNLOADING;
        progress.setVisibility(downloading ? View.VISIBLE : View.GONE);
        if(downloading){
            message="Downloading "+state.available+" · "+Formatter.formatShortFileSize(activity,state.bytes)
                +(state.total > 0 ? " / "+Formatter.formatShortFileSize(activity,state.total) : "");
            progress.setProgress(state.total > 0 ? (int) Math.min(100, state.bytes * 100.0 / state.total) : -1);
        } else if(message.isEmpty()&&!state.ready.isEmpty())message=state.readyCode>updates.currentCode()?"Update "+state.ready+" is ready to install.":"Installer for "+state.ready+" is saved.";
        status.setText(message);
        status.setVisibility(message.isEmpty() ? View.GONE : View.VISIBLE);
    }
    private void install(){
        if(!activity.getPackageManager().canRequestPackageInstalls()){
            AlertDialog prompt=new AlertDialog.Builder(activity).setTitle("Allow app updates")
                .setMessage("Allow installations from Scriflow in Android settings, then return here and tap Install update.")
                .setNegativeButton("Cancel",null).setPositiveButton("Open settings",(dialog,which)->{
                    try{activity.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+activity.getPackageName())));}
                    catch(ActivityNotFoundException error){problem("Android could not open installation settings.");}
                }).create();NotebookUi.show(prompt);return;
        }
        updates.prepareInstall(error->{
            if(!active||activity.isFinishing()||activity.isDestroyed())return;
            if(error!=null){problem(error);return;}
            Uri uri=updates.readyUri();if(uri==null){problem("The downloaded installer is no longer available.");return;}
            try{activity.startActivity(new Intent(Intent.ACTION_INSTALL_PACKAGE).setData(uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));}
            catch(ActivityNotFoundException|SecurityException failure){problem("Android could not open the package installer.");}
        });
    }
    private void confirmRemove(){
        AlertDialog dialog=new AlertDialog.Builder(activity).setTitle("Remove saved installers?")
            .setMessage("Downloaded Scriflow installers will be deleted. Your notebooks and other files are kept.")
            .setNegativeButton("Cancel",null).setPositiveButton("Remove",(choice,which)->updates.removeInstallers(error->{
                if(!active)return;if(error!=null)problem(error);else Toast.makeText(activity,"Saved installers removed",Toast.LENGTH_SHORT).show();
            })).create();NotebookUi.show(dialog);
    }
    private void problem(String text){Toast.makeText(activity,text,Toast.LENGTH_LONG).show();}
}
