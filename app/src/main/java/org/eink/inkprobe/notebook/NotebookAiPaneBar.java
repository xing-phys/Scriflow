package org.eink.inkprobe.notebook;

import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.view.*;
import android.widget.*;
import org.eink.inkprobe.notebook.NotebookIconDrawable.Icon;

/** A single title-anchored popup. Position changes its buttons without releasing the pen barrier. */
final class NotebookAiPaneBar extends PopupWindow {
    private final View title,root;
    private final GridLayout grid;
    private final float density;
    private final NotebookWorkspace.Position position;
    private final boolean main,usage;
    private final java.util.function.Consumer<Action> finish;
    private Action picked;
    private boolean finished;

    enum Action {
        POSITION(Icon.PANE_POSITION,"Position chat"), SMALLER(Icon.PANE_SMALLER,"Smaller pane"),
        RESET(Icon.PANE_EQUAL,"Equal split / Reset size"), LARGER(Icon.PANE_LARGER,"Larger pane"),
        USAGE(Icon.USAGE,"Manage usage"), MINIMIZE(Icon.MINIMIZE,"Minimize chat"), CLOSE(Icon.CLOSE,"Close chat"),
        BACK(Icon.PREVIOUS,"Back to chat options"),
        LEFT(Icon.DOCK_LEFT,"Dock left",NotebookWorkspace.Position.LEFT),
        RIGHT(Icon.DOCK_RIGHT,"Dock right",NotebookWorkspace.Position.RIGHT),
        TOP(Icon.DOCK_TOP,"Dock top",NotebookWorkspace.Position.TOP),
        BOTTOM(Icon.DOCK_BOTTOM,"Dock bottom",NotebookWorkspace.Position.BOTTOM),
        FLOAT(Icon.PANE_FLOAT,"Floating window",NotebookWorkspace.Position.FLOATING),
        MAIN(Icon.FULLSCREEN,"Main window");
        final Icon icon;
        final String label;
        final NotebookWorkspace.Position dock;
        Action(Icon icon,String label){this(icon,label,null);}
        Action(Icon icon,String label,NotebookWorkspace.Position dock){this.icon=icon;this.label=label;this.dock=dock;}
    }

    NotebookAiPaneBar(View root,View title,NotebookWorkspace.Position position,boolean main,boolean usage,
                      java.util.function.Consumer<Action> finish){
        super(root.getContext());
        this.root=root;this.title=title;this.position=position;this.main=main;this.usage=usage;this.finish=finish;
        density=root.getResources().getDisplayMetrics().density;
        grid=new GridLayout(root.getContext());
        grid.setPadding(dp(4),dp(3),dp(4),dp(3));
        grid.setBackground(NotebookUi.rounded(density,12));
        setContentView(grid);
        setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        setWindowLayoutType(WindowManager.LayoutParams.TYPE_APPLICATION_SUB_PANEL);
        setFocusable(true);setOutsideTouchable(true);setIsLaidOutInScreen(true);
        setInputMethodMode(INPUT_METHOD_NOT_NEEDED);
        setAnimationStyle(0);setElevation(0);setEnterTransition(null);setExitTransition(null);
        setOnDismissListener(this::complete);
    }

    void show(){buttons(false);}

    private void buttons(boolean placement){
        if(!title.isAttachedToWindow()||!root.isAttachedToWindow()||root.getWidth()<1){
            if(isShowing())dismiss();else complete();
            return;
        }
        Action[] actions=placement
            ? new Action[]{Action.BACK,Action.LEFT,Action.RIGHT,Action.TOP,Action.BOTTOM,Action.FLOAT,Action.MAIN}
            : usage?new Action[]{Action.POSITION,Action.SMALLER,Action.RESET,Action.LARGER,Action.USAGE,Action.MINIMIZE,Action.CLOSE}
            : new Action[]{Action.POSITION,Action.SMALLER,Action.RESET,Action.LARGER,Action.MINIMIZE,Action.CLOSE};
        int cell=dp(36);
        int columns=Math.max(1,Math.min(actions.length,(root.getWidth()-dp(16))/cell));
        int width=columns*cell+2*dp(4),height=((actions.length+columns-1)/columns)*cell+2*dp(3);
        grid.removeAllViews();grid.setColumnCount(columns);
        for(Action action:actions){
            NotebookIconButton button=new NotebookIconButton(root.getContext(),action.icon,action.label);
            button.setTooltipText(action.label);button.setCircleVisible(false);
            if(placement){
                button.setSelectedStroke(1.5f);
                button.setToolSelected(main?action==Action.MAIN:action.dock==position);
            }
            button.setOnClickListener(v->{
                if(action==Action.POSITION||action==Action.BACK)buttons(action==Action.POSITION);
                else {picked=action;dismiss();}
            });
            GridLayout.LayoutParams lp=new GridLayout.LayoutParams();lp.width=lp.height=cell;
            grid.addView(button,lp);
        }
        int[] origin=new int[2],anchor=new int[2];
        root.getLocationOnScreen(origin);title.getLocationOnScreen(anchor);
        int gap=dp(4),x=anchor[0]+gap,y=anchor[1]+title.getHeight()+gap;
        if(y+height+gap>origin[1]+root.getHeight())y=anchor[1]-height-gap;
        x=Math.max(origin[0]+gap,Math.min(x,origin[0]+root.getWidth()-width-gap));
        y=Math.max(origin[1]+gap,Math.min(y,origin[1]+root.getHeight()-height-gap));
        if(isShowing())update(x,y,width,height);
        else{
            setWidth(width);setHeight(height);
            if(!NotebookPopupHost.show(this,title,Gravity.TOP|Gravity.LEFT,x,y))complete();
        }
    }
    private void complete(){if(!finished){finished=true;finish.accept(picked);}}
    private int dp(int value){return Math.round(value*density);}
}
