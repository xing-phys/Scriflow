package org.eink.inkprobe.notebook;

/** Page swipes only at a whole-page view; zoomed drags always remain panning gestures. */
final class NotebookPageTurn {
    static final class ScrollMove {
        final NotebookViewport view;
        final float scroll;
        ScrollMove(NotebookViewport view,float scroll){this.view=view;this.scroll=scroll;}
    }
    static int target(NotebookViewport view,float dx,float dy,float threshold){
        if(view==null||view.singlePage==0||!Float.isFinite(dx)||!Float.isFinite(dy)||!Float.isFinite(threshold)||threshold<=0)return 0;
        if(view.zoom>view.fittedZoom(NotebookViewport.Fit.PAGE,view.singlePage)+.0001f||Math.abs(dx)<threshold||Math.abs(dx)<=Math.abs(dy)*1.25f)return 0;
        return view.adjacentPage(view.singlePage,dx<0?1:-1);
    }
    /** The left two fifths go back at every height and in either orientation. */
    static int tapTarget(NotebookViewport view,float scroll,float x,float y){
        int direction = tapDirection(view, x, y);
        return direction == 0 ? 0 : view.adjacentPage(view.navigationPage(scroll), direction);
    }
    /** Move the view by a screenful before a paged reader considers turning the whole page. */
    static ScrollMove scrollTap(NotebookViewport view,float scroll,float x,float y,int overlap){
        int direction = tapDirection(view, x, y);
        if (direction == 0 || !Float.isFinite(scroll)) return null;
        if(overlap<0||overlap>NotebookReadingSettings.MAX_TAP_OVERLAP)throw new IllegalArgumentException("Invalid tap overlap");
        float current=view.clampScroll(scroll),step=view.height*(100-overlap)/100f;
        float next=view.clampScroll(current+direction*step);
        if(Math.abs(next-current)>.001f)return new ScrollMove(view,next);
        if (!view.horizontal && view.singlePage == 0) return null;
        // Read the visible vertical slice first, then move along the horizontal
        // strip. The overlap also applies when the reader is zoomed in.
        float pan=view.clampPan(view.pan+direction*view.width*(100-overlap)/100f);
        if(Math.abs(pan-view.pan)<.001f)return null;
        NotebookViewport moved=view.withView(view.zoom,pan);
        return new ScrollMove(moved, direction > 0 ? moved.clampScroll(0) : moved.maxScroll());
    }

    private static int tapDirection(NotebookViewport view, float x, float y) {
        if (view == null || !Float.isFinite(x) || !Float.isFinite(y)
                || x < 0 || y < 0 || x > view.width || y > view.height) return 0;
        return x < view.width * 2 / 5f ? -1 : 1;
    }
    private NotebookPageTurn(){}
}
