package com.mt8163.launcher;

import android.app.Activity;
import android.app.PendingIntent;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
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

/** Visible-only controller for the system media session; no audio playback of our own. */
final class MediaWidget {
    private final Activity activity;
    private final MediaSessionManager manager;
    private final ComponentName listener;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final TextView title,artist,time,total;
    private final ImageView previous,play,next,shuffle,repeat;
    private final MediaSpectrumView spectrum;
    private final GradientDrawable coverRim;
    private String coverKey;
    private boolean hasCover;
    private boolean coverDirty=true;
    private final ImageView art;
    private final View placeholder;
    private final SeekBar seek;
    private MediaController controller;
    private boolean started,registered,dragging;
    private long duration;
    private final MediaSessionManager.OnActiveSessionsChangedListener sessions=this::select;
    private final MediaController.Callback callback=new MediaController.Callback() {
        @Override public void onMetadataChanged(MediaMetadata metadata) { coverDirty=true; refresh(); }
        @Override public void onPlaybackStateChanged(PlaybackState state) { refresh(); }
        @Override public void onSessionDestroyed() { discover(); }
    };
    private final Runnable tick=new Runnable() {
        @Override public void run() {
            if(!started) return;
            // A different player may begin playback without changing the session list.
            PlaybackState current=controller==null?null:controller.getPlaybackState();
            if(!playing(current)) {
                discover();
                current=controller==null?null:controller.getPlaybackState();
            }
            progress(current);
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
        shuffle=root.findViewById(R.id.media_shuffle); repeat=root.findViewById(R.id.media_repeat);
        total=root.findViewById(R.id.media_total);
        spectrum=root.findViewById(R.id.media_spectrum);
        View coverFrame=root.findViewById(R.id.media_cover_frame);
        coverRim=(GradientDrawable)coverFrame.getBackground().mutate();
        title.setSelected(true); artist.setSelected(true);
        coverFrame.setClipToOutline(true);
        art=root.findViewById(R.id.media_art);
        placeholder=root.findViewById(R.id.media_placeholder); seek=root.findViewById(R.id.media_seek);
        previous.setOnClickListener(v -> command(0));
        play.setOnClickListener(v -> command(1));
        next.setOnClickListener(v -> command(2));
        shuffle.setOnClickListener(v -> customCommand(true));
        repeat.setOnClickListener(v -> customCommand(false));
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
        spectrum.requestAudioPermission();
        if(manager!=null) {
            try { manager.addOnActiveSessionsChangedListener(sessions,listener,handler); registered=true; }
            catch(SecurityException unavailable) {
                registered=false;
                android.util.Log.d("MediaWidget","Media session access unavailable",unavailable);
            }
        }
        discover();
        handler.postDelayed(tick,1000);
    }

    void stop() {
        started=false; dragging=false;
        handler.removeCallbacks(tick);
        if(registered&&manager!=null) {
            try { manager.removeOnActiveSessionsChangedListener(sessions); }
            catch(RuntimeException e) { android.util.Log.w("MediaWidget","Cannot remove session listener",e); }
        }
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
        if(controller!=null) attach(null);
        else refresh();
    }

    private void select(List<MediaController> list) {
        if(!started) return;
        MediaController best=null;
        if(list!=null) for(MediaController item:list) {
            if(best==null) best=item;
            if(playing(item.getPlaybackState())) { best=item; break; }
            if(controller!=null&&item.getSessionToken().equals(controller.getSessionToken())) best=item;
        }
        boolean changed=controller==null?best!=null:
                best==null||!controller.getSessionToken().equals(best.getSessionToken());
        if(changed) attach(best);
        else if(!registered||controller==null) refresh();
    }

    private void attach(MediaController nextController) {
        if(controller!=null) {
            try { controller.unregisterCallback(callback); }
            catch(RuntimeException e) { android.util.Log.w("MediaWidget","Cannot remove controller callback",e); }
        }
        controller=nextController;
        coverKey=null;
        coverDirty=true;
        if(controller!=null) {
            try { controller.registerCallback(callback,handler); }
            catch(RuntimeException e) {
                android.util.Log.w("MediaWidget","Cannot attach media controller",e);
                controller=null;
            }
        }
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
        text(title,data==null?(controller==null?"Музика не відтворюється":"Медіаплеєр"):value(data,MediaMetadata.METADATA_KEY_TITLE,"Без назви"));
        text(artist,!access?"Дозвольте доступ до медіасесій":data==null?"Торкніться обкладинки":value(data,MediaMetadata.METADATA_KEY_ARTIST,"Невідомий виконавець"));
        updateCover(data);
        spectrum.setPlayback(state!=null&&state.getState()==PlaybackState.STATE_PLAYING);
        play.setImageResource(playing(state)?R.drawable.media_pause:R.drawable.media_play);
        play.setContentDescription(playing(state)?"Пауза":"Відтворити");
        enable(previous,supports(PlaybackState.ACTION_SKIP_TO_PREVIOUS));
        enable(next,supports(PlaybackState.ACTION_SKIP_TO_NEXT));
        enable(play,supports(PlaybackState.ACTION_PLAY_PAUSE|(playing(state)?PlaybackState.ACTION_PAUSE:PlaybackState.ACTION_PLAY)));
        enable(shuffle,customAction(state,true)!=null);
        enable(repeat,customAction(state,false)!=null);
        seek.setEnabled(duration>0&&supports(PlaybackState.ACTION_SEEK_TO));
        progress(state);
    }

    private void updateCover(MediaMetadata data) {
        String key=data==null?"":String.valueOf(data.getString(MediaMetadata.METADATA_KEY_MEDIA_ID))+"\n"+title.getText()+"\n"+artist.getText()+"\n"+data.getString(MediaMetadata.METADATA_KEY_ALBUM);
        if(key.equals(coverKey)&&hasCover&&!coverDirty) return;
        Bitmap cover=data==null?null:data.getBitmap(MediaMetadata.METADATA_KEY_ART);
        if(cover==null&&data!=null) cover=data.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
        if(cover==null&&data!=null) cover=data.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON);
        coverDirty=false;
        if(key.equals(coverKey)&&cover==null&&!hasCover) return;
        coverKey=key; hasCover=cover!=null;
        if(cover!=null) {
            int max=Math.max(cover.getWidth(),cover.getHeight());
            if(max>256) cover=Bitmap.createScaledBitmap(cover,Math.max(1,cover.getWidth()*256/max),
                    Math.max(1,cover.getHeight()*256/max),true);
        }
        int accent=cover==null?0xfff52c45:coverAccent(cover);
        int subtle=Color.rgb((Color.red(accent)+170)/2,(Color.green(accent)+110)/2,(Color.blue(accent)+120)/2);
        coverRim.setStroke(Math.max(1,Math.round(activity.getResources().getDisplayMetrics().density)),subtle);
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

    private static String value(MediaMetadata data,String key,String fallback) {
        String s=data.getString(key); return s==null||s.trim().isEmpty()?fallback:s;
    }
    private static void enable(View v,boolean enabled) { v.setEnabled(enabled);v.setAlpha(enabled?1f:.38f); }

    private void progress(PlaybackState s) {
        if(dragging) return;
        long position=s==null?0:Math.max(0,s.getPosition());
        if(s!=null&&s.getState()==PlaybackState.STATE_PLAYING&&s.getLastPositionUpdateTime()>0)
            position+=Math.max(0,(long)((SystemClock.elapsedRealtime()-s.getLastPositionUpdateTime())*s.getPlaybackSpeed()));
        if(duration>0) position=Math.min(position,duration);
        int progress=duration>0?(int)(1000.0*position/duration):0;
        if(seek.getProgress()!=progress) seek.setProgress(progress);
        text(time,format(position));
        text(total,duration>0?format(duration):"--:--");
    }
    private static String format(long ms) {
        long sec=ms/1000;
        long seconds=sec%60;
        return (sec/60)+":"+(seconds<10?"0":"")+seconds;
    }

    private static void text(TextView view,String value) {
        if(!value.contentEquals(view.getText())) view.setText(value);
    }

    // Android 9 MediaSession exposes optional shuffle/repeat as player-defined custom actions.
    // Do not invent playback state or dispatch unsupported commands.
    private static PlaybackState.CustomAction customAction(PlaybackState state,boolean shuffle) {
        if(state==null||state.getCustomActions()==null) return null;
        for(PlaybackState.CustomAction action:state.getCustomActions()) {
            String name=(action.getAction()+" "+action.getName()).toLowerCase(java.util.Locale.ROOT);
            if(shuffle?(name.contains("shuffle")||name.contains("випадков")):
                    (name.contains("repeat")||name.contains("повтор"))) return action;
        }
        return null;
    }

    private void customCommand(boolean shuffle) {
        if(controller==null) return;
        PlaybackState.CustomAction action=customAction(controller.getPlaybackState(),shuffle);
        if(action==null) return;
        try { controller.getTransportControls().sendCustomAction(action,null); }
        catch(RuntimeException unavailable) { discover(); }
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
