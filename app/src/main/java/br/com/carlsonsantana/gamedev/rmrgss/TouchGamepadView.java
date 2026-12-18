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
 * On-screen gamepad drawn over the SDL surface (ADR 0009, 0017, 0020, 0022): an
 * 8-way D-pad, RPG Maker's face buttons (X Y Z over A B C), its L / R shoulder
 * buttons and a settings (gear) button. Arrows are arrow keys; each RPG Maker
 * button presses the keyboard key the user chose (default: VX Ace's keys, see
 * GamepadConfig).
 *
 * Normal mode, multitouch: each pointer belongs to the control it went down on.
 * A D-pad pointer stays the D-pad's until lifted (its direction follows the
 * angle even outside the pad); a button pointer may slide onto another button.
 * After each touch event the set of keys wanted by all pointers is diffed
 * against what the pad holds, and the difference goes to the KeyInjector.
 * Releasing a touch on the gear opens the layout editor.
 *
 * Edit mode (ADR 0022): no keys are sent. Dragging a control moves it (saved
 * per orientation); tapping one asks the {@link Listener} what to do with it
 * (change key, remove).
 *
 * It takes all touches (RGSS has no touch/mouse input to forward). It hides
 * itself while a physical keyboard/gamepad is in use and comes back on the next
 * touch.
 */
final class TouchGamepadView extends View {
    /** What the pad tells the editor. */
    interface Listener {
        /** The gear was tapped in normal mode. */
        void onSettingsTapped();

        /**
         * A control was tapped (not dragged) in edit mode.
         *
         * @param control a control, 0 to {@link GamepadConfig#COUNT} - 1
         */
        void onControlTapped(int control);
    }

    /** Pointer owner: none (went down on no control). */
    private static final int OWNER_NONE = 0;
    /** Pointer owner: the D-pad. */
    private static final int OWNER_DPAD = 1;
    /** Pointer owner: the buttons (it may slide from one to another). */
    private static final int OWNER_BUTTONS = 2;
    /** Pointer owner: the gear. */
    private static final int OWNER_SETTINGS = 3;
    /** Pointer ids tracked (MotionEvent ids are small). */
    private static final int MAX_POINTERS = 32;

    /**
     * Default face button centres as (left, up) offsets in units from the
     * bottom-right corner.
     */
    private static final float[][] FACE_POS = {
        {1.80f, 0.40f}, {1.08f, 0.40f}, {0.36f, 0.40f},   // A B C
        {1.80f, 1.16f}, {1.08f, 1.16f}, {0.36f, 1.16f},   // X Y Z
    };
    /** Face button radius, in units. */
    private static final float BTN_RADIUS = 0.32f;
    /** Gear radius, in units. */
    private static final float SETTINGS_RADIUS = 0.24f;
    /** D-pad radius, in units. */
    private static final float DPAD_RADIUS = 0.95f;
    /** Shoulder buttons: pill width in units. */
    private static final float SHOULDER_W = 0.95f;
    /** Shoulder buttons: pill height in units. */
    private static final float SHOULDER_H = 0.42f;
    /** Space between the controls and the screen edges, in units. */
    private static final float MARGIN = 0.25f;
    /**
     * The game picture's aspect (640x480): the engine letterboxes it, centred.
     */
    private static final float GAME_ASPECT = 4f / 3f;
    /**
     * Width, in units, of the widest default bottom group (face buttons: 3
     * columns, or the D-pad) including its margin: what a landscape side bar
     * must hold for them to fit in it.
     */
    private static final float CONTROLS_WIDTH =
            FACE_POS[0][0] + BTN_RADIUS + MARGIN + 0.05f;
    /** A unit is this fraction of the safe area's short side... */
    private static final float UNITS_PER_SHORT_SIDE = 5f;
    /** ...but in landscape it may shrink down to this one, to fit the bars. */
    private static final float MIN_UNITS_PER_SHORT_SIDE = 6.5f;
    /** Opacity (of 255) of a control drawn over the game picture. */
    private static final int OVER_GAME_ALPHA = 150;
    /** Extra room around a faint control's layer, in units. */
    private static final float FAINT_PAD = 0.05f;

