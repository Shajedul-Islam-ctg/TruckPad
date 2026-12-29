package com.truckpad.v1;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.*;
import android.os.SystemClock;
import android.util.SparseArray;
import android.view.*;
import java.util.*;

public class PadView extends View {
    private static final long TAP_MS = 110, GAP_MS = 90;
    private static final String[] LIGHT_NAMES = {"OFF", "PARK", "LOW", "HIGH"};

    private final MainActivity activity;
    private final Link link;
    private final SharedPreferences prefs;
    private final List<Layout.Control> controls = Layout.build();
    private boolean editing = false, resizing = false;
    private Layout.Control selected;
    private boolean fixing = false;
    private final Toggles toggles = new Toggles();
    private int dragId = -1;
    private float grabX, grabY;
    private final SparseArray<Touch> touches = new SparseArray<Touch>();
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();

    private final long[] pressedAt = new long[Layout.BITS.length];
    private final long[] releaseAt = new long[Layout.BITS.length];
    private final boolean[] down = new boolean[Layout.BITS.length];
    private final ArrayDeque<Integer> taps = new ArrayDeque<Integer>();
    private long nextTap = 0;

    private boolean settings = false, running = false;
    private int lightMode = 0, wiper = 0, camera = 1;
    private float gx = 9.8f, gy = 0f, zero = 0f, angle = 0f, wheel = 0f;
    private float sx = 1, sy = 1, st = 1;

    private static class Touch {
        Layout.Control control;
        float lastX, lastY;
        long since;
        int slider = -1;
    }

    /** name, key, default, min, max */
    private static final Object[][] SLIDERS = {
        {"Rotation lock (tilt to full lock, degrees)", "lock", 60, 20, 150},
        {"Steering sensitivity (%)", "sens", 100, 50, 200},
        {"Linearity (100 = linear, higher = softer centre)", "lin", 130, 100, 300},
        {"Deadzone (%)", "dead", 3, 0, 25},
        {"Smoothing (%)", "smooth", 35, 0, 90},
        {"Wiper speeds in game (not counting off)", "stages", 3, 1, 4},
        {"Touch wheel: turn to full lock (degrees)", "turn", 180, 90, 450},
    };

    public PadView(MainActivity a, Link link, SharedPreferences prefs) {
        super(a);
        this.activity = a;
        this.link = link;
        this.prefs = prefs;
        zero = prefs.getFloat("zero", 0f);
        lightMode = prefs.getInt("lightMode", 0);
        wiper = prefs.getInt("wiper", 0);
        for (String id : Toggles.ids()) toggles.states.put(id, prefs.getInt("on_" + id, 0));
        for (Layout.Control c : controls) if (c.editable()) c.load(prefs.getString("pos_" + c.id, null));
    }

    private int num(int i) { return prefs.getInt((String) SLIDERS[i][1], (Integer) SLIDERS[i][2]); }
    private boolean flag(String k, boolean d) { return prefs.getBoolean(k, d); }

    private final Runnable tick = new Runnable() {
        public void run() {
            if (!running) return;
            update();
            invalidate();
            postDelayed(this, 16);
        }
    };

    void resume() { running = true; removeCallbacks(tick); post(tick); }

    void pause() {
        running = false;
        removeCallbacks(tick);
        releaseAll();
        prefs.edit().putInt("lightMode", lightMode).putInt("wiper", wiper).apply();
        saveToggles();
    }

    private void saveToggles() {
        SharedPreferences.Editor ed = prefs.edit();
        for (String id : Toggles.ids()) ed.putInt("on_" + id, toggles.get(id));
        ed.apply();
    }

    void releaseAll() {
        touches.clear();
        dragId = -1;
        taps.clear();
        Arrays.fill(down, false);
        Arrays.fill(releaseAt, 0);
        wheel = 0;
        synchronized (link.state) {
            link.state.steer = 0; link.state.throttle = 0; link.state.brake = 0;
            link.state.clutch = 0; link.state.buttons = 0;
        }
    }

    void tilt(float x, float y) {
        float keep = num(4) / 100f * 0.95f;
        gx = gx * keep + x * (1 - keep);
        gy = gy * keep + y * (1 - keep);
        // Ignore readings while the phone lies almost flat: the angle is meaningless there.
        if (gx * gx + gy * gy > 6f) angle = (float) Math.toDegrees(Math.atan2(gy, gx));
    }

