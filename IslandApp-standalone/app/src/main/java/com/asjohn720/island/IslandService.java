package com.asjohn720.island;

import android.accessibilityservice.AccessibilityService;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.res.Configuration;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Bitmap;
import android.graphics.PixelFormat;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.BatteryManager;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.text.format.DateFormat;
import android.view.Gravity;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;

import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Keeps the Dynamic Island on screen: top centre, over every app.
 * It is an accessibility service so its window can sit on top of the S1 HMI screen,
 * where normal "display over other apps" windows are hidden.
 */
public class IslandService extends AccessibilityService implements IslandView.Host {

    static volatile IslandService instance;
    private boolean shown = false;

    private static final long AUTO_COLLAPSE_MS = 8000;

    private final Handler h = new Handler(Looper.getMainLooper());
    private WindowManager wm;
    private IslandView view;
    private WindowManager.LayoutParams lp;

    private MediaSessionManager msm;
    private ComponentName listenerCn;
    private MediaController ctl;
    private boolean noAccess = false;
    private boolean listening = false;

    private final MediaController.Callback ctlCb = new MediaController.Callback() {
        @Override public void onPlaybackStateChanged(PlaybackState s) { pushMedia(); }
        @Override public void onMetadataChanged(MediaMetadata m) { pushMedia(); }
        @Override public void onSessionDestroyed() { pickSession(); }
    };

    private final MediaSessionManager.OnActiveSessionsChangedListener sessionsCb =
            new MediaSessionManager.OnActiveSessionsChangedListener() {
                @Override public void onActiveSessionsChanged(List<MediaController> list) { pickSession(); }
            };

