package com.mt8163.launcher;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Intent;
import android.content.ActivityNotFoundException;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.TextView;
import android.util.TypedValue;
import android.widget.Toast;
import java.util.List;
import java.util.Collections;
import com.mt8163.launcher.AppMenuCache.Entry;

public final class AppsActivity extends ThemeActivity {
    private List<Entry> all=Collections.emptyList();
    private AppMenuCache cache;
    private TextView empty,indicator;
    private final Runnable cacheChanged=this::showCached;
    private Pager pager;
    private static final int ROWS=4;
    private int columns, tileHeight,iconSize,perPage,page;
    private float density;
    private final GridView[] grids=new GridView[3];
    private final AppAdapter[] adapters=new AppAdapter[3];

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_apps);
        cache=AppMenuCache.get(this);
        all=cache.entries();
        empty=findViewById(R.id.apps_empty);
        indicator=findViewById(R.id.apps_pages_indicator);
        density=getResources().getDisplayMetrics().density;
        int width=dp(getResources().getConfiguration().screenWidthDp)
                -getResources().getDimensionPixelSize(R.dimen.apps_sidebar_width)-dp(1);
        columns=columnsForWidth(width);
        findViewById(R.id.apps_home).setOnClickListener(v -> finish());
        findViewById(R.id.apps_settings).setOnClickListener(v -> open(new Intent(this, LauncherSettingsActivity.class)));
        tileHeight=dp(112);
        iconSize=Math.round(tileHeight*.43f);
        perPage=columns*ROWS;
        if(state!=null) page=Math.max(0,state.getInt("page"));
        pager=new Pager();
        FrameLayout host=findViewById(R.id.apps_pages);
        host.addView(pager,new FrameLayout.LayoutParams(-1,-1));
        for(int i=0;i<3;i++) {
            GridView grid=new GridView(this);
            grid.setNumColumns(columns);
            grid.setPadding(dp(18),dp(18),dp(18),dp(8));
            grid.setHorizontalSpacing(dp(10));
            grid.setVerticalSpacing(dp(10));
            grid.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
            grid.setGravity(android.view.Gravity.CENTER);
            grid.setDrawSelectorOnTop(false);
            grid.setSelector(android.R.color.transparent);
            grid.setVerticalScrollBarEnabled(false);
            grid.setOverScrollMode(View.OVER_SCROLL_NEVER);
            grid.setClipToPadding(false);
            AppAdapter adapter=new AppAdapter();
            grids[i]=grid; adapters[i]=adapter;
            grid.setAdapter(adapter);
            grid.setOnItemClickListener((parent,v,position,id) -> {
                Entry app=adapter.getItem(position);
                if(app!=null) launch(app);
            });
            grid.setOnItemLongClickListener((parent,v,position,id) -> {
                Entry app=adapter.getItem(position);
                if(app==null) return false;
                open(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.fromParts("package",app.component.getPackageName(),null)));
                return true;
            });
            pager.addView(grid,new FrameLayout.LayoutParams(-1,-1));
        }
        pager.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob) -> {
            if(r-l==or-ol&&b-t==ob-ot) return;
            resizePages(r-l,b-t);
        });
        updateEmpty();
        findViewById(R.id.apps_root).requestFocus();
        immersive();
    }

    private int dp(float value) { return Math.round(value*density); }
    private int columnsForWidth(int width) {
        return width>=dp(520)?4:3;
    }
    private int pageCount() { return Math.max(1,(all.size()+perPage-1)/perPage); }

    private void resizePages(int width,int height) {
        if(width<=0||height<=0) return;
        pager.reset();
        int anchor=page*perPage;
        int newColumns=columnsForWidth(width);
        if(columns!=newColumns) {
            columns=newColumns;
            for(GridView grid:grids) grid.setNumColumns(columns);
        }
        int usableHeight=Math.max(1,height-dp(18)-dp(8));
        // Fit exactly four rows into the viewport, including both row gaps.
        tileHeight=Math.max(1,(usableHeight-(ROWS-1)*dp(10))/ROWS);
        iconSize=Math.round(tileHeight*.43f);
        perPage=columns*ROWS;
        page=Math.min(pageCount()-1,anchor/perPage);
        bindPages(true);
    }

    private void showCached() {
        List<Entry> next=cache.entries();
        if(all!=next) {
            pager.reset();
            all=next;
            page=Math.min(page,pageCount()-1);
            bindPages(true);
        }
        updateEmpty();
    }

    private void updateEmpty() {
        empty.setText(cache.ready()?getString(R.string.apps_empty):"Завантаження…");
        empty.setVisibility(all.isEmpty()?View.VISIBLE:View.GONE);
        updateIndicator();
    }

    private void updateIndicator() {
        int count=pageCount();
        indicator.setVisibility(count>1?View.VISIBLE:View.INVISIBLE);
        StringBuilder text=new StringBuilder();
        if(count<=9) {
            for(int i=0;i<count;i++) {
                if(i>0) text.append("  ");
                text.append(i==page?'●':'○');
            }
        } else text.append(page+1).append(" / ").append(count);
        indicator.setText(text);
        indicator.setContentDescription("Сторінка "+(page+1)+" з "+count);
    }

    private void bindPages(boolean force) {
        for(int i=0;i<3;i++) {
            int index=page+i-1;
            boolean valid=index>=0&&index<pageCount()&&!all.isEmpty();
            AppAdapter adapter=adapters[i];
            int start=valid?index*perPage:-1;
            int end=valid?Math.min(all.size(),start+perPage):-1;
            if(force||adapter.start!=start||adapter.end!=end) {
                adapter.start=start; adapter.end=end;
                adapter.notifyDataSetChanged();
                grids[i].setSelection(0);
            }
            grids[i].setVisibility(valid?View.VISIBLE:View.INVISIBLE);
            grids[i].setImportantForAccessibility(i==1?View.IMPORTANT_FOR_ACCESSIBILITY_AUTO:
                    View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        }
        pager.position(0f);
        updateIndicator();
    }

    private void movePage(int direction) {
        int target=page+direction;
        if(target<0||target>=pageCount()) { pager.position(0f); return; }
        page=target;
        // Reuse the already rendered neighbour as the new current page.
        if(direction>0) {
            GridView first=grids[0]; AppAdapter firstAdapter=adapters[0];
            grids[0]=grids[1]; adapters[0]=adapters[1];
            grids[1]=grids[2]; adapters[1]=adapters[2];
            grids[2]=first; adapters[2]=firstAdapter;
        } else {
            GridView last=grids[2]; AppAdapter lastAdapter=adapters[2];
            grids[2]=grids[1]; adapters[2]=adapters[1];
            grids[1]=grids[0]; adapters[1]=adapters[0];
            grids[0]=last; adapters[0]=lastAdapter;
        }
        bindPages(false);
    }

    private void launch(Entry app) {
        Intent intent=new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            .setComponent(app.component).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        open(intent);
    }
    private void open(Intent intent) {
        try { startActivity(intent); }
        catch(ActivityNotFoundException | SecurityException e) {
            Toast.makeText(this,R.string.app_unavailable,Toast.LENGTH_SHORT).show();
            cache.invalidate();
        }
    }

    @Override protected void onStart() {
        super.onStart();
        cache.addListener(cacheChanged);
        showCached();
        cache.warm();
    }
    @Override protected void onResume() {
        super.onResume();
        immersive();
    }
    @Override protected void onStop() {
        pager.reset();
        cache.removeListener(cacheChanged);
        super.onStop();
    }
    @Override protected void onSaveInstanceState(Bundle state) {
        state.putInt("page",page);
        super.onSaveInstanceState(state);
    }
    @Override public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if(focused) immersive();
    }
    private void immersive() {
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN
            |View.SYSTEM_UI_FLAG_HIDE_NAVIGATION|View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
            |View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN|View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION|View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
    }

    /** Three recycled pages. Intercept only horizontal drags, preserving taps and long presses. */
    private final class Pager extends FrameLayout {
        private final int slop=ViewConfiguration.get(AppsActivity.this).getScaledTouchSlop();
        private float downX,downY,offset;
        private long downTime;
        private boolean dragging,blocked,vertical;
        private ValueAnimator animation;

        Pager() { super(AppsActivity.this); setClipChildren(true); }

        void position(float value) {
            offset=value;
            for(int i=0;i<3;i++) if(grids[i]!=null)
                grids[i].setTranslationX((i-1)*getWidth()+offset);
        }

        void reset() {
            if(animation!=null) {
                animation.removeAllListeners();
                animation.cancel();
                animation=null;
            }
            dragging=false; blocked=false; vertical=false;
            position(0f);
        }

        private void startTouch(MotionEvent event) {
            downX=event.getX(); downY=event.getY();
            downTime=event.getEventTime();
            dragging=false; vertical=false;
            blocked=animation!=null;
        }

        @Override public boolean onInterceptTouchEvent(MotionEvent event) {
            switch(event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    startTouch(event);
                    return blocked;
                case MotionEvent.ACTION_MOVE:
                    if(blocked) return true;
                    if(vertical||pageCount()<2) return false;
                    float dx=Math.abs(event.getX()-downX),dy=Math.abs(event.getY()-downY);
                    if(dy>slop&&dy>=dx) { vertical=true; return false; }
                    if(dx>slop&&dx>dy*1.2f) {
                        dragging=true;
                        return true;
                    }
                    break;
                case MotionEvent.ACTION_CANCEL:
                case MotionEvent.ACTION_UP:
                    dragging=false;
                    break;
            }
            return false;
        }

        @Override public boolean onTouchEvent(MotionEvent event) {
            switch(event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    startTouch(event);
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if(blocked||vertical||pageCount()<2) return true;
                    float dx=event.getX()-downX,dy=event.getY()-downY;
                    if(!dragging) {
                        if(Math.abs(dy)>slop&&Math.abs(dy)>=Math.abs(dx)) { vertical=true; return true; }
                        dragging=Math.abs(dx)>slop&&Math.abs(dx)>Math.abs(dy)*1.2f;
                    }
                    if(dragging) {
                        if((page==0&&dx>0)||(page==pageCount()-1&&dx<0)) dx*=.18f;
                        position(Math.max(-getWidth(),Math.min(getWidth(),dx)));
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                    if(!blocked&&dragging) {
                        float distance=event.getX()-downX;
                        long elapsed=Math.max(1,event.getEventTime()-downTime);
                        boolean enough=Math.abs(distance)>getWidth()*.19f||
                                (Math.abs(distance)>dp(42)&&Math.abs(distance)/elapsed>.45f*density);
                        int direction=enough?(distance<0?1:-1):0;
                        if(page+direction<0||page+direction>=pageCount()) direction=0;
                        settle(direction);
                    }
                    dragging=false; blocked=false;
                    return true;
                case MotionEvent.ACTION_CANCEL:
                case MotionEvent.ACTION_POINTER_DOWN:
                    if(dragging) settle(0);
                    dragging=false; blocked=true;
                    return true;
            }
            return true;
        }

        private void settle(final int direction) {
            if(animation!=null) return;
            animation=ValueAnimator.ofFloat(offset,-direction*getWidth());
            animation.setDuration(180);
            animation.setInterpolator(new DecelerateInterpolator());
            animation.addUpdateListener(a -> position((float)a.getAnimatedValue()));
            animation.addListener(new AnimatorListenerAdapter() {
                @Override public void onAnimationEnd(Animator a) {
                    animation=null;
                    if(direction!=0) movePage(direction); else position(0f);
                }
            });
            animation.start();
        }
    }

    private final class AppAdapter extends BaseAdapter {
        int start=-1,end=-1;
        @Override public int getCount() { return Math.max(0,end-start); }
        @Override public Entry getItem(int position) {
            int index=start+position;
            return start>=0&&position>=0&&index<end&&index<all.size()?all.get(index):null;
        }
        @Override public long getItemId(int position) { return start+position; }
        @Override public View getView(int position,View convertView,ViewGroup parent) {
            View tile=convertView==null?LayoutInflater.from(AppsActivity.this).inflate(R.layout.item_app,parent,false):convertView;
            Entry app=getItem(position);
            if(app==null) return tile;
            ImageView icon=tile.findViewById(R.id.app_icon);
            TextView label=tile.findViewById(R.id.app_label);
            label.setText(app.label);
            label.setTextSize(TypedValue.COMPLEX_UNIT_PX,Math.max(11*density,Math.min(22*density,tileHeight*.145f)));
            ViewGroup.LayoutParams cell=tile.getLayoutParams();
            if(cell.height!=tileHeight) {
                cell.height=tileHeight;
                tile.setLayoutParams(cell);
            }
            ViewGroup.LayoutParams image=icon.getLayoutParams();
            if(image.width!=iconSize||image.height!=iconSize) {
                image.width=image.height=iconSize;
                icon.setLayoutParams(image);
            }
            tile.setContentDescription(app.label);
            cache.bindIcon(app,icon);
            return tile;
        }
    }
}