    /** Control outline width, in units. */
    private static final float STROKE_WIDTH = 0.03f;
    /** Edit mode frame: line width, in units. */
    private static final float DASH_WIDTH = 0.025f;
    /** Edit mode frame: dash length, in units. */
    private static final float DASH_ON = 0.08f;
    /** Edit mode frame: gap length, in units. */
    private static final float DASH_OFF = 0.06f;
    /** Edit mode frame: distance from the control, in units. */
    private static final float FRAME_PAD = 0.06f;
    /** Edit mode frame opacity (of 255) of the control being dragged. */
    private static final int FRAME_ALPHA_DRAGGED = 255;
    /** Edit mode frame opacity (of 255) of the other controls. */
    private static final int FRAME_ALPHA = 160;

    /** Hit area of the shoulder buttons: width, relative to the pill. */
    private static final float SHOULDER_HIT_X = 1.3f;
    /** Hit area of the shoulder buttons: height, relative to the pill. */
    private static final float SHOULDER_HIT_Y = 1.6f;
    /** Hit area of the D-pad, relative to its radius. */
    private static final float DPAD_HIT = 1.25f;
    /** Hit area of round buttons, relative to their radius. */
    private static final float BUTTON_HIT = 1.3f;
    /** D-pad dead zone, relative to its radius. */
    private static final float DPAD_DEAD_ZONE = 0.2f;

    /** A full turn, in degrees. */
    private static final double FULL_TURN_DEG = 360.0;
    /** D-pad sectors: 8 directions. */
    private static final int SECTORS = 8;
    /** Size of a D-pad sector, in degrees. */
    private static final double SECTOR_DEG = FULL_TURN_DEG / SECTORS;
    /** Sector: right. */
    private static final int SECTOR_RIGHT = 0;
    /** Sector: up and right. */
    private static final int SECTOR_UP_RIGHT = 1;
    /** Sector: up and left. */
    private static final int SECTOR_UP_LEFT = 3;
    /** Sector: down and left. */
    private static final int SECTOR_DOWN_LEFT = 5;
    /** Sector: down and right. */
    private static final int SECTOR_DOWN_RIGHT = 7;

    /** Edit mode: dims the game behind the controls. */
    private static final int COLOR_EDIT_DIM = 0x70000000;
    /** Control outline. */
    private static final int COLOR_OUTLINE = 0x80FFFFFF;
    /** Control fill. */
    private static final int COLOR_FILL = 0x40FFFFFF;
    /** Control fill while pressed. */
    private static final int COLOR_FILL_PRESSED = 0xA0FFFFFF;
    /** Label / gear colour. */
    private static final int COLOR_INK = 0xD0FFFFFF;
    /** Label / gear colour while pressed. */
    private static final int COLOR_INK_PRESSED = 0xFF202020;
    /** Edit mode: frames and key names. */
    private static final int COLOR_HIGHLIGHT = 0xFFFFD54F;
    /** D-pad arrow. */
    private static final int COLOR_ARROW = 0x90FFFFFF;
    /** D-pad arrow while pressed. */
    private static final int COLOR_ARROW_PRESSED = 0xE0FFFFFF;

    /** Button label size, relative to the button radius. */
    private static final float LABEL_SIZE = 0.6f;
    /** Label baseline below the centre, relative to the label size. */
    private static final float LABEL_BASELINE = 0.35f;
    /** Edit mode: label size, relative to the normal label size. */
    private static final float EDIT_LABEL_SIZE = 0.85f;
    /** Edit mode: label baseline above the centre, relative to label size. */
    private static final float EDIT_LABEL_BASELINE = 0.08f;
    /** Edit mode: key name size, relative to the normal label size. */
    private static final float KEY_NAME_SIZE = 0.48f;
    /** Edit mode: key name baseline below centre, relative to label size. */
    private static final float KEY_NAME_BASELINE = 0.62f;

    /** Gear teeth. */
    private static final int GEAR_TEETH = 8;
    /** Gear: outer radius of the teeth, relative to the button radius. */
    private static final float GEAR_OUTER = 0.62f;
    /** Gear: radius of the ring, relative to the button radius. */
    private static final float GEAR_INNER = 0.46f;
    /** Gear: half width of a tooth, relative to the button radius. */
    private static final float GEAR_TOOTH = 0.13f;
    /** Gear: radius of the hole, relative to the button radius. */
    private static final float GEAR_HOLE = 0.2f;

