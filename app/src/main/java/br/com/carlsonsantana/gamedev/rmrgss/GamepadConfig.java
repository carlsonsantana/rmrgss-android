package br.com.carlsonsantana.gamedev.rmrgss;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Resources;
import android.graphics.PointF;
import android.view.KeyEvent;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * The user's touch pad setup (ADR 0022), kept in SharedPreferences:
 * - which keyboard key each RPG Maker button (A B C X Y Z L R) presses
 *   (default: GamepadDefaults);
 * - which controls are on screen (any but the settings button can be removed,
 *   and added back; default: GamepadDefaults);
 * - where each control sits, per orientation, as a fraction of the view's width
 *   / height. A control without a saved position uses its default place
 *   (TouchGamepadView).
 */
final class GamepadConfig {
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

    /**
     * The name printed on each key in {@link #KEY_CHOICES}, the same in every
     * language (ADR 0053).
     */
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
            "Enter", "Space", "Esc", "Shift", "Shift", "Ctrl", "Ctrl", "Alt",
            "Alt", "Tab", "Backspace", "Page Up", "Page Down",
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
    /** The game's own setup: enabled buttons and default keys. */
    private final GamepadDefaults defaults;
    /** The key each button presses. */
    private final Map<GamepadControl, Integer> keys =
            new EnumMap<>(GamepadControl.class);
    /** The controls on screen. */
    private final Set<GamepadControl> present =
            EnumSet.noneOf(GamepadControl.class);

    /**
     * Loads the saved setup.
     *
     * @param context any context of the app
     */
    GamepadConfig(final Context context) {
        prefs = context.getSharedPreferences("touch_pad",
                Context.MODE_PRIVATE);
        defaults = new GamepadDefaults(context);
        for (GamepadControl control : GamepadControl.values()) {
            if (control.isButton()) {
                keys.put(control, prefs.getInt(keyPref(control),
                        defaults.key(control)));
            }
            if (control == GamepadControl.SETTINGS
                    || !prefs.getBoolean(hidePref(control),
                            !defaults.isEnabled(control))) {
                present.add(control);
            }
        }
    }

    /**
     * The display name of a key.
     *
     * @param res the app's resources
     * @param keyCode the Android keycode
     * @return its name in the key picker, else Android's name for it
     */
    static String keyName(final Resources res, final int keyCode) {
        String name = shortKeyName(res, keyCode);
        return switch (keyCode) {
            case KeyEvent.KEYCODE_SHIFT_LEFT, KeyEvent.KEYCODE_CTRL_LEFT,
                    KeyEvent.KEYCODE_ALT_LEFT ->
                    res.getString(R.string.key_left, name);
            case KeyEvent.KEYCODE_SHIFT_RIGHT, KeyEvent.KEYCODE_CTRL_RIGHT,
                    KeyEvent.KEYCODE_ALT_RIGHT ->
                    res.getString(R.string.key_right, name);
            default -> name;
        };
    }

    /**
     * Short form for drawing on a button.
     *
     * @param res the app's resources
     * @param keyCode the Android keycode
     * @return the key's name without its side (left or right)
     */
    static String shortKeyName(final Resources res, final int keyCode) {
        if (keyCode == KeyEvent.KEYCODE_SPACE) {
            return res.getString(R.string.key_space);
        }
        for (int i = 0; i < KEY_CHOICES.length; i++) {
            if (KEY_CHOICES[i] == keyCode) {
                return KEY_NAMES[i];
            }
        }
        return KeyEvent.keyCodeToString(keyCode).replace("KEYCODE_", "");
    }

    /**
     * The key picker's entries.
     *
     * @param res the app's resources
     * @return the names of {@link #KEY_CHOICES}, in the same order
     */
    static String[] keyChoiceNames(final Resources res) {
        String[] names = new String[KEY_CHOICES.length];
        for (int i = 0; i < names.length; i++) {
            names[i] = keyName(res, KEY_CHOICES[i]);
        }
        return names;
    }

    /**
     * The preference that holds a button's key.
     *
     * @param button a button
     * @return the preference's name
     */
    private static String keyPref(final GamepadControl button) {
        return "key" + button.ordinal();
    }

    /**
     * The preference that tells whether a control was removed.
     *
     * @param control a control
     * @return the preference's name
     */
    private static String hidePref(final GamepadControl control) {
        return "hide" + control.ordinal();
    }

