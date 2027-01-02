package org.eink.inkprobe.notebook;

import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.provider.DocumentsContract;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.StyleSpan;
import android.text.style.TypefaceSpan;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.function.Consumer;
import org.eink.inkprobe.R;
import org.eink.inkprobe.notebook.NotebookEbookFonts.Target;
import static org.eink.inkprobe.notebook.NotebookIconDrawable.Icon;

/** App-wide settings, with one independently scrollable pane per category. */
public final class NotebookSettingsActivity extends NotebookDisplayActivity {
    private enum Page {
        ABOUT("About", "Version and updates", Icon.INFORMATION),
        DESKTOP("Desktop", "Home, calendar, to-do", Icon.HOME),
        SCREEN("Screen & pen", "Rotation, touch, zoom", Icon.PEN),
        BOOKSHELF("Bookshelf", "Layout, page overview", Icon.LIBRARY),
        TEXT("Text & fonts", "Keyboard, notes, ebooks", Icon.FONT_SIZE),
        AI("AI providers", "Models, chat display", Icon.AI_CHAT),
        SHARING("Sharing & privacy", "Wi-Fi, cast, microphone", Icon.SHARE);

        final String title, summary;
        final Icon icon;

        Page(String title, String summary, Icon icon) {
            this.title = title;
            this.summary = summary;
            this.icon = icon;
        }

        CharSequence menuLabel() {
            SpannableString label = new SpannableString(title + "\n" + summary);
            int start = title.length() + 1;
            label.setSpan(new StyleSpan(Typeface.BOLD), 0, title.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            label.setSpan(new RelativeSizeSpan(0.8f), start, label.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            label.setSpan(new ForegroundColorSpan(NotebookDesktopUi.MUTED), start, label.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            return label;
        }
    }

    private static final int CHOOSE_FONTS_FOLDER = 4305;
    private final EnumMap<Page, NotebookButton> navigation = new EnumMap<>(Page.class);
    private final EnumMap<Page, ScrollView> pages = new EnumMap<>(Page.class);
    private NotebookSettingsUi ui;
    private FrameLayout content;
    private int rail;
    private NotebookButton menu;
    private Page selected;
    private TextView todoRetentionChoice;
    private TextView lunarCalligraphyChoice, calendarLunarChoice;
    private boolean choosingFont, resumed;
    private NotebookAiSettingsSection aiSettings;
    private NotebookAboutSection about;

    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN | WindowManager.LayoutParams.FLAG_SECURE);
        getWindow().setWindowAnimations(0);
        ui = new NotebookSettingsUi(this);
        int width = getResources().getConfiguration().screenWidthDp;
        LinearLayout root = ui.column();
        root.setBackgroundColor(Color.WHITE);
        LinearLayout header = ui.row();
        header.setPaddingRelative(ui.dp(18), ui.dp(4), ui.dp(8), ui.dp(6));
        header.addView(desktopTitle(this, "Settings"), new LinearLayout.LayoutParams(0, ui.dp(42), 1));
        if (width < 360) {
            NotebookIconButton done = new NotebookIconButton(this, Icon.CHECK, "Done");
            done.setOnClickListener(view -> onBackPressed());
            header.addView(done, new LinearLayout.LayoutParams(ui.dp(40), ui.dp(40)));
        } else {
            header.addView(ui.button("Done", Icon.CHECK, this::onBackPressed),
                new LinearLayout.LayoutParams(-2, ui.dp(36)));
        }
        addDesktopStatus(header);
        root.addView(header);
        ui.divider(root);

        LinearLayout panes = ui.row();
        content = new FrameLayout(this);
        if (width >= 600) {
            LinearLayout list = ui.column();
            list.setPadding(ui.dp(10), ui.dp(14), ui.dp(10), ui.dp(14));
            for (Page page : Page.values()) {
                NotebookButton item = ui.button(page.title, page.icon, () -> select(page));
                item.setTextSize(15);
                item.setText(page.menuLabel());
                item.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
                item.setCompoundDrawablesRelative(ui.symbol(page.icon, 21), null, null, null);
                item.setCompoundDrawablePadding(ui.dp(10));
                item.setPaddingRelative(ui.dp(12), ui.dp(10), ui.dp(6), ui.dp(10));
                item.setMinHeight(ui.dp(68));
                list.addView(item, new LinearLayout.LayoutParams(-1, -2));
                navigation.put(page, item);
            }
            rail = Math.min(250, Math.max(206, width / 3));
            panes.addView(ui.scroll(list), new LinearLayout.LayoutParams(ui.dp(rail), -1));
            panes.addView(ui.rule(), new LinearLayout.LayoutParams(1, -1));
        } else {
            menu = ui.button("", null, this::choosePage);
            menu.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            menu.setCompoundDrawablePadding(ui.dp(10));
            menu.setTextSize(16);
            menu.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(-1, -2);
            size.setMargins(ui.dp(16), ui.dp(12), ui.dp(16), 0);
            root.addView(menu, size);
        }
        panes.addView(content, new LinearLayout.LayoutParams(0, -1, 1));
        root.addView(panes, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);
        Page initial = getIntent().getBooleanExtra("showAiProviders", false) ? Page.AI : Page.ABOUT;
        select(saved == null ? initial : Page.valueOf(saved.getString("page", initial.name())));
        if (saved != null) {
            ScrollView scroll = pages.get(selected);
            scroll.post(() -> scroll.scrollTo(0, saved.getInt("offset")));
        }
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putString("page", selected.name());
        state.putInt("offset", pages.get(selected).getScrollY());
    }