    /** D-pad arrow: tip distance from the centre, relative to the radius. */
    private static final float ARROW_TIP = 0.85f;
    /** D-pad arrow: base distance from the centre, relative to the radius. */
    private static final float ARROW_BASE = 0.45f;
    /** D-pad arrow: half the base width, relative to the radius. */
    private static final float ARROW_HALF = 0.22f;

    /** Holds the presses long enough for mkxp-z. */
    private final KeyInjector keys;
    /** The player's setup: keys, controls on screen, positions. */
    private final GamepadConfig config;
    /** The editor; null until set. */
    private Listener listener;
    /** Fills of controls and arrows. */
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    /** Control outlines. */
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    /** Edit mode frames. */
    private final Paint dashed = new Paint(Paint.ANTI_ALIAS_FLAG);
    /** The gear's ring. */
    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    /** Button labels. */
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    /** Scratch path: arrows and gear teeth. */
    private final Path arrow = new Path();
    /** Scratch rectangle: pills, layers, frames. */
    private final RectF pill = new RectF();
    /** Area controls may use: the screen minus the cutout. */
    private final RectF safe = new RectF();
    /** Where the game picture is drawn. */
    private final RectF game = new RectF();
    /** How far a touch moves before it is a drag, in pixels. */
    private final float touchSlop;

    /** Size unit of the controls, in pixels. */
    private float unit;
    /** Space between the controls and the edges, in pixels. */
    private float margin;
    /** D-pad radius, in pixels. */
    private float dpadR;
    /** Face button radius, in pixels. */
    private float btnR;
    /** Gear radius, in pixels. */
    private float setR;
    /** Control centres, x (index = GamepadConfig control id). */
    private final float[] cx = new float[COUNT];
    /** Control centres, y (index = GamepadConfig control id). */
    private final float[] cy = new float[COUNT];

    /** Per pointer id: which control owns it. */
    private final int[] owner = new int[MAX_POINTERS];
    /** Keys this pad currently holds through the KeyInjector. */
    private final Set<Integer> held = new HashSet<>();
    /** Hidden while a physical keyboard / gamepad is in use. */
    private boolean hidden;
    /** The gear is being touched. */
    private boolean settingsPressed;

    /** Edit mode (ADR 0022). */
    private boolean editing;
    /** Edit mode: the control being dragged, or -1. */
    private int dragControl = -1;
    /** Edit mode: offset from the touch to the dragged control's centre, x. */
    private float dragDX;
    /** Edit mode: offset from the touch to the dragged control's centre, y. */
    private float dragDY;
    /** Edit mode: where the touch went down, x. */
    private float downX;
    /** Edit mode: where the touch went down, y. */
    private float downY;
    /** Edit mode: the touch moved past the slop: a drag, not a tap. */
    private boolean dragMoved;

    /**
     * Builds the pad, in normal mode.
     *
     * @param context the activity
     * @param injector holds the presses long enough for mkxp-z
     * @param cfg the player's setup
     */
    TouchGamepadView(final Context context, final KeyInjector injector,
            final GamepadConfig cfg) {
        super(context);
        this.keys = injector;
        this.config = cfg;
        // Keys must keep going to the SDL surface.
        setFocusable(false);
        stroke.setStyle(Paint.Style.STROKE);
        dashed.setStyle(Paint.Style.STROKE);
        ring.setStyle(Paint.Style.STROKE);
        dashed.setColor(COLOR_HIGHLIGHT);
        text.setTextAlign(Paint.Align.CENTER);
        text.setFakeBoldText(true);
        touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
    }

    /**
     * The player's setup.
     *
     * @return the config this pad uses
     */
    GamepadConfig config() {
        return config;
    }

    /**
     * Sets who hears about gear taps and edit mode taps.
     *
     * @param l the editor
     */
    void setListener(final Listener l) {
        listener = l;
    }

    /**
     * A physical key was used: get out of the way until the screen is touched
     * again.
     */
    void hideForPhysicalInput() {
        if (!hidden && !editing) {
            hidden = true;
            invalidate();
        }
    }

