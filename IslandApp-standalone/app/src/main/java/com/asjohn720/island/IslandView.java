package com.asjohn720.island;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.text.TextUtils;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.view.animation.OvershootInterpolator;

/**
 * The pill. Small black capsule with the clock and battery; tap and it stretches
 * into a music card. Drawn by hand. The only animation is the short stretch.
 */
final class IslandView extends View {

    interface Host {
        void onExpandRequested();
        void onCollapseRequested();
        void onCollapsed();
        void onPrev();
        void onPlayPause();
        void onNext();
        void onOpenAccess();
        void onActivity();
    }

    private final Host host;
    private final float d;
    final int cw, ch, ew, eh; // compact and expanded size in px

    private float e = 0f;
    private boolean expanded = false;
    private ValueAnimator anim;

    private String clock = "";
    private int battPct = -1;
    private boolean charging = false;
    private boolean hasSession = false, playing = false, noAccess = false;
    private String title = "", artist = "";
    private float prog = 0f;
    private Bitmap art;
    // pill is white in the dark theme and black in the light theme
    private boolean darkTheme = true;
    private int fg = 0x000000; // text and icons on the pill (RGB)
    private int sub = 0x6C6C70; // secondary text (RGB)

    private final Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tp = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rf = new RectF();
    private final Path path = new Path();
    private final Path clip = new Path();

    private float downX, downY;

    IslandView(Context c, Host host) {
        super(c);
        this.host = host;
        d = c.getResources().getDisplayMetrics().density;
        cw = Math.round(176 * d);
        ch = Math.round(34 * d);
        ew = Math.round(400 * d);
        eh = Math.round(136 * d);
        rim.setStyle(Paint.Style.STROKE);
        rim.setStrokeWidth(Math.max(1f, d));
        setDark(true);
        tp.setFontFeatureSettings("tnum");
    }

    // ---------- data from the service ----------
    void setClock(String s) { if (!s.equals(clock)) { clock = s; invalidate(); } }

    void setBattery(int pct, boolean chg) {
        if (pct != battPct || chg != charging) { battPct = pct; charging = chg; invalidate(); }
    }

    void setMedia(boolean session, boolean noAccess, String t, String a, boolean playing, float prog, Bitmap art) {
        this.hasSession = session;
        this.noAccess = noAccess;
        this.title = t == null ? "" : t;
        this.artist = a == null ? "" : a;
        this.playing = playing;
        this.prog = prog;
        this.art = art;
        invalidate();
    }

    /** Dark app theme gives a white pill, light app theme gives a black pill. */
    void setDark(boolean dark) {
        darkTheme = dark;
        bg.setColor(dark ? 0xFFFFFFFF : 0xFF000000);
        rim.setColor(dark ? 0x33000000 : 0x26FFFFFF);
        fg = dark ? 0x000000 : 0xFFFFFF;
        sub = dark ? 0x6C6C70 : 0x8E8E93;
        invalidate();
    }

    boolean isExpanded() { return expanded; }

    // ---------- expand / collapse ----------
    void expand() {
        expanded = true;
        run(e, 1f, 420, new OvershootInterpolator(1.1f), false);
    }

    void collapse() {
        expanded = false;
        run(e, 0f, 300, new AccelerateDecelerateInterpolator(), true);
    }

