/* GCompris - TvCursor.java
 *
 * SPDX-FileCopyrightText: 2026 jackPanyj
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package net.gcompris;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;

/**
 * TV remote cursor: lets activities that only understand mouse/touch be
 * played with a D-pad remote.
 *
 *  - Arrows move the cursor (it accelerates while the key is held).
 *  - OK taps at the cursor position.
 *  - Long-press OK grabs (touch down), arrows then drag, OK again drops.
 *
 * Touches are injected as touchscreen MotionEvents through the activity, so
 * Qt sees exactly what a finger would do.
 */
class TvCursor extends View {
    private static final long LONG_PRESS_MS = 450;

    interface TouchSink { void injectTouch(MotionEvent e); }

    private final TouchSink sink;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path arrow = new Path();

    private boolean enabled;
    private float x = -1, y = -1;           // cursor tip, in window pixels
    private float drawX, drawY;             // eased position actually drawn
    private float appear = 0;               // 0..1 show animation
    private float pulse = 1;                // 0..1 click ring animation (1 = done)
    private float grabScale = 1;

    private boolean okDown, dragging, ignoreNextOkUp;
    private long okDownAt, touchDownTime;

    TvCursor(Context c, TouchSink sink) {
        super(c);
        this.sink = sink;
        setFocusable(false);
        setClickable(false);
        setWillNotDraw(false);
    }

    void attach(Activity a) {
        a.addContentView(this, new ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    boolean isCursorEnabled() { return enabled; }

    void setCursorEnabled(boolean on) {
        if (on == enabled) return;
        if (!on && dragging) release();
        enabled = on;
        okDown = false;
        ignoreNextOkUp = false;
        if (on) {
            if (x < 0 && getWidth() > 0) { x = getWidth() / 2f; y = getHeight() / 2f; }
            drawX = x; drawY = y;
            animate(0, 1, 260, new OvershootInterpolator(2f), v -> appear = v);
        } else {
            appear = 0;
            invalidate();
        }
    }

    private float unit() { return Math.max(1f, getWidth() / 1920f); }

    /** @return true if the event was consumed by the cursor. */
    boolean onKey(KeyEvent e) {
        if (!enabled) return false;
        int code = e.getKeyCode();
        boolean down = e.getAction() == KeyEvent.ACTION_DOWN;
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_LEFT:  if (down) move(-1, 0, e.getRepeatCount()); return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT: if (down) move(1, 0, e.getRepeatCount()); return true;
            case KeyEvent.KEYCODE_DPAD_UP:    if (down) move(0, -1, e.getRepeatCount()); return true;
            case KeyEvent.KEYCODE_DPAD_DOWN:  if (down) move(0, 1, e.getRepeatCount()); return true;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_NUMPAD_ENTER:
            case KeyEvent.KEYCODE_BUTTON_A:
                if (down) okKeyDown(e); else okKeyUp();
                return true;
            case KeyEvent.KEYCODE_BACK:
                if (dragging) release();
                return false;   // let Qt handle back as usual
            default:
                return false;
        }
    }

    private void move(int dx, int dy, int repeat) {
        if (x < 0) { x = getWidth() / 2f; y = getHeight() / 2f; }
        // a single press jumps a comfortable distance; holding the key glides
        // (key repeat is ~20/s) and speeds up a little
        float step = unit() * (repeat == 0 ? 50 : Math.min(18 + repeat * 3, 60));
        x = clamp(x + dx * step, 0, getWidth() - 1);
        y = clamp(y + dy * step, 0, getHeight() - 1);
        if (dragging) send(MotionEvent.ACTION_MOVE, touchDownTime);
        invalidate();
    }

    private void okKeyDown(KeyEvent e) {
        if (e.getRepeatCount() == 0) {
            if (dragging) {             // second press: drop
                release();
                ignoreNextOkUp = true;
                return;
            }
            okDown = true;
            okDownAt = SystemClock.uptimeMillis();
            return;
        }
        if (okDown && !dragging && (e.isLongPress() || SystemClock.uptimeMillis() - okDownAt >= LONG_PRESS_MS)) {
            touchDownTime = SystemClock.uptimeMillis();
            send(MotionEvent.ACTION_DOWN, touchDownTime);
            dragging = true;
            animate(1, 0.8f, 160, new DecelerateInterpolator(), v -> grabScale = v);
        }
    }

    private void okKeyUp() {
        if (ignoreNextOkUp) { ignoreNextOkUp = false; return; }
        if (!okDown) return;
        okDown = false;
        if (dragging) return;           // keep holding; next OK drops
        final long t = SystemClock.uptimeMillis();
        send(MotionEvent.ACTION_DOWN, t);
        handler.postDelayed(() -> send(MotionEvent.ACTION_UP, t), 60);
        animate(0, 1, 320, new DecelerateInterpolator(), v -> pulse = v);
    }

    private void release() {
        send(MotionEvent.ACTION_UP, touchDownTime);
        dragging = false;
        animate(grabScale, 1, 260, new OvershootInterpolator(3f), v -> grabScale = v);
        animate(0, 1, 320, new DecelerateInterpolator(), v -> pulse = v);
    }

    private void send(int action, long downTime) {
        MotionEvent ev = MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), action, x, y, 0);
        ev.setSource(InputDevice.SOURCE_TOUCHSCREEN);
        sink.injectTouch(ev);
        ev.recycle();
    }

    private interface Setter { void set(float v); }

    private void animate(float from, float to, long ms, android.animation.TimeInterpolator interp, Setter s) {
        ValueAnimator a = ValueAnimator.ofFloat(from, to);
        a.setDuration(ms);
        a.setInterpolator(interp);
        a.addUpdateListener(an -> { s.set((float) an.getAnimatedValue()); invalidate(); });
        a.start();
    }

    private static float clamp(float v, float lo, float hi) { return v < lo ? lo : (v > hi ? hi : v); }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        if (x < 0 || x >= w || y >= h) { x = w / 2f; y = h / 2f; drawX = x; drawY = y; }
    }

    @Override
    protected void onDraw(Canvas c) {
        if (!enabled || x < 0) return;
        // ease the drawn position towards the real one
        drawX += (x - drawX) * 0.55f;
        drawY += (y - drawY) * 0.55f;
        if (Math.abs(x - drawX) > 0.5f || Math.abs(y - drawY) > 0.5f) postInvalidateOnAnimation();
        else { drawX = x; drawY = y; }

        float u = unit();
        // click ring
        if (pulse < 1) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(6 * u);
            paint.setColor(Color.argb((int) (220 * (1 - pulse)), 255, 159, 67));
            c.drawCircle(drawX, drawY, (14 + 40 * pulse) * u, paint);
        }
        // grab halo
        if (dragging) {
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0x55FFC247);
            c.drawCircle(drawX, drawY, 34 * u, paint);
        }
        float s = u * 1.6f * appear * grabScale;
        c.save();
        c.translate(drawX, drawY);
        c.scale(s, s);
        arrow.reset();
        arrow.moveTo(0, 0);
        arrow.lineTo(0, 30);
        arrow.lineTo(8, 23);
        arrow.lineTo(13, 34);
        arrow.lineTo(18, 32);
        arrow.lineTo(13, 21);
        arrow.lineTo(23, 21);
        arrow.close();
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setStrokeWidth(5f);
        paint.setColor(0xFF3B2A2F);
        c.drawPath(arrow, paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(dragging ? 0xFFFFC247 : Color.WHITE);
        c.drawPath(arrow, paint);
        c.restore();
    }
}
