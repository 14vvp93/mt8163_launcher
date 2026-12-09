package com.mt8163.launcher;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Intent;
import android.content.ActivityNotFoundException;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.util.LruCache;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.TextView;
import android.util.TypedValue;
import android.widget.Toast;
import java.text.Collator;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;

public final class AppsActivity extends Activity {
    private final List<Entry> all=new ArrayList<>();
    private final LruCache<String,Drawable.ConstantState> icons=new LruCache<>(48);
    private GridView grid;
    private int tileHeight,iconSize;
    private AppAdapter adapter;

    private static final class Entry {
        final ResolveInfo info;
        final ComponentName component;
        final String label;
        Entry(ResolveInfo info,PackageManager pm) {
            this.info=info;
            component=new ComponentName(info.activityInfo.packageName,info.activityInfo.name);
            CharSequence text=info.loadLabel(pm);
            label=text==null?component.getPackageName():text.toString();
        }
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_apps);
        grid=findViewById(R.id.apps_grid);
        int width=getResources().getConfiguration().screenWidthDp;
        int columns=width>=960?6:width>=700?5:4;
        grid.setNumColumns(columns);
        float density=getResources().getDisplayMetrics().density;
        tileHeight=Math.round(112*density);
        iconSize=Math.round(tileHeight*.43f);
        grid.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob) -> {
            int usable=r-l-grid.getPaddingLeft()-grid.getPaddingRight()-(columns-1)*grid.getHorizontalSpacing();
            if(usable<=0) return;
            int next=Math.max(Math.round(64*density),Math.round(usable/(float)columns*.76f));
            if(next==tileHeight) return;
            tileHeight=next; iconSize=Math.round(next*.43f);
            adapter.notifyDataSetChanged();
        });
        adapter=new AppAdapter();
        grid.setAdapter(adapter);
        grid.setEmptyView(findViewById(R.id.apps_empty));
        grid.setOnItemClickListener((parent,v,position,id) -> launch(all.get(position)));
        grid.setOnItemLongClickListener((parent,v,position,id) -> {
            Entry app=all.get(position);
            open(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.fromParts("package",app.component.getPackageName(),null)));
            return true;
        });
        findViewById(R.id.apps_root).requestFocus();
        immersive();
    }

    private void reload() {
        PackageManager pm=getPackageManager();
        Intent query=new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        all.clear();
        HashSet<ComponentName> seen=new HashSet<>();
        for(ResolveInfo info:pm.queryIntentActivities(query,0)) {
            if(info.activityInfo==null || getPackageName().equals(info.activityInfo.packageName)) continue;
            Entry app=new Entry(info,pm);
            if(seen.add(app.component)) all.add(app);
        }
        Collator collator=Collator.getInstance(new Locale("uk","UA"));
        collator.setStrength(Collator.PRIMARY);
        all.sort((a,b) -> collator.compare(a.label,b.label));
        icons.evictAll();
        adapter.notifyDataSetChanged();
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
            reload();
        }
    }

    @Override protected void onResume() {
        super.onResume();
        reload();
        immersive();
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

    private final class AppAdapter extends BaseAdapter {
        @Override public int getCount() { return all.size(); }
        @Override public Entry getItem(int position) { return all.get(position); }
        @Override public long getItemId(int position) { return position; }
        @Override public View getView(int position,View convertView,ViewGroup parent) {
            View tile=convertView==null?LayoutInflater.from(AppsActivity.this).inflate(R.layout.item_app,parent,false):convertView;
            Entry app=getItem(position);
            if(convertView==null) tile.setBackground(TileArt.background(getResources()));
            ImageView icon=tile.findViewById(R.id.app_icon);
            TextView label=tile.findViewById(R.id.app_label);
            label.setText(app.label);
            float density=getResources().getDisplayMetrics().density;
            label.setTextSize(TypedValue.COMPLEX_UNIT_PX,Math.max(11*density,Math.min(22*density,tileHeight*.145f)));
            ViewGroup.LayoutParams cell=tile.getLayoutParams();
            cell.height=tileHeight;
            tile.setLayoutParams(cell);
            ViewGroup.LayoutParams image=icon.getLayoutParams();
            image.width=image.height=iconSize;
            icon.setLayoutParams(image);
            tile.setContentDescription(app.label);
            String key=app.component.flattenToString();
            Drawable.ConstantState cached=icons.get(key);
            Drawable drawable;
            if(cached!=null) drawable=cached.newDrawable(getResources());
            else {
                drawable=app.info.loadIcon(getPackageManager());
                if(drawable!=null && drawable.getConstantState()!=null) icons.put(key,drawable.getConstantState());
            }
            icon.setImageDrawable(drawable);
            return tile;
        }
    }
}
