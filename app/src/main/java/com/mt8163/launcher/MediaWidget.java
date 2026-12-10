package com.mt8163.launcher;

import android.app.Activity;
import android.app.PendingIntent;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.View;
import android.widget.ImageView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;
import java.util.List;
import java.util.Locale;

/** Visible-only controller for the system media session; no audio playback of our own. */
final class MediaWidget {
    private final Activity activity;
    private final MediaSessionManager manager;
    private final ComponentName listener;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final TextView title,artist,time,total,open;
    private final ImageView previous,play,next,shuffle,repeat;
    private final MediaSpectrumView spectrum;
    private final View coverFrame;
    private String coverKey;
    private boolean hasCover;
    private int accent=0xfff52c45;
    private PlaybackState.CustomAction shuffleAction,repeatAction;
    private final ImageView art;
    private final View placeholder;
    private final SeekBar seek;
    private MediaController controller;
    private boolean started,registered,dragging;
    private long duration;
    private final MediaSessionManager.OnActiveSessionsChangedListener sessions=this::select;
    private final MediaController.Callback callback=new MediaController.Callback() {
        @Override public void onMetadataChanged(MediaMetadata metadata) { refresh(); }
        @Override public void onPlaybackStateChanged(PlaybackState state) { refresh(); }
        @Override public void onSessionDestroyed() { discover(); }
    };
    private final Runnable tick=new Runnable() {
        @Override public void run() {
            if(!started) return;
            // A different player may begin playback without changing the session list.
            if(controller==null||!playing(controller.getPlaybackState())) discover();
            progress();
            PlaybackState current=controller==null?null:controller.getPlaybackState();
            spectrum.setPlayback(current!=null&&current.getState()==PlaybackState.STATE_PLAYING);
            handler.postDelayed(this,1000);
        }
    };