    /**
     * Enters or leaves edit mode, releasing every press.
     *
     * @param on true for edit mode
     */
    void setEditing(final boolean on) {
        reset();
        editing = on;
        hidden = false;
        dragControl = -1;
        invalidate();
    }

    /**
     * Whether the pad is in edit mode.
     *
     * @return true in edit mode
     */
    boolean isEditing() {
        return editing;
    }

    // ---- layout -------------------------------------------------------------

    @Override
    protected void onSizeChanged(final int w, final int h, final int oldw,
            final int oldh) {
        layoutControls();
    }

    /**
     * Insets change after rotation (the cutout moves to another edge): lay out
     * again.
     *
     * @param insets the new insets
     * @return the insets, as View handles them
     */
    @Override
    public WindowInsets onApplyWindowInsets(final WindowInsets insets) {
        post(this::layoutControls);
        return super.onApplyWindowInsets(insets);
    }

    /**
     * Safe area for controls: the view minus the display cutout (the window
     * covers the cutout in fullscreen, ADR 0023). Fills {@link #safe}.
     *
     * @param w the view width
     * @param h the view height
     */
    private void computeSafeArea(final int w, final int h) {
        float l = 0;
        float t = 0;
        float r = 0;
        float b = 0;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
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
     * Default places, then the user's saved ones for this orientation
     * (ADR 0022, 0023).
     *
     * Size: a unit is 1/5 of the short side. In landscape the controls go in
     * the black bars beside the game picture: when the bars are wide enough
     * (tall phones, ~19.5:9 and up) the unit shrinks a little so the D-pad and
     * the face buttons fit inside them, leaving the picture clear; on squarer
     * screens they can't fit at a usable size, so they overlap the picture and
     * are drawn fainter there.
     */
    void layoutControls() {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) {
            return;
        }
        computeSafeArea(w, h);
        float sw = safe.width();
        float sh = safe.height();
        float shortSide = Math.min(sw, sh);
        unit = shortSide / UNITS_PER_SHORT_SIDE;
        computeGameRect(w, h);
        if (sw > sh) {
            float bar = Math.min(game.left - safe.left,
                    safe.right - game.right);
            float fit = bar / CONTROLS_WIDTH;
            unit = Math.max(shortSide / MIN_UNITS_PER_SHORT_SIDE,
                    Math.min(unit, fit));
        }
        margin = unit * MARGIN;
        dpadR = unit * DPAD_RADIUS;
        btnR = unit * BTN_RADIUS;
        setR = unit * SETTINGS_RADIUS;
        cx[DPAD] = safe.left + margin + dpadR;
        cy[DPAD] = safe.bottom - margin - dpadR;
        for (int i = 0; i < FACE_POS.length; i++) {
            cx[i] = safe.right - margin - unit * FACE_POS[i][0];
            cy[i] = safe.bottom - margin - unit * FACE_POS[i][1];
        }
        // L / R in the top corners, like real shoulder buttons, kept off the
        // game picture: in portrait just above it, in landscape at the top of
        // the side bars.
        float hw = unit * SHOULDER_W / 2;
        float hh = unit * SHOULDER_H / 2;
        float y = game.top - margin - hh;
        if (y < safe.top + margin + hh) {
            y = safe.top + margin + hh;
        }
        cx[BTN_L] = safe.left + margin + hw;
        cx[BTN_R] = safe.right - margin - hw;
        cy[BTN_L] = y;
        cy[BTN_R] = y;
        // Gear: between L and R in portrait, under L (left side bar) in
        // landscape.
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
        stroke.setStrokeWidth(unit * STROKE_WIDTH);
        dashed.setStrokeWidth(unit * DASH_WIDTH);
        dashed.setPathEffect(new DashPathEffect(
                new float[] {unit * DASH_ON, unit * DASH_OFF}, 0));
        invalidate();
    }

    /**
     * Where mkxp-z draws the picture: the largest centred GAME_ASPECT box
     * (letterboxed). Fills {@link #game}.
     *
     * @param w the view width
     * @param h the view height
     */
    private void computeGameRect(final int w, final int h) {
        float gw = Math.min(w, h * GAME_ASPECT);
        float gh = gw / GAME_ASPECT;
        game.set((w - gw) / 2f, (h - gh) / 2f, (w + gw) / 2f, (h + gh) / 2f);
    }

