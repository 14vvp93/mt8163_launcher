package com.mt8163.launcher;

import android.content.BroadcastReceiver;
import android.content.ComponentCallbacks2;
import android.content.res.Configuration;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.util.LruCache;
import android.widget.ImageView;
import java.lang.ref.WeakReference;
import java.text.Collator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;

/** Process-wide app drawer cache. All state and UI callbacks run on the main thread;
 * only package queries and bitmap rendering run on the single background worker. */
final class AppMenuCache {
    private static AppMenuCache instance;
    private static final int ICON_BYTES=4*1024*1024;
    private static final int PRELOAD=24;
    private final Context context;
    private final PackageManager pm;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final Executor worker=Executors.newSingleThreadExecutor(task -> new Thread(() -> {
        Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND);
        task.run();
    },"AppMenuCache"));
    private final LruCache<Entry,Bitmap> icons=new LruCache<Entry,Bitmap>(ICON_BYTES) {
        @Override protected int sizeOf(Entry key,Bitmap bitmap) { return bitmap.getAllocationByteCount(); }
    };
    private final HashMap<Entry,ArrayList<WeakReference<ImageView>>> pending=new HashMap<>();
    private final ArrayList<Runnable> listeners=new ArrayList<>();
    private List<Entry> entries=Collections.emptyList();
    private boolean ready,dirty=true,loading;
    private int generation;

    static final class Entry {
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

    static AppMenuCache get(Context context) {
        if(instance==null) instance=new AppMenuCache(context.getApplicationContext());
        return instance;
    }

    private AppMenuCache(Context context) {
        this.context=context;
        pm=context.getPackageManager();
        BroadcastReceiver receiver=new BroadcastReceiver() {
            @Override public void onReceive(Context c,Intent i) { invalidate(); }
        };
        IntentFilter packages=new IntentFilter();
        packages.addAction(Intent.ACTION_PACKAGE_ADDED);
        packages.addAction(Intent.ACTION_PACKAGE_REMOVED);
        packages.addAction(Intent.ACTION_PACKAGE_CHANGED);
        packages.addAction(Intent.ACTION_PACKAGE_REPLACED);
        packages.addDataScheme("package");
        context.registerReceiver(receiver,packages);
        IntentFilter other=new IntentFilter();
        other.addAction(Intent.ACTION_EXTERNAL_APPLICATIONS_AVAILABLE);
        other.addAction(Intent.ACTION_EXTERNAL_APPLICATIONS_UNAVAILABLE);
        other.addAction(Intent.ACTION_LOCALE_CHANGED);
        context.registerReceiver(receiver,other);
        context.registerComponentCallbacks(new ComponentCallbacks2() {
            @Override public void onConfigurationChanged(Configuration config) {}
            @Override public void onLowMemory() { icons.evictAll(); }
            @Override public void onTrimMemory(int level) {
                if(level==TRIM_MEMORY_RUNNING_LOW) icons.trimToSize(ICON_BYTES/2);
                else if(level==TRIM_MEMORY_RUNNING_CRITICAL||level>=TRIM_MEMORY_BACKGROUND)
                    icons.evictAll();
            }
        });
    }

    List<Entry> entries() { return entries; }
    boolean ready() { return ready; }
    void addListener(Runnable listener) { if(!listeners.contains(listener)) listeners.add(listener); }
    void removeListener(Runnable listener) { listeners.remove(listener); }

    void invalidate() {
        // Keep the current visible list until a fresh snapshot is ready.
        dirty=true;
        generation++;
        warm();
    }

    void warm() {
        if(!dirty||loading) return;
        loading=true;
        final int requested=generation;
        worker.execute(() -> {
            List<Entry> result=null;
            try {
                ArrayList<Entry> found=new ArrayList<>();
                HashSet<ComponentName> seen=new HashSet<>();
                Intent query=new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
                for(ResolveInfo info:pm.queryIntentActivities(query,0)) {
                    if(info.activityInfo==null||context.getPackageName().equals(info.activityInfo.packageName)) continue;
                    Entry entry=new Entry(info,pm);
                    if(seen.add(entry.component)) found.add(entry);
                }
                Collator collator=Collator.getInstance(new Locale("uk","UA"));
                collator.setStrength(Collator.PRIMARY);
                found.sort((a,b) -> collator.compare(a.label,b.label));
                result=Collections.unmodifiableList(found);
            } catch(RuntimeException e) {
                android.util.Log.w("AppMenuCache","Cannot query installed apps",e);
            }
            final List<Entry> snapshot=result;
            main.post(() -> publish(requested,snapshot));
        });
    }

    private void publish(int requested,List<Entry> snapshot) {
        loading=false;
        if(requested!=generation) { warm(); return; }
        if(snapshot==null) {
            // Retry on the next menu opening, not in a busy loop.
            ready=true;
            notifyListeners();
            return;
        }
        dirty=false; ready=true;
        pending.clear();
        icons.evictAll();
        entries=snapshot;
        // Queue the first screen before notifying the adapter. Visible cells
        // join these requests rather than rendering the same icon twice.
        for(int i=0;i<Math.min(PRELOAD,entries.size());i++) request(entries.get(i),null);
        notifyListeners();
    }

    private void notifyListeners() {
        for(Runnable listener:new ArrayList<>(listeners)) listener.run();
    }

    void bindIcon(Entry entry,ImageView view) {
        view.setTag(entry);
        Bitmap bitmap=icons.get(entry);
        view.setImageBitmap(bitmap);
        if(bitmap==null) request(entry,view);
    }

    private void request(Entry entry,ImageView view) {
        ArrayList<WeakReference<ImageView>> waiters=pending.get(entry);
        if(waiters!=null) {
            if(view!=null) waiters.add(new WeakReference<>(view));
            return;
        }
        final ArrayList<WeakReference<ImageView>> targets=new ArrayList<>();
        if(view!=null) targets.add(new WeakReference<>(view));
        pending.put(entry,targets);
        worker.execute(() -> {
            Bitmap rendered=null;
            try { rendered=AppIconArt.render(entry.info.loadIcon(pm)); }
            catch(RuntimeException ignored) {}
            final Bitmap bitmap=rendered;
            main.post(() -> {
                if(pending.get(entry)!=targets) return;
                pending.remove(entry);
                if(bitmap!=null) icons.put(entry,bitmap);
                for(WeakReference<ImageView> ref:targets) {
                    ImageView image=ref.get();
                    // A recycled grid cell may now represent another app.
                    if(image!=null&&image.getTag()==entry) image.setImageBitmap(bitmap);
                }
            });
        });
    }
}
