package org.eink.inkprobe.notebook;

import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.provider.DocumentsContract;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.TypefaceSpan;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.FrameLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.Map;
import org.eink.inkprobe.R;

/** Compact, immediately saved preferences shared by every notebook screen. */
public final class NotebookSettingsActivity extends NotebookDisplayActivity {
    private static final int CHOOSE_FONTS_FOLDER = 4305;
    private NotebookButton pinchChoice, screenChoice, todoRetentionChoice;
    private NotebookButton englishFont, chineseFont;
    private NotebookButton lunarCalligraphyChoice, calendarLunarChoice;
    private CheckBox recentsChoice;
    private boolean choosingFont;
    private NotebookAiSettingsSection aiSettings;
    private NotebookAboutSection about;
    private final Map<NotebookSettings.Orientation, NotebookButton> choices = new EnumMap<>(NotebookSettings.Orientation.class);
    private final Map<NotebookPenConfig.WidthMode, NotebookButton> widthChoices = new EnumMap<>(NotebookPenConfig.WidthMode.class);
    private final Map<NotebookSettings.BookshelfView, NotebookButton> shelfChoices = new EnumMap<>(NotebookSettings.BookshelfView.class);

    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN | WindowManager.LayoutParams.FLAG_SECURE);
        getWindow().setWindowAnimations(0);
        LinearLayout root = column(); root.setPadding(dp(18), dp(10), dp(18), dp(10));
        LinearLayout header = row();
        TextView title = label("Settings", 21); title.setTypeface(null, Typeface.BOLD);
        header.addView(title, new LinearLayout.LayoutParams(0, dp(44), 1));
        header.addView(button("Done", this::onBackPressed), new LinearLayout.LayoutParams(dp(76), dp(38)));
        addDesktopStatus(header);
        root.addView(header);
        ScrollView scroll = new ScrollView(this); scroll.setBackgroundColor(Color.WHITE);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        LinearLayout body = column();

        about = new NotebookAboutSection(this, body);
        desktopSettings(body);

        section(body, "Keyboard");
        body.addView(button("Text shortcuts…", () -> NotebookKeyboardShortcuts.show(this)),
            new LinearLayout.LayoutParams(-2, dp(40)));

        section(body, "Text size");
        textSizeRow(body, "AI chat replies", true);
        textSizeRow(body, "Markdown blocks", false);
        hint(body, "Chat size applies when chats reopen. Markdown sets the default for new blocks and the source editor; select a block's A icon to change its preview size.");
        preferenceStepper(body, "AI chat image height", " px", NotebookSettings.aiAttachmentHeight(this),
            NotebookSettings.MIN_ATTACHMENT_HEIGHT, NotebookSettings.MAX_ATTACHMENT_HEIGHT, 20,
            value -> NotebookSettings.setAiAttachmentHeight(this, value));

        section(body, "Ebook typography");
        NotebookButton folder = button("Choose Fonts folder…", this::chooseFontsFolder);
        NotebookUi.action(folder, NotebookIconDrawable.Icon.FOLDER);
        body.addView(folder, new LinearLayout.LayoutParams(-1, dp(42)));
        hint(body, "Fonts can be in subfolders. Scriflow lists .ttf and .otf files from the chosen folder or Internal storage/Fonts.");
        ebookTypography(body, false);
        ebookTypography(body, true);
        hint(body, "Defaults for reflowable books. A book can use its own typography in the reader.");

        section(body, "Screen orientation");
        LinearLayout orientationRow = row();
        for (NotebookSettings.Orientation orientation : NotebookSettings.Orientation.values()) {
            NotebookButton choice = button("", () -> {
                NotebookSettings.setOrientation(this, orientation); refreshDisplayOrientation(); updateChoices();
            });
            choices.put(orientation, choice);
            int choiceWidth = Math.min(148, Math.max(65, (getResources().getConfiguration().screenWidthDp - 52) / 3));
            LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(dp(choiceWidth), dp(40));
            if (orientationRow.getChildCount() > 0) size.setMarginStart(dp(8));
            orientationRow.addView(choice, size);
        }
        body.addView(orientationRow);
        hint(body, canUseOrientationSensor() ? "Sensor mode keeps the current direction when flat and waits until writing ends."
            : "No orientation sensor detected; choose Portrait or Landscape.");

        section(body, "Bookshelf");
        LinearLayout viewRow = row();
        for (NotebookSettings.BookshelfView view : NotebookSettings.BookshelfView.values()) {
            NotebookButton choice = button("", () -> { NotebookSettings.setBookshelfView(this, view); updateChoices(); });
            shelfChoices.put(view, choice);
            int choiceWidth = Math.min(148, Math.max(90, (getResources().getConfiguration().screenWidthDp - 44) / 2));
            LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(dp(choiceWidth), dp(40));
            if (viewRow.getChildCount() > 0) size.setMarginStart(dp(8));
            viewRow.addView(choice, size);
        }
        body.addView(viewRow);
        hint(body, "List: one column in portrait, two in landscape. Thumbnail grid: choose rows and columns per screen.");
        shelfGridRow(body, false); shelfGridRow(body, true);

        section(body, "Page overview");
        hint(body, "Number of page thumbnails in each row.");
        LinearLayout pageRow = row();
        pageRow.addView(label("Portrait", 13), new LinearLayout.LayoutParams(0, dp(36), 1));
        pageRow.addView(number("pageColumns", false, NotebookSettings.pageColumns(this, false)), new LinearLayout.LayoutParams(dp(104), dp(34)));
        TextView landscape = label("Landscape", 13); landscape.setPadding(dp(12), 0, 0, 0);
        pageRow.addView(landscape, new LinearLayout.LayoutParams(0, dp(36), 1));
        pageRow.addView(number("pageColumns", true, NotebookSettings.pageColumns(this, true)), new LinearLayout.LayoutParams(dp(104), dp(34)));
        body.addView(pageRow);

        section(body, "To-do");
        todoRetentionChoice = button(NotebookSettings.todoRetention(this).label, this::chooseTodoRetention);
        hint(body, "Automatically delete completed tasks after the selected time.");
        body.addView(todoRetentionChoice, new LinearLayout.LayoutParams(-2, dp(40)));

        section(body, "Screen");
        screenChoice = button("", () -> {
            NotebookSettings.setKeepScreenOn(this, !NotebookSettings.keepScreenOn(this)); refreshScreenOn(); updateChoices();
        });
        body.addView(screenChoice, new LinearLayout.LayoutParams(-2, dp(40)));
        hint(body, "Keep the screen on while Scriflow is open. The cover, Power button, and system sleep remain in control.");

        section(body, "Touch gestures");
        pinchChoice = button("", () -> {
            NotebookSettings.setPinchZoomEnabled(this, !NotebookSettings.pinchZoomEnabled(this)); updateChoices();
        });
        body.addView(pinchChoice, new LinearLayout.LayoutParams(-2, dp(40)));
        hint(body, "Lift the pen away before using two fingers. Zoom presets also work when pinch zoom is off.");
        preferenceStepper(body, "Note and PDF fling speed", "%", NotebookSettings.scrollSpeed(this), 50, 300, 25,
            value -> NotebookSettings.setScrollSpeed(this, value));
        hint(body, "Flick and lift your finger to coast. Touch the page to stop.");

        section(body, "Pen width when zooming");
        for (NotebookPenConfig.WidthMode mode : NotebookPenConfig.WidthMode.values()) {
            NotebookButton choice = button("", () -> { NotebookSettings.setPenWidthMode(this, mode); updateChoices(); });
            widthChoices.put(mode, choice); body.addView(choice, new LinearLayout.LayoutParams(-2, dp(40)));
            hint(body, mode == NotebookPenConfig.WidthMode.PAGE
                ? "Fits the nib to the page. Native pressure response may vary with zoom."
                : "Keeps the nib's screen width while writing. Saved strokes scale with the page.");
        }
        section(body, "Screen cast");
        body.addView(button("Screen cast to a browser…", () -> {
            startActivity(new android.content.Intent(this, NotebookCastActivity.class)); overridePendingTransition(0, 0);
        }), new LinearLayout.LayoutParams(-2, dp(40)));
        hint(body, "Share Scriflow on the same Wi-Fi with a password. Open the tablet's address on your Mac, phone or tablet.");

        section(body, "Wi-Fi Sharing");
        body.addView(button("Share files and links…", () -> {
            startActivity(new android.content.Intent(this, NotebookShareActivity.class)); overridePendingTransition(0, 0);
        }), new LinearLayout.LayoutParams(-2, dp(40)));

        section(body, "Website microphone permissions");
        body.addView(button("Manage website permissions…", this::websiteMicrophonePermissions), new LinearLayout.LayoutParams(-2, dp(40)));
        body.addView(button("Android app permission…", () -> {
            android.content.Intent intent = new android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                android.net.Uri.parse("package:" + getPackageName()));
            startActivity(intent);
        }), new LinearLayout.LayoutParams(-2, dp(40)));
        hint(body, "Allow or block microphone access for each website. Android's app permission also controls access.");

        aiSettings = new NotebookAiSettingsSection(this, body);
        FrameLayout centered = new FrameLayout(this);
        centered.addView(body, new FrameLayout.LayoutParams(-1, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL));
        scroll.addView(centered);
        scroll.addOnLayoutChangeListener((view, l, t, r, b, ol, ot, or, ob) -> {
            int width = Math.min(Math.max(1, r - l), dp(760));
            if (body.getLayoutParams().width != width) { body.getLayoutParams().width = width; body.requestLayout(); }
        });
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root); updateChoices();
    }

    private void chooseTodoRetention() {
        NotebookSettings.TodoRetention[] values = NotebookSettings.TodoRetention.values();
        String[] labels = new String[values.length];
        for (int i = 0; i < values.length; i++) labels[i] = values[i].label;
        NotebookUi.show(new AlertDialog.Builder(this).setTitle("Keep completed tasks for")
            .setSingleChoiceItems(labels, NotebookSettings.todoRetention(this).ordinal(), (dialog, which) -> {
                NotebookSettings.setTodoRetention(this, values[which]);
                todoRetentionChoice.setText(labels[which]);
                dialog.dismiss();
            }).setNegativeButton(android.R.string.cancel, null).create());
    }

    private void websiteMicrophonePermissions() {
        java.util.List<String> origins = NotebookWebsitePermissions.origins(this);
        if (origins.isEmpty()) {
            NotebookUi.show(new android.app.AlertDialog.Builder(this).setTitle("Website microphone permissions")
                .setMessage("No website permissions saved yet. Websites will ask before using the microphone.")
                .setPositiveButton("Done", null).create());
            return;
        }
        String[] labels = new String[origins.size()];
        for (int i = 0; i < origins.size(); i++) {
            String origin = origins.get(i);
            labels[i] = origin + (NotebookWebsitePermissions.get(this, origin) == NotebookWebsitePermissions.ALLOW ? " · Allowed" : " · Blocked");
        }
        NotebookUi.show(new android.app.AlertDialog.Builder(this).setTitle("Website microphone permissions")
            .setItems(labels, (dialog, which) -> websiteMicrophonePermission(origins.get(which)))
            .setNegativeButton("Close", null).create());
    }
    private void websiteMicrophonePermission(String origin) {
        String[] choices = {"Allow", "Block", "Ask next time"};
        NotebookUi.show(new android.app.AlertDialog.Builder(this).setTitle(origin)
            .setItems(choices, (dialog, which) -> {
                int state = which == 0 ? NotebookWebsitePermissions.ALLOW : which == 1 ? NotebookWebsitePermissions.BLOCK : NotebookWebsitePermissions.ASK;
                NotebookWebsitePermissions.set(this, origin, state); websiteMicrophonePermissions();
            }).setNegativeButton("Cancel", null).create());
    }

    private void shelfGridRow(LinearLayout body, boolean landscape) {
        LinearLayout line = row();
        line.addView(label(landscape ? "Landscape" : "Portrait", 13), new LinearLayout.LayoutParams(0, dp(38), 1));
        line.addView(label("Rows ", 12));
        line.addView(number("shelfRows", landscape, NotebookSettings.bookshelfRows(this, landscape)), new LinearLayout.LayoutParams(dp(104), dp(34)));
        line.addView(label("  Columns ", 12));
        line.addView(number("shelfColumns", landscape, NotebookSettings.bookshelfColumns(this, landscape)), new LinearLayout.LayoutParams(dp(104), dp(34)));
        body.addView(line);
    }

    private void textSizeRow(LinearLayout body,String name,boolean ai) {
        LinearLayout line=row();
        line.addView(label(name,13),new LinearLayout.LayoutParams(0,dp(38),1));
        LinearLayout control=row();control.setPadding(dp(1),dp(1),dp(1),dp(1));
        control.setBackground(NotebookUi.border(getResources().getDisplayMetrics().density));
        final int[] current={ai?NotebookSettings.aiTextSize(this):NotebookSettings.markdownTextSize(this)};
        TextView value=label("",13);value.setGravity(Gravity.CENTER);
        NotebookButton less=button("−",()->{}),more=button("+",()->{});
        less.setBackground(null);more.setBackground(null);
        less.setTextSize(18);more.setTextSize(18);less.setGravity(Gravity.CENTER);more.setGravity(Gravity.CENTER);
        less.setContentDescription("Decrease "+name+" text size");more.setContentDescription("Increase "+name+" text size");
        Runnable update=()->{value.setText(String.valueOf(current[0]));value.setContentDescription(name+" text size: "+current[0]);
            less.setAvailable(current[0]>NotebookSettings.MIN_TEXT_SIZE);more.setAvailable(current[0]<NotebookSettings.MAX_TEXT_SIZE);};
        less.setOnClickListener(v->{if(current[0]>NotebookSettings.MIN_TEXT_SIZE){NotebookSettings.setTextSize(this,ai,--current[0]);update.run();}});
        more.setOnClickListener(v->{if(current[0]<NotebookSettings.MAX_TEXT_SIZE){NotebookSettings.setTextSize(this,ai,++current[0]);update.run();}});
        control.addView(less,new LinearLayout.LayoutParams(dp(32),-1));
        control.addView(value,new LinearLayout.LayoutParams(0,-1,1));
        control.addView(more,new LinearLayout.LayoutParams(dp(32),-1));
        line.addView(control,new LinearLayout.LayoutParams(dp(104),dp(34)));body.addView(line);update.run();
    }

    private void ebookTypography(LinearLayout body, boolean chinese) {
        String language = chinese ? "Chinese" : "English";
        LinearLayout line = row();
        line.addView(label(language + " font", 13), new LinearLayout.LayoutParams(0, dp(42), 1));
        NotebookButton font = button("", () -> showEbookFonts(chinese));
        font.setSingleLine(true);
        font.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        if (chinese) chineseFont = font; else englishFont = font;
        line.addView(font, new LinearLayout.LayoutParams(0, dp(38), 1));
        body.addView(line);
        updateEbookFont(chinese);
        preferenceStepper(body, language + " ebook size", " px", NotebookSettings.ebookSize(this, chinese),
            NotebookSettings.MIN_EBOOK_SIZE, NotebookSettings.MAX_EBOOK_SIZE, 2,
            value -> NotebookSettings.setEbookSize(this, chinese, value));
    }

    private void updateEbookFont(boolean chinese) {
        NotebookButton button = chinese ? chineseFont : englishFont;
        NotebookEbookFonts.Installed installed = NotebookEbookFonts.installed(this, chinese);
        String title = installed == null ? NotebookSettings.ebookFont(this, chinese).label : installed.name;
        button.setText(title);
        button.setContentDescription((chinese ? "Chinese" : "English") + " ebook font, " + title);
    }

    private void showEbookFonts(boolean chinese) {
        if (choosingFont) return;
        choosingFont = true;
        NotebookEbookTasks.run(() -> NotebookEbookFonts.choices(getApplicationContext()), (found, error) -> {
            choosingFont = false;
            if (isFinishing() || isDestroyed() || !hasWindowFocus()) return;
            NotebookSettings.EbookFont[] builtIns = NotebookSettings.EbookFont.values();
            if (error != null) fontNotice(error.getMessage());
            java.util.List<NotebookEbookFonts.Choice> choices = found == null ? java.util.Collections.emptyList() : found;
            String[] labels = new String[builtIns.length + choices.size()];
            NotebookEbookFonts.Installed installed = NotebookEbookFonts.installed(this, chinese);
            int checked = installed == null ? NotebookSettings.ebookFont(this, chinese).ordinal() : -1;
            for (int i = 0; i < builtIns.length; i++) labels[i] = builtIns[i].label;
            for (int i = 0; i < choices.size(); i++) {
                String name = choices.get(i).name;
                labels[builtIns.length + i] = name;
                if (installed != null && installed.name.equals(name)) checked = builtIns.length + i;
            }
            AlertDialog fonts = new AlertDialog.Builder(this).setTitle(chinese ? "Chinese ebook font" : "English ebook font")
                .setSingleChoiceItems(labels, checked, (dialog, index) -> {
                    dialog.dismiss();
                    choosingFont = true;
                    NotebookEbookTasks.run(() -> {
                        if (index < builtIns.length) NotebookEbookFonts.useBuiltIn(getApplicationContext(), chinese, builtIns[index]);
                        else NotebookEbookFonts.use(getApplicationContext(), chinese, choices.get(index - builtIns.length));
                        return null;
                    }, (unused, failure) -> {
                        choosingFont = false;
                        if (isDestroyed() || isFinishing()) return;
                        if (failure != null) fontNotice(failure.getMessage());
                        updateEbookFont(chinese);
                    });
                }).setNegativeButton("Cancel", null).create();
            NotebookUi.show(fonts);
        });
    }

    private void chooseFontsFolder() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        Uri current = NotebookEbookFonts.folder(this);
        if (current != null) intent.putExtra(DocumentsContract.EXTRA_INITIAL_URI, current);
        try {
            startActivityForResult(intent, CHOOSE_FONTS_FOLDER);
        } catch (ActivityNotFoundException unavailable) {
            fontNotice("Android’s folder picker is unavailable.");
        }
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != CHOOSE_FONTS_FOLDER || result != RESULT_OK || data == null) return;
        Uri uri = data.getData();
        if (uri == null || !DocumentsContract.isTreeUri(uri)) return;
        Uri previous = NotebookEbookFonts.folder(this);
        try {
            getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            NotebookEbookFonts.folder(this, uri);
            if (previous != null && !previous.equals(uri)) {
                try { getContentResolver().releasePersistableUriPermission(previous, Intent.FLAG_GRANT_READ_URI_PERMISSION); }
                catch (SecurityException expired) { /* Android already released the old folder. */ }
            }
            fontNotice("Fonts folder is ready. Choose an English or Chinese font.");
        } catch (SecurityException denied) {
            fontNotice("Could not read this folder. Choose a Fonts folder on the tablet.");
        }
    }

    private void fontNotice(String message) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
    }

    private void preferenceStepper(LinearLayout body, String name, String unit, int initial, int min, int max, int step,
                                   java.util.function.IntConsumer save) {
        LinearLayout line = row(), control = row();
        line.addView(label(name, 13), new LinearLayout.LayoutParams(0, dp(42), 1));
        control.setBackground(NotebookUi.border(getResources().getDisplayMetrics().density));
        final int[] current = {initial};
        TextView value = label("", 13); value.setGravity(Gravity.CENTER);
        NotebookButton less = button("−", () -> {}), more = button("+", () -> {});
        less.setBackground(null); more.setBackground(null);
        less.setContentDescription("Decrease " + name); more.setContentDescription("Increase " + name);
        less.setTextSize(18); more.setTextSize(18);
        Runnable update = () -> {
            value.setText(current[0] + unit);
            value.setContentDescription(name + " " + value.getText());
            less.setAvailable(current[0] > min); more.setAvailable(current[0] < max);
        };
        less.setOnClickListener(v -> { current[0] = Math.max(min, current[0] - step); save.accept(current[0]); update.run(); });
        more.setOnClickListener(v -> { current[0] = Math.min(max, current[0] + step); save.accept(current[0]); update.run(); });
        control.addView(less, new LinearLayout.LayoutParams(dp(34), -1));
        control.addView(value, new LinearLayout.LayoutParams(0, -1, 1));
        control.addView(more, new LinearLayout.LayoutParams(dp(34), -1));
        line.addView(control, new LinearLayout.LayoutParams(dp(126), dp(34)));
        body.addView(line);
        update.run();
    }

    private LinearLayout number(String kind, boolean landscape, int value) {
        final int minimum = kind.equals("pageColumns") ? 2 : 1;
        final int[] current = {value};
        String name = (landscape ? "Landscape " : "Portrait ")
            + (kind.equals("shelfRows") ? "bookshelf rows" : kind.equals("shelfColumns") ? "bookshelf columns" : "page overview columns");
        LinearLayout control = row(); control.setPadding(dp(1), dp(1), dp(1), dp(1));
        control.setBackground(NotebookUi.border(getResources().getDisplayMetrics().density));
        TextView number = label(String.valueOf(value), 13); number.setGravity(Gravity.CENTER);
        NotebookButton decrease = button("−", () -> { });
        NotebookButton increase = button("+", () -> { });
        decrease.setBackground(null); increase.setBackground(null);
        decrease.setTextSize(18); increase.setTextSize(18);
        decrease.setGravity(Gravity.CENTER); increase.setGravity(Gravity.CENTER);
        decrease.setContentDescription("Decrease " + name); increase.setContentDescription("Increase " + name);
        Runnable update = () -> {
            number.setText(String.valueOf(current[0])); number.setContentDescription(name + ": " + current[0]);
            decrease.setAvailable(current[0] > minimum); increase.setAvailable(current[0] < 12);
        };
        decrease.setOnClickListener(view -> {
            if (current[0] <= minimum) return;
            NotebookSettings.setGridPreference(this, kind, landscape, --current[0]); update.run();
        });
        increase.setOnClickListener(view -> {
            if (current[0] >= 12) return;
            NotebookSettings.setGridPreference(this, kind, landscape, ++current[0]); update.run();
        });
        control.addView(decrease, new LinearLayout.LayoutParams(dp(32), -1));
        control.addView(number, new LinearLayout.LayoutParams(0, -1, 1));
        control.addView(increase, new LinearLayout.LayoutParams(dp(32), -1));
        update.run(); return control;
    }

    @Override protected void onResume() { super.onResume(); updateChoices(); if(about!=null)about.resume(); }
    @Override protected boolean allowScreenCast() { return false; }
    @Override protected void onPause() { if (aiSettings!=null) aiSettings.cancelModels(); if(about!=null)about.pause(); super.onPause(); }

    private void updateChoices() {
        if (pinchChoice != null) pinchChoice.setText("Two-finger zoom: " + (NotebookSettings.pinchZoomEnabled(this) ? "On" : "Off"));
        if (screenChoice != null) screenChoice.setText("Keep screen on: " + (NotebookSettings.keepScreenOn(this) ? "On" : "Off"));
        if (recentsChoice != null) recentsChoice.setChecked(NotebookSettings.hideFromRecents(this));
        for (Map.Entry<NotebookSettings.Orientation, NotebookButton> entry : choices.entrySet())
            choose(entry.getValue(), entry.getKey() == NotebookSettings.orientation(this),
                entry.getKey() == NotebookSettings.Orientation.SENSOR ? "Sensor" : entry.getKey().label);
        for (Map.Entry<NotebookSettings.BookshelfView, NotebookButton> entry : shelfChoices.entrySet())
            choose(entry.getValue(), entry.getKey() == NotebookSettings.bookshelfView(this),
                entry.getKey() == NotebookSettings.BookshelfView.LIST ? "List" : "Thumbnails");
        for (Map.Entry<NotebookPenConfig.WidthMode, NotebookButton> entry : widthChoices.entrySet())
            choose(entry.getValue(), entry.getKey() == NotebookSettings.penWidthMode(this),
                entry.getKey() == NotebookPenConfig.WidthMode.PAGE ? "Fixed width on page (default)" : "Fixed width on screen");
    }

    private void choose(NotebookButton button, boolean selected, String text) {
        button.setText((selected ? "● " : "○ ") + text); button.setSelected(selected);
        button.setContentDescription(text + (selected ? ", selected" : ""));
    }
    private void section(LinearLayout body, String text) {
        TextView heading = label(text, 14); heading.setTypeface(null, Typeface.BOLD);
        heading.setTextSize(16);
        LinearLayout.LayoutParams space = new LinearLayout.LayoutParams(-1, dp(32));
        space.setMargins(0, dp(20), 0, dp(8)); body.addView(heading, space);
    }

    private void desktopSettings(LinearLayout body) {
        section(body, getString(R.string.desktop_open));
        LinearLayout card = column();
        card.setPadding(dp(10), dp(5), dp(10), dp(5));
        card.setBackground(NotebookUi.rounded(getResources().getDisplayMetrics().density, 14));
        body.addView(card, new LinearLayout.LayoutParams(-1, -2));
        desktopOption(card, getString(R.string.desktop_default_home), NotebookIconDrawable.Icon.HOME,
            () -> NotebookDesktopActivity.chooseHome(this));
        if (NotebookSleepService.supported())
            desktopOption(card, getString(R.string.sleep_clock_option), NotebookIconDrawable.Icon.HISTORY,
                this::sleepClockSettings);
        lunarCalligraphyChoice = desktopOption(card, lunarCalligraphyLabel(false), NotebookIconDrawable.Icon.FONT_SIZE,
            () -> showLunarCalligraphy(false));
        calendarLunarChoice = desktopOption(card, lunarCalligraphyLabel(true), NotebookIconDrawable.Icon.FONT_SIZE,
            () -> showLunarCalligraphy(true));

        desktopDivider(card);
        recentsChoice = new CheckBox(this);
        recentsChoice.setText(R.string.desktop_hide_recents);
        recentsChoice.setTextColor(Color.BLACK);
        recentsChoice.setTextSize(14);
        recentsChoice.setPaddingRelative(dp(6), 0, dp(6), 0);
        recentsChoice.setButtonTintList(ColorStateList.valueOf(Color.BLACK));
        recentsChoice.setMinHeight(dp(42));
        recentsChoice.setOnCheckedChangeListener((button, hidden) -> {
            if (hidden == NotebookSettings.hideFromRecents(this)) return;
            NotebookSettings.setHideFromRecents(this, hidden);
            NotebookDesktopTasks.updateRecents(this, true);
        });
        card.addView(recentsChoice, new LinearLayout.LayoutParams(-1, -2));

        SharedPreferences stickers = getSharedPreferences("desktop-stickers", MODE_PRIVATE);
        if (!stickers.contains("today") && !stickers.contains("ideas")) return;
        desktopOption(card, getString(R.string.desktop_sticky_notes), NotebookIconDrawable.Icon.NOTES,
            () -> openSavedStickers(stickers));
    }

    private void sleepClockSettings() {
        AlertDialog dialog = new AlertDialog.Builder(this)
            .setTitle(R.string.sleep_clock_title)
            .setMessage(NotebookSleepService.setupMessage(this))
            .setPositiveButton(R.string.sleep_clock_accessibility, (ignored, which) -> {
                try { startActivity(new Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)); }
                catch (ActivityNotFoundException unavailable) {
                    Toast.makeText(this, R.string.sleep_clock_setup, Toast.LENGTH_LONG).show();
                }
            })
            .setNeutralButton(R.string.sleep_clock_preview, (ignored, which) -> {
                android.app.Dialog preview = new android.app.Dialog(this, android.R.style.Theme_Material_Light_NoActionBar_Fullscreen);
                NotebookSleepView sample = new NotebookSleepView(this, getWindowManager().getDefaultDisplay().getRotation());
                sample.setContentDescription(getString(R.string.sleep_clock_dismiss));
                sample.setOnClickListener(view -> preview.dismiss());
                sample.startPreview(preview);
                preview.setContentView(sample);
                preview.show();
            })
            .setNegativeButton(android.R.string.cancel, null).create();
        NotebookUi.show(dialog);
    }

    private NotebookButton desktopOption(LinearLayout card, String label, NotebookIconDrawable.Icon icon, Runnable action) {
        if (card.getChildCount() > 0) desktopDivider(card);
        NotebookButton row = button(label, action);
        row.setBackground(null);
        row.setTextSize(14);
        row.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        row.setPaddingRelative(dp(10), dp(6), dp(8), dp(6));
        row.setMinHeight(dp(42));
        NotebookIconDrawable leading = new NotebookIconDrawable(icon);
        NotebookIconDrawable chevron = new NotebookIconDrawable(NotebookIconDrawable.Icon.NEXT);
        leading.setBounds(0, 0, dp(17), dp(17));
        chevron.setBounds(0, 0, dp(14), dp(14));
        row.setCompoundDrawablesRelative(leading, null, chevron, null);
        row.setCompoundDrawablePadding(dp(10));
        card.addView(row, new LinearLayout.LayoutParams(-1, -2));
        return row;
    }

    private void desktopDivider(LinearLayout card) {
        View line = new View(this);
        line.setBackgroundColor(Color.BLACK);
        LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(-1, dp(1));
        size.setMarginStart(dp(8));
        size.setMarginEnd(dp(8));
        card.addView(line, size);
    }

    private NotebookSettings.LunarCalligraphy lunarStyle(boolean calendar) {
        return calendar ? NotebookSettings.calendarLunarCalligraphy(this) : NotebookSettings.lunarCalligraphy(this);
    }

    private String lunarCalligraphyLabel(boolean calendar) {
        int label = calendar ? R.string.desktop_calendar_lunar_choice : R.string.desktop_lunar_calligraphy_choice;
        return getString(label, getString(lunarStyle(calendar).label));
    }

    private void showLunarCalligraphy(boolean calendar) {
        NotebookSettings.LunarCalligraphy[] styles = Arrays.stream(NotebookSettings.LunarCalligraphy.values())
            .filter(style -> calendar || style != NotebookSettings.LunarCalligraphy.PLAIN)
            .toArray(NotebookSettings.LunarCalligraphy[]::new);
        CharSequence[] choices = new CharSequence[styles.length];
        String sample = getString(calendar ? R.string.desktop_calendar_lunar_sample : R.string.desktop_lunar_sample);
        for (int i = 0; i < styles.length; i++) {
            NotebookSettings.LunarCalligraphy style = styles[i];
            String name = getString(style.label);
            SpannableString preview = new SpannableString(name + "\n" + sample);
            if (style.font != 0) {
                preview.setSpan(new TypefaceSpan(getResources().getFont(style.font)),
                    name.length() + 1, preview.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            choices[i] = preview;
        }
        int checked = Arrays.asList(styles).indexOf(lunarStyle(calendar));
        int title = calendar ? R.string.desktop_calendar_lunar_lettering : R.string.desktop_lunar_calligraphy;
        AlertDialog picker = new AlertDialog.Builder(this).setTitle(title)
            .setSingleChoiceItems(choices, checked, (dialog, index) -> {
                if (calendar) {
                    NotebookSettings.setCalendarLunarCalligraphy(this, styles[index]);
                    calendarLunarChoice.setText(lunarCalligraphyLabel(true));
                } else {
                    NotebookSettings.setLunarCalligraphy(this, styles[index]);
                    lunarCalligraphyChoice.setText(lunarCalligraphyLabel(false));
                }
                dialog.dismiss();
            }).setNegativeButton(android.R.string.cancel, null).create();
        NotebookUi.show(picker);
    }

    private void openSavedStickers(SharedPreferences stickers) {
        int[] titles = {R.string.desktop_sticky_today, R.string.desktop_sticky_ideas};
        String[] keys = {"today", "ideas"};
        String[] labels = {getString(titles[0]), getString(titles[1])};
        AlertDialog menu = new AlertDialog.Builder(this).setTitle(R.string.desktop_sticky_notes)
            .setItems(labels, (dialog, option) -> {
                String key = keys[option];
                NotebookDesktopEditor.show(new NotebookDesktopUi(this), titles[option], 0, stickers.getString(key, ""),
                    true, null, text -> {
                        SharedPreferences.Editor edit = stickers.edit();
                        if (text.trim().isEmpty()) edit.remove(key);
                        else edit.putString(key, text);
                        edit.apply();
                    }, null);
            }).setNegativeButton(android.R.string.cancel, null).create();
        NotebookUi.show(menu);
    }
    private void hint(LinearLayout body, String text) {
        TextView hint = label(text, 12); hint.setTextColor(0xff555555); hint.setPadding(0, dp(6), 0, dp(10)); body.addView(hint);
    }
    private LinearLayout column() {
        LinearLayout layout = new LinearLayout(this); layout.setOrientation(LinearLayout.VERTICAL);
        layout.setBackgroundColor(Color.WHITE); return layout;
    }
    private LinearLayout row() {
        LinearLayout layout = new LinearLayout(this); layout.setGravity(Gravity.CENTER_VERTICAL); return layout;
    }
    private NotebookButton button(String text, Runnable action) {
        NotebookButton button = new NotebookButton(this); button.setText(text); button.setTextSize(13);
        NotebookUi.action(button, null); button.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        button.setOnClickListener(view -> action.run()); return button;
    }
    private TextView label(String text, int size) {
        TextView view = new TextView(this); view.setText(text); view.setTextSize(size); view.setTextColor(Color.BLACK);
        view.setGravity(Gravity.CENTER_VERTICAL); return view;
    }
    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }
    @Override public void onBackPressed() { super.onBackPressed(); overridePendingTransition(0, 0); }
}
