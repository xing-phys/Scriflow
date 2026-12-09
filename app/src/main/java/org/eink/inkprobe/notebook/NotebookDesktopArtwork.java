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
        ImageView title = new ImageView(context);
        title.setImageDrawable(new PictureDrawable(artwork));
        title.setAdjustViewBounds(true);
        title.setScaleType(ImageView.ScaleType.FIT_CENTER);
        title.setContentDescription(context.getText(R.string.app_name));
        title.setAccessibilityHeading(true);
        return title;
    }

    private NotebookDesktopArtwork() { }
}