    /**
     * The start of the preferences that hold a control's centre: "x" and "y"
     * follow it.
     *
     * @param orient the orientation the centre is for
     * @param control a control
     * @return the start of the preferences' names
     */
    private static String positionPref(final Orientation orient,
            final GamepadControl control) {
        return orient.prefix + control.ordinal();
    }

    /**
     * The key a button presses.
     *
     * @param button a button, A to R
     * @return the Android keycode
     */
    int key(final GamepadControl button) {
        return keys.get(button);
    }

    /**
     * The key a button presses unless the player changes it.
     *
     * @param button a button, A to R
     * @return the Android keycode
     */
    int defaultKey(final GamepadControl button) {
        return defaults.key(button);
    }

    /**
     * Maps a button to a key, and saves it.
     *
     * @param button a button, A to R
     * @param keyCode the Android keycode
     */
    void setKey(final GamepadControl button, final int keyCode) {
        keys.put(button, keyCode);
        prefs.edit().putInt(keyPref(button), keyCode).apply();
    }

    /**
     * Whether a control is on screen.
     *
     * @param control a control
     * @return true if it is shown
     */
    boolean isPresent(final GamepadControl control) {
        return present.contains(control);
    }

    /**
     * Shows or removes a control, and saves it. The settings button always
     * stays: it is the only way back into the editor.
     *
     * @param control a control
     * @param shown true to show it
     */
    void setPresent(final GamepadControl control, final boolean shown) {
        if (control == GamepadControl.SETTINGS) {
            return;
        }
        if (shown) {
            present.add(control);
        } else {
            present.remove(control);
        }
        prefs.edit().putBoolean(hidePref(control), !shown).apply();
    }

    /**
     * A control's saved centre.
     *
     * @param orient the orientation the centre is for
     * @param control a control
     * @return the centre, as fractions of the view size, or empty for the
     *         default place
     */
    Optional<PointF> position(final Orientation orient,
            final GamepadControl control) {
        String prefix = positionPref(orient, control);
        if (!prefs.contains(prefix + "x")) {
            return Optional.empty();
        }
        return Optional.of(new PointF(prefs.getFloat(prefix + "x", 0f),
                prefs.getFloat(prefix + "y", 0f)));
    }

    /**
     * Saves a control's centre.
     *
     * @param orient the orientation the centre is for
     * @param control a control
     * @param fractionX the centre's x, as a fraction of the view width
     * @param fractionY the centre's y, as a fraction of the view height
     */
    void setPosition(final Orientation orient, final GamepadControl control,
            final float fractionX, final float fractionY) {
        String prefix = positionPref(orient, control);
        prefs.edit()
                .putFloat(prefix + "x", fractionX)
                .putFloat(prefix + "y", fractionY)
                .apply();
    }

    /**
     * Back to the controls the game enables, at their default places (both
     * orientations).
     */
    void resetLayout() {
        SharedPreferences.Editor editor = prefs.edit();
        for (GamepadControl control : GamepadControl.values()) {
            if (defaults.isEnabled(control)) {
                present.add(control);
            } else {
                present.remove(control);
            }
            editor.remove(hidePref(control));
            for (Orientation orient : Orientation.values()) {
                String prefix = positionPref(orient, control);
                editor.remove(prefix + "x").remove(prefix + "y");
            }
        }
        editor.apply();
    }

    /** Every button back to its default key. */
    void resetKeys() {
        SharedPreferences.Editor editor = prefs.edit();
        for (GamepadControl control : GamepadControl.values()) {
            if (control.isButton()) {
                keys.put(control, defaults.key(control));
                editor.remove(keyPref(control));
            }
        }
        editor.apply();
    }

    /** A view's orientation: positions are saved for each one. */
    enum Orientation {
        /** Taller than wide, or square. */
        PORTRAIT("port"),
        /** Wider than tall. */
        LANDSCAPE("land");

        /** Start of the saved positions' names: never change it. */
        private final String prefix;

        /**
         * Describes an orientation.
         *
         * @param prefPrefix the start of the saved positions' names
         */
        Orientation(final String prefPrefix) {
            this.prefix = prefPrefix;
        }

        /**
         * The orientation a view size has.
         *
         * @param width the view width
         * @param height the view height
         * @return the orientation
         */
        static Orientation of(final int width, final int height) {
            return width > height ? LANDSCAPE : PORTRAIT;
        }
    }
}
