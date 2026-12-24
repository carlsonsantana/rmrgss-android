package br.com.carlsonsantana.gamedev.rmrgss;

import android.content.Context;
import android.content.SharedPreferences;
import android.view.KeyEvent;

import java.util.ArrayList;
import java.util.List;

/**
 * The user's touch pad setup (ADR 0022), kept in SharedPreferences:
 * - which keyboard key each RPG Maker button (A B C X Y Z L R) presses
 *   (default: ADR 0020);
 * - which controls are on screen (any but the settings button can be removed,
 *   and added back);
 * - where each control sits, per orientation, as a fraction of the view's width
 *   / height. A control without a saved position uses its default place
 *   (TouchGamepadView).
 */
final class GamepadConfig {
    /** Button A. */
    static final int BTN_A = 0;
    /** Button B. */
    static final int BTN_B = 1;
    /** Button C. */
    static final int BTN_C = 2;
    /** Button X. */
    static final int BTN_X = 3;
    /** Button Y. */
    static final int BTN_Y = 4;
    /** Button Z. */
    static final int BTN_Z = 5;
    /** Button L. */
    static final int BTN_L = 6;
    /** Button R. */
    static final int BTN_R = 7;
    /** The d-pad. */
    static final int DPAD = 8;
    /** The settings (gear) button. */
    static final int SETTINGS = 9;
    /** Number of buttons that press a key: A to R. */
    static final int BUTTON_COUNT = 8;
    /** Number of controls: the buttons, the d-pad and the settings button. */
    static final int COUNT = 10;
    /** Display name of each control. */
    static final String[] LABELS = {
        "A", "B", "C", "X", "Y", "Z", "L", "R", "D-pad", "Settings",
    };

    /** RPG Maker VX Ace's default key for each button (ADR 0020). */
    static final int[] DEFAULT_KEYS = {
        // A B C
        KeyEvent.KEYCODE_SHIFT_LEFT, KeyEvent.KEYCODE_X, KeyEvent.KEYCODE_Z,
        // X Y Z
        KeyEvent.KEYCODE_A, KeyEvent.KEYCODE_S, KeyEvent.KEYCODE_D,
        // L R
        KeyEvent.KEYCODE_Q, KeyEvent.KEYCODE_W,
    };

    /** Keys a button can be mapped to, in the order the picker lists them. */
    static final int[] KEY_CHOICES;

    /** Letters A to Z. */
    private static final int LETTER_COUNT = 26;
    /** Digits 0 to 9. */
    private static final int DIGIT_COUNT = 10;
    /**
     * Function keys offered: F3 to F11. F1 (key config), F2 (FPS) and F12
     * (reset) are reserved by mkxp-z.
     */
    private static final int FIRST_F_KEY = 3;
    /** The last function key offered. */
    private static final int LAST_F_KEY = 11;

    /** Display name of each key in {@link #KEY_CHOICES}. */
    private static final String[] KEY_NAMES;
    static {
        List<Integer> codes = new ArrayList<>();
        List<String> names = new ArrayList<>();
        int[] specials = {
            KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_SPACE,
            KeyEvent.KEYCODE_ESCAPE,
            KeyEvent.KEYCODE_SHIFT_LEFT, KeyEvent.KEYCODE_SHIFT_RIGHT,
            KeyEvent.KEYCODE_CTRL_LEFT, KeyEvent.KEYCODE_CTRL_RIGHT,
            KeyEvent.KEYCODE_ALT_LEFT, KeyEvent.KEYCODE_ALT_RIGHT,
            KeyEvent.KEYCODE_TAB, KeyEvent.KEYCODE_DEL,
            KeyEvent.KEYCODE_PAGE_UP, KeyEvent.KEYCODE_PAGE_DOWN,
        };
        String[] specialNames = {
            "Enter", "Space", "Esc", "Shift (left)", "Shift (right)",
            "Ctrl (left)", "Ctrl (right)", "Alt (left)", "Alt (right)", "Tab",
            "Backspace", "Page Up", "Page Down",
        };
        for (int i = 0; i < specials.length; i++) {
            codes.add(specials[i]);
            names.add(specialNames[i]);
        }
        for (int i = 0; i < LETTER_COUNT; i++) {
            codes.add(KeyEvent.KEYCODE_A + i);
            names.add(String.valueOf((char) ('A' + i)));
        }
        for (int i = 0; i < DIGIT_COUNT; i++) {
            codes.add(KeyEvent.KEYCODE_0 + i);
            names.add(String.valueOf((char) ('0' + i)));
        }
        for (int i = FIRST_F_KEY; i <= LAST_F_KEY; i++) {
            codes.add(KeyEvent.KEYCODE_F1 + i - 1);
            names.add("F" + i);
        }
        KEY_CHOICES = new int[codes.size()];
        for (int i = 0; i < KEY_CHOICES.length; i++) {
            KEY_CHOICES[i] = codes.get(i);
        }
        KEY_NAMES = names.toArray(new String[0]);
    }