    /**
     * Half the width of a control.
     *
     * @param c a control
     * @return the half width, in pixels
     */
    private float halfW(final int c) {
        if (c == DPAD) {
            return dpadR;
        }
        if (c == SETTINGS) {
            return setR;
        }
        if (c == BTN_L || c == BTN_R) {
            return unit * SHOULDER_W / 2;
        }
        return btnR;
    }

    /**
     * Half the height of a control.
     *
     * @param c a control
     * @return the half height, in pixels
     */
    private float halfH(final int c) {
        if (c == BTN_L || c == BTN_R) {
            return unit * SHOULDER_H / 2;
        }
        return halfW(c);
    }

    /**
     * Keep the whole control in the safe area (on screen, off the cutout).
     *
     * @param c a control
     */
    private void clamp(final int c) {
        float hw = halfW(c);
        float hh = halfH(c);
        cx[c] = Math.max(safe.left + hw, Math.min(safe.right - hw, cx[c]));
        cy[c] = Math.max(safe.top + hh, Math.min(safe.bottom - hh, cy[c]));
    }

    /**
     * Does the control cover part of the game picture? Then it is drawn
     * fainter.
     *
     * @param c a control
     * @return true if it overlaps the picture
     */
    private boolean overGame(final int c) {
        return cx[c] + halfW(c) > game.left && cx[c] - halfW(c) < game.right
                && cy[c] + halfH(c) > game.top
                && cy[c] - halfH(c) < game.bottom;
    }

    // ---- input --------------------------------------------------------------

