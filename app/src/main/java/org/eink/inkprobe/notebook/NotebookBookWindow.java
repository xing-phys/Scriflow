package org.eink.inkprobe.notebook;

import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.Toast;
import java.util.function.Consumer;
import org.json.JSONException;
import org.json.JSONObject;

/** A reflowable reading pane backed by the same reader, book bytes and annotations as Ebooks. */
final class NotebookBookWindow implements NotebookDocumentWindows.Document {
    private final NotebookActivity host;
    private final LinearLayout column;
    private final NotebookEbookPage page;
    private final NotebookButton label;
    private final Consumer<String> openWeb;
    private final String title;
    private boolean selection;
    private int progress;

    NotebookBookWindow(NotebookActivity host, Bundle state, Consumer<String> openWeb) {
        this.host = host; this.openWeb = openWeb;
        title = state.getString("title","Ebook");
        column = new LinearLayout(host); column.setOrientation(LinearLayout.VERTICAL);
        LinearLayout row = new LinearLayout(host); column.addView(row,-1,-2);
        button(row,NotebookIconDrawable.Icon.PREVIOUS,"Previous page",() -> command("previous"));
        label = new NotebookButton(host); label.setText(title); label.setSingleLine(true);
        label.setEllipsize(android.text.TextUtils.TruncateAt.END); label.setTextSize(12);
        label.setContentDescription("Reading position"); label.setOnClickListener(v -> command("position"));
        int height = Math.round(34 * host.getResources().getDisplayMetrics().density);
        row.addView(label,new LinearLayout.LayoutParams(0,height,1));
        button(row,NotebookIconDrawable.Icon.NEXT,"Next page",() -> command("next"));
        button(row,NotebookIconDrawable.Icon.MORE,"Ebook reading tools",this::tools);
        page = new NotebookEbookPage(host,new NotebookEbookStore(host.getFilesDir()),state.getString("book"),false,true,this::message);
        column.addView(page,new LinearLayout.LayoutParams(-1,0,1));
    }
    private void button(LinearLayout row,NotebookIconDrawable.Icon icon,String name,Runnable action) {
        NotebookIconButton button = new NotebookIconButton(host,icon,name);
        button.setCircleVisible(false); button.setTooltipText(name); button.setOnClickListener(v -> action.run());
        row.addView(button);
    }
    private void tools() {
        String[] names = selection
            ? new String[]{"Highlight","Text note","Copy","Clear selection"}
            : new String[]{"Contents","Search","Text and layout","Bookmark this position","Bookmarks and notes"};
        String[] commands = selection
            ? new String[]{"highlight","text-note","copy","clear-selection"}
            : new String[]{"contents","search","type","bookmark","notes"};
        NotebookUi.show(new AlertDialog.Builder(host).setTitle(title)
            .setItems(names,(d,i) -> command(commands[i])).setNegativeButton("Cancel",null).create());
    }
    private void command(String action) {
        try { page.send(new JSONObject().put("type","command").put("action",action)); }
        catch (JSONException impossible) { throw new AssertionError(impossible); }
    }
    private void message(JSONObject msg) {
        switch (msg.optString("type")) {
            case "reading-state":
                progress = msg.optInt("percentage");
                label.setText(title + " · " + progress + "%"); break;
            case "selection": selection = msg.optBoolean("enabled"); break;
            case "external-link":
                String url = msg.optString("url");
                if (NotebookBrowserAddress.isWebUrl(url)) NotebookUi.show(new AlertDialog.Builder(host)
                    .setTitle("Open link in Browser?").setMessage(url).setNegativeButton("Cancel",null)
                    .setPositiveButton("Open",(d,i) -> openWeb.accept(url)).create());
                break;
            case "copy":
                host.getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("Book text",msg.optString("text"))); break;
            case "open-note": host.openLinkedWindowNote(msg.optInt("notebook")); break;
            case "error": Toast.makeText(host,msg.optString("message"),Toast.LENGTH_LONG).show(); break;
        }
    }
    public View view() { return column; }
    public String title() { return title; }
    public void active(boolean value) { page.active(value); if (value) page.refreshTypography(); }
    public void close() { page.close(); }
    public void save(Bundle state) { /* Reading progress is stored by the ebook engine. */ }
}
