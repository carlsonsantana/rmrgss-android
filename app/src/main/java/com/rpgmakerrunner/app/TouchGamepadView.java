package com.rpgmakerrunner.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;

import java.util.HashSet;
import java.util.Set;

/**
 * On-screen gamepad drawn over the SDL surface (ADR 0009, 0017, 0020): an 8-way D-pad
 * bottom-left, RPG Maker's face buttons bottom-right (X Y Z over A B C) and its L / R shoulder
 * buttons above both. Arrows are arrow keys; the 8 buttons press RPG Maker VX Ace's default
 * keyboard keys for those buttons (A = LShift, B = X, C = Z, X = A, Y = S, Z = D, L = Q, R = W).
 *
 * Multitouch: each pointer belongs to the control it went down on. A D-pad pointer stays the
 * D-pad's until lifted (its direction follows the angle even outside the pad); a button
 * pointer may slide onto another button. After each touch event the set of keys wanted by
 * all pointers is diffed against what is held, and the difference goes to the KeyInjector.
 *
 * It takes all touches (RGSS has no touch/mouse input to forward). It hides itself while a
 * physical keyboard/gamepad is in use and comes back on the next touch.
 */
final class TouchGamepadView extends View {
    private static final int OWNER_NONE = 0, OWNER_DPAD = 1, OWNER_BUTTONS = 2;

    private static final String[] BTN_LABELS = {"A", "B", "C", "X", "Y", "Z", "L", "R"};
    /** RPG Maker VX Ace's default key for each button in BTN_LABELS (ADR 0020). */
    private static final int[] BTN_KEYS = {
        KeyEvent.KEYCODE_SHIFT_LEFT, KeyEvent.KEYCODE_X, KeyEvent.KEYCODE_Z,   // A B C
        KeyEvent.KEYCODE_A, KeyEvent.KEYCODE_S, KeyEvent.KEYCODE_D,            // X Y Z
        KeyEvent.KEYCODE_Q, KeyEvent.KEYCODE_W,                                // L R
    };
    /** Face button centres as (left, up) offsets in units from the bottom-right corner. */
    private static final float[][] FACE_POS = {
        {1.80f, 0.40f}, {1.08f, 0.40f}, {0.36f, 0.40f},   // A B C
        {1.80f, 1.16f}, {1.08f, 1.16f}, {0.36f, 1.16f},   // X Y Z
    };
    private static final int FACE_COUNT = FACE_POS.length, BTN_L = 6, BTN_R = 7;
    private static final float BTN_RADIUS = 0.32f;
    /** Shoulder buttons: pill size in units. */
    private static final float SHOULDER_W = 0.95f, SHOULDER_H = 0.42f;
    /** The game picture's aspect (640x480): the engine letterboxes it, centred. */
    private static final float GAME_ASPECT = 4f / 3f;

    private final KeyInjector keys;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path arrow = new Path();
    private final android.graphics.RectF pill = new android.graphics.RectF();

    private float unit, dpadX, dpadY, dpadR;
    private final float[] btnX = new float[BTN_KEYS.length], btnY = new float[BTN_KEYS.length];
    private float btnR;

    /** Per pointer id (MotionEvent ids are small): which control owns it. */
    private final int[] owner = new int[32];
    private boolean hidden;

    TouchGamepadView(Context context, KeyInjector keys) {
        super(context);
        this.keys = keys;
        setFocusable(false); // keys must keep going to the SDL surface
        stroke.setStyle(Paint.Style.STROKE);
        text.setTextAlign(Paint.Align.CENTER);
        text.setFakeBoldText(true);
    }