    private void choosePage() {
        CharSequence[] labels = new CharSequence[Page.values().length];
        for (Page page : Page.values()) labels[page.ordinal()] = page.menuLabel();
        NotebookUi.show(new AlertDialog.Builder(this).setTitle("Settings")
            .setSingleChoiceItems(labels, selected.ordinal(), (dialog, index) -> {
                dialog.dismiss();
                select(Page.values()[index]);
            }).setNegativeButton(android.R.string.cancel, null).create());
    }

    private void select(Page page) {
        if (selected == page) return;
        if (selected != null) pages.get(selected).setVisibility(View.GONE);
        selected = page;
        if (menu != null) {
            menu.setText(page.title);
            menu.setCompoundDrawablesRelative(ui.symbol(page.icon, 20), null, ui.symbol(Icon.CHEVRON_DOWN, 18), null);
            menu.setContentDescription(page.title + ", choose settings category");
        } else {
            navigation.forEach((key, item) -> {
                item.setBackground(key == page ? ui.outlined(10) : null);
                item.setSelected(key == page);
            });
            NotebookButton active = navigation.get(page);
            active.post(() -> active.requestRectangleOnScreen(new android.graphics.Rect(0, 0,
                active.getWidth(), active.getHeight()), true));
        }
        if (!pages.containsKey(page)) {
            LinearLayout body = ui.column();
            int inset = ui.dp(menu == null ? 24 : 16);
            body.setPadding(inset, ui.dp(22), inset, ui.dp(28));
            switch (page) {
                case ABOUT:
                    about = new NotebookAboutSection(this, body);
                    if (resumed) about.resume();
                    break;
                case DESKTOP: desktopSettings(body); break;
                case SCREEN: screenSettings(body); break;
                case BOOKSHELF: bookshelfSettings(body); break;
                case TEXT: textSettings(body); break;
                case AI: chatSettings(body); break;
                case SHARING: sharingSettings(body); break;
            }
            ScrollView pane = ui.scroll(body);
            pane.setAccessibilityPaneTitle(page.title);
            int width = getResources().getConfiguration().screenWidthDp;
            int available = width - rail;
            content.addView(pane, new FrameLayout.LayoutParams(available > 760 ? ui.dp(760) : -1, -1, Gravity.CENTER_HORIZONTAL));
            pages.put(page, pane);
        }
        pages.get(page).setVisibility(View.VISIBLE);
    }

