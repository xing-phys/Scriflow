package org.eink.inkprobe.notebook;

import android.graphics.Color;
import android.graphics.Rect;
import java.util.ArrayList;
import java.util.List;
import android.graphics.drawable.ColorDrawable;
import android.view.*;
import android.widget.*;
import org.eink.inkprobe.notebook.NotebookIconDrawable.Icon;

/** A single popup anchored to the window title or options button. Position changes its buttons without releasing the pen barrier. */
final class NotebookPaneBar extends PopupWindow {
    enum Kind {
        CHAT("chat"), NOTE("note"), BROWSER("browser"), EBOOK("ebook");
        final String noun;
        Kind(String noun){this.noun=noun;}
    }
    private final Kind kind;
    private final View anchor,root;
    private final Rect bounds=new Rect();
    private Runnable boundsChanged;
    private boolean positionOnly;
    private final GridLayout grid;
    private final float density;
    private final NotebookWorkspace.Position position;
    private final boolean main,usage;
    private final java.util.function.Consumer<Action> finish;
    private Action picked;
    private boolean finished;

    enum Action {
        POSITION(Icon.PANE_POSITION,"Position"), SMALLER(Icon.PANE_SMALLER,"Smaller pane"),
        RESET(Icon.PANE_EQUAL,"Equal split / Reset size"), LARGER(Icon.PANE_LARGER,"Larger pane"),
        USAGE(Icon.USAGE,"Manage usage"), BROWSER_TOOLS(Icon.BROWSER,"Browser controls"),
        MINIMIZE(Icon.MINIMIZE,"Minimize"), CLOSE(Icon.CLOSE,"Close"), BACK(Icon.PREVIOUS,"Back"),
        LEFT(Icon.DOCK_LEFT,"Dock left",NotebookWorkspace.Position.LEFT),
        RIGHT(Icon.DOCK_RIGHT,"Dock right",NotebookWorkspace.Position.RIGHT),
        TOP(Icon.DOCK_TOP,"Dock top",NotebookWorkspace.Position.TOP),
        BOTTOM(Icon.DOCK_BOTTOM,"Dock bottom",NotebookWorkspace.Position.BOTTOM),
        FLOAT(Icon.PANE_FLOAT,"Floating window",NotebookWorkspace.Position.FLOATING),
        MAIN(Icon.FULLSCREEN,"Main window");
        final Icon icon;
        final String label;
        final NotebookWorkspace.Position dock;
        String label(Kind kind){
            if(this==BACK)return "Back to "+kind.noun+" options";
            if(this==POSITION||this==MINIMIZE||this==CLOSE)return label+" "+kind.noun;
            return label;
        }
        boolean resize(NotebookWorkspace workspace,NotebookWorkspace.Pane pane){
            if(this!=SMALLER&&this!=RESET&&this!=LARGER)return false;
            workspace.resize(pane,this==SMALLER?-.1f:.1f,this==RESET);
            return true;
        }
        Action(Icon icon,String label){this(icon,label,null);}
        Action(Icon icon,String label,NotebookWorkspace.Position dock){this.icon=icon;this.label=label;this.dock=dock;}
    }

    NotebookPaneBar(View root,View anchor,Kind kind,NotebookWorkspace.Position position,boolean main,boolean usage,
                      java.util.function.Consumer<Action> finish){
        super(root.getContext());
        this.root=root;this.anchor=anchor;this.kind=kind;this.position=position;this.main=main;this.usage=usage;this.finish=finish;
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
    void showPositions(){positionOnly=true;buttons(true);}
    void onBoundsChanged(Runnable listener){boundsChanged=listener;}
    Rect bounds(){return new Rect(bounds);}

    static List<Action> actions(Kind kind,boolean usage,boolean placement,boolean positionOnly){
        List<Action> result=new ArrayList<>();
        if(placement){
            if(!positionOnly)result.add(Action.BACK);
            java.util.Collections.addAll(result,Action.LEFT,Action.RIGHT,Action.TOP,Action.BOTTOM,Action.FLOAT);
            if(kind==Kind.CHAT)result.add(Action.MAIN);
        }else{
            java.util.Collections.addAll(result,Action.POSITION,Action.SMALLER,Action.RESET,Action.LARGER);
            if(kind==Kind.CHAT&&usage)result.add(Action.USAGE);
            if(kind==Kind.BROWSER)result.add(Action.BROWSER_TOOLS);
            result.add(Action.MINIMIZE);result.add(Action.CLOSE);
        }
        return result;
    }

    private void buttons(boolean placement){
        if(!anchor.isAttachedToWindow()||!root.isAttachedToWindow()||root.getWidth()<1){
            if(isShowing())dismiss();else complete();
            return;
        }
        List<Action> actions=actions(kind,usage,placement,positionOnly);
        int cell=dp(36);
        int columns=Math.max(1,Math.min(actions.size(),(root.getWidth()-dp(16))/cell));
        int width=columns*cell+2*dp(4),height=((actions.size()+columns-1)/columns)*cell+2*dp(3);
        grid.removeAllViews();grid.setColumnCount(columns);
        for(Action action:actions){
            NotebookIconButton button=new NotebookIconButton(root.getContext(),action.icon,action.label(kind));
            button.setTooltipText(action.label(kind));button.setCircleVisible(false);
            if(placement&&!positionOnly){
                button.setSelectedStroke(1.5f);
                button.setToolSelected(main?action==Action.MAIN:action.dock!=null&&action.dock==position);
            }
            button.setOnClickListener(v->{
                if(action==Action.POSITION||action==Action.BACK)buttons(action==Action.POSITION);
                else {picked=action;dismiss();}
            });
            GridLayout.LayoutParams lp=new GridLayout.LayoutParams();lp.width=lp.height=cell;
            grid.addView(button,lp);
        }
        int[] origin=new int[2],point=new int[2];
        root.getLocationOnScreen(origin);anchor.getLocationOnScreen(point);
        int gap=dp(4),x=point[0]+(kind==Kind.CHAT?gap:-gap);
        int below=point[1]+anchor.getHeight()+gap,above=point[1]-height-gap;
        boolean preferBelow=kind==Kind.CHAT||above<origin[1]+gap;
        int y=preferBelow&&below+height+gap<=origin[1]+root.getHeight()?below:above;
        x=Math.max(origin[0]+gap,Math.min(x,origin[0]+root.getWidth()-width-gap));
        y=Math.max(origin[1]+gap,Math.min(y,origin[1]+root.getHeight()-height-gap));
        bounds.set(x,y,x+width,y+height);
        if(boundsChanged!=null)boundsChanged.run();
        if(isShowing())update(x,y,width,height);
        else{
            setWidth(width);setHeight(height);
            if(!NotebookPopupHost.show(this,anchor,Gravity.TOP|Gravity.LEFT,x,y))complete();
        }
    }
    private void complete(){
        if(finished)return;
        finished=true;bounds.setEmpty();
        if(boundsChanged!=null)boundsChanged.run();
        finish.accept(picked);
    }
    private int dp(int value){return Math.round(value*density);}
}