    /** A physical key was used: get out of the way until the screen is touched again. */
    void hideForPhysicalInput() {
        if (!hidden) {
            hidden = true;
            invalidate();
        }
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        unit = Math.min(w, h) / 5f;
        float margin = unit * 0.25f;
        dpadR = unit * 0.95f;
        dpadX = margin + dpadR;
        dpadY = h - margin - dpadR;
        btnR = unit * BTN_RADIUS;
        for (int i = 0; i < FACE_COUNT; i++) {
            btnX[i] = w - margin - unit * FACE_POS[i][0];
            btnY[i] = h - margin - unit * FACE_POS[i][1];
        }
        // L / R in the top corners, like real shoulder buttons, kept off the game picture:
        // in portrait just above it, in landscape at the top of the side bars.
        float hw = unit * SHOULDER_W / 2, hh = unit * SHOULDER_H / 2;
        float gameTop = Math.max(0f, (h - w / GAME_ASPECT) / 2f);
        float y = gameTop - margin - hh;
        if (y < margin + hh) y = margin + hh;
        btnX[BTN_L] = margin + hw;
        btnX[BTN_R] = w - margin - hw;
        btnY[BTN_L] = btnY[BTN_R] = y;
        stroke.setStrokeWidth(unit * 0.03f);
    }

    // ---- input ---------------------------------------------------------------------------

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (hidden) {
            hidden = false;
            invalidate();
        }
        int action = e.getActionMasked();
        int idx = e.getActionIndex();
        switch (action) {
            case MotionEvent.ACTION_DOWN:
            case MotionEvent.ACTION_POINTER_DOWN: {
                int id = e.getPointerId(idx);
                if (id < owner.length) {
                    float x = e.getX(idx), y = e.getY(idx);
                    owner[id] = inDpad(x, y) ? OWNER_DPAD
                              : buttonAt(x, y) >= 0 ? OWNER_BUTTONS : OWNER_NONE;
                }
                break;
            }
            case MotionEvent.ACTION_POINTER_UP: {
                int id = e.getPointerId(idx);
                if (id < owner.length) owner[id] = OWNER_NONE;
                break;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                java.util.Arrays.fill(owner, OWNER_NONE);
                break;
            default:
                break;
        }
        boolean allUp = action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL;
        Set<Integer> wanted = new HashSet<>();
        for (int p = 0; p < e.getPointerCount() && !allUp; p++) {
            if (action == MotionEvent.ACTION_POINTER_UP && p == idx) continue;
            int id = e.getPointerId(p);
            if (id >= owner.length) continue;
            float x = e.getX(p), y = e.getY(p);
            if (owner[id] == OWNER_DPAD) {
                addDpadKeys(x, y, wanted);
            } else if (owner[id] == OWNER_BUTTONS) {
                int b = buttonAt(x, y);
                if (b >= 0) wanted.add(BTN_KEYS[b]);
            }
        }
        apply(wanted);
        return true;
    }

    private static final int[] ALL_KEYS = new int[4 + BTN_KEYS.length];
    static {
        ALL_KEYS[0] = KeyEvent.KEYCODE_DPAD_UP;
        ALL_KEYS[1] = KeyEvent.KEYCODE_DPAD_DOWN;
        ALL_KEYS[2] = KeyEvent.KEYCODE_DPAD_LEFT;
        ALL_KEYS[3] = KeyEvent.KEYCODE_DPAD_RIGHT;
        System.arraycopy(BTN_KEYS, 0, ALL_KEYS, 4, BTN_KEYS.length);
    }

    private void apply(Set<Integer> wanted) {
        boolean changed = false;
        for (int k : ALL_KEYS) {
            boolean want = wanted.contains(k);
            if (want != keys.isDown(k)) {
                if (want) keys.down(k); else keys.up(k);
                changed = true;
            }
        }
        if (changed) invalidate();
    }

    /** Release everything this overlay holds (focus loss / pause). */
    void reset() {
        java.util.Arrays.fill(owner, OWNER_NONE);
        invalidate();
    }

    private boolean inDpad(float x, float y) {
        float dx = x - dpadX, dy = y - dpadY;
        float r = dpadR * 1.25f; // generous hit area
        return dx * dx + dy * dy <= r * r;
    }

    private int buttonAt(float x, float y) {
        int best = -1;
        float bestD = Float.MAX_VALUE, r = btnR * 1.3f;
        for (int i = 0; i < FACE_COUNT; i++) {
            float dx = x - btnX[i], dy = y - btnY[i], d = dx * dx + dy * dy;
            if (d <= r * r && d < bestD) {
                best = i;
                bestD = d;
            }
        }
        if (best >= 0) return best;
        // shoulders: the pill plus a margin
        float hw = unit * SHOULDER_W * 0.65f, hh = unit * SHOULDER_H * 0.8f;
        for (int i = BTN_L; i <= BTN_R; i++) {
            if (Math.abs(x - btnX[i]) <= hw && Math.abs(y - btnY[i]) <= hh) return i;
        }
        return -1;
    }