    private void desktopSettings(LinearLayout body) {
        ui.section(body, "Home");
        ui.link(body, getString(R.string.desktop_default_home), () -> NotebookDesktopActivity.chooseHome(this));
        ui.check(body, getString(R.string.desktop_hide_recents), NotebookSettings.hideFromRecents(this), hidden -> {
            NotebookSettings.setHideFromRecents(this, hidden);
            NotebookDesktopTasks.updateRecents(this, true);
        });
        SharedPreferences stickers = getSharedPreferences("desktop-stickers", MODE_PRIVATE);
        if (stickers.contains("today") || stickers.contains("ideas"))
            ui.link(body, getString(R.string.desktop_sticky_notes), () -> openSavedStickers(stickers));

        ui.section(body, "Desk Clock");
        ui.check(body, "Keep Desk Clock on while on battery", NotebookSettings.keepDeskClockOnBattery(this),
            enabled -> NotebookSettings.setKeepDeskClockOnBattery(this, enabled));
        ui.hint(body, "Desk Clock stays on when plugged in. Leave this off to allow normal sleep on battery.");

        ui.section(body, "Lunar calendar");
        lunarCalligraphyChoice = ui.picker(body, getString(R.string.desktop_lunar_calligraphy), () -> showLunarCalligraphy(false));
        lunarCalligraphyChoice.setText(lunarStyle(false).label);
        calendarLunarChoice = ui.picker(body, getString(R.string.desktop_calendar_lunar_lettering), () -> showLunarCalligraphy(true));
        calendarLunarChoice.setText(lunarStyle(true).label);

        ui.section(body, "To-do");
        todoRetentionChoice = ui.picker(body, "Completed tasks", this::chooseTodoRetention);
        todoRetentionChoice.setText(NotebookSettings.todoRetention(this).label);
        ui.hint(body, "Choose how long to keep tasks after you finish them.");
    }

    private void screenSettings(LinearLayout body) {
        ui.section(body, "Screen orientation");
        choices(body, new String[]{"Portrait", "Landscape", "Sensor"}, NotebookSettings.orientation(this), orientation -> {
            NotebookSettings.setOrientation(this, orientation);
            refreshDisplayOrientation();
        });
        ui.hint(body, canUseOrientationSensor() ? "Sensor mode waits until you finish writing and keeps the current orientation when flat."
            : "No orientation sensor detected. Choose Portrait or Landscape.");
        ui.check(body, "Keep screen on", NotebookSettings.keepScreenOn(this), on -> {
            NotebookSettings.setKeepScreenOn(this, on);
            refreshScreenOn();
        });
        ui.hint(body, "The cover, power button and system sleep still work.");

        ui.section(body, "Touch gestures");
        ui.check(body, "Two-finger zoom", NotebookSettings.pinchZoomEnabled(this),
            enabled -> NotebookSettings.setPinchZoomEnabled(this, enabled));
        ui.hint(body, "Lift the pen before pinching. Zoom presets work even when this is off.");
        ui.stepper(body, "Note and PDF fling speed", "%", NotebookSettings.scrollSpeed(this), 50, 300, 25,
            value -> NotebookSettings.setScrollSpeed(this, value));
        ui.hint(body, "Flick to scroll, then tap to stop.");

        ui.section(body, "Pen width when zooming");
        choices(body, new String[]{"Fixed on page", "Fixed on screen"}, NotebookSettings.penWidthMode(this),
            mode -> NotebookSettings.setPenWidthMode(this, mode));
        ui.hint(body, "Fixed on page scales the nib with zoom. Fixed on screen keeps its width while writing. Saved strokes always scale with the page.");
    }

    private <T extends Enum<T>> void choices(LinearLayout body, String[] labels, T current, Consumer<T> save) {
        LinearLayout line = ui.row();
        line.setPadding(0, ui.dp(8), 0, ui.dp(2));
        Consumer<T> select = choice -> {
            for (int i = 0; i < labels.length; i++) {
                NotebookButton button = (NotebookButton) line.getChildAt(i);
                boolean selected = i == choice.ordinal();
                NotebookUi.choice(button, selected);
                button.setTypeface(Typeface.DEFAULT, selected ? Typeface.BOLD : Typeface.NORMAL);
            }
        };
        for (T option : current.getDeclaringClass().getEnumConstants()) {
            NotebookButton button = ui.button(labels[option.ordinal()], null, () -> {
                select.accept(option);
                save.accept(option);
            });
            button.setPadding(ui.dp(4), ui.dp(8), ui.dp(4), ui.dp(8));
            line.addView(button, new LinearLayout.LayoutParams(0, -1, 1));
        }
        select.accept(current);
        body.addView(line);
    }

    private void bookshelfSettings(LinearLayout body) {
        ui.section(body, "Bookshelf view");
        choices(body, new String[]{"List", "Thumbnails"}, NotebookSettings.bookshelfView(this),
            view -> NotebookSettings.setBookshelfView(this, view));
        ui.hint(body, "Lists use one column in portrait and two in landscape.");
        gridSettings(body, false);
        gridSettings(body, true);
    }