    /** Where the setup is saved. */
    private final SharedPreferences prefs;
    /** The key each button presses. */
    private final int[] keys = new int[BUTTON_COUNT];
    /** Whether each control is on screen. */
    private final boolean[] present = new boolean[COUNT];

    /**
     * Loads the saved setup.
     *
     * @param context any context of the app
     */
    GamepadConfig(final Context context) {
        prefs = context.getSharedPreferences("touch_pad",
                Context.MODE_PRIVATE);
        for (int i = 0; i < BUTTON_COUNT; i++) {
            keys[i] = prefs.getInt("key" + i, DEFAULT_KEYS[i]);
        }
        for (int i = 0; i < COUNT; i++) {
            present[i] = i == SETTINGS || !prefs.getBoolean("hide" + i, false);
        }
    }

    /**
     * The display name of a key.
     *
     * @param keyCode the Android keycode
     * @return its name in the key picker, else Android's name for it
     */
    static String keyName(final int keyCode) {
        for (int i = 0; i < KEY_CHOICES.length; i++) {
            if (KEY_CHOICES[i] == keyCode) {
                return KEY_NAMES[i];
            }
        }
        return KeyEvent.keyCodeToString(keyCode).replace("KEYCODE_", "");
    }

    /**
     * Short form for drawing on a button.
     *
     * @param keyCode the Android keycode
     * @return the key's name without its "(left)" / "(right)" part
     */
    static String shortKeyName(final int keyCode) {
        String name = keyName(keyCode);
        int paren = name.indexOf(" (");
        return paren > 0 ? name.substring(0, paren) : name;
    }

    /**
     * The key picker's entries.
     *
     * @return the names of {@link #KEY_CHOICES}, in the same order
     */
    static String[] keyChoiceNames() {
        return KEY_NAMES.clone();
    }

    /**
     * The orientation a view size has: positions are saved per orientation.
     *
     * @param width the view width
     * @param height the view height
     * @return "land" or "port"
     */
    static String orientation(final int width, final int height) {
        return width > height ? "land" : "port";
    }

    /**
     * The key a button presses.
     *
     * @param button a button, {@link #BTN_A} to {@link #BTN_R}
     * @return the Android keycode
     */
    int key(final int button) {
        return keys[button];
    }

    /**
     * Maps a button to a key, and saves it.
     *
     * @param button a button, {@link #BTN_A} to {@link #BTN_R}
     * @param keyCode the Android keycode
     */
    void setKey(final int button, final int keyCode) {
        keys[button] = keyCode;
        prefs.edit().putInt("key" + button, keyCode).apply();
    }

    /**
     * Whether a control is on screen.
     *
     * @param control a control, 0 to {@link #COUNT} - 1
     * @return true if it is shown
     */
    boolean isPresent(final int control) {
        return present[control];
    }

    /**
     * Shows or removes a control, and saves it. The settings button always
     * stays: it is the only way back into the editor.
     *
     * @param control a control, 0 to {@link #COUNT} - 1
     * @param shown true to show it
     */
    void setPresent(final int control, final boolean shown) {
        if (control == SETTINGS) {
            return;
        }
        present[control] = shown;
        prefs.edit().putBoolean("hide" + control, !shown).apply();
    }

    /**
     * A control's saved centre.
     *
     * @param orient "land" or "port", see {@link #orientation}
     * @param control a control, 0 to {@link #COUNT} - 1
     * @return {x, y} fractions of the view size, or null for the default
     *         place
     */
    float[] position(final String orient, final int control) {
        String prefix = orient + control;
        if (!prefs.contains(prefix + "x")) {
            return null;
        }
        return new float[] {
            prefs.getFloat(prefix + "x", 0f), prefs.getFloat(prefix + "y", 0f),
        };
    }

    /**
     * Saves a control's centre.
     *
     * @param orient "land" or "port", see {@link #orientation}
     * @param control a control, 0 to {@link #COUNT} - 1
     * @param fractionX the centre's x, as a fraction of the view width
     * @param fractionY the centre's y, as a fraction of the view height
     */
    void setPosition(final String orient, final int control,
            final float fractionX, final float fractionY) {
        String prefix = orient + control;
        prefs.edit()
                .putFloat(prefix + "x", fractionX)
                .putFloat(prefix + "y", fractionY)
                .apply();
    }

    /**
     * All controls back on screen, at their default places (both orientations).
     */
    void resetLayout() {
        SharedPreferences.Editor editor = prefs.edit();
        for (int i = 0; i < COUNT; i++) {
            present[i] = true;
            editor.remove("hide" + i);
            for (String orient : new String[] {"port", "land"}) {
                editor.remove(orient + i + "x").remove(orient + i + "y");
            }
        }
        editor.apply();
    }

    /** Every button back to its default key (ADR 0020). */
    void resetKeys() {
        SharedPreferences.Editor editor = prefs.edit();
        for (int i = 0; i < BUTTON_COUNT; i++) {
            keys[i] = DEFAULT_KEYS[i];
            editor.remove("key" + i);
        }
        editor.apply();
    }
}