    /** 8 sectors of 45°: diagonals hold two arrows. Small dead zone in the centre. */
    private void addDpadKeys(float x, float y, Set<Integer> out) {
        float dx = x - dpadX, dy = y - dpadY;
        if (dx * dx + dy * dy < (dpadR * 0.2f) * (dpadR * 0.2f)) return;
        double deg = Math.toDegrees(Math.atan2(-dy, dx)); // 0 = right, 90 = up
        if (deg < 0) deg += 360;
        int sector = (int) Math.floor((deg + 22.5) / 45.0) % 8; // 0=R 1=UR 2=U 3=UL 4=L ...
        if (sector == 7 || sector == 0 || sector == 1) out.add(KeyEvent.KEYCODE_DPAD_RIGHT);
        if (sector >= 1 && sector <= 3) out.add(KeyEvent.KEYCODE_DPAD_UP);
        if (sector >= 3 && sector <= 5) out.add(KeyEvent.KEYCODE_DPAD_LEFT);
        if (sector >= 5 && sector <= 7) out.add(KeyEvent.KEYCODE_DPAD_DOWN);
    }

    // ---- drawing -------------------------------------------------------------------------

    @Override
    protected void onDraw(Canvas c) {
        if (hidden || unit <= 0) return;

        // D-pad base
        fill.setColor(0x40FFFFFF);
        c.drawCircle(dpadX, dpadY, dpadR, fill);
        stroke.setColor(0x80FFFFFF);
        c.drawCircle(dpadX, dpadY, dpadR, stroke);
        drawArrow(c, 0, -1, KeyEvent.KEYCODE_DPAD_UP);
        drawArrow(c, 0, 1, KeyEvent.KEYCODE_DPAD_DOWN);
        drawArrow(c, -1, 0, KeyEvent.KEYCODE_DPAD_LEFT);
        drawArrow(c, 1, 0, KeyEvent.KEYCODE_DPAD_RIGHT);

        // Buttons
        for (int i = 0; i < BTN_KEYS.length; i++) {
            boolean on = keys.isDown(BTN_KEYS[i]);
            fill.setColor(on ? 0xA0FFFFFF : 0x40FFFFFF);
            if (i < FACE_COUNT) {
                c.drawCircle(btnX[i], btnY[i], btnR, fill);
                c.drawCircle(btnX[i], btnY[i], btnR, stroke);
            } else {
                float hw = unit * SHOULDER_W / 2, hh = unit * SHOULDER_H / 2;
                pill.set(btnX[i] - hw, btnY[i] - hh, btnX[i] + hw, btnY[i] + hh);
                c.drawRoundRect(pill, hh, hh, fill);
                c.drawRoundRect(pill, hh, hh, stroke);
            }
            text.setColor(on ? 0xFF202020 : 0xD0FFFFFF);
            float size = btnR * 0.6f;
            text.setTextSize(size);
            c.drawText(BTN_LABELS[i], btnX[i], btnY[i] + size * 0.35f, text);
        }
    }

    private void drawArrow(Canvas c, int ux, int uy, int keyCode) {
        float tip = dpadR * 0.85f, base = dpadR * 0.45f, half = dpadR * 0.22f;
        // perpendicular unit vector
        int px = -uy, py = ux;
        arrow.reset();
        arrow.moveTo(dpadX + ux * tip, dpadY + uy * tip);
        arrow.lineTo(dpadX + ux * base + px * half, dpadY + uy * base + py * half);
        arrow.lineTo(dpadX + ux * base - px * half, dpadY + uy * base - py * half);
        arrow.close();
        fill.setColor(keys.isDown(keyCode) ? 0xE0FFFFFF : 0x90FFFFFF);
        c.drawPath(arrow, fill);
    }
}
