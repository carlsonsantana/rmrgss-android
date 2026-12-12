package br.com.carlsonsantana.gamedev.rmrgss;

import static br.com.carlsonsantana.gamedev.rmrgss.GamepadConfig.BTN_L;
import static br.com.carlsonsantana.gamedev.rmrgss.GamepadConfig.BTN_R;
import static br.com.carlsonsantana.gamedev.rmrgss.GamepadConfig.BUTTON_COUNT;
import static br.com.carlsonsantana.gamedev.rmrgss.GamepadConfig.COUNT;
import static br.com.carlsonsantana.gamedev.rmrgss.GamepadConfig.DPAD;
import static br.com.carlsonsantana.gamedev.rmrgss.GamepadConfig.LABELS;
import static br.com.carlsonsantana.gamedev.rmrgss.GamepadConfig.SETTINGS;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.os.Build;
import android.view.DisplayCutout;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowInsets;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/**
 * On-screen gamepad drawn over the SDL surface (ADR 0009, 0017, 0020, 0022): an 8-way D-pad,
 * RPG Maker's face buttons (X Y Z over A B C), its L / R shoulder buttons and a settings (gear)
 * button. Arrows are arrow keys; each RPG Maker button presses the keyboard key the user chose
 * (default: VX Ace's keys, see GamepadConfig).
 *
 * Normal mode, multitouch: each pointer belongs to the control it went down on. A D-pad pointer
 * stays the D-pad's until lifted (its direction follows the angle even outside the pad); a
 * button pointer may slide onto another button. After each touch event the set of keys wanted
 * by all pointers is diffed against what the pad holds, and the difference goes to the
 * KeyInjector. Releasing a touch on the gear opens the layout editor.
 *
 * Edit mode (ADR 0022): no keys are sent. Dragging a control moves it (saved per orientation);
 * tapping one asks the {@link Listener} what to do with it (change key, remove).
 *
 * It takes all touches (RGSS has no touch/mouse input to forward). It hides itself while a
 * physical keyboard/gamepad is in use and comes back on the next touch.
 */
final class TouchGamepadView extends View {
    interface Listener {
        /** The gear was tapped in normal mode. */
        void onSettingsTapped();
        /** A control was tapped (not dragged) in edit mode. */
        void onControlTapped(int control);
    }

    private static final int OWNER_NONE = 0, OWNER_DPAD = 1, OWNER_BUTTONS = 2, OWNER_SETTINGS = 3;

    /** Default face button centres as (left, up) offsets in units from the bottom-right corner. */
    private static final float[][] FACE_POS = {
        {1.80f, 0.40f}, {1.08f, 0.40f}, {0.36f, 0.40f},   // A B C
        {1.80f, 1.16f}, {1.08f, 1.16f}, {0.36f, 1.16f},   // X Y Z
    };
    private static final float BTN_RADIUS = 0.32f, SETTINGS_RADIUS = 0.24f, DPAD_RADIUS = 0.95f;
    /** Shoulder buttons: pill size in units. */
    private static final float SHOULDER_W = 0.95f, SHOULDER_H = 0.42f;
    /** The game picture's aspect (640x480): the engine letterboxes it, centred. */
    private static final float GAME_ASPECT = 4f / 3f;
    /**
     * Width, in units, of the widest default bottom group (face buttons: 3 columns, or the
     * D-pad) including its margin: what a landscape side bar must hold for them to fit in it.
     */
    /** Opacity (of 255) of a control drawn over the game picture. */
    private static final int OVER_GAME_ALPHA = 150;
    private static final float CONTROLS_WIDTH = FACE_POS[0][0] + BTN_RADIUS + 0.25f + 0.05f;

    private final KeyInjector keys;
    private final GamepadConfig config;
    private Listener listener;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dashed = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path arrow = new Path();
    private final RectF pill = new RectF();
    /** Area controls may use (screen minus cutout), and where the game picture is drawn. */
    private final RectF safe = new RectF(), game = new RectF();
    private final float touchSlop;

    private float unit, margin, dpadR, btnR, setR;
    /** Control centres (index = GamepadConfig control id). */
    private final float[] cx = new float[COUNT], cy = new float[COUNT];

    /** Per pointer id (MotionEvent ids are small): which control owns it. */
    private final int[] owner = new int[32];
    /** Keys this pad currently holds through the KeyInjector. */
    private final Set<Integer> held = new HashSet<>();
    private boolean hidden, settingsPressed;

