package org.eink.inkprobe.notebook;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.provider.Settings;
import android.text.format.Formatter;
import android.view.Gravity;
import android.view.View;
import android.widget.CheckBox;
import android.widget.ImageView;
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
        TextView title=label("About",16);title.setTypeface(null,Typeface.BOLD);
        LinearLayout.LayoutParams heading=new LinearLayout.LayoutParams(-1,dp(32));heading.setMargins(0,dp(12),0,dp(5));body.addView(title,heading);
        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16), dp(16), dp(16), dp(12));
        card.setBackground(NotebookUi.rounded(activity.getResources().getDisplayMetrics().density, 14));
        body.addView(card, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout identity = new LinearLayout(activity); identity.setGravity(Gravity.CENTER_VERTICAL);
        ImageView icon = new ImageView(activity);
        icon.setImageResource(org.eink.inkprobe.R.mipmap.ic_launcher);
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        identity.addView(icon, new LinearLayout.LayoutParams(dp(54), dp(54)));
        LinearLayout words = new LinearLayout(activity); words.setOrientation(LinearLayout.VERTICAL);
        words.setPaddingRelative(dp(14), 0, 0, 0);
        TextView appName = label("Scriflow", 23); appName.setTypeface(null, Typeface.BOLD); words.addView(appName);
        TextView version=label("Version " + updates.currentVersion(), 13);
        version.setTextColor(Color.DKGRAY);
        version.setContentDescription("Installed version " + updates.currentVersion()); words.addView(version);
        identity.addView(words, new LinearLayout.LayoutParams(0, -2, 1));
        card.addView(identity);
        View divider = new View(activity); divider.setBackgroundColor(0xffcccccc);
        LinearLayout.LayoutParams dividerSize = new LinearLayout.LayoutParams(-1, dp(1));
        dividerSize.setMargins(0, dp(14), 0, dp(10)); card.addView(divider, dividerSize);
        check = button("Check for updates", NotebookIconDrawable.Icon.RETRY, updates::check);
        download = button("Download update", NotebookIconDrawable.Icon.DOWNLOAD, updates::download);
        install = button("Install update", NotebookIconDrawable.Icon.OPEN_FILE, this::install);
        cancel = button("Cancel download", NotebookIconDrawable.Icon.STOP, updates::cancel);
        for (NotebookButton action : new NotebookButton[]{check, download, install, cancel}) addAction(card, action, 6);
        status=label("",13);status.setPadding(0,dp(6),0,dp(6));card.addView(status);
        progress = new NotebookProgressLine(activity);
        card.addView(progress, new LinearLayout.LayoutParams(-1, dp(4)));
        previews=new CheckBox(activity);previews.setText("Include preview releases");previews.setTextSize(14);previews.setTextColor(Color.BLACK);
        previews.setButtonTintList(android.content.res.ColorStateList.valueOf(Color.BLACK));previews.setChecked(updates.includePreviews());
        previews.setOnCheckedChangeListener((button,checked)->updates.includePreviews(checked));card.addView(previews);
        CheckBox autoDelete=new CheckBox(activity);autoDelete.setText("Delete installer after a successful update");autoDelete.setTextSize(14);autoDelete.setTextColor(Color.BLACK);
        autoDelete.setButtonTintList(android.content.res.ColorStateList.valueOf(Color.BLACK));autoDelete.setChecked(updates.autoDelete());
        autoDelete.setOnCheckedChangeListener((button,checked)->updates.autoDelete(checked));card.addView(autoDelete);
        remove = button("Remove saved installers…", NotebookIconDrawable.Icon.DELETE, this::confirmRemove);
        addAction(card, remove, 4);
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
    private int dp(int value){return Math.round(value*activity.getResources().getDisplayMetrics().density);}
    private TextView label(String text,int size){TextView label=new TextView(activity);label.setText(text);label.setTextColor(Color.BLACK);label.setTextSize(size);return label;}
    private NotebookButton button(String text, NotebookIconDrawable.Icon icon, Runnable action) {
        NotebookButton button = new NotebookButton(activity); button.setText(text); button.setTextSize(14);
        NotebookUi.action(button, icon); button.setOnClickListener(v -> action.run()); return button;
    }
    private void addAction(LinearLayout card, NotebookButton button, int margin) {
        LinearLayout.LayoutParams dimensions = new LinearLayout.LayoutParams(-2, dp(44));
        dimensions.topMargin = dp(margin); card.addView(button, dimensions);
    }
}
