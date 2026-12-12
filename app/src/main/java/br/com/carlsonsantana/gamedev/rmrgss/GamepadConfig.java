package br.com.carlsonsantana.gamedev.rmrgss;

import android.content.Context;
import android.content.SharedPreferences;
import android.view.KeyEvent;

import java.util.ArrayList;
import java.util.List;

/**
 * The user's touch pad setup (ADR 0022), kept in SharedPreferences:
 * - which keyboard key each RPG Maker button (A B C X Y Z L R) presses (default: ADR 0020);
 * - which controls are on screen (any but the settings button can be removed, and added back);
 * - where each control sits, per orientation, as a fraction of the view's width / height.
 *   A control without a saved position uses its default place (TouchGamepadView).
 */
final class GamepadConfig {
    static final int BTN_A = 0, BTN_B = 1, BTN_C = 2, BTN_X = 3, BTN_Y = 4, BTN_Z = 5,
            BTN_L = 6, BTN_R = 7, DPAD = 8, SETTINGS = 9;
    static final int BUTTON_COUNT = 8, COUNT = 10;
    static final String[] LABELS = {"A", "B", "C", "X", "Y", "Z", "L", "R", "D-pad", "Settings"};

    /** RPG Maker VX Ace's default key for each button (ADR 0020). */
    static final int[] DEFAULT_KEYS = {
        KeyEvent.KEYCODE_SHIFT_LEFT, KeyEvent.KEYCODE_X, KeyEvent.KEYCODE_Z,   // A B C
        KeyEvent.KEYCODE_A, KeyEvent.KEYCODE_S, KeyEvent.KEYCODE_D,            // X Y Z
        KeyEvent.KEYCODE_Q, KeyEvent.KEYCODE_W,                                // L R
    };

    /** Keys a button can be mapped to, in the order the picker lists them. */
    static final int[] KEY_CHOICES;
    private static final String[] KEY_NAMES;
    static {
        List<Integer> codes = new ArrayList<>();
        List<String> names = new ArrayList<>();
        int[] specials = {
            KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_SPACE, KeyEvent.KEYCODE_ESCAPE,
            KeyEvent.KEYCODE_SHIFT_LEFT, KeyEvent.KEYCODE_SHIFT_RIGHT,
            KeyEvent.KEYCODE_CTRL_LEFT, KeyEvent.KEYCODE_CTRL_RIGHT,
            KeyEvent.KEYCODE_ALT_LEFT, KeyEvent.KEYCODE_ALT_RIGHT,
            KeyEvent.KEYCODE_TAB, KeyEvent.KEYCODE_DEL,
            KeyEvent.KEYCODE_PAGE_UP, KeyEvent.KEYCODE_PAGE_DOWN,
        };
        String[] specialNames = {
            "Enter", "Space", "Esc", "Shift (left)", "Shift (right)", "Ctrl (left)",
            "Ctrl (right)", "Alt (left)", "Alt (right)", "Tab", "Backspace",
            "Page Up", "Page Down",
        };
        for (int i = 0; i < specials.length; i++) {
            codes.add(specials[i]);
            names.add(specialNames[i]);
        }
        for (int i = 0; i < 26; i++) {
            codes.add(KeyEvent.KEYCODE_A + i);
            names.add(String.valueOf((char) ('A' + i)));
        }
        for (int i = 0; i < 10; i++) {
            codes.add(KeyEvent.KEYCODE_0 + i);
            names.add(String.valueOf((char) ('0' + i)));
        }
        // F1 (key config), F2 (FPS) and F12 (reset) are reserved by mkxp-z: not offered.
        for (int i = 3; i <= 11; i++) {
            codes.add(KeyEvent.KEYCODE_F1 + i - 1);
            names.add("F" + i);
        }
        KEY_CHOICES = new int[codes.size()];
        for (int i = 0; i < KEY_CHOICES.length; i++) KEY_CHOICES[i] = codes.get(i);
        KEY_NAMES = names.toArray(new String[0]);
    }

    static String keyName(int keyCode) {
        for (int i = 0; i < KEY_CHOICES.length; i++) {
            if (KEY_CHOICES[i] == keyCode) return KEY_NAMES[i];
        }
        return KeyEvent.keyCodeToString(keyCode).replace("KEYCODE_", "");
    }

    /** Short form for drawing on a button. */
    static String shortKeyName(int keyCode) {
        String n = keyName(keyCode);
        int paren = n.indexOf(" (");
        return paren > 0 ? n.substring(0, paren) : n;
    }

    static String[] keyChoiceNames() {
        return KEY_NAMES.clone();
    }

    static String orientation(int w, int h) {
        return w > h ? "land" : "port";
    }

    private final SharedPreferences prefs;
    private final int[] keys = new int[BUTTON_COUNT];
    private final boolean[] present = new boolean[COUNT];

    GamepadConfig(Context context) {
        prefs = context.getSharedPreferences("touch_pad", Context.MODE_PRIVATE);
        for (int i = 0; i < BUTTON_COUNT; i++) keys[i] = prefs.getInt("key" + i, DEFAULT_KEYS[i]);
        for (int i = 0; i < COUNT; i++) present[i] = i == SETTINGS || !prefs.getBoolean("hide" + i, false);
    }

    int key(int button) {
        return keys[button];
    }

    void setKey(int button, int keyCode) {
        keys[button] = keyCode;
        prefs.edit().putInt("key" + button, keyCode).apply();
    }

    boolean isPresent(int control) {
        return present[control];
    }

    /** The settings button always stays: it is the only way back into the editor. */
    void setPresent(int control, boolean on) {
        if (control == SETTINGS) return;
        present[control] = on;
        prefs.edit().putBoolean("hide" + control, !on).apply();
    }

    /** Saved centre as {fx, fy} fractions of the view size, or null for the default place. */
    float[] position(String orientation, int control) {
        String k = orientation + control;
        if (!prefs.contains(k + "x")) return null;
        return new float[] {prefs.getFloat(k + "x", 0f), prefs.getFloat(k + "y", 0f)};
    }

    void setPosition(String orientation, int control, float fx, float fy) {
        String k = orientation + control;
        prefs.edit().putFloat(k + "x", fx).putFloat(k + "y", fy).apply();
    }

    /** All controls back on screen, at their default places (both orientations). */
    void resetLayout() {
        SharedPreferences.Editor e = prefs.edit();
        for (int i = 0; i < COUNT; i++) {
            present[i] = true;
            e.remove("hide" + i);
            for (String o : new String[] {"port", "land"}) e.remove(o + i + "x").remove(o + i + "y");
        }
        e.apply();
    }

    void resetKeys() {
        SharedPreferences.Editor e = prefs.edit();
        for (int i = 0; i < BUTTON_COUNT; i++) {
            keys[i] = DEFAULT_KEYS[i];
            e.remove("key" + i);
        }
        e.apply();
    }
}