    private float curve(float n) {
        float sign = Math.signum(n), a = Math.abs(n);
        float dead = num(3) / 100f;
        if (a <= dead) return 0;
        a = (a - dead) / (1 - dead);
        a = (float) Math.pow(Math.min(1f, a), num(2) / 100f);
        return sign * Math.min(1f, a * num(1) / 100f);
    }

    private boolean held(String id) {
        for (int i = 0; i < touches.size(); i++) {
            Touch t = touches.valueAt(i);
            if (t.control != null && t.control.id.equals(id)) return true;
        }
        return false;
    }

    private void update() {
        long now = SystemClock.uptimeMillis();
        boolean touchMode = flag("touchSteer", false);
        if (touchMode && flag("spring", true) && !held("wheel")) {
            wheel *= 0.82f;
            if (Math.abs(wheel) < 0.005f) wheel = 0;
        }
        float raw;
        if (touchMode) raw = wheel;
        else {
            float diff = angle - zero;
            while (diff > 180) diff -= 360;
            while (diff < -180) diff += 360;
            raw = diff / num(0);
            if (flag("invert", false)) raw = -raw;
        }
        raw = Math.max(-1f, Math.min(1f, raw));
        float steer = settings || editing || fixing || flag("freeze", false) ? 0 : curve(raw);

        if (!taps.isEmpty() && now >= nextTap) {
            press(taps.poll());
            release(lastPressed);
            nextTap = now + TAP_MS + GAP_MS;
        }
        long mask = 0;
        for (int i = 0; i < down.length; i++) {
            if (down[i] || now < releaseAt[i]) mask |= 1L << i;
        }
        synchronized (link.state) {
            link.state.steer = steer;
            link.state.buttons = mask;
        }
    }

    private int lastPressed;

    private void press(int bit) {
        lastPressed = bit;
        down[bit] = true;
        pressedAt[bit] = SystemClock.uptimeMillis();
    }

    /** A very quick tap is stretched so the game still notices it. */
    private void release(int bit) {
        down[bit] = false;
        releaseAt[bit] = pressedAt[bit] + TAP_MS;
    }

    private void tap(String name, int times) {
        for (int i = 0; i < times; i++) taps.add(Layout.bit(name));
    }

    /** The game only has "cycle" keys, so send however many presses reach the chosen position. */
    private void setLights(int target) {
        if (target == lightMode) return;
        if (lightMode == 3) tap("highbeam", 1);
        int now = Math.min(lightMode, 2), goal = Math.min(target, 2);
        tap("lights", (goal - now + 3) % 3);
        if (target == 3) tap("highbeam", 1);
        lightMode = target;
    }

    private void setWiper(int target) {
        int n = num(5) + 1;
        tap("wiper", ((target - wiper) % n + n) % n);
        wiper = target;
    }

    // ---------------- touch ----------------