    private final BroadcastReceiver battRx = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { readBattery(i); }
    };

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            updateClock();
            if (noAccess || ctl == null) pickSession();
            h.postDelayed(this, 15000);
        }
    };

    private final Runnable progressTick = new Runnable() {
        @Override public void run() {
            if (view != null && view.isExpanded()) {
                pushMedia();
                h.postDelayed(this, 1000);
            }
        }
    };

    private final Runnable autoCollapse = new Runnable() {
        @Override public void run() { collapse(); }
    };

    @Override public void onAccessibilityEvent(AccessibilityEvent e) { }

    @Override public void onInterrupt() { }

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        instance = this;
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        msm = (MediaSessionManager) getSystemService(MEDIA_SESSION_SERVICE);
        listenerCn = new ComponentName(this, NotifListener.class);
        showIsland();
    }

    /** Adds the pill to the screen. */
    void showIsland() {
        if (shown || wm == null) return;
        view = new IslandView(this, this);
        lp = new WindowManager.LayoutParams(
                view.cw, view.ch,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        lp.y = Math.round(8 * getResources().getDisplayMetrics().density);
        try {
            wm.addView(view, lp);
        } catch (Exception e) {
            view = null;
            return;
        }
        shown = true;
        applyTheme();
        readBattery(registerReceiver(battRx, new IntentFilter(Intent.ACTION_BATTERY_CHANGED)));
        updateClock();
        pickSession();
        h.removeCallbacks(tick);
        h.postDelayed(tick, 15000);
    }

    /** Takes the pill off the screen (the service stays on). */
    void hideIsland() {
        if (!shown) return;
        shown = false;
        h.removeCallbacksAndMessages(null);
        try { unregisterReceiver(battRx); } catch (Exception ignored) { }
        try { if (listening) msm.removeOnActiveSessionsChangedListener(sessionsCb); } catch (Exception ignored) { }
        listening = false;
        try { if (ctl != null) ctl.unregisterCallback(ctlCb); } catch (Exception ignored) { }
        ctl = null;
        try { if (view != null) wm.removeView(view); } catch (Exception ignored) { }
        view = null;
    }

    boolean isShown() { return shown; }

    /** White pill in the dark theme, black pill in the light theme. */
    private void applyTheme() {
        if (view == null) return;
        int night = getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        view.setDark(night == Configuration.UI_MODE_NIGHT_YES);
    }

    @Override
    public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        applyTheme();
    }

    void toggleIsland() {
        if (shown) hideIsland(); else showIsland();
    }

    @Override
    public boolean onUnbind(Intent i) {
        hideIsland();
        instance = null;
        return super.onUnbind(i);
    }

    @Override
    public void onDestroy() {
        hideIsland();
        instance = null;
        super.onDestroy();
    }

    // ---------- clock and battery ----------
    private void updateClock() {
        if (view == null) return;
        String f = DateFormat.is24HourFormat(this) ? "HH:mm" : "h:mm";
        view.setClock(new java.text.SimpleDateFormat(f, Locale.getDefault()).format(new Date()));
    }

    private void readBattery(Intent i) {
        if (i == null || view == null) return;
        int level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
        int scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
        int st = i.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
        boolean chg = st == BatteryManager.BATTERY_STATUS_CHARGING || st == BatteryManager.BATTERY_STATUS_FULL;
        int pct = (level < 0 || scale <= 0) ? -1 : Math.round(level * 100f / scale);
        view.setBattery(pct, chg);
    }

    // ---------- music ----------
    private void pickSession() {
        if (msm == null) return;
        try {
            List<MediaController> list = msm.getActiveSessions(listenerCn);
            noAccess = false;
            if (!listening) {
                try {
                    msm.addOnActiveSessionsChangedListener(sessionsCb, listenerCn, h);
                    listening = true;
                } catch (Exception ignored) { }
            }
            MediaController pick = null;
            for (MediaController m : list) {
                PlaybackState s = m.getPlaybackState();
                if (s != null && s.getState() == PlaybackState.STATE_PLAYING) { pick = m; break; }
            }
            if (pick == null && !list.isEmpty()) pick = list.get(0);
            if (ctl == null || pick == null || !ctl.getSessionToken().equals(pick.getSessionToken())) {
                if (ctl != null) { try { ctl.unregisterCallback(ctlCb); } catch (Exception ignored) { } }
                ctl = pick;
                if (ctl != null) ctl.registerCallback(ctlCb, h);
            }
        } catch (SecurityException e) {
            noAccess = true;
            listening = false;
            ctl = null;
        } catch (Exception ignored) { }
        pushMedia();
    }

    private void pushMedia() {
        if (view == null) return;
        if (ctl == null) {
            view.setMedia(false, noAccess, "", "", false, 0f, null);
            return;
        }
        String t = "", a = "";
        Bitmap art = null;
        long dur = 0;
        try {
            MediaMetadata m = ctl.getMetadata();
            if (m != null) {
                CharSequence ct = m.getText(MediaMetadata.METADATA_KEY_TITLE);
                CharSequence ca = m.getText(MediaMetadata.METADATA_KEY_ARTIST);
                t = ct == null ? "" : ct.toString();
                a = ca == null ? "" : ca.toString();
                art = m.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
                dur = m.getLong(MediaMetadata.METADATA_KEY_DURATION);
            }
        } catch (Exception ignored) { }
        boolean playing = false;
        float prog = 0f;
        try {
            PlaybackState s = ctl.getPlaybackState();
            if (s != null) {
                playing = s.getState() == PlaybackState.STATE_PLAYING;
                long pos = s.getPosition();
                if (playing) pos += (long) ((SystemClock.elapsedRealtime() - s.getLastPositionUpdateTime()) * s.getPlaybackSpeed());
                if (dur > 0) prog = Math.max(0f, Math.min(1f, pos / (float) dur));
            }
        } catch (Exception ignored) { }
        view.setMedia(true, false, t, a, playing, prog, art);
    }

    // ---------- Host callbacks from the view ----------
    private void resizeWindow(int w, int hh) {
        lp.width = w;
        lp.height = hh;
        try { wm.updateViewLayout(view, lp); } catch (Exception ignored) { }
    }

    @Override public void onExpandRequested() {
        pickSession();
        resizeWindow(view.ew, view.eh);
        view.expand();
        h.removeCallbacks(autoCollapse);
        h.postDelayed(autoCollapse, AUTO_COLLAPSE_MS);
        h.removeCallbacks(progressTick);
        h.postDelayed(progressTick, 1000);
    }

    @Override public void onCollapseRequested() { collapse(); }

    private void collapse() {
        h.removeCallbacks(autoCollapse);
        if (view != null && view.isExpanded()) view.collapse();
    }

    @Override public void onCollapsed() { resizeWindow(view.cw, view.ch); }

    @Override public void onActivity() {
        h.removeCallbacks(autoCollapse);
        h.postDelayed(autoCollapse, AUTO_COLLAPSE_MS);
    }

    @Override public void onPrev() { if (ctl != null) ctl.getTransportControls().skipToPrevious(); }

    @Override public void onNext() { if (ctl != null) ctl.getTransportControls().skipToNext(); }

    @Override public void onPlayPause() {
        if (ctl == null) return;
        PlaybackState s = ctl.getPlaybackState();
        if (s != null && s.getState() == PlaybackState.STATE_PLAYING) ctl.getTransportControls().pause();
        else ctl.getTransportControls().play();
    }

    @Override public void onOpenAccess() {
        try {
            startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Exception ignored) { }
        collapse();
    }
}
