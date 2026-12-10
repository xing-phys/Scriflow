package org.eink.inkprobe.notebook;

import android.content.Context;
import android.graphics.Picture;
import android.graphics.drawable.PictureDrawable;
import android.util.Log;
import android.util.SparseArray;
import android.view.View;
import android.widget.ImageView;
import com.caverock.androidsvg.SVG;
import com.caverock.androidsvg.SVGParseException;
import org.eink.inkprobe.R;

/** Bundled chalk artwork for the desktop and About. */
final class NotebookDesktopArtwork {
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

    static View title(Context context) {
        Picture artwork = picture(context, R.raw.scriflow_wordmark);
        if (artwork == null) return NotebookDisplayActivity.desktopTitle(context, context.getText(R.string.app_name));
        return headingImage(context, artwork, R.string.app_name, ImageView.ScaleType.FIT_CENTER);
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
