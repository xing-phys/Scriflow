package org.eink.inkprobe.notebook;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import org.eink.inkprobe.R;

/** App-wide preferences; document geometry is independent of screen rotation. */
final class NotebookSettings {
    enum BookshelfView { LIST, THUMBNAILS }
    enum TodoRetention {
        KEEP(0, "Keep indefinitely"), WEEK(7, "1 week"), TWO_WEEKS(14, "2 weeks"), MONTH(30, "30 days");

        final int days;
        final String label;
        TodoRetention(int days, String label) { this.days = days; this.label = label; }
    }
    enum LunarCalligraphy {
        PLAIN(R.string.desktop_lunar_plain, 0),
        YAN_ZHENQING(R.string.desktop_lunar_yan, R.font.scriflow_lunar_yan),
        ZHAO_MENGFU(R.string.desktop_lunar_zhao, R.font.scriflow_lunar_zhao),
        MI_FU(R.string.desktop_lunar_mi, R.font.scriflow_lunar_calligraphy);

        final int label, font;
        LunarCalligraphy(int label, int font) { this.label = label; this.font = font; }
    }
    enum EbookFont {
        PUBLISHER("Book font", "publisher"), SERIF("Serif", "serif"), SANS("Sans serif", "sans"), MONO("Monospace", "mono");
        final String label, renderer;
        EbookFont(String label, String renderer) { this.label = label; this.renderer = renderer; }
    }
    enum Orientation {
        PORTRAIT("Portrait", ActivityInfo.SCREEN_ORIENTATION_PORTRAIT),
        LANDSCAPE("Landscape", ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE),
        // NotebookDisplayActivity drives concrete directions from sensor readings.
        SENSOR("Follow device sensor", ActivityInfo.SCREEN_ORIENTATION_LOCKED);

        final String label;
        final int requested;
        Orientation(String label, int requested) { this.label = label; this.requested = requested; }
    }

    private static final String PREFERENCES = "notebookSettings";
    private static final String ORIENTATION = "orientation";
    private static final String PEN_WIDTH_MODE = "penWidthMode";
    private static final String LUNAR_CALLIGRAPHY = "lunarCalligraphy";
    private static final String CALENDAR_LUNAR_CALLIGRAPHY = "calendarLunarCalligraphy";
    static final int MIN_TEXT_SIZE=10, MAX_TEXT_SIZE=28, DEFAULT_AI_TEXT_SIZE=14, DEFAULT_MARKDOWN_TEXT_SIZE=18;
    static final int MIN_ATTACHMENT_HEIGHT = 80, MAX_ATTACHMENT_HEIGHT = 600, DEFAULT_ATTACHMENT_HEIGHT = 240;
    static final int MIN_EBOOK_SIZE = 12, MAX_EBOOK_SIZE = 48;

    private NotebookSettings() { }

