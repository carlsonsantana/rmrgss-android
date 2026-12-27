package br.com.carlsonsantana.gamedev.rmrgss;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PointF;
import android.graphics.RectF;
import android.os.Build;
import android.view.DisplayCutout;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowInsets;

import java.util.Arrays;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.Map;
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
    /** Pointer ids tracked (MotionEvent ids are small). */
    private static final int MAX_POINTERS = 32;

    /** The face buttons, in the order of {@link #FACE_POS}. */
    private static final GamepadControl[] FACE_BUTTONS = {
        GamepadControl.BTN_A, GamepadControl.BTN_B, GamepadControl.BTN_C,
        GamepadControl.BTN_X, GamepadControl.BTN_Y, GamepadControl.BTN_Z,
    };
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
    /** D-pad radius, in pixels. */
    private float dpadR;
    /** Face button radius, in pixels. */
    private float btnR;
    /** Gear radius, in pixels. */
    private float setR;
    /** Control centres, in pixels. */
    private final Map<GamepadControl, PointF> centres =
            new EnumMap<>(GamepadControl.class);

    /** Per pointer id: which control owns it. */
    private final Owner[] owner = new Owner[MAX_POINTERS];
    /** Keys this pad currently holds through the KeyInjector. */
    private final Set<Integer> held = new HashSet<>();
    /** Hidden while a physical keyboard / gamepad is in use. */
    private boolean hidden;
    /** The gear is being touched. */
    private boolean settingsPressed;

    /** Edit mode (ADR 0022). */
    private boolean editing;
    /** Edit mode: the control being dragged, or null. */
    private GamepadControl dragControl;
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
        for (GamepadControl control : GamepadControl.values()) {
            centres.put(control, new PointF());
        }
        Arrays.fill(owner, Owner.NONE);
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
     * @param newListener the editor
     */
    void setListener(final Listener newListener) {
        listener = newListener;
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
     * @param enabled true for edit mode
     */
    void setEditing(final boolean enabled) {
        reset();
        editing = enabled;
        hidden = false;
        dragControl = null;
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
    protected void onSizeChanged(final int width, final int height,
            final int oldWidth, final int oldHeight) {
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
     * @param width the view width
     * @param height the view height
     */
    private void computeSafeArea(final int width, final int height) {
        float left = 0;
        float top = 0;
        float right = 0;
        float bottom = 0;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            WindowInsets insets = getRootWindowInsets();
            DisplayCutout cutout = insets == null
                    ? null : insets.getDisplayCutout();
            if (cutout != null) {
                left = cutout.getSafeInsetLeft();
                top = cutout.getSafeInsetTop();
                right = cutout.getSafeInsetRight();
                bottom = cutout.getSafeInsetBottom();
            }
        }
        safe.set(left, top, width - right, height - bottom);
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
        int width = getWidth();
        int height = getHeight();
        if (width <= 0 || height <= 0) {
            return;
        }
        computeSafeArea(width, height);
        float safeWidth = safe.width();
        float safeHeight = safe.height();
        float shortSide = Math.min(safeWidth, safeHeight);
        unit = shortSide / UNITS_PER_SHORT_SIDE;
        computeGameRect(width, height);
        if (safeWidth > safeHeight) {
            float bar = Math.min(game.left - safe.left,
                    safe.right - game.right);
            float fit = bar / CONTROLS_WIDTH;
            unit = Math.max(shortSide / MIN_UNITS_PER_SHORT_SIDE,
                    Math.min(unit, fit));
        }
        float margin = unit * MARGIN;
        dpadR = unit * DPAD_RADIUS;
        btnR = unit * BTN_RADIUS;
        setR = unit * SETTINGS_RADIUS;
        centre(GamepadControl.DPAD).set(safe.left + margin + dpadR,
                safe.bottom - margin - dpadR);
        for (int i = 0; i < FACE_BUTTONS.length; i++) {
            centre(FACE_BUTTONS[i]).set(
                    safe.right - margin - unit * FACE_POS[i][0],
                    safe.bottom - margin - unit * FACE_POS[i][1]);
        }
        // L / R in the top corners, like real shoulder buttons, kept off the
        // game picture: in portrait just above it, in landscape at the top of
        // the side bars.
        float halfWidth = unit * SHOULDER_W / 2;
        float halfHeight = unit * SHOULDER_H / 2;
        float y = game.top - margin - halfHeight;
        if (y < safe.top + margin + halfHeight) {
            y = safe.top + margin + halfHeight;
        }
        float leftX = safe.left + margin + halfWidth;
        centre(GamepadControl.BTN_L).set(leftX, y);
        centre(GamepadControl.BTN_R).set(safe.right - margin - halfWidth, y);
        // Gear: between L and R in portrait, under L (left side bar) in
        // landscape.
        if (safeHeight >= safeWidth) {
            centre(GamepadControl.SETTINGS).set(
                    (safe.left + safe.right) / 2f, y);
        } else {
            centre(GamepadControl.SETTINGS).set(leftX,
                    y + halfHeight + margin + setR);
        }
        GamepadConfig.Orientation orient =
                GamepadConfig.Orientation.of(width, height);
        for (GamepadControl control : GamepadControl.values()) {
            config.position(orient, control).ifPresent(saved ->
                    centre(control).set(saved.x * width, saved.y * height));
            clamp(control);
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
     * @param width the view width
     * @param height the view height
     */
    private void computeGameRect(final int width, final int height) {
        float gameWidth = Math.min(width, height * GAME_ASPECT);
        float gameHeight = gameWidth / GAME_ASPECT;
        game.set((width - gameWidth) / 2f, (height - gameHeight) / 2f,
                (width + gameWidth) / 2f, (height + gameHeight) / 2f);
    }

    /**
     * The centre of a control.
     *
     * @param control a control
     * @return its centre, in pixels: changing it moves the control
     */
    private PointF centre(final GamepadControl control) {
        return centres.get(control);
    }

    /**
     * Half the width of a control.
     *
     * @param control a control
     * @return the half width, in pixels
     */
    private float halfW(final GamepadControl control) {
        if (control == GamepadControl.DPAD) {
            return dpadR;
        }
        if (control == GamepadControl.SETTINGS) {
            return setR;
        }
        if (control.isShoulder()) {
            return unit * SHOULDER_W / 2;
        }
        return btnR;
    }

    /**
     * Half the height of a control.
     *
     * @param control a control
     * @return the half height, in pixels
     */
    private float halfH(final GamepadControl control) {
        if (control.isShoulder()) {
            return unit * SHOULDER_H / 2;
        }
        return halfW(control);
    }

    /**
     * Keep the whole control in the safe area (on screen, off the cutout).
     *
     * @param control a control
     */
    private void clamp(final GamepadControl control) {
        float halfWidth = halfW(control);
        float halfHeight = halfH(control);
        PointF centre = centre(control);
        centre.set(
                Math.max(safe.left + halfWidth,
                        Math.min(safe.right - halfWidth, centre.x)),
                Math.max(safe.top + halfHeight,
                        Math.min(safe.bottom - halfHeight, centre.y)));
    }

    /**
     * Does the control cover part of the game picture? Then it is drawn
     * fainter.
     *
     * @param control a control
     * @return true if it overlaps the picture
     */
    private boolean overGame(final GamepadControl control) {
        PointF centre = centre(control);
        return centre.x + halfW(control) > game.left
                && centre.x - halfW(control) < game.right
                && centre.y + halfH(control) > game.top
                && centre.y - halfH(control) < game.bottom;
    }

    // ---- input --------------------------------------------------------------

    @Override
    public boolean onTouchEvent(final MotionEvent event) {
        if (editing) {
            onEditTouch(event);
            return true;
        }
        if (hidden) {
            hidden = false;
            invalidate();
        }
        if (isGearTap(event)) {
            post(() -> performClick());
        }
        updateOwners(event);
        Set<Integer> wanted = new HashSet<>();
        boolean gear = false;
        // A lifted pointer has no owner any more, so it presses nothing.
        for (int i = 0; i < event.getPointerCount(); i++) {
            int pointerId = event.getPointerId(i);
            if (pointerId >= owner.length) {
                continue;
            }
            switch (owner[pointerId]) {
                case DPAD:
                    addDpadKeys(event.getX(i), event.getY(i), wanted);
                    break;
                case BUTTONS:
                    addButtonKey(event.getX(i), event.getY(i), wanted);
                    break;
                case SETTINGS:
                    gear = true;
                    break;
                default:
                    break;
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
     * Gives a new pointer the control it went down on, and takes it back when
     * the pointer lifts.
     *
     * @param event the touch event
     */
    private void updateOwners(final MotionEvent event) {
        int index = event.getActionIndex();
        int pointerId = event.getPointerId(index);
        boolean tracked = pointerId < owner.length;
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
            case MotionEvent.ACTION_POINTER_DOWN:
                if (tracked) {
                    owner[pointerId] = ownerOf(controlAt(event.getX(index),
                            event.getY(index), false));
                }
                break;
            case MotionEvent.ACTION_POINTER_UP:
                if (tracked) {
                    owner[pointerId] = Owner.NONE;
                }
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                Arrays.fill(owner, Owner.NONE);
                break;
            default:
                break;
        }
    }

    /**
     * Whether a pointer that went down on the gear is lifted still on it.
     *
     * @param event the touch event, before {@link #updateOwners}
     * @return true for a tap on the gear
     */
    private boolean isGearTap(final MotionEvent event) {
        int action = event.getActionMasked();
        if (action != MotionEvent.ACTION_UP
                && action != MotionEvent.ACTION_POINTER_UP) {
            return false;
        }
        int index = event.getActionIndex();
        int pointerId = event.getPointerId(index);
        return pointerId < owner.length && owner[pointerId] == Owner.SETTINGS
                && controlAt(event.getX(index), event.getY(index), false)
                        == GamepadControl.SETTINGS;
    }

    /**
     * Adds the key of the button under (x, y), if there is one.
     *
     * @param x the touch x
     * @param y the touch y
     * @param out receives the button's key
     */
    private void addButtonKey(final float x, final float y,
            final Set<Integer> out) {
        GamepadControl button = controlAt(x, y, true);
        if (button != null) {
            out.add(config.key(button));
        }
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
     * @param control the control, or null for none
     * @return the owner
     */
    private static Owner ownerOf(final GamepadControl control) {
        if (control == null) {
            return Owner.NONE;
        }
        if (control == GamepadControl.DPAD) {
            return Owner.DPAD;
        }
        if (control == GamepadControl.SETTINGS) {
            return Owner.SETTINGS;
        }
        return Owner.BUTTONS;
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
        Arrays.fill(owner, Owner.NONE);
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
     * @param event the touch event
     */
    private void onEditTouch(final MotionEvent event) {
        float x = event.getX();
        float y = event.getY();
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                dragControl = controlAt(x, y, false);
                if (dragControl != null) {
                    PointF centre = centre(dragControl);
                    dragDX = centre.x - x;
                    dragDY = centre.y - y;
                }
                downX = x;
                downY = y;
                dragMoved = false;
                invalidate();
                break;
            case MotionEvent.ACTION_MOVE:
                if (dragControl == null) {
                    break;
                }
                if (!dragMoved
                        && Math.hypot(x - downX, y - downY) < touchSlop) {
                    break;
                }
                dragMoved = true;
                centre(dragControl).set(x + dragDX, y + dragDY);
                clamp(dragControl);
                invalidate();
                break;
            case MotionEvent.ACTION_UP:
                endEditTouch();
                break;
            case MotionEvent.ACTION_CANCEL:
                dragControl = null;
                // Drop the unsaved move.
                layoutControls();
                break;
            default:
                break;
        }
    }

    /** Edit mode touch lifted: save the move, or report the tap. */
    private void endEditTouch() {
        GamepadControl control = dragControl;
        dragControl = null;
        invalidate();
        if (control == null) {
            return;
        }
        if (dragMoved) {
            int width = getWidth();
            int height = getHeight();
            PointF centre = centre(control);
            config.setPosition(GamepadConfig.Orientation.of(width, height),
                    control, centre.x / width, centre.y / height);
        } else if (listener != null) {
            listener.onControlTapped(control);
        }
    }

    /**
     * The on-screen control under (x, y), with generous hit areas; if several
     * overlap, the one whose centre is nearest relative to its size.
     *
     * @param x the touch x
     * @param y the touch y
     * @param buttonsOnly just A..R
     * @return the control, or null if none
     */
    private GamepadControl controlAt(final float x, final float y,
            final boolean buttonsOnly) {
        GamepadControl best = null;
        float bestScore = Float.MAX_VALUE;
        for (GamepadControl control : GamepadControl.values()) {
            if (!config.isPresent(control)
                    || buttonsOnly && !control.isButton()) {
                continue;
            }
            float score = touchDistance(control, x, y);
            if (score <= 1f && score < bestScore) {
                best = control;
                bestScore = score;
            }
        }
        return best;
    }

    /**
     * How far a touch is from a control's centre, relative to its hit area.
     *
     * @param control a control
     * @param x the touch x
     * @param y the touch y
     * @return 0 at the centre, 1 at the edge of the hit area, more outside
     */
    private float touchDistance(final GamepadControl control,
            final float x, final float y) {
        float dx = x - centre(control).x;
        float dy = y - centre(control).y;
        if (control.isShoulder()) {
            return Math.max(
                    Math.abs(dx) / (halfW(control) * SHOULDER_HIT_X),
                    Math.abs(dy) / (halfH(control) * SHOULDER_HIT_Y));
        }
        float slack = control == GamepadControl.DPAD ? DPAD_HIT : BUTTON_HIT;
        return (float) Math.hypot(dx, dy) / (halfW(control) * slack);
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
        float dx = x - centre(GamepadControl.DPAD).x;
        float dy = y - centre(GamepadControl.DPAD).y;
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
    protected void onDraw(final Canvas canvas) {
        if (hidden || unit <= 0) {
            return;
        }
        if (editing) {
            canvas.drawColor(COLOR_EDIT_DIM);
        }
        stroke.setColor(COLOR_OUTLINE);

        for (GamepadControl control : GamepadControl.values()) {
            if (config.isPresent(control)) {
                drawControl(canvas, control);
            }
        }
        if (editing) {
            drawEditFrames(canvas);
        }
    }

    /**
     * Draws a control. Over the picture (landscape on squarer screens) it is
     * fainter, so the game shows through; a pressed control stays fully visible
     * as feedback.
     *
     * @param canvas the canvas
     * @param control a control
     */
    private void drawControl(final Canvas canvas,
            final GamepadControl control) {
        boolean faint = !editing && overGame(control) && !isPressed(control);
        if (faint) {
            surround(control, unit * FAINT_PAD);
            canvas.saveLayerAlpha(pill, OVER_GAME_ALPHA);
        }
        if (control == GamepadControl.DPAD) {
            drawDpad(canvas);
        } else if (control == GamepadControl.SETTINGS) {
            drawSettings(canvas);
        } else {
            drawButton(canvas, control);
        }
        if (faint) {
            canvas.restore();
        }
    }

    /**
     * Draws edit mode's dashed frame around every control on screen.
     *
     * @param canvas the canvas
     */
    private void drawEditFrames(final Canvas canvas) {
        for (GamepadControl control : GamepadControl.values()) {
            if (!config.isPresent(control)) {
                continue;
            }
            surround(control, unit * FRAME_PAD);
            dashed.setAlpha(control == dragControl
                    ? FRAME_ALPHA_DRAGGED : FRAME_ALPHA);
            canvas.drawRect(pill, dashed);
        }
    }

    /**
     * Sets {@link #pill} to a control's box plus some space around it.
     *
     * @param control a control
     * @param pad the space on each side, in pixels
     */
    private void surround(final GamepadControl control, final float pad) {
        float halfWidth = halfW(control) + pad;
        float halfHeight = halfH(control) + pad;
        PointF centre = centre(control);
        pill.set(centre.x - halfWidth, centre.y - halfHeight,
                centre.x + halfWidth, centre.y + halfHeight);
    }

    /**
     * Whether a control is being pressed.
     *
     * @param control a control
     * @return true if it is pressed (for the D-pad: any arrow)
     */
    private boolean isPressed(final GamepadControl control) {
        if (control == GamepadControl.SETTINGS) {
            return settingsPressed;
        }
        if (control == GamepadControl.DPAD) {
            return keys.isDown(KeyEvent.KEYCODE_DPAD_UP)
                    || keys.isDown(KeyEvent.KEYCODE_DPAD_DOWN)
                    || keys.isDown(KeyEvent.KEYCODE_DPAD_LEFT)
                    || keys.isDown(KeyEvent.KEYCODE_DPAD_RIGHT);
        }
        return keys.isDown(config.key(control));
    }

    /**
     * Draws the D-pad: a disc with four arrows.
     *
     * @param canvas the canvas
     */
    private void drawDpad(final Canvas canvas) {
        fill.setColor(COLOR_FILL);
        PointF centre = centre(GamepadControl.DPAD);
        canvas.drawCircle(centre.x, centre.y, dpadR, fill);
        canvas.drawCircle(centre.x, centre.y, dpadR, stroke);
        drawArrow(canvas, 0, -1, KeyEvent.KEYCODE_DPAD_UP);
        drawArrow(canvas, 0, 1, KeyEvent.KEYCODE_DPAD_DOWN);
        drawArrow(canvas, -1, 0, KeyEvent.KEYCODE_DPAD_LEFT);
        drawArrow(canvas, 1, 0, KeyEvent.KEYCODE_DPAD_RIGHT);
    }

    /**
     * Draws a button: round, or a pill for L / R, with its letter (and in
     * edit mode the key it presses).
     *
     * @param canvas the canvas
     * @param button a button
     */
    private void drawButton(final Canvas canvas, final GamepadControl button) {
        PointF centre = centre(button);
        boolean pressed = !editing && keys.isDown(config.key(button));
        fill.setColor(pressed ? COLOR_FILL_PRESSED : COLOR_FILL);
        if (button.isShoulder()) {
            float halfHeight = halfH(button);
            surround(button, 0);
            canvas.drawRoundRect(pill, halfHeight, halfHeight, fill);
            canvas.drawRoundRect(pill, halfHeight, halfHeight, stroke);
        } else {
            canvas.drawCircle(centre.x, centre.y, btnR, fill);
            canvas.drawCircle(centre.x, centre.y, btnR, stroke);
        }
        text.setColor(pressed ? COLOR_INK_PRESSED : COLOR_INK);
        float size = btnR * LABEL_SIZE;
        if (editing) {
            // Letter plus the key it presses.
            text.setTextSize(size * EDIT_LABEL_SIZE);
            canvas.drawText(button.label(), centre.x,
                    centre.y - size * EDIT_LABEL_BASELINE, text);
            text.setTextSize(size * KEY_NAME_SIZE);
            text.setColor(COLOR_HIGHLIGHT);
            canvas.drawText(GamepadConfig.shortKeyName(getResources(),
                    config.key(button)), centre.x,
                    centre.y + size * KEY_NAME_BASELINE, text);
        } else {
            text.setTextSize(size);
            canvas.drawText(button.label(), centre.x,
                    centre.y + size * LABEL_BASELINE, text);
        }
    }

    /**
     * A gear: ring with 8 teeth and a hole.
     *
     * @param canvas the canvas
     */
    private void drawSettings(final Canvas canvas) {
        float x = centre(GamepadControl.SETTINGS).x;
        float y = centre(GamepadControl.SETTINGS).y;
        boolean pressed = settingsPressed || editing;
        fill.setColor(pressed ? COLOR_FILL_PRESSED : COLOR_FILL);
        canvas.drawCircle(x, y, setR, fill);
        canvas.drawCircle(x, y, setR, stroke);
        int ink = pressed ? COLOR_INK_PRESSED : COLOR_INK;
        float rOut = setR * GEAR_OUTER;
        float rIn = setR * GEAR_INNER;
        float halfTooth = setR * GEAR_TOOTH;
        fill.setColor(ink);
        arrow.reset();
        for (int tooth = 0; tooth < GEAR_TEETH; tooth++) {
            double angle = 2 * Math.PI / GEAR_TEETH * tooth;
            float cos = (float) Math.cos(angle);
            float sin = (float) Math.sin(angle);
            float sideX = -sin * halfTooth;
            float sideY = cos * halfTooth;
            arrow.moveTo(x + cos * rIn + sideX, y + sin * rIn + sideY);
            arrow.lineTo(x + cos * rOut + sideX, y + sin * rOut + sideY);
            arrow.lineTo(x + cos * rOut - sideX, y + sin * rOut - sideY);
            arrow.lineTo(x + cos * rIn - sideX, y + sin * rIn - sideY);
            arrow.close();
        }
        canvas.drawPath(arrow, fill);
        float hole = setR * GEAR_HOLE;
        ring.setColor(ink);
        ring.setStrokeWidth(rIn - hole);
        canvas.drawCircle(x, y, (rIn + hole) / 2, ring);
    }

    /**
     * Draws one D-pad arrow, brighter while its key is down.
     *
     * @param canvas the canvas
     * @param dirX the arrow's direction, x (-1, 0 or 1)
     * @param dirY the arrow's direction, y (-1, 0 or 1; down is positive)
     * @param keyCode the arrow key it presses
     */
    private void drawArrow(final Canvas canvas, final int dirX, final int dirY,
            final int keyCode) {
        float tip = dpadR * ARROW_TIP;
        float base = dpadR * ARROW_BASE;
        float half = dpadR * ARROW_HALF;
        float x = centre(GamepadControl.DPAD).x;
        float y = centre(GamepadControl.DPAD).y;
        // Perpendicular unit vector.
        int sideX = -dirY;
        int sideY = dirX;
        arrow.reset();
        arrow.moveTo(x + dirX * tip, y + dirY * tip);
        arrow.lineTo(x + dirX * base + sideX * half,
                y + dirY * base + sideY * half);
        arrow.lineTo(x + dirX * base - sideX * half,
                y + dirY * base - sideY * half);
        arrow.close();
        fill.setColor(!editing && keys.isDown(keyCode)
                ? COLOR_ARROW_PRESSED : COLOR_ARROW);
        canvas.drawPath(arrow, fill);
    }

    /** What the pad tells the editor. */
    interface Listener {
        /** The gear was tapped in normal mode. */
        void onSettingsTapped();

        /**
         * A control was tapped (not dragged) in edit mode.
         *
         * @param control a control
         */
        void onControlTapped(GamepadControl control);
    }

    /** What a pointer belongs to: the kind of control it went down on. */
    private enum Owner {
        /** It went down on no control. */
        NONE,
        /** The D-pad. */
        DPAD,
        /** The buttons (it may slide from one to another). */
        BUTTONS,
        /** The gear. */
        SETTINGS,
    }
}