    private void run(float from, float to, long ms, android.animation.TimeInterpolator ip, final boolean notify) {
        if (anim != null) anim.cancel();
        anim = ValueAnimator.ofFloat(from, to);
        anim.setDuration(ms);
        anim.setInterpolator(ip);
        anim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override public void onAnimationUpdate(ValueAnimator a) {
                e = (Float) a.getAnimatedValue();
                invalidate();
            }
        });
        if (notify) {
            anim.addListener(new AnimatorListenerAdapter() {
                private boolean cancelled;
                @Override public void onAnimationCancel(Animator a) { cancelled = true; }
                @Override public void onAnimationEnd(Animator a) { if (!cancelled) host.onCollapsed(); }
            });
        }
        anim.start();
    }

    // ---------- drawing ----------
    private static float c01(float v) { return v < 0 ? 0 : (v > 1 ? 1 : v); }

    private float baseline(float cy, Paint p) {
        Paint.FontMetrics fm = p.getFontMetrics();
        return cy - (fm.ascent + fm.descent) / 2f;
    }

    private void text(Canvas c, String s, float x, float cy, float sp, int color, boolean bold,
                      Paint.Align al, float maxW) {
        tp.setTextSize(sp * d);
        tp.setFakeBoldText(bold);
        tp.setColor(color);
        tp.setTextAlign(al);
        String out = s;
        if (maxW > 0) out = TextUtils.ellipsize(s, new android.text.TextPaint(tp), maxW, TextUtils.TruncateAt.END).toString();
        c.drawText(out, x, baseline(cy, tp), tp);
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = cw + (ew - cw) * e;
        float h = ch + (eh - ch) * e;
        float l = (getWidth() - w) / 2f;
        float ce = c01(e);
        float r = Math.min(h / 2f, ch / 2f + (34 * d - ch / 2f) * ce);
        rf.set(l, 0, l + w, h);
        c.drawRoundRect(rf, r, r, bg);
        c.drawRoundRect(rf, r, r, rim);

        float ca = c01(1f - e * 2.2f);
        if (ca > 0.02f) drawCompact(c, l, w, h, ca);
        float xa = c01((e - 0.55f) * 2.2f);
        if (xa > 0.02f) drawExpanded(c, l, w, xa);
    }

    private void drawCompact(Canvas c, float l, float w, float h, float a) {
        int al = Math.round(255 * a);
        float cy = h / 2f;
        // song bars on the left, only when something is loaded
        if (hasSession) {
            fill.setColor((playing ? 0x30D158 : sub) | (al << 24));
            float x = l + 16 * d;
            float[] hs = {6, 12, 8};
            for (int i = 0; i < 3; i++) {
                rf.set(x + i * 5 * d, cy - hs[i] * d / 2f, x + i * 5 * d + 3 * d, cy + hs[i] * d / 2f);
                c.drawRoundRect(rf, 1.5f * d, 1.5f * d, fill);
            }
        }
        text(c, clock, l + w / 2f, cy, 15, fg | (al << 24), true, Paint.Align.CENTER, 0);
        if (battPct >= 0) {
            int col = charging ? 0x30D158 : (battPct <= 15 ? 0xFF453A : fg);
            text(c, battPct + "%", l + w - 14 * d, cy, 13, col | (al << 24), false, Paint.Align.RIGHT, 0);
        }
    }

    // centres of the three controls, relative to the pill left edge
    private float nextCx(float l, float w) { return l + w - 18 * d - 24 * d; }
    private float playCx(float l, float w) { return nextCx(l, w) - 52 * d; }
    private float prevCx(float l, float w) { return playCx(l, w) - 52 * d; }
    private float rowCy() { return 70 * d; }

    private void drawExpanded(Canvas c, float l, float w, float a) {
        int al = Math.round(255 * a);
        float pad = 18 * d;
        // top row: clock left, battery right
        text(c, clock, l + pad, 20 * d, 13, sub | (al << 24), false, Paint.Align.LEFT, 0);
        if (battPct >= 0) {
            int col = charging ? 0x30D158 : (battPct <= 15 ? 0xFF453A : sub);
            text(c, (charging ? "Charging " : "") + battPct + "%", l + w - pad, 20 * d, 13, col | (al << 24),
                    false, Paint.Align.RIGHT, 0);
        }
        // art tile
        float ax = l + pad, ay = 42 * d, as = 56 * d;
        rf.set(ax, ay, ax + as, ay + as);
        if (art != null) {
            clip.reset();
            clip.addRoundRect(rf, 10 * d, 10 * d, Path.Direction.CW);
            c.save();
            c.clipPath(clip);
            fill.setAlpha(al);
            c.drawBitmap(art, null, rf, fill);
            c.restore();
        } else {
            fill.setShader(new android.graphics.LinearGradient(ax, ay, ax + as, ay + as,
                    (0x6E5CE6) | (al << 24), (0xFF375F) | (al << 24), android.graphics.Shader.TileMode.CLAMP));
            c.drawRoundRect(rf, 10 * d, 10 * d, fill);
            fill.setShader(null);
            fill.setColor(fg | (al << 24));
            float cx = ax + as / 2f, cy = ay + as / 2f;
            rf.set(cx - 9 * d, cy + 3 * d, cx - 1 * d, cy + 10 * d);
            c.drawOval(rf, fill);
            rf.set(cx - 2 * d, cy - 12 * d, cx, cy + 6 * d);
            c.drawRect(rf, fill);
            path.reset();
            path.moveTo(cx - 2 * d, cy - 12 * d);
            path.lineTo(cx + 9 * d, cy - 8 * d);
            path.lineTo(cx + 9 * d, cy - 4 * d);
            path.lineTo(cx - 2 * d, cy - 8 * d);
            path.close();
            c.drawPath(path, fill);
        }
        // title and artist
        float tx = ax + as + 14 * d;
        float maxW = (prevCx(l, w) - 26 * d) - tx;
        String t1, t2;
        if (noAccess) { t1 = "Allow notification access"; t2 = "Tap here to open settings"; }
        else if (!hasSession) { t1 = "Nothing playing"; t2 = "Start a song in S1 Player"; }
        else { t1 = title.isEmpty() ? "Playing" : title; t2 = artist; }
        text(c, t1, tx, rowCy() - 10 * d, 16, fg | (al << 24), true, Paint.Align.LEFT, maxW);
        text(c, t2, tx, rowCy() + 12 * d, 13, sub | (al << 24), false, Paint.Align.LEFT, maxW);
        // controls
        if (hasSession) {
            fill.setColor(fg | (al << 24));
            icon(c, 0, prevCx(l, w), rowCy(), 10 * d);
            icon(c, playing ? 2 : 1, playCx(l, w), rowCy(), 13 * d);
            icon(c, 3, nextCx(l, w), rowCy(), 10 * d);
            // progress
            float px0 = l + pad, px1 = l + w - pad, py = 114 * d;
            rf.set(px0, py, px1, py + 4 * d);
            fill.setColor(fg | (Math.round(0x40 * a) << 24));
            c.drawRoundRect(rf, 2 * d, 2 * d, fill);
            rf.set(px0, py, px0 + (px1 - px0) * c01(prog), py + 4 * d);
            fill.setColor(fg | (al << 24));
            c.drawRoundRect(rf, 2 * d, 2 * d, fill);
        }
    }

    /** type 0 previous, 1 play, 2 pause, 3 next. s is the half size. */
    private void icon(Canvas c, int type, float cx, float cy, float s) {
        path.reset();
        switch (type) {
            case 1:
                path.moveTo(cx - s * 0.6f, cy - s);
                path.lineTo(cx + s, cy);
                path.lineTo(cx - s * 0.6f, cy + s);
                path.close();
                c.drawPath(path, fill);
                break;
            case 2:
                rf.set(cx - s * 0.75f, cy - s, cx - s * 0.2f, cy + s);
                c.drawRoundRect(rf, d, d, fill);
                rf.set(cx + s * 0.2f, cy - s, cx + s * 0.75f, cy + s);
                c.drawRoundRect(rf, d, d, fill);
                break;
            case 0:
                rf.set(cx - s, cy - s, cx - s + 2.5f * d, cy + s);
                c.drawRect(rf, fill);
                path.moveTo(cx + s, cy - s);
                path.lineTo(cx - s + 3 * d, cy);
                path.lineTo(cx + s, cy + s);
                path.close();
                c.drawPath(path, fill);
                break;
            default:
                rf.set(cx + s - 2.5f * d, cy - s, cx + s, cy + s);
                c.drawRect(rf, fill);
                path.moveTo(cx - s, cy - s);
                path.lineTo(cx + s - 3 * d, cy);
                path.lineTo(cx - s, cy + s);
                path.close();
                c.drawPath(path, fill);
                break;
        }
    }

    // ---------- touch ----------
    @Override
    public boolean onTouchEvent(MotionEvent ev) {
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = ev.getX();
                downY = ev.getY();
                return true;
            case MotionEvent.ACTION_UP:
                if (Math.abs(ev.getX() - downX) < 20 * d && Math.abs(ev.getY() - downY) < 20 * d) tap(ev.getX(), ev.getY());
                return true;
            default:
                return true;
        }
    }

    private boolean near(float x, float y, float cx, float cy) {
        float dx = x - cx, dy = y - cy;
        return dx * dx + dy * dy <= (28 * d) * (28 * d);
    }

    private void tap(float x, float y) {
        if (!expanded) { host.onExpandRequested(); return; }
        host.onActivity();
        float w = ew, l = (getWidth() - w) / 2f;
        if (hasSession) {
            if (near(x, y, prevCx(l, w), rowCy())) { host.onPrev(); return; }
            if (near(x, y, playCx(l, w), rowCy())) { host.onPlayPause(); return; }
            if (near(x, y, nextCx(l, w), rowCy())) { host.onNext(); return; }
        }
        if (noAccess && y > 36 * d && y < 104 * d) { host.onOpenAccess(); return; }
        host.onCollapseRequested();
    }
}