    private static SharedPreferences preferences(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE);
    }

    static TodoRetention todoRetention(Context context) {
        int days = preferences(context).getInt("todoRetentionDays", 0);
        for (TodoRetention value : TodoRetention.values()) if (value.days == days) return value;
        return TodoRetention.KEEP;
    }

    static void setTodoRetention(Context context, TodoRetention retention) {
        preferences(context).edit().putInt("todoRetentionDays", retention.days).apply();
    }

    static LunarCalligraphy lunarCalligraphy(Context context) {
        LunarCalligraphy style = readLunarCalligraphy(context, LUNAR_CALLIGRAPHY, LunarCalligraphy.MI_FU);
        return style == LunarCalligraphy.PLAIN ? LunarCalligraphy.MI_FU : style;
    }

    static void setLunarCalligraphy(Context context, LunarCalligraphy style) {
        preferences(context).edit().putString(LUNAR_CALLIGRAPHY, style.name()).apply();
    }

    static LunarCalligraphy calendarLunarCalligraphy(Context context) {
        return readLunarCalligraphy(context, CALENDAR_LUNAR_CALLIGRAPHY, LunarCalligraphy.PLAIN);
    }

    static void setCalendarLunarCalligraphy(Context context, LunarCalligraphy style) {
        preferences(context).edit().putString(CALENDAR_LUNAR_CALLIGRAPHY, style.name()).apply();
    }

    private static LunarCalligraphy readLunarCalligraphy(Context context, String key, LunarCalligraphy fallback) {
        String stored = preferences(context).getString(key, fallback.name());
        for (LunarCalligraphy style : LunarCalligraphy.values()) if (style.name().equals(stored)) return style;
        return fallback;
    }

    static Orientation orientation(Context context) {
        String stored = preferences(context).getString(ORIENTATION, Orientation.PORTRAIT.name());
        for (Orientation value : Orientation.values()) if (value.name().equals(stored)) return value;
        return Orientation.PORTRAIT;
    }

    static void setOrientation(Context context, Orientation orientation) {
        if (orientation == null) throw new IllegalArgumentException("Missing orientation");
        preferences(context).edit().putString(ORIENTATION, orientation.name()).apply();
    }

    static NotebookSensorRotation.Facing displayFacing(Context context, NotebookSensorRotation.Facing fallback) {
        String stored = preferences(context).getString("displayFacing", "");
        for (NotebookSensorRotation.Facing facing : NotebookSensorRotation.Facing.values())
            if (facing.name().equals(stored)) return facing;
        return fallback;
    }

    static void saveDisplayFacing(Context context, NotebookSensorRotation.Facing facing) {
        preferences(context).edit().putString("displayFacing", facing.name()).apply();
    }

    static boolean pinchZoomEnabled(Context context) {
        return preferences(context).getBoolean("pinchZoom", true);
    }

    static void setPinchZoomEnabled(Context context, boolean enabled) {
        preferences(context).edit().putBoolean("pinchZoom", enabled).apply();
    }

    static NotebookPenConfig.WidthMode penWidthMode(Context context) {
        String stored = preferences(context).getString(PEN_WIDTH_MODE, NotebookPenConfig.WidthMode.PAGE.name());
        for (NotebookPenConfig.WidthMode mode : NotebookPenConfig.WidthMode.values())
            if (mode.name().equals(stored)) return mode;
        return NotebookPenConfig.WidthMode.PAGE;
    }

    static void setPenWidthMode(Context context, NotebookPenConfig.WidthMode mode) {
        if (mode == null) throw new IllegalArgumentException("Missing pen width mode");
        preferences(context).edit().putString(PEN_WIDTH_MODE, mode.name()).apply();
    }

    static BookshelfView bookshelfView(Context context) {
        return "THUMBNAILS".equals(preferences(context).getString("bookshelfView", "LIST"))
            ? BookshelfView.THUMBNAILS : BookshelfView.LIST;
    }

    static void setBookshelfView(Context context, BookshelfView view) {
        preferences(context).edit().putString("bookshelfView", view.name()).apply();
    }

    static boolean landscape(Context context) {
        return context.getResources().getConfiguration().orientation
            == android.content.res.Configuration.ORIENTATION_LANDSCAPE;
    }

    static int bookshelfRows(Context context, boolean landscape) {
        return boundedPreference(context, "shelfRows" + landscape, landscape ? 3 : 4, 1, 12);
    }

    static int bookshelfColumns(Context context, boolean landscape) {
        return boundedPreference(context, "shelfColumns" + landscape, landscape ? 5 : 3, 1, 12);
    }

    static int pageColumns(Context context, boolean landscape) {
        return boundedPreference(context, "pageColumns" + landscape, landscape ? 8 : 5, 2, 12);
    }

    static void setGridPreference(Context context, String kind, boolean landscape, int value) {
        if (!kind.equals("shelfRows") && !kind.equals("shelfColumns") && !kind.equals("pageColumns"))
            throw new IllegalArgumentException("Unknown grid preference");
        if (value < (kind.equals("pageColumns") ? 2 : 1) || value > 12)
            throw new IllegalArgumentException("Grid size is out of range");
        preferences(context).edit().putInt(kind + landscape, value).apply();
    }

    static boolean keepDeskClockOnBattery(Context context) {
        return preferences(context).getBoolean("keepDeskClockOnBattery", false);
    }

    static void setKeepDeskClockOnBattery(Context context, boolean enabled) {
        preferences(context).edit().putBoolean("keepDeskClockOnBattery", enabled).apply();
    }

    static boolean keepScreenOn(Context context) {
        return preferences(context).getBoolean("keepScreenOn", false);
    }

    static void setKeepScreenOn(Context context, boolean enabled) {
        preferences(context).edit().putBoolean("keepScreenOn", enabled).apply();
    }

    static boolean hideFromRecents(Context context) {
        return preferences(context).getBoolean("hideFromRecents", false);
    }

    static void setHideFromRecents(Context context, boolean enabled) {
        preferences(context).edit().putBoolean("hideFromRecents", enabled).apply();
    }

    static int aiTextSize(Context context) {
        return boundedPreference(context,"aiTextSize",DEFAULT_AI_TEXT_SIZE,MIN_TEXT_SIZE,MAX_TEXT_SIZE);
    }

    static int markdownTextSize(Context context) {
        return boundedPreference(context,"markdownTextSize",DEFAULT_MARKDOWN_TEXT_SIZE,MIN_TEXT_SIZE,MAX_TEXT_SIZE);
    }

    static void setTextSize(Context context,boolean ai,int value) {
        if(value<MIN_TEXT_SIZE||value>MAX_TEXT_SIZE)throw new IllegalArgumentException("Text size is out of range");
        preferences(context).edit().putInt(ai?"aiTextSize":"markdownTextSize",value).apply();
    }

    static int aiAttachmentHeight(Context context) {
        return boundedPreference(context, "aiAttachmentHeight", DEFAULT_ATTACHMENT_HEIGHT, MIN_ATTACHMENT_HEIGHT, MAX_ATTACHMENT_HEIGHT);
    }

    static void setAiAttachmentHeight(Context context, int value) {
        preferences(context).edit().putInt("aiAttachmentHeight", value).apply();
    }

    static int scrollSpeed(Context context) {
        return boundedPreference(context, "notebookScrollSpeed", 100, 50, 300);
    }

    static void setScrollSpeed(Context context, int value) {
        preferences(context).edit().putInt("notebookScrollSpeed", value).apply();
    }

    static EbookFont ebookFont(Context context, boolean chinese) {
        String value = preferences(context).getString("ebookFont" + chinese, EbookFont.PUBLISHER.name());
        for (EbookFont font : EbookFont.values()) if (font.name().equals(value)) return font;
        return EbookFont.PUBLISHER;
    }

    static void setEbookFont(Context context, boolean chinese, EbookFont font) {
        preferences(context).edit().putString("ebookFont" + chinese, font.name()).apply();
    }

    static int ebookSize(Context context, boolean chinese) {
        return boundedPreference(context, "ebookSize" + chinese, 20, MIN_EBOOK_SIZE, MAX_EBOOK_SIZE);
    }

    static void setEbookSize(Context context, boolean chinese, int value) {
        preferences(context).edit().putInt("ebookSize" + chinese, value).apply();
    }

    private static int boundedPreference(Context context, String key, int fallback, int minimum, int maximum) {
        return Math.max(minimum, Math.min(maximum, preferences(context).getInt(key, fallback)));
    }
}