    @Override
    public boolean onTouchEvent(final MotionEvent e) {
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
        int id = e.getPointerId(idx);
        switch (action) {
            case MotionEvent.ACTION_DOWN:
            case MotionEvent.ACTION_POINTER_DOWN:
                if (id < owner.length) {
                    int c = controlAt(e.getX(idx), e.getY(idx), false);
                    owner[id] = ownerOf(c);
                }
                break;
            case MotionEvent.ACTION_POINTER_UP:
            case MotionEvent.ACTION_UP:
                if (id < owner.length && owner[id] == OWNER_SETTINGS
                        && controlAt(e.getX(idx), e.getY(idx), false)
                                == SETTINGS) {
                    post(() -> performClick());
                }
                if (action == MotionEvent.ACTION_UP) {
                    Arrays.fill(owner, OWNER_NONE);
                } else if (id < owner.length) {
                    owner[id] = OWNER_NONE;
                }
                break;
            case MotionEvent.ACTION_CANCEL:
                Arrays.fill(owner, OWNER_NONE);
                break;
            default:
                break;
        }
        boolean allUp = action == MotionEvent.ACTION_UP
                || action == MotionEvent.ACTION_CANCEL;
        Set<Integer> wanted = new HashSet<>();
        boolean gear = false;
        for (int p = 0; p < e.getPointerCount() && !allUp; p++) {
            if (action == MotionEvent.ACTION_POINTER_UP && p == idx) {
                continue;
            }
            int pid = e.getPointerId(p);
            if (pid >= owner.length) {
                continue;
            }
            float x = e.getX(p);
            float y = e.getY(p);
            if (owner[pid] == OWNER_DPAD) {
                addDpadKeys(x, y, wanted);
            } else if (owner[pid] == OWNER_BUTTONS) {
                int b = controlAt(x, y, true);
                if (b >= 0) {
                    wanted.add(config.key(b));
                }
            } else if (owner[pid] == OWNER_SETTINGS) {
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

    /**
     * Opens the layout editor: a tap on the gear, or an accessibility
     * service's click on the pad (its only button-like action).
     *
     * @return true: the click was handled
     */
    @Override
    public boolean performClick() {
        super.performClick();
        if (listener != null) {
            listener.onSettingsTapped();
        }
        return true;
    }

    /**
     * Which owner a pointer that went down on a control gets.
     *
     * @param c the control, or -1 for none
     * @return one of the OWNER_* values
     */
    private static int ownerOf(final int c) {
        if (c < 0) {
            return OWNER_NONE;
        }
        if (c == DPAD) {
            return OWNER_DPAD;
        }
        if (c == SETTINGS) {
            return OWNER_SETTINGS;
        }
        return OWNER_BUTTONS;
    }

    /**
     * Presses the wanted keys and releases the others this pad holds.
     *
     * @param wanted the keys all pointers want down
     */
    private void apply(final Set<Integer> wanted) {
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
        if (changed) {
            invalidate();
        }
    }

    /** Release everything this overlay holds (focus loss / pause / editor). */
    void reset() {
        Arrays.fill(owner, OWNER_NONE);
        for (Integer k : held) {
            keys.up(k);
        }
        held.clear();
        settingsPressed = false;
        invalidate();
    }

    /**
     * Edit mode touches: drag a control to move it, tap it to ask the editor.
     *
     * @param e the touch event
     */
    private void onEditTouch(final MotionEvent e) {
        float x = e.getX();
        float y = e.getY();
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
                if (dragControl < 0) {
                    break;
                }
                if (!dragMoved
                        && Math.hypot(x - downX, y - downY) < touchSlop) {
                    break;
                }
                dragMoved = true;
                cx[dragControl] = x + dragDX;
                cy[dragControl] = y + dragDY;
                clamp(dragControl);
                invalidate();
                break;
            case MotionEvent.ACTION_UP:
                endEditTouch();
                break;
            case MotionEvent.ACTION_CANCEL:
                dragControl = -1;
                // Drop the unsaved move.
                layoutControls();
                break;
            default:
                break;
        }
    }

    /** Edit mode touch lifted: save the move, or report the tap. */
    private void endEditTouch() {
        int c = dragControl;
        dragControl = -1;
        invalidate();
        if (c < 0) {
            return;
        }
        if (dragMoved) {
            int w = getWidth();
            int h = getHeight();
            config.setPosition(GamepadConfig.orientation(w, h), c, cx[c] / w,
                    cy[c] / h);
        } else if (listener != null) {
            listener.onControlTapped(c);
        }
    }

    /**
     * The on-screen control under (x, y), with generous hit areas; if several
     * overlap, the one whose centre is nearest relative to its size.
     *
     * @param x the touch x
     * @param y the touch y
     * @param buttonsOnly just A..R
     * @return the control, or -1 if none
     */
    private int controlAt(final float x, final float y,
            final boolean buttonsOnly) {
        int best = -1;
        float bestScore = Float.MAX_VALUE;
        for (int c = 0; c < COUNT; c++) {
            if (!config.isPresent(c) || (buttonsOnly && c >= BUTTON_COUNT)) {
                continue;
            }
            float dx = x - cx[c];
            float dy = y - cy[c];
            float score;
            if (c == BTN_L || c == BTN_R) {
                score = Math.max(Math.abs(dx) / (halfW(c) * SHOULDER_HIT_X),
                        Math.abs(dy) / (halfH(c) * SHOULDER_HIT_Y));
            } else {
                float slack = c == DPAD ? DPAD_HIT : BUTTON_HIT;
                score = (float) Math.hypot(dx, dy) / (halfW(c) * slack);
            }
            if (score <= 1f && score < bestScore) {
                best = c;
                bestScore = score;
            }
        }
        return best;
    }

    /**
     * 8 sectors of 45°: diagonals hold two arrows. Small dead zone in the
     * centre.
     *
     * @param x the touch x
     * @param y the touch y
     * @param out receives the arrow keys
     */
    private void addDpadKeys(final float x, final float y,
            final Set<Integer> out) {
        float dx = x - cx[DPAD];
        float dy = y - cy[DPAD];
        float dead = dpadR * DPAD_DEAD_ZONE;
        if (dx * dx + dy * dy < dead * dead) {
            return;
        }
        // 0 = right, 90 = up.
        double deg = Math.toDegrees(Math.atan2(-dy, dx));
        if (deg < 0) {
            deg += FULL_TURN_DEG;
        }
        // 0=R 1=UR 2=U 3=UL 4=L ...
        int sector = (int) Math.floor((deg + SECTOR_DEG / 2) / SECTOR_DEG)
                % SECTORS;
        if (sector == SECTOR_DOWN_RIGHT || sector == SECTOR_RIGHT
                || sector == SECTOR_UP_RIGHT) {
            out.add(KeyEvent.KEYCODE_DPAD_RIGHT);
        }
        if (sector >= SECTOR_UP_RIGHT && sector <= SECTOR_UP_LEFT) {
            out.add(KeyEvent.KEYCODE_DPAD_UP);
        }
        if (sector >= SECTOR_UP_LEFT && sector <= SECTOR_DOWN_LEFT) {
            out.add(KeyEvent.KEYCODE_DPAD_LEFT);
        }
        if (sector >= SECTOR_DOWN_LEFT && sector <= SECTOR_DOWN_RIGHT) {
            out.add(KeyEvent.KEYCODE_DPAD_DOWN);
        }
    }

    // ---- drawing ------------------------------------------------------------

    @Override
    protected void onDraw(final Canvas c) {
        if (hidden || unit <= 0) {
            return;
        }
        if (editing) {
            c.drawColor(COLOR_EDIT_DIM);
        }
        stroke.setColor(COLOR_OUTLINE);

        for (int i = 0; i < COUNT; i++) {
            if (!config.isPresent(i)) {
                continue;
            }
            // Over the picture (landscape on squarer screens): fainter, so the
            // game shows through. A pressed control stays fully visible as
            // feedback.
            boolean faint = !editing && overGame(i) && !isPressed(i);
            if (faint) {
                float pad = unit * FAINT_PAD;
                pill.set(cx[i] - halfW(i) - pad, cy[i] - halfH(i) - pad,
                         cx[i] + halfW(i) + pad, cy[i] + halfH(i) + pad);
                c.saveLayerAlpha(pill, OVER_GAME_ALPHA);
            }
            if (i == DPAD) {
                drawDpad(c);
            } else if (i == SETTINGS) {
                drawSettings(c);
            } else {
                drawButton(c, i);
            }
            if (faint) {
                c.restore();
            }
        }

        if (editing) {
            for (int i = 0; i < COUNT; i++) {
                if (!config.isPresent(i)) {
                    continue;
                }
                float pad = unit * FRAME_PAD;
                pill.set(cx[i] - halfW(i) - pad, cy[i] - halfH(i) - pad,
                         cx[i] + halfW(i) + pad, cy[i] + halfH(i) + pad);
                dashed.setAlpha(i == dragControl
                        ? FRAME_ALPHA_DRAGGED : FRAME_ALPHA);
                c.drawRect(pill, dashed);
            }
        }
    }

    /**
     * Whether a control is being pressed.
     *
     * @param i a control
     * @return true if it is pressed (for the D-pad: any arrow)
     */
    private boolean isPressed(final int i) {
        if (i == SETTINGS) {
            return settingsPressed;
        }
        if (i == DPAD) {
            return keys.isDown(KeyEvent.KEYCODE_DPAD_UP)
                    || keys.isDown(KeyEvent.KEYCODE_DPAD_DOWN)
                    || keys.isDown(KeyEvent.KEYCODE_DPAD_LEFT)
                    || keys.isDown(KeyEvent.KEYCODE_DPAD_RIGHT);
        }
        return keys.isDown(config.key(i));
    }

    /**
     * Draws the D-pad: a disc with four arrows.
     *
     * @param c the canvas
     */
    private void drawDpad(final Canvas c) {
        fill.setColor(COLOR_FILL);
        c.drawCircle(cx[DPAD], cy[DPAD], dpadR, fill);
        c.drawCircle(cx[DPAD], cy[DPAD], dpadR, stroke);
        drawArrow(c, 0, -1, KeyEvent.KEYCODE_DPAD_UP);
        drawArrow(c, 0, 1, KeyEvent.KEYCODE_DPAD_DOWN);
        drawArrow(c, -1, 0, KeyEvent.KEYCODE_DPAD_LEFT);
        drawArrow(c, 1, 0, KeyEvent.KEYCODE_DPAD_RIGHT);
    }

    /**
     * Draws a button: round, or a pill for L / R, with its letter (and in
     * edit mode the key it presses).
     *
     * @param c the canvas
     * @param i a button
     */
    private void drawButton(final Canvas c, final int i) {
        boolean on = !editing && keys.isDown(config.key(i));
        fill.setColor(on ? COLOR_FILL_PRESSED : COLOR_FILL);
        if (i == BTN_L || i == BTN_R) {
            float hw = halfW(i);
            float hh = halfH(i);
            pill.set(cx[i] - hw, cy[i] - hh, cx[i] + hw, cy[i] + hh);
            c.drawRoundRect(pill, hh, hh, fill);
            c.drawRoundRect(pill, hh, hh, stroke);
        } else {
            c.drawCircle(cx[i], cy[i], btnR, fill);
            c.drawCircle(cx[i], cy[i], btnR, stroke);
        }
        text.setColor(on ? COLOR_INK_PRESSED : COLOR_INK);
        float size = btnR * LABEL_SIZE;
        if (editing) {
            // Letter plus the key it presses.
            text.setTextSize(size * EDIT_LABEL_SIZE);
            c.drawText(LABELS[i], cx[i], cy[i] - size * EDIT_LABEL_BASELINE,
                    text);
            text.setTextSize(size * KEY_NAME_SIZE);
            text.setColor(COLOR_HIGHLIGHT);
            c.drawText(GamepadConfig.shortKeyName(config.key(i)), cx[i],
                    cy[i] + size * KEY_NAME_BASELINE, text);
        } else {
            text.setTextSize(size);
            c.drawText(LABELS[i], cx[i], cy[i] + size * LABEL_BASELINE, text);
        }
    }

    /**
     * A gear: ring with 8 teeth and a hole.
     *
     * @param c the canvas
     */
    private void drawSettings(final Canvas c) {
        float x = cx[SETTINGS];
        float y = cy[SETTINGS];
        boolean on = settingsPressed || editing;
        fill.setColor(on ? COLOR_FILL_PRESSED : COLOR_FILL);
        c.drawCircle(x, y, setR, fill);
        c.drawCircle(x, y, setR, stroke);
        int ink = on ? COLOR_INK_PRESSED : COLOR_INK;
        float rOut = setR * GEAR_OUTER;
        float rIn = setR * GEAR_INNER;
        float tooth = setR * GEAR_TOOTH;
        fill.setColor(ink);
        arrow.reset();
        for (int t = 0; t < GEAR_TEETH; t++) {
            double a = 2 * Math.PI / GEAR_TEETH * t;
            float cs = (float) Math.cos(a);
            float sn = (float) Math.sin(a);
            float px = -sn * tooth;
            float py = cs * tooth;
            arrow.moveTo(x + cs * rIn + px, y + sn * rIn + py);
            arrow.lineTo(x + cs * rOut + px, y + sn * rOut + py);
            arrow.lineTo(x + cs * rOut - px, y + sn * rOut - py);
            arrow.lineTo(x + cs * rIn - px, y + sn * rIn - py);
            arrow.close();
        }
        c.drawPath(arrow, fill);
        float hole = setR * GEAR_HOLE;
        ring.setColor(ink);
        ring.setStrokeWidth(rIn - hole);
        c.drawCircle(x, y, (rIn + hole) / 2, ring);
    }

    /**
     * Draws one D-pad arrow, brighter while its key is down.
     *
     * @param c the canvas
     * @param ux the arrow's direction, x (-1, 0 or 1)
     * @param uy the arrow's direction, y (-1, 0 or 1; down is positive)
     * @param keyCode the arrow key it presses
     */
    private void drawArrow(final Canvas c, final int ux, final int uy,
            final int keyCode) {
        float tip = dpadR * ARROW_TIP;
        float base = dpadR * ARROW_BASE;
        float half = dpadR * ARROW_HALF;
        float x = cx[DPAD];
        float y = cy[DPAD];
        // Perpendicular unit vector.
        int px = -uy;
        int py = ux;
        arrow.reset();
        arrow.moveTo(x + ux * tip, y + uy * tip);
        arrow.lineTo(x + ux * base + px * half, y + uy * base + py * half);
        arrow.lineTo(x + ux * base - px * half, y + uy * base - py * half);
        arrow.close();
        fill.setColor(!editing && keys.isDown(keyCode)
                ? COLOR_ARROW_PRESSED : COLOR_ARROW);
        c.drawPath(arrow, fill);
    }
}