    private void gridSettings(LinearLayout body, boolean landscape) {
        String orientation = landscape ? "Landscape" : "Portrait";
        ui.section(body, orientation);
        ui.stepper(body, "Bookshelf rows", orientation + " bookshelf rows", "", NotebookSettings.bookshelfRows(this, landscape), 1, 12, 1,
            value -> NotebookSettings.setGridPreference(this, "shelfRows", landscape, value));
        ui.stepper(body, "Bookshelf columns", orientation + " bookshelf columns", "", NotebookSettings.bookshelfColumns(this, landscape), 1, 12, 1,
            value -> NotebookSettings.setGridPreference(this, "shelfColumns", landscape, value));
        ui.stepper(body, "Page overview columns", orientation + " page overview columns", "", NotebookSettings.pageColumns(this, landscape), 2, 12, 1,
            value -> NotebookSettings.setGridPreference(this, "pageColumns", landscape, value));
    }

    private void textSettings(LinearLayout body) {
        ui.section(body, "Keyboard");
        ui.link(body, "Text shortcuts…", () -> NotebookKeyboardShortcuts.show(this));
        ui.section(body, "Font library");
        ui.link(body, "Choose Fonts folder…", this::chooseFontsFolder);
        ui.hint(body, "Markdown, AI chat, ebooks and the browser use .ttf and .otf files from this folder or Internal storage/Fonts.");
        ui.section(body, "Markdown");
        fontPicker(body, Target.MARKDOWN, false);
        fontPicker(body, Target.MARKDOWN, true);
        textSizeRow(body, "Markdown blocks", false);
        ui.hint(body, "Fonts apply when a block is rendered again. Text size sets the default for new blocks and the source editor.");

        ui.section(body, "Ebook typography");
        ebookTypography(body, false);
        ebookTypography(body, true);
        ui.hint(body, "You can override these defaults in each reflowable book.");
    }

    private void ebookTypography(LinearLayout body, boolean chinese) {
        String language = chinese ? "Chinese" : "English";
        fontPicker(body, Target.EBOOK, chinese);
        ui.stepper(body, language + " ebook size", " px", NotebookSettings.ebookSize(this, chinese),
            NotebookSettings.MIN_EBOOK_SIZE, NotebookSettings.MAX_EBOOK_SIZE, 2,
            value -> NotebookSettings.setEbookSize(this, chinese, value));
    }

    private void textSizeRow(LinearLayout body, String name, boolean ai) {
        ui.stepper(body, name, name + " text size", "", ai ? NotebookSettings.aiTextSize(this) : NotebookSettings.markdownTextSize(this),
            NotebookSettings.MIN_TEXT_SIZE, NotebookSettings.MAX_TEXT_SIZE, 1,
            value -> NotebookSettings.setTextSize(this, ai, value));
    }

    private void chatSettings(LinearLayout body) {
        aiSettings = new NotebookAiSettingsSection(this, body);
        ui.section(body, "Chat display");
        fontPicker(body, Target.CHAT, false);
        fontPicker(body, Target.CHAT, true);
        textSizeRow(body, "AI chat replies", true);
        ui.stepper(body, "AI chat image height", " px", NotebookSettings.aiAttachmentHeight(this),
            NotebookSettings.MIN_ATTACHMENT_HEIGHT, NotebookSettings.MAX_ATTACHMENT_HEIGHT, 20,
            value -> NotebookSettings.setAiAttachmentHeight(this, value));
        ui.hint(body, "Reopen a chat to apply font and size changes.");
    }

    private void sharingSettings(LinearLayout body) {
        ui.section(body, "Wi-Fi Sharing");
        ui.link(body, "Share files and links…", () -> {
            startActivity(new Intent(this, NotebookShareActivity.class));
            overridePendingTransition(0, 0);
        });
        ui.section(body, "Screen cast");
        ui.link(body, "Screen cast to a browser…", () -> {
            startActivity(new Intent(this, NotebookCastActivity.class));
            overridePendingTransition(0, 0);
        });
        ui.hint(body, "Share Scriflow with a password on the same Wi-Fi network. Open the tablet’s address in a browser.");
        ui.section(body, "Website microphone permissions");
        ui.link(body, "Manage website permissions…", this::websiteMicrophonePermissions);
        ui.link(body, "Android app permission…", () -> startActivity(new Intent(
            android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName()))));
        ui.hint(body, "Microphone access requires permission from both Android and the website settings.");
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

    private void fontPicker(LinearLayout body, Target target, boolean chinese) {
        TextView value = ui.picker(body, chinese ? "Chinese font" : "English font",
            button -> showFonts(target, chinese, button));
        updateFont(target, chinese, value);
    }

