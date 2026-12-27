package br.com.carlsonsantana.gamedev.rmrgss;

/**
 * The touch pad's controls: RPG Maker's buttons, the d-pad and the settings
 * (gear) button. GamepadConfig saves the player's setup under each control's
 * ordinal, so never reorder them: add new ones at the end.
 */
enum GamepadControl {
    /** Button A. */
    BTN_A("A", true),
    /** Button B. */
    BTN_B("B", true),
    /** Button C. */
    BTN_C("C", true),
    /** Button X. */
    BTN_X("X", true),
    /** Button Y. */
    BTN_Y("Y", true),
    /** Button Z. */
    BTN_Z("Z", true),
    /** Button L. */
    BTN_L("L", true),
    /** Button R. */
    BTN_R("R", true),
    /** The d-pad. */
    DPAD("D-pad", false),
    /** The settings (gear) button. */
    SETTINGS("Settings", false);

    /** Name: a button's letter, else only for errors (ADR 0053). */
    private final String label;
    /** Whether it presses a key the player can choose. */
    private final boolean button;

    /**
     * Describes a control.
     *
     * @param name its name
     * @param pressesKey whether it presses a key the player can choose
     */
    GamepadControl(final String name, final boolean pressesKey) {
        this.label = name;
        this.button = pressesKey;
    }

    /**
     * The control's name: for a button, the letter to show. The others' names
     * aren't translated, so they aren't for the screen.
     *
     * @return the name
     */
    String label() {
        return label;
    }

    /**
     * Whether this is a button that presses a key the player can choose.
     *
     * @return true for A to R, false for the d-pad and the settings button
     */
    boolean isButton() {
        return button;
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