    private boolean editing;
    private int dragControl = -1;
    private float dragDX, dragDY, downX, downY;
    private boolean dragMoved;

    TouchGamepadView(Context context, KeyInjector keys, GamepadConfig config) {
        super(context);
        this.keys = keys;
        this.config = config;
        setFocusable(false); // keys must keep going to the SDL surface
        stroke.setStyle(Paint.Style.STROKE);
        dashed.setStyle(Paint.Style.STROKE);
        ring.setStyle(Paint.Style.STROKE);
        dashed.setColor(0xFFFFD54F);
        text.setTextAlign(Paint.Align.CENTER);
        text.setFakeBoldText(true);
        touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
    }

    GamepadConfig config() {
        return config;
    }

    void setListener(Listener l) {
        listener = l;
    }

    /** A physical key was used: get out of the way until the screen is touched again. */
    void hideForPhysicalInput() {
        if (!hidden && !editing) {
            hidden = true;
            invalidate();
        }
    }

    void setEditing(boolean on) {
        reset();
        editing = on;
        hidden = false;
        dragControl = -1;
        invalidate();
    }

    boolean isEditing() {
        return editing;
    }

    // ---- layout --------------------------------------------------------------------------

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        layoutControls();
    }

    /** Insets change after rotation (the cutout moves to another edge): lay out again. */
    @Override
    public WindowInsets onApplyWindowInsets(WindowInsets insets) {
        post(this::layoutControls);
        return super.onApplyWindowInsets(insets);
    }

    /**
     * Safe area for controls: the view minus the display cutout (the window covers the cutout
     * in fullscreen, ADR 0023). Fills {@link #safe}.
     */
    private void computeSafeArea(int w, int h) {
        float l = 0, t = 0, r = 0, b = 0;
        if (Build.VERSION.SDK_INT >= 28) {
            WindowInsets in = getRootWindowInsets();
            DisplayCutout cut = in == null ? null : in.getDisplayCutout();
            if (cut != null) {
                l = cut.getSafeInsetLeft();
                t = cut.getSafeInsetTop();
                r = cut.getSafeInsetRight();
                b = cut.getSafeInsetBottom();
            }
        }
        safe.set(l, t, w - r, h - b);
    }

    /**
     * Default places, then the user's saved ones for this orientation (ADR 0022, 0023).
     *
     * Size: a unit is 1/5 of the short side. In landscape the controls go in the black bars
     * beside the game picture: when the bars are wide enough (tall phones, ~19.5:9 and up)
     * the unit shrinks a little so the D-pad and the face buttons fit inside them, leaving the
     * picture clear; on squarer screens they can't fit at a usable size, so they overlap the
     * picture and are drawn fainter there.
     */
    void layoutControls() {
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        computeSafeArea(w, h);
        float sw = safe.width(), sh = safe.height();
        float shortSide = Math.min(sw, sh);
        unit = shortSide / 5f;
        computeGameRect(w, h);
        if (sw > sh) {
            float bar = Math.min(game.left - safe.left, safe.right - game.right);
            float fit = bar / CONTROLS_WIDTH;
            unit = Math.max(shortSide / 6.5f, Math.min(unit, fit));
        }
        margin = unit * 0.25f;
        dpadR = unit * DPAD_RADIUS;
        btnR = unit * BTN_RADIUS;
        setR = unit * SETTINGS_RADIUS;
        cx[DPAD] = safe.left + margin + dpadR;
        cy[DPAD] = safe.bottom - margin - dpadR;
        for (int i = 0; i < FACE_POS.length; i++) {
            cx[i] = safe.right - margin - unit * FACE_POS[i][0];
            cy[i] = safe.bottom - margin - unit * FACE_POS[i][1];
        }
        // L / R in the top corners, like real shoulder buttons, kept off the game picture:
        // in portrait just above it, in landscape at the top of the side bars.
        float hw = unit * SHOULDER_W / 2, hh = unit * SHOULDER_H / 2;
        float y = game.top - margin - hh;
        if (y < safe.top + margin + hh) y = safe.top + margin + hh;
        cx[BTN_L] = safe.left + margin + hw;
        cx[BTN_R] = safe.right - margin - hw;
        cy[BTN_L] = cy[BTN_R] = y;
        // Gear: between L and R in portrait, under L (left side bar) in landscape.
        if (sh >= sw) {
            cx[SETTINGS] = (safe.left + safe.right) / 2f;
            cy[SETTINGS] = y;
        } else {
            cx[SETTINGS] = cx[BTN_L];
            cy[SETTINGS] = y + hh + margin + setR;
        }
        String o = GamepadConfig.orientation(w, h);
        for (int i = 0; i < COUNT; i++) {
            float[] p = config.position(o, i);
            if (p != null) {
                cx[i] = p[0] * w;
                cy[i] = p[1] * h;
            }
            clamp(i);
        }
        stroke.setStrokeWidth(unit * 0.03f);
        dashed.setStrokeWidth(unit * 0.025f);
        dashed.setPathEffect(new DashPathEffect(new float[] {unit * 0.08f, unit * 0.06f}, 0));
        invalidate();
    }

    /** Where mkxp-z draws the picture: the largest centred GAME_ASPECT box (letterboxed). */
    private void computeGameRect(int w, int h) {
        float gw = Math.min(w, h * GAME_ASPECT), gh = gw / GAME_ASPECT;
        game.set((w - gw) / 2f, (h - gh) / 2f, (w + gw) / 2f, (h + gh) / 2f);
    }

    private float halfW(int c) {
        if (c == DPAD) return dpadR;
        if (c == SETTINGS) return setR;
        if (c == BTN_L || c == BTN_R) return unit * SHOULDER_W / 2;
        return btnR;
    }

    private float halfH(int c) {
        return (c == BTN_L || c == BTN_R) ? unit * SHOULDER_H / 2 : halfW(c);
    }

    /** Keep the whole control in the safe area (on screen, off the cutout). */
    private void clamp(int c) {
        float hw = halfW(c), hh = halfH(c);
        cx[c] = Math.max(safe.left + hw, Math.min(safe.right - hw, cx[c]));
        cy[c] = Math.max(safe.top + hh, Math.min(safe.bottom - hh, cy[c]));
    }

    /** Does the control cover part of the game picture? Then it is drawn fainter. */
    private boolean overGame(int c) {
        return cx[c] + halfW(c) > game.left && cx[c] - halfW(c) < game.right
                && cy[c] + halfH(c) > game.top && cy[c] - halfH(c) < game.bottom;
    }

    // ---- input ---------------------------------------------------------------------------

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (editing) {
            onEditTouch(e);
            return true;
        }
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
                    int c = controlAt(e.getX(idx), e.getY(idx), false);
                    owner[id] = c < 0 ? OWNER_NONE
                              : c == DPAD ? OWNER_DPAD
                              : c == SETTINGS ? OWNER_SETTINGS : OWNER_BUTTONS;
                }
                break;
            }
            case MotionEvent.ACTION_POINTER_UP:
            case MotionEvent.ACTION_UP: {
                int id = e.getPointerId(idx);
                if (id < owner.length && owner[id] == OWNER_SETTINGS
                        && controlAt(e.getX(idx), e.getY(idx), false) == SETTINGS
                        && listener != null) {
                    post(listener::onSettingsTapped);
                }
                if (action == MotionEvent.ACTION_UP) {
                    Arrays.fill(owner, OWNER_NONE);
                } else if (id < owner.length) {
                    owner[id] = OWNER_NONE;
                }
                break;
            }
            case MotionEvent.ACTION_CANCEL:
                Arrays.fill(owner, OWNER_NONE);
                break;
            default:
                break;
        }
        boolean allUp = action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL;
        Set<Integer> wanted = new HashSet<>();
        boolean gear = false;
        for (int p = 0; p < e.getPointerCount() && !allUp; p++) {
            if (action == MotionEvent.ACTION_POINTER_UP && p == idx) continue;
            int id = e.getPointerId(p);
            if (id >= owner.length) continue;
            float x = e.getX(p), y = e.getY(p);
            if (owner[id] == OWNER_DPAD) {
                addDpadKeys(x, y, wanted);
            } else if (owner[id] == OWNER_BUTTONS) {
                int b = controlAt(x, y, true);
                if (b >= 0) wanted.add(config.key(b));
            } else if (owner[id] == OWNER_SETTINGS) {
                gear = true;
            }
        }
        if (gear != settingsPressed) {
            settingsPressed = gear;
            invalidate();
        }
        apply(wanted);
        return true;
    }

    private void apply(Set<Integer> wanted) {
        boolean changed = false;
        for (Integer k : held.toArray(new Integer[0])) {
            if (!wanted.contains(k)) {
                keys.up(k);
                held.remove(k);
                changed = true;
            }
        }
        for (Integer k : wanted) {
            if (held.add(k)) {
                keys.down(k);
                changed = true;
            }
        }
        if (changed) invalidate();
    }

    /** Release everything this overlay holds (focus loss / pause / editor). */
    void reset() {
        Arrays.fill(owner, OWNER_NONE);
        for (Integer k : held) keys.up(k);
        held.clear();
        settingsPressed = false;
        invalidate();
    }

    private void onEditTouch(MotionEvent e) {
        float x = e.getX(), y = e.getY();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                dragControl = controlAt(x, y, false);
                if (dragControl >= 0) {
                    dragDX = cx[dragControl] - x;
                    dragDY = cy[dragControl] - y;
                }
                downX = x;
                downY = y;
                dragMoved = false;
                invalidate();
                break;
            case MotionEvent.ACTION_MOVE:
                if (dragControl < 0) break;
                if (!dragMoved && Math.hypot(x - downX, y - downY) < touchSlop) break;
                dragMoved = true;
                cx[dragControl] = x + dragDX;
                cy[dragControl] = y + dragDY;
                clamp(dragControl);
                invalidate();
                break;
            case MotionEvent.ACTION_UP: {
                int c = dragControl;
                dragControl = -1;
                invalidate();
                if (c < 0) break;
                if (dragMoved) {
                    int w = getWidth(), h = getHeight();
                    config.setPosition(GamepadConfig.orientation(w, h), c, cx[c] / w, cy[c] / h);
                } else if (listener != null) {
                    listener.onControlTapped(c);
                }
                break;
            }
            case MotionEvent.ACTION_CANCEL:
                dragControl = -1;
                layoutControls(); // drop the unsaved move
                break;
            default:
                break;
        }
    }

    /**
     * The on-screen control under (x, y), with generous hit areas; if several overlap, the
     * one whose centre is nearest relative to its size. buttonsOnly: just A..R.
     */
    private int controlAt(float x, float y, boolean buttonsOnly) {
        int best = -1;
        float bestScore = Float.MAX_VALUE;
        for (int c = 0; c < COUNT; c++) {
            if (!config.isPresent(c) || (buttonsOnly && c >= BUTTON_COUNT)) continue;
            float dx = x - cx[c], dy = y - cy[c], score;
            if (c == BTN_L || c == BTN_R) {
                score = Math.max(Math.abs(dx) / (halfW(c) * 1.3f), Math.abs(dy) / (halfH(c) * 1.6f));
            } else {
                float slack = c == DPAD ? 1.25f : 1.3f;
                score = (float) Math.hypot(dx, dy) / (halfW(c) * slack);
            }
            if (score <= 1f && score < bestScore) {
                best = c;
                bestScore = score;
            }
        }
        return best;
    }

    /** 8 sectors of 45°: diagonals hold two arrows. Small dead zone in the centre. */
    private void addDpadKeys(float x, float y, Set<Integer> out) {
        float dx = x - cx[DPAD], dy = y - cy[DPAD];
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
        if (editing) c.drawColor(0x70000000);
        stroke.setColor(0x80FFFFFF);

        for (int i = 0; i < COUNT; i++) {
            if (!config.isPresent(i)) continue;
            // Over the picture (landscape on squarer screens): fainter, so the game shows
            // through. A pressed control stays fully visible as feedback.
            boolean faint = !editing && overGame(i) && !isPressed(i);
            if (faint) {
                float pad = unit * 0.05f;
                pill.set(cx[i] - halfW(i) - pad, cy[i] - halfH(i) - pad,
                         cx[i] + halfW(i) + pad, cy[i] + halfH(i) + pad);
                c.saveLayerAlpha(pill, OVER_GAME_ALPHA);
            }
            if (i == DPAD) drawDpad(c);
            else if (i == SETTINGS) drawSettings(c);
            else drawButton(c, i);
            if (faint) c.restore();
        }

        if (editing) {
            for (int i = 0; i < COUNT; i++) {
                if (!config.isPresent(i)) continue;
                float pad = unit * 0.06f;
                pill.set(cx[i] - halfW(i) - pad, cy[i] - halfH(i) - pad,
                         cx[i] + halfW(i) + pad, cy[i] + halfH(i) + pad);
                dashed.setAlpha(i == dragControl ? 255 : 160);
                c.drawRect(pill, dashed);
            }
        }
    }

    private boolean isPressed(int i) {
        if (i == SETTINGS) return settingsPressed;
        if (i == DPAD) {
            return keys.isDown(KeyEvent.KEYCODE_DPAD_UP) || keys.isDown(KeyEvent.KEYCODE_DPAD_DOWN)
                    || keys.isDown(KeyEvent.KEYCODE_DPAD_LEFT) || keys.isDown(KeyEvent.KEYCODE_DPAD_RIGHT);
        }
        return keys.isDown(config.key(i));
    }

    private void drawDpad(Canvas c) {
        fill.setColor(0x40FFFFFF);
        c.drawCircle(cx[DPAD], cy[DPAD], dpadR, fill);
        c.drawCircle(cx[DPAD], cy[DPAD], dpadR, stroke);
        drawArrow(c, 0, -1, KeyEvent.KEYCODE_DPAD_UP);
        drawArrow(c, 0, 1, KeyEvent.KEYCODE_DPAD_DOWN);
        drawArrow(c, -1, 0, KeyEvent.KEYCODE_DPAD_LEFT);
        drawArrow(c, 1, 0, KeyEvent.KEYCODE_DPAD_RIGHT);
    }

    private void drawButton(Canvas c, int i) {
        boolean on = !editing && keys.isDown(config.key(i));
        fill.setColor(on ? 0xA0FFFFFF : 0x40FFFFFF);
        if (i == BTN_L || i == BTN_R) {
            float hw = halfW(i), hh = halfH(i);
            pill.set(cx[i] - hw, cy[i] - hh, cx[i] + hw, cy[i] + hh);
            c.drawRoundRect(pill, hh, hh, fill);
            c.drawRoundRect(pill, hh, hh, stroke);
        } else {
            c.drawCircle(cx[i], cy[i], btnR, fill);
            c.drawCircle(cx[i], cy[i], btnR, stroke);
        }
        text.setColor(on ? 0xFF202020 : 0xD0FFFFFF);
        float size = btnR * 0.6f;
        if (editing) {
            // Letter plus the key it presses.
            text.setTextSize(size * 0.85f);
            c.drawText(LABELS[i], cx[i], cy[i] - size * 0.08f, text);
            text.setTextSize(size * 0.48f);
            text.setColor(0xFFFFD54F);
            c.drawText(GamepadConfig.shortKeyName(config.key(i)), cx[i], cy[i] + size * 0.62f, text);
        } else {
            text.setTextSize(size);
            c.drawText(LABELS[i], cx[i], cy[i] + size * 0.35f, text);
        }
    }

    /** A gear: ring with 8 teeth and a hole. */
    private void drawSettings(Canvas c) {
        float x = cx[SETTINGS], y = cy[SETTINGS];
        boolean on = settingsPressed || editing;
        fill.setColor(on ? 0xA0FFFFFF : 0x40FFFFFF);
        c.drawCircle(x, y, setR, fill);
        c.drawCircle(x, y, setR, stroke);
        int ink = on ? 0xFF202020 : 0xD0FFFFFF;
        float rOut = setR * 0.62f, rIn = setR * 0.46f, tooth = setR * 0.13f;
        fill.setColor(ink);
        arrow.reset();
        for (int t = 0; t < 8; t++) {
            double a = Math.PI / 4 * t;
            float cs = (float) Math.cos(a), sn = (float) Math.sin(a);
            float px = -sn * tooth, py = cs * tooth;
            arrow.moveTo(x + cs * rIn + px, y + sn * rIn + py);
            arrow.lineTo(x + cs * rOut + px, y + sn * rOut + py);
            arrow.lineTo(x + cs * rOut - px, y + sn * rOut - py);
            arrow.lineTo(x + cs * rIn - px, y + sn * rIn - py);
            arrow.close();
        }
        c.drawPath(arrow, fill);
        float hole = setR * 0.2f;
        ring.setColor(ink);
        ring.setStrokeWidth(rIn - hole);
        c.drawCircle(x, y, (rIn + hole) / 2, ring);
    }

    private void drawArrow(Canvas c, int ux, int uy, int keyCode) {
        float tip = dpadR * 0.85f, base = dpadR * 0.45f, half = dpadR * 0.22f;
        float x = cx[DPAD], y = cy[DPAD];
        // perpendicular unit vector
        int px = -uy, py = ux;
        arrow.reset();
        arrow.moveTo(x + ux * tip, y + uy * tip);
        arrow.lineTo(x + ux * base + px * half, y + uy * base + py * half);
        arrow.lineTo(x + ux * base - px * half, y + uy * base - py * half);
        arrow.close();
        fill.setColor(!editing && keys.isDown(keyCode) ? 0xE0FFFFFF : 0x90FFFFFF);
        c.drawPath(arrow, fill);
    }
}