    private void updateFont(Target target, boolean chinese, TextView button) {
        NotebookEbookFonts.Installed installed = NotebookEbookFonts.installed(this, target, chinese);
        String title = installed != null ? installed.name :
            target == Target.EBOOK ? NotebookSettings.ebookFont(this, chinese).label : "Default";
        button.setText(title);
        button.setContentDescription((chinese ? "Chinese" : "English") + " " + target.label + " font, " + title);
    }

    private void showFonts(Target target, boolean chinese, TextView button) {
        if (choosingFont) return;
        choosingFont = true;
        NotebookEbookTasks.run(() -> NotebookEbookFonts.choices(getApplicationContext()), (found, error) -> {
            choosingFont = false;
            if (isFinishing() || isDestroyed() || !hasWindowFocus()) return;
            boolean ebook = target == Target.EBOOK;
            NotebookSettings.EbookFont[] builtIns = ebook ? NotebookSettings.EbookFont.values()
                : new NotebookSettings.EbookFont[]{NotebookSettings.EbookFont.PUBLISHER};
            if (error != null) fontNotice(error.getMessage());
            java.util.List<NotebookEbookFonts.Family> choices = found == null ? java.util.Collections.emptyList() : found;
            String[] labels = new String[builtIns.length + choices.size() + 1];
            NotebookEbookFonts.Installed installed = NotebookEbookFonts.installed(this, target, chinese);
            int checked = installed != null ? -1 : ebook ? NotebookSettings.ebookFont(this, chinese).ordinal() : 0;
            for (int i = 0; i < builtIns.length; i++) labels[i] = ebook ? builtIns[i].label : "Default";
            labels[labels.length - 1] = "Choose Fonts folder…";
            for (int i = 0; i < choices.size(); i++) {
                NotebookEbookFonts.Family family = choices.get(i);
                labels[builtIns.length + i] = family.label();
                if (installed != null && family.selected(installed.name) >= 0) checked = builtIns.length + i;
            }
            AlertDialog fonts = new AlertDialog.Builder(this).setTitle((chinese ? "Chinese " : "English ") + target.label + " font")
                .setSingleChoiceItems(labels, checked, (dialog, index) -> {
                    dialog.dismiss();
                    if (index == labels.length - 1) { chooseFontsFolder(); return; }
                    if (index < builtIns.length) applyFont(target, chinese, button, builtIns[index], null);
                    else choices.get(index - builtIns.length).choose(this, installed == null ? "" : installed.name,
                        face -> applyFont(target, chinese, button, null, face));
                }).setNegativeButton("Cancel", null).create();
            NotebookUi.show(fonts);
        });
    }

    private void applyFont(Target target, boolean chinese, TextView button, NotebookSettings.EbookFont builtIn,
                           NotebookEbookFonts.Choice face) {
        choosingFont = true;
        NotebookEbookTasks.run(() -> {
            if (face == null) NotebookEbookFonts.useBuiltIn(getApplicationContext(), target, chinese, builtIn);
            else NotebookEbookFonts.use(getApplicationContext(), target, chinese, face);
            return null;
        }, (unused, failure) -> {
            choosingFont = false;
            if (isDestroyed() || isFinishing()) return;
            if (failure != null) fontNotice(failure.getMessage());
            updateFont(target, chinese, button);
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

    private NotebookSettings.LunarCalligraphy lunarStyle(boolean calendar) {
        return calendar ? NotebookSettings.calendarLunarCalligraphy(this) : NotebookSettings.lunarCalligraphy(this);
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
                    calendarLunarChoice.setText(lunarStyle(true).label);
                } else {
                    NotebookSettings.setLunarCalligraphy(this, styles[index]);
                    lunarCalligraphyChoice.setText(lunarStyle(false).label);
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

    @Override protected boolean allowScreenCast() { return false; }

    @Override protected void onResume() {
        super.onResume();
        resumed = true;
        if (about != null) about.resume();
    }

    @Override protected void onPause() {
        resumed = false;
        if (aiSettings != null) aiSettings.pause();
        if (about != null) about.pause();
        super.onPause();
    }

    @Override protected void onDestroy() {
        if (aiSettings != null) aiSettings.cancelModels();
        super.onDestroy();
    }

    @Override public void onBackPressed() {
        super.onBackPressed();
        overridePendingTransition(0, 0);
    }
}