    MediaWidget(Activity activity,View root) {
        this.activity=activity;
        manager=(MediaSessionManager)activity.getSystemService(Context.MEDIA_SESSION_SERVICE);
        listener=new ComponentName(activity,MediaAccessService.class);
        title=root.findViewById(R.id.media_title); artist=root.findViewById(R.id.media_artist);
        previous=root.findViewById(R.id.media_previous); play=root.findViewById(R.id.media_play);
        next=root.findViewById(R.id.media_next); time=root.findViewById(R.id.media_time);
        total=root.findViewById(R.id.media_total);
        shuffle=root.findViewById(R.id.media_shuffle); repeat=root.findViewById(R.id.media_repeat);
        spectrum=root.findViewById(R.id.media_spectrum);
        coverFrame=root.findViewById(R.id.media_cover_frame);
        title.setSelected(true); artist.setSelected(true);
        coverFrame.setClipToOutline(true);
        shuffle.setOnClickListener(v -> custom(shuffleAction));
        repeat.setOnClickListener(v -> custom(repeatAction));
        open=root.findViewById(R.id.media_open); art=root.findViewById(R.id.media_art);
        placeholder=root.findViewById(R.id.media_placeholder); seek=root.findViewById(R.id.media_seek);
        previous.setOnClickListener(v -> command(0));
        play.setOnClickListener(v -> command(1));
        next.setOnClickListener(v -> command(2));
        open.setOnClickListener(v -> openPlayer());
        root.findViewById(R.id.media_cover_frame).setOnClickListener(v -> openPlayer());
        root.findViewById(R.id.media_cover_frame).setContentDescription("Відкрити музичний застосунок");
        seek.setMax(1000);
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar,int value,boolean fromUser) {
                if(fromUser&&duration>0) time.setText(format(duration*value/1000));
            }
            @Override public void onStartTrackingTouch(SeekBar bar) { dragging=true; }
            @Override public void onStopTrackingTouch(SeekBar bar) {
                dragging=false;
                if(controller!=null&&duration>0&&supports(PlaybackState.ACTION_SEEK_TO)) {
                    try { controller.getTransportControls().seekTo(duration*bar.getProgress()/1000); }
                    catch(RuntimeException ignored) { discover(); }
                }
            }
        });
    }

    void start() {
        if(started) return;
        started=true;
        if(manager!=null) {
            try { manager.addOnActiveSessionsChangedListener(sessions,listener,handler); registered=true; }
            catch(SecurityException ignored) { registered=false; }
        }
        discover();
        handler.postDelayed(tick,1000);
    }

    void stop() {
        started=false; dragging=false;
        handler.removeCallbacks(tick);
        if(registered&&manager!=null) manager.removeOnActiveSessionsChangedListener(sessions);
        registered=false;
        attach(null);
        spectrum.setPlayback(false);
        art.animate().cancel(); art.setAlpha(1f);
        art.setImageDrawable(null); coverKey=null; hasCover=false;
    }

    private void discover() {
        if(!started) return;
        if(manager!=null) {
            try { select(manager.getActiveSessions(listener)); return; }
            catch(SecurityException ignored) {}
        }
        attach(null);
        refresh();
    }

    private void select(List<MediaController> list) {
        if(!started) return;
        MediaController best=null;
        if(list!=null) for(MediaController item:list) {
            if(best==null) best=item;
            if(playing(item.getPlaybackState())) { best=item; break; }
            if(controller!=null&&item.getSessionToken().equals(controller.getSessionToken())) best=item;
        }
        if(controller==null||best==null||!controller.getSessionToken().equals(best.getSessionToken())) attach(best);
        else if(!registered) refresh();
    }

    private void attach(MediaController nextController) {
        if(controller!=null) controller.unregisterCallback(callback);
        controller=nextController;
        coverKey=null;
        if(controller!=null) controller.registerCallback(callback,handler);
        if(started) refresh();
    }

    private boolean allowed() {
        android.app.NotificationManager nm=(android.app.NotificationManager)activity.getSystemService(Context.NOTIFICATION_SERVICE);
        return nm!=null&&nm.isNotificationListenerAccessGranted(listener);
    }

    private static boolean playing(PlaybackState s) {
        return s!=null&&(s.getState()==PlaybackState.STATE_PLAYING||s.getState()==PlaybackState.STATE_BUFFERING);
    }

    private boolean supports(long actions) {
        PlaybackState s=controller==null?null:controller.getPlaybackState();
        return s!=null&&(s.getActions()&actions)!=0;
    }

    private void refresh() {
        if(!started) return;
        MediaMetadata data=controller==null?null:controller.getMetadata();
        PlaybackState state=controller==null?null:controller.getPlaybackState();
        boolean access=allowed();
        duration=data==null?0:Math.max(0,data.getLong(MediaMetadata.METADATA_KEY_DURATION));
        title.setText(data==null?(controller==null?"Музика не відтворюється":"Медіаплеєр"):value(data,MediaMetadata.METADATA_KEY_TITLE,"Без назви"));
        artist.setText(!access?"Дозвольте доступ до медіасесій":data==null?"Відкрийте музичний застосунок":value(data,MediaMetadata.METADATA_KEY_ARTIST,"Невідомий виконавець"));
        updateCover(data);
        shuffleAction=findAction(state,"shuffle"); repeatAction=findAction(state,"repeat");
        customButton(shuffle,shuffleAction,"Випадкове відтворення");
        customButton(repeat,repeatAction,"Повтор");
        spectrum.setPlayback(state!=null&&state.getState()==PlaybackState.STATE_PLAYING);
        play.setImageResource(playing(state)?R.drawable.media_pause:R.drawable.media_play);
        play.setContentDescription(playing(state)?"Пауза":"Відтворити");
        enable(previous,supports(PlaybackState.ACTION_SKIP_TO_PREVIOUS));
        enable(next,supports(PlaybackState.ACTION_SKIP_TO_NEXT));
        enable(play,supports(PlaybackState.ACTION_PLAY_PAUSE|(playing(state)?PlaybackState.ACTION_PAUSE:PlaybackState.ACTION_PLAY)));
        seek.setEnabled(duration>0&&supports(PlaybackState.ACTION_SEEK_TO));
        open.setText(access?"Відкрити плеєр":"Надати доступ");
        progress();
    }

    private void updateCover(MediaMetadata data) {
        String key=data==null?"":String.valueOf(data.getString(MediaMetadata.METADATA_KEY_MEDIA_ID))+"\n"+title.getText()+"\n"+artist.getText()+"\n"+data.getString(MediaMetadata.METADATA_KEY_ALBUM);
        if(key.equals(coverKey)&&hasCover) return;
        Bitmap cover=data==null?null:data.getBitmap(MediaMetadata.METADATA_KEY_ART);
        if(cover==null&&data!=null) cover=data.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
        if(cover==null&&data!=null) cover=data.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON);
        if(key.equals(coverKey)&&cover==null) return;
        coverKey=key; hasCover=cover!=null;
        if(cover!=null) {
            int max=Math.max(cover.getWidth(),cover.getHeight());
            if(max>256) cover=Bitmap.createScaledBitmap(cover,Math.max(1,cover.getWidth()*256/max),
                    Math.max(1,cover.getHeight()*256/max),true);
        }
        accent=cover==null?0xfff52c45:coverAccent(cover);
        GradientDrawable rim=new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{accent,0xff24252c,0xff101116});
        rim.setCornerRadius(10*activity.getResources().getDisplayMetrics().density);
        rim.setStroke(Math.max(1,Math.round(activity.getResources().getDisplayMetrics().density)),accent);
        coverFrame.setBackground(rim);
        spectrum.setAccent(accent);
        art.animate().cancel();
        art.setImageBitmap(cover);
        placeholder.setVisibility(cover==null?View.VISIBLE:View.GONE);
        art.setAlpha(cover==null?1f:.35f);
        if(cover!=null) art.animate().alpha(1f).setDuration(180).start();
    }

    // Sample 36 pixels once per new cover, no Palette library or large allocation.
    private static int coverAccent(Bitmap b) {
        if(b.isRecycled()) return 0xfff52c45;
        int best=0xfff52c45; float score=0;
        float[] hsv=new float[3];
        try {
            for(int y=0;y<6;y++) for(int x=0;x<6;x++) {
                int c=b.getPixel((2*x+1)*b.getWidth()/12,(2*y+1)*b.getHeight()/12);
                Color.colorToHSV(c,hsv);
                float s=hsv[1]*hsv[2];
                if(s>score&&hsv[1]>.24f&&hsv[2]>.20f) { score=s; best=c; }
            }
        } catch(RuntimeException ignored) { return 0xfff52c45; }
        Color.colorToHSV(best,hsv);
        hsv[1]=Math.max(.48f,hsv[1]); hsv[2]=.96f;
        return Color.HSVToColor(hsv);
    }

    // API 28 platform MediaController has no standard repeat/shuffle setters.
    // Only use an action explicitly advertised by the connected music player.
    private static PlaybackState.CustomAction findAction(PlaybackState state,String name) {
        if(state==null||state.getCustomActions()==null) return null;
        for(PlaybackState.CustomAction action:state.getCustomActions()) {
            String id=action.getAction().toLowerCase(Locale.ROOT);
            if(id.contains(name)&&!id.contains("set_")&&!id.contains("set"+name)) return action;
        }
        return null;
    }
    private void customButton(ImageView button,PlaybackState.CustomAction action,String label) {
        enable(button,action!=null);
        button.setContentDescription(action==null?label+" — не підтримується":action.getName());
    }
    private void custom(PlaybackState.CustomAction action) {
        if(controller==null||action==null) return;
        try { controller.getTransportControls().sendCustomAction(action,action.getExtras()); }
        catch(RuntimeException ignored) { discover(); }
    }

    private static String value(MediaMetadata data,String key,String fallback) {
        String s=data.getString(key); return s==null||s.trim().isEmpty()?fallback:s;
    }
    private static void enable(View v,boolean enabled) { v.setEnabled(enabled);v.setAlpha(enabled?1f:.38f); }

    private void progress() {
        if(dragging) return;
        PlaybackState s=controller==null?null:controller.getPlaybackState();
        long position=s==null?0:Math.max(0,s.getPosition());
        if(s!=null&&s.getState()==PlaybackState.STATE_PLAYING&&s.getLastPositionUpdateTime()>0)
            position+=Math.max(0,(long)((SystemClock.elapsedRealtime()-s.getLastPositionUpdateTime())*s.getPlaybackSpeed()));
        if(duration>0) position=Math.min(position,duration);
        seek.setProgress(duration>0?(int)(1000.0*position/duration):0);
        time.setText(format(position));
        total.setText(duration>0?format(duration):"--:--");
    }
    private static String format(long ms) {
        long sec=ms/1000;
        return String.format(Locale.ROOT,"%d:%02d",sec/60,sec%60);
    }

    private void command(int action) {
        if(controller==null) return;
        try {
            MediaController.TransportControls c=controller.getTransportControls();
            if(action==0) c.skipToPrevious();
            else if(action==2) c.skipToNext();
            else if(playing(controller.getPlaybackState())) c.pause();
            else c.play();
        } catch(RuntimeException ignored) { discover(); }
    }

    private void openPlayer() {
        try {
            if(!allowed()) {
                activity.startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));
                return;
            }
            PendingIntent session=controller==null?null:controller.getSessionActivity();
            if(session!=null) {
                try { session.send(); return; } catch(PendingIntent.CanceledException ignored) {}
            }
            Intent intent=controller==null?null:activity.getPackageManager().getLaunchIntentForPackage(controller.getPackageName());
            if(intent==null) intent=Intent.makeMainSelectorActivity(Intent.ACTION_MAIN,Intent.CATEGORY_APP_MUSIC);
            activity.startActivity(intent);
        } catch(RuntimeException e) {
            Toast.makeText(activity,R.string.app_unavailable,Toast.LENGTH_SHORT).show();
        }
    }
}
