package org.eink.inkprobe.notebook;

import android.content.Context;
import android.graphics.Matrix;
import android.graphics.Picture;
import android.graphics.drawable.PictureDrawable;
import android.util.Log;
import android.util.SparseArray;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import com.caverock.androidsvg.SVG;
import com.caverock.androidsvg.SVGParseException;
import org.eink.inkprobe.R;

/** Bundled chalk artwork for the desktop and About. */
final class NotebookDesktopArtwork {
    static final int HEADER_INSET = 16, HEADER_ART_HEIGHT = 36, HOME_WIDTH = 40;
    private static final int SYMBOL_VIEWBOX_HEIGHT = 124, WORDMARK_WIDTH = 326, WORDMARK_HEIGHT = 137;
    private static final SparseArray<Picture> pictures = new SparseArray<>();

    static Picture picture(Context context, int resource) {
        Picture picture = pictures.get(resource);
        if (picture != null) return picture;
        try {
            picture = SVG.getFromResource(context, resource).renderToPicture();
            pictures.put(resource, picture);
            return picture;
        } catch (SVGParseException error) {
            Log.e("NotebookDesktopArtwork", "Cannot load bundled vector artwork", error);
            return null;
        }
    }

    static View title(Context context, int referenceHeight) {
        // About previously used FIT_START in a wrap-content box rounded down to whole pixels.
        int referenceWidth = (int) (referenceHeight * (WORDMARK_WIDTH / (float) SYMBOL_VIEWBOX_HEIGHT));
        return wordmark(context, referenceWidth / (float) WORDMARK_WIDTH);
    }

    static View headerTitle(Context context) {
        return wordmark(context, headerArtHeight(context) / (float) SYMBOL_VIEWBOX_HEIGHT);
    }

    static int wordmarkHeight(int referenceHeight) {
        return (int) Math.ceil(referenceHeight * (WORDMARK_HEIGHT / (double) SYMBOL_VIEWBOX_HEIGHT));
    }

    private static View wordmark(Context context, float scale) {
        Picture artwork = picture(context, R.raw.scriflow_wordmark);
        if (artwork == null) return NotebookDisplayActivity.desktopTitle(context, context.getText(R.string.app_name));
        ImageView title = headingImage(context, artwork, R.string.app_name, ImageView.ScaleType.MATRIX);
        scaleArt(title, scale);
        return title;
    }

    static FrameLayout homeMark(Context context, Runnable openHome) {
        FrameLayout button = new FrameLayout(context);
        ImageView image = new ImageView(context);
        Picture symbol = picture(context, R.raw.scriflow_header_symbol);
        image.setAdjustViewBounds(true);
        if (symbol == null) {
            image.setImageResource(R.mipmap.ic_launcher);
            image.setScaleType(ImageView.ScaleType.FIT_START);
        } else {
            image.setImageDrawable(new PictureDrawable(symbol));
            scaleArt(image, headerArtHeight(context) / (float) SYMBOL_VIEWBOX_HEIGHT);
        }
        image.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        button.addView(image, new FrameLayout.LayoutParams(-2, headerArtHeight(context), Gravity.START | Gravity.TOP));
        button.setTooltipText(context.getText(R.string.desktop_return_home));
        button.setContentDescription(context.getText(R.string.desktop_return_home));
        button.setFocusable(true);
        button.setOnClickListener(view -> openHome.run());
        NotebookSystemShade.attach(button, NotebookSystemShade.Panel.NOTIFICATIONS);
        return button;
    }

    private static void scaleArt(ImageView image, float scale) {
        Matrix matrix = new Matrix();
        matrix.setScale(scale, scale);
        image.setScaleType(ImageView.ScaleType.MATRIX);
        image.setImageMatrix(matrix);
    }

    private static int headerArtHeight(Context context) {
        return Math.round(HEADER_ART_HEIGHT * context.getResources().getDisplayMetrics().density);
    }

    static View heading(NotebookDesktopUi ui, int label, int resource) {
        Picture artwork = picture(ui.context, resource);
        if (artwork == null) return ui.title(label);
        boolean rtl = ui.context.getResources().getConfiguration().getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
        return headingImage(ui.context, artwork, label, rtl ? ImageView.ScaleType.FIT_END : ImageView.ScaleType.FIT_START);
    }

    private static ImageView headingImage(Context context, Picture artwork, int label, ImageView.ScaleType scale) {
        ImageView title = new ImageView(context);
        title.setImageDrawable(new PictureDrawable(artwork));
        title.setAdjustViewBounds(true);
        title.setScaleType(scale);
        title.setContentDescription(context.getText(label));
        title.setAccessibilityHeading(true);
        return title;
    }

    private NotebookDesktopArtwork() { }
}