    @Override public boolean onTouchEvent(MotionEvent e) {
        int action = e.getActionMasked(), index = e.getActionIndex();
        if (editing) { edit(e, action, index); return true; }
        if (fixing) {
            if (action == MotionEvent.ACTION_DOWN) {
                float x = e.getX(index) / sx, y = e.getY(index) / sy;
                Layout.Control c = topmost(x, y);
                if (y < 78 && x >= 300 && x < 520) leaveScreen();
                else if (c != null) { toggles.cycle(c.id); saveToggles(); }
                invalidate();
            }
            return true;
        }
        if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_POINTER_DOWN) {
            start(e.getPointerId(index), e.getX(index) / sx, e.getY(index) / sy);
        } else if (action == MotionEvent.ACTION_MOVE) {
            for (int i = 0; i < e.getPointerCount(); i++)
                move(e.getPointerId(i), e.getX(i) / sx, e.getY(i) / sy);
        } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_POINTER_UP) {
            end(e.getPointerId(index));
        } else if (action == MotionEvent.ACTION_CANCEL) {
            releaseAll();
        }
        update();
        invalidate();
        return true;
    }

    private void start(int id, float x, float y) {
        Touch t = new Touch();
        t.lastX = x; t.lastY = y; t.since = SystemClock.uptimeMillis();
        if (settings) {
            settingsDown(t, x, y);
            touches.put(id, t);
            return;
        }
        t.control = topmost(x, y);
        if (t.control == null) return;
        boolean alreadyHeld = held(t.control.id);
        touches.put(id, t);
        Layout.Control c = t.control;
        if (c.type != Layout.PAD && c.type != Layout.PEDAL && c.type != Layout.WHEEL && flag("haptic", true))
            performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
        if (c.type == Layout.HOLD) {
            press(Layout.bit(c.id));
            if (!alreadyHeld) { toggles.press(c.id); saveToggles(); }
        }
        else if (c.type == Layout.PEDAL) pedal(c, y);
        else if (c.type == Layout.LIGHTS) setLights(Math.min(3, (int) ((x - c.x) / (c.w / 4))));
        else if (c.type == Layout.WIPERS) {
            int n = num(5) + 1;
            setWiper(Math.min(n - 1, (int) ((x - c.x) / (c.w / n))));
        } else if (c.type == Layout.CAMERA) {
            camera = camera % 8 + 1;
            tap("cam" + camera, 1);
        } else if (c.type == Layout.CENTER) {
            zero = angle;
            prefs.edit().putFloat("zero", zero).apply();
        } else if (c.type == Layout.MENU) {
            releaseAll();
            settings = true;
        }
    }

    private void move(int id, float x, float y) {
        Touch t = touches.get(id);
        if (t == null) return;
        if (settings) {
            if (t.slider >= 0) slide(t.slider, x);
            return;
        }
        if (t.control == null) return;
        if (t.control.type == Layout.PEDAL) pedal(t.control, y);
        else if (t.control.type == Layout.PAD) {
            synchronized (link.state) {
                link.state.lookX += Math.round((x - t.lastX) * 2);
                link.state.lookY += Math.round((y - t.lastY) * 2);
            }
        } else if (t.control.type == Layout.WHEEL && flag("touchSteer", false)) {
            Layout.Control c = t.control;
            float cx = (c.x + c.w / 2) * sx, cy = (c.y + c.h / 2 + 6) * sy;
            // Right at the hub a tiny movement is a huge angle, so ignore it there.
            if (Math.hypot(x * sx - cx, y * sy - cy) > 24 * st) {
                int hands = 0;
                for (int i = 0; i < touches.size(); i++)
                    if (touches.valueAt(i).control == c) hands++;
                float degrees = Toggles.turn(cx, cy, t.lastX * sx, t.lastY * sy, x * sx, y * sy);
                wheel = Math.max(-1f, Math.min(1f, wheel + degrees / hands / num(6)));
            }
        }
        t.lastX = x; t.lastY = y;
    }

    private void end(int id) {
        Touch t = touches.get(id);
        touches.remove(id);
        if (t == null || t.control == null) return;
        if (t.control.type == Layout.HOLD && !held(t.control.id)) {
            release(Layout.bit(t.control.id));
            toggles.release(t.control.id, SystemClock.uptimeMillis() - t.since);
            saveToggles();
        }
        else if (t.control.type == Layout.PEDAL && !held(t.control.id)) setPedal(t.control.id, 0);
    }

    private void pedal(Layout.Control c, float y) {
        float top = c.y + 40, bottom = c.y + c.h - 40;
        setPedal(c.id, Math.max(0f, Math.min(1f, (bottom - y) / (bottom - top))));
    }

    private void setPedal(String id, float v) {
        synchronized (link.state) {
            if (id.equals("throttle")) link.state.throttle = v;
            else if (id.equals("brake")) link.state.brake = v;
            else link.state.clutch = v;
        }
    }

    private float pedalValue(String id) {
        return id.equals("throttle") ? link.state.throttle : id.equals("brake") ? link.state.brake : link.state.clutch;
    }

    // ---------------- layout editor ----------------

    /** Later controls are drawn on top, so they are picked first. */
    private Layout.Control topmost(float x, float y) {
        for (int i = controls.size() - 1; i >= 0; i--) if (controls.get(i).hit(x, y)) return controls.get(i);
        return null;
    }

    boolean leaveScreen() {
        if (!editing && !settings && !fixing) return false;
        editing = false;
        fixing = false;
        settings = false;
        releaseAll();
        invalidate();
        return true;
    }

    private void edit(MotionEvent e, int action, int index) {
        if (action == MotionEvent.ACTION_DOWN) {
            float x = e.getX(index) / sx, y = e.getY(index) / sy;
            if (y < 78 && x >= 300 && x < 520) { leaveScreen(); return; }
            if (y < 78 && x >= 540 && x < 820) { resetLayout(); return; }
            Layout.Control c = topmost(x, y);
            // The corner handle of the selected control wins over anything lying on top of it.
            boolean corner = selected != null && Math.abs(x - (selected.x + selected.w)) < 48
                    && Math.abs(y - (selected.y + selected.h)) < 48;
            if (corner) c = selected;
            if (c == null || !c.editable()) return;
            selected = c;
            resizing = corner;
            dragId = e.getPointerId(index);
            grabX = x - (corner ? c.w : c.x);
            grabY = y - (corner ? c.h : c.y);
        } else if (action == MotionEvent.ACTION_MOVE && dragId >= 0) {
            int i = e.findPointerIndex(dragId);
            if (i < 0) return;
            float x = e.getX(i) / sx - grabX, y = e.getY(i) / sy - grabY;
            if (resizing) selected.place(selected.x, selected.y,
                    Math.min(x, 1600 - selected.x), Math.min(y, 720 - selected.y));
            else selected.place(x, y, selected.w, selected.h);
        } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL
                || (action == MotionEvent.ACTION_POINTER_UP && e.getPointerId(index) == dragId)) {
            if (dragId >= 0) prefs.edit().putString("pos_" + selected.id, selected.save()).apply();
            dragId = -1;
        }
        invalidate();
    }

    private void resetLayout() {
        SharedPreferences.Editor ed = prefs.edit();
        for (Layout.Control c : controls) ed.remove("pos_" + c.id);
        ed.apply();
        controls.clear();
        controls.addAll(Layout.build());
        selected = null;
        invalidate();
    }

    private void drawEditor(Canvas canvas) {
        box(canvas, 300, 12, 220, 66, 0xFF15803D);
        text(canvas, "DONE", 410, 45, 30, Color.WHITE, 200);
        box(canvas, 540, 12, 280, 66, 0xFF991B1B);
        text(canvas, "RESET LAYOUT", 680, 45, 28, Color.WHITE, 260);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(3 * st);
        for (Layout.Control c : controls) {
            if (!c.editable()) continue;
            paint.setColor(c == selected ? 0xFFFFB000 : 0xFF64748B);
            canvas.drawRect(c.x * sx, c.y * sy, (c.x + c.w) * sx, (c.y + c.h) * sy, paint);
        }
        if (selected != null) {
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0xFFFFB000);
            canvas.drawCircle((selected.x + selected.w) * sx, (selected.y + selected.h) * sy, 24 * st, paint);
        }
    }

    // ---------------- settings page ----------------

    private String[] toggles() {
        int o = prefs.getInt("orient", 1);
        return new String[]{
            "Steering: " + (flag("touchSteer", false) ? "TOUCH WHEEL" : "TILT"),
            "Wheel spring-back: " + onOff(flag("spring", true)),
            "Invert tilt: " + onOff(flag("invert", false)),
            "Screen lock: " + (o == 1 ? "LANDSCAPE" : o == 2 ? "REVERSED" : "AUTO"),
            "Vibration: " + onOff(flag("haptic", true)),
            "Freeze steering (for binding): " + onOff(flag("freeze", false)),
            "PC address: " + (link.manualHost.length() == 0 ? "AUTOMATIC" : link.manualHost),
            "Everything in the game is OFF now (reset dots)",
            "Edit layout (move and resize)",
            "Fix indicator dots by hand",
            "DONE"
        };
    }

    private static String onOff(boolean b) { return b ? "ON" : "OFF"; }

    private void flip(String key, boolean def) { prefs.edit().putBoolean(key, !flag(key, def)).apply(); }

    private void settingsDown(Touch t, float x, float y) {
        if (x < 800) {
            int i = (int) ((y - 12) / 100);
            if (i >= 0 && i < SLIDERS.length && x > 30) { t.slider = i; slide(i, x); }
            return;
        }
        int i = (int) ((y - 12) / 64);
        if (i < 0 || i > 10 || x < 850 || x > 1570) return;
        if (i == 0) flip("touchSteer", false);
        else if (i == 1) flip("spring", true);
        else if (i == 2) flip("invert", false);
        else if (i == 3) {
            prefs.edit().putInt("orient", (prefs.getInt("orient", 1) + 1) % 3).apply();
            activity.applyOrientation();
        } else if (i == 4) flip("haptic", true);
        else if (i == 5) flip("freeze", false);
        else if (i == 6) activity.askHost();
        else if (i == 7) { lightMode = 0; wiper = 0; toggles.states.clear(); saveToggles(); }
        else if (i == 8) { settings = false; editing = true; selected = null; releaseAll(); }
        else if (i == 9) { settings = false; fixing = true; releaseAll(); }
        else settings = false;
        wheel = 0;
    }

    private void slide(int i, float x) {
        int min = (Integer) SLIDERS[i][3], max = (Integer) SLIDERS[i][4];
        float f = Math.max(0f, Math.min(1f, (x - 60) / 680f));
        prefs.edit().putInt((String) SLIDERS[i][1], Math.round(min + f * (max - min))).apply();
        if (i == 5) wiper = Math.min(wiper, num(5));
    }

    // ---------------- drawing ----------------

    private void box(Canvas c, float x, float y, float w, float h, int color) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(color);
        rect.set(x * sx, y * sy, (x + w) * sx, (y + h) * sy);
        c.drawRoundRect(rect, 14 * st, 14 * st, paint);
    }

    private void text(Canvas c, String s, float x, float y, float size, int color, float maxWidth) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(color);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setFakeBoldText(true);
        paint.setTextSize(size * st);
        float w = paint.measureText(s);
        if (w > maxWidth * sx) paint.setTextSize(size * st * maxWidth * sx / w);
        c.drawText(s, x * sx, y * sy - (paint.ascent() + paint.descent()) / 2, paint);
    }

    @Override protected void onDraw(Canvas canvas) {
        sx = getWidth() / 1600f;
        sy = getHeight() / 720f;
        st = Math.min(sx, sy);
        canvas.drawColor(0xFF0B1016);
        if (settings) { drawSettings(canvas); return; }

        boolean ok = link.connected();
        if (!editing && !fixing) text(canvas, ok ? "\u25CF CONNECTED  " + link.host() : "\u25CB SEARCHING FOR PC... start the receiver",
                540, 45, 30, ok ? 0xFF4ADE80 : 0xFFF87171, 1040);

        for (Layout.Control c : controls) {
            boolean on = held(c.id);
            int fill = on ? 0xFFB45309 : 0xFF1F2A37;
            float cx = c.x + c.w / 2, cy = c.y + c.h / 2;
            if (c.type == Layout.PEDAL) {
                box(canvas, c.x, c.y, c.w, c.h, 0xFF1F2A37);
                float v = pedalValue(c.id);
                int col = c.id.equals("throttle") ? 0xFF16A34A : c.id.equals("brake") ? 0xFFDC2626 : 0xFF2563EB;
                if (v > 0) box(canvas, c.x, c.y + c.h * (1 - v), c.w, c.h * v, col);
                text(canvas, c.label, cx, c.y + 34, 28, Color.WHITE, c.w - 10);
                text(canvas, Math.round(v * 100) + "%", cx, c.y + c.h - 34, 28, Color.WHITE, c.w - 10);
            } else if (c.type == Layout.LIGHTS || c.type == Layout.WIPERS) {
                boolean lights = c.type == Layout.LIGHTS;
                int n = lights ? 4 : num(5) + 1, sel = lights ? lightMode : wiper;
                float each = c.w / n;
                text(canvas, c.label, cx, c.y + 18, 20, 0xFF94A3B8, c.w);
                for (int i = 0; i < n; i++) {
                    box(canvas, c.x + i * each + 3, c.y + 34, each - 6, c.h - 34, i == sel ? 0xFF0369A1 : 0xFF1F2A37);
                    String s = lights ? LIGHT_NAMES[i] : i == 0 ? "OFF" : String.valueOf(i);
                    text(canvas, s, c.x + i * each + each / 2, c.y + 34 + (c.h - 34) / 2, 26, Color.WHITE, each - 14);
                }
            } else if (c.type == Layout.WHEEL) {
                box(canvas, c.x, c.y, c.w, c.h, 0xFF141C26);
                float steer = link.state.steer, r = Math.min(c.h * 0.35f, c.w * 0.3f) * st;
                canvas.save();
                canvas.rotate(flag("touchSteer", false) ? wheel * num(6) : steer * 135, cx * sx, (cy + 6) * sy);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(14 * st);
                paint.setColor(0xFFFFB000);
                canvas.drawCircle(cx * sx, (cy + 6) * sy, r, paint);
                canvas.drawLine(cx * sx - r, (cy + 6) * sy, cx * sx + r, (cy + 6) * sy, paint);
                canvas.drawLine(cx * sx, (cy + 6) * sy, cx * sx, (cy + 6) * sy + r, paint);
                canvas.restore();
                text(canvas, Math.round(steer * 100) + "%", c.x + 55, c.y + 24, 24, Color.WHITE, 100);
                if (flag("touchSteer", false)) text(canvas, "turn \u21BB", c.x + c.w - 60, c.y + 24, 22, 0xFF94A3B8, 110);
                if (flag("freeze", false)) text(canvas, "FROZEN", c.x + c.w - 60, c.y + c.h - 20, 22, 0xFFF87171, 110);
            } else {
                if (c.type == Layout.PAD) fill = 0xFF141C26;
                box(canvas, c.x, c.y, c.w, c.h, fill);
                String s = c.type == Layout.CAMERA ? c.label + "  " + camera + "  \u25B6" : c.label;
                text(canvas, s, cx, cy, c.id.equals("horn") || c.id.equals("airhorn") || c.id.startsWith("gear") ? 36 : 25,
                        c.type == Layout.PAD ? 0xFF64748B : Color.WHITE, c.w - 14);
            }
        }
        for (Layout.Control c : controls) drawDot(canvas, c);
        if (editing) drawEditor(canvas);
        if (fixing) {
            box(canvas, 300, 12, 220, 66, 0xFF15803D);
            text(canvas, "DONE", 410, 45, 30, Color.WHITE, 200);
            text(canvas, "Tap a button to fix its dot", 790, 45, 26, Color.WHITE, 520);
        }
    }

    /** Green = on, grey = off, amber = electrics only. Indicators blink like the real ones. */
    private void drawDot(Canvas canvas, Layout.Control c) {
        boolean has = false;
        for (String id : Toggles.ids()) if (id.equals(c.id)) has = true;
        if (!has) return;
        int v = toggles.get(c.id);
        int color = v == 0 ? 0xFF475569 : c.id.equals("engine") && v == 1 ? 0xFFFBBF24 : 0xFF22C55E;
        boolean blinks = c.id.equals("left") || c.id.equals("right") || c.id.equals("hazard");
        if (v != 0 && blinks && !fixing && SystemClock.uptimeMillis() / 400 % 2 == 1) color = 0xFF14532D;
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(color);
        canvas.drawCircle((c.x + c.w - 18) * sx, (c.y + 18) * sy, 9 * st, paint);
    }

    private void drawSettings(Canvas c) {
        for (int i = 0; i < SLIDERS.length; i++) {
            float y = 12 + i * 100;
            int v = num(i), min = (Integer) SLIDERS[i][3], max = (Integer) SLIDERS[i][4];
            text(c, SLIDERS[i][0] + ":  " + v, 400, y + 24, 26, Color.WHITE, 720);
            box(c, 60, y + 62, 680, 14, 0xFF1F2A37);
            float f = (v - min) / (float) (max - min);
            box(c, 60, y + 62, 680 * f, 14, 0xFFFFB000);
            box(c, 40 + 680 * f, y + 44, 40, 50, Color.WHITE);
        }
        String[] t = toggles();
        for (int i = 0; i < t.length; i++) {
            float y = 12 + i * 64;
            box(c, 850, y, 720, 58, i == t.length - 1 ? 0xFF15803D : 0xFF1F2A37);
            text(c, t[i], 1210, y + 29, 27, Color.WHITE, 690);
        }
    }
}
