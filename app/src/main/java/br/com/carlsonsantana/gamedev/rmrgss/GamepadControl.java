package br.com.carlsonsantana.gamedev.rmrgss;

import android.view.KeyEvent;

/**
 * The touch pad's controls: RPG Maker's buttons, the d-pad and the settings
 * (gear) button. GamepadConfig saves the player's setup under each control's
 * ordinal, so never reorder them: add new ones at the end.
 */
enum GamepadControl {
    /** Button A. */
    BTN_A("A", KeyEvent.KEYCODE_SHIFT_LEFT),
    /** Button B. */
    BTN_B("B", KeyEvent.KEYCODE_X),
    /** Button C. */
    BTN_C("C", KeyEvent.KEYCODE_ENTER),
    /** Button X. */
    BTN_X("X", KeyEvent.KEYCODE_A),
    /** Button Y. */
    BTN_Y("Y", KeyEvent.KEYCODE_S),
    /** Button Z. */
    BTN_Z("Z", KeyEvent.KEYCODE_D),
    /** Button L. */
    BTN_L("L", KeyEvent.KEYCODE_Q),
    /** Button R. */
    BTN_R("R", KeyEvent.KEYCODE_W),
    /** The d-pad. */
    DPAD("D-pad", KeyEvent.KEYCODE_UNKNOWN),
    /** The settings (gear) button. */
    SETTINGS("Settings", KeyEvent.KEYCODE_UNKNOWN);

    /** Display name. */
    private final String label;
    /**
     * The default key, if it is a button: one that means this button in RPG
     * Maker XP, VX and VX Ace alike (ADR 0020).
     */
    private final int defaultKey;

    /**
     * Describes a control.
     *
     * @param name the display name
     * @param keyCode the default key's Android keycode, or KEYCODE_UNKNOWN if
     *     the control has no key of its own
     */
    GamepadControl(final String name, final int keyCode) {
        this.label = name;
        this.defaultKey = keyCode;
    }

    /**
     * The control's display name.
     *
     * @return the name
     */
    String label() {
        return label;
    }

    /**
     * The key a button presses unless the player changes it (ADR 0020).
     *
     * @return the Android keycode, KEYCODE_UNKNOWN if it is not a button
     */
    int defaultKey() {
        return defaultKey;
    }

    /**
     * Whether this is a button that presses a key the player can choose.
     *
     * @return true for A to R, false for the d-pad and the settings button
     */
    boolean isButton() {
        return defaultKey != KeyEvent.KEYCODE_UNKNOWN;
    }

    /**
     * Whether this is a shoulder button.
     *
     * @return true for L and R
     */
    boolean isShoulder() {
        return this == BTN_L || this == BTN_R;
    }
}
