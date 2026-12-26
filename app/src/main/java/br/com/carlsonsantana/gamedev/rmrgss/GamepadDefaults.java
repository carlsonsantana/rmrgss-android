package br.com.carlsonsantana.gamedev.rmrgss;

import android.content.Context;
import android.util.JsonReader;
import android.view.KeyEvent;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/**
 * The game's touch buttons (ADR 0051), from assets/touch_buttons.json: which of
 * A B C X Y Z L R are on screen, and the key each one presses, until the player
 * changes it in the editor. The d-pad and the settings button are not in the
 * file: they are always on screen by default.
 * A mistake in the file stops the app at start, with a message saying what is
 * wrong.
 */
final class GamepadDefaults {
    /** The configuration's name in the assets. */
    private static final String FILE = "touch_buttons.json";

    /** The controls on screen by default. */
    private final Set<GamepadControl> enabled = EnumSet.of(
            GamepadControl.DPAD, GamepadControl.SETTINGS);
    /** The default key of each button, enabled or not. */
    private final Map<GamepadControl, Integer> keys =
            new EnumMap<>(GamepadControl.class);

    /**
     * Reads the configuration.
     *
     * @param context any context of the app
     */
    GamepadDefaults(final Context context) {
        try (JsonReader reader = new JsonReader(new InputStreamReader(
                context.getAssets().open(FILE), StandardCharsets.UTF_8))) {
            reader.beginObject();
            while (reader.hasNext()) {
                readButton(reader, button(reader.nextName()));
            }
            reader.endObject();
        } catch (IOException e) {
            throw new IllegalStateException("Can't read assets/" + FILE, e);
        }
        for (GamepadControl control : GamepadControl.values()) {
            if (control.isButton() && !keys.containsKey(control)) {
                throw invalid("button " + control.label()
                        + " is missing or has no \"key\"");
            }
        }
    }

    /**
     * Whether a control is on screen unless the player changes it.
     *
     * @param control a control
     * @return false for a button that the configuration disables
     */
    boolean isEnabled(final GamepadControl control) {
        return enabled.contains(control);
    }

    /**
     * The key a button presses unless the player changes it.
     *
     * @param button a button, A to R
     * @return the Android keycode
     */
    int key(final GamepadControl button) {
        return keys.get(button);
    }

    /**
     * Reads one button's settings. It is enabled unless they say otherwise.
     *
     * @param reader the configuration, at the button's settings
     * @param button the button
     * @throws IOException if reading fails
     */
    private void readButton(final JsonReader reader,
            final GamepadControl button) throws IOException {
        enabled.add(button);
        reader.beginObject();
        while (reader.hasNext()) {
            String name = reader.nextName();
            if ("key".equals(name)) {
                keys.put(button, keyCode(reader.nextString()));
            } else if ("enabled".equals(name)) {
                if (!reader.nextBoolean()) {
                    enabled.remove(button);
                }
            } else {
                throw invalid("unknown setting \"" + name + "\" in button "
                        + button.label());
            }
        }
        reader.endObject();
    }

    /**
     * Finds a button by its name.
     *
     * @param name the name in the configuration
     * @return the button
     */
    private static GamepadControl button(final String name) {
        for (GamepadControl control : GamepadControl.values()) {
            if (control.isButton() && control.label().equals(name)) {
                return control;
            }
        }
        throw invalid("unknown button \"" + name + "\"");
    }

    /**
     * Finds a key by its name.
     *
     * @param name an Android keycode's name, without KEYCODE_
     * @return the Android keycode
     */
    private static int keyCode(final String name) {
        int code = KeyEvent.keyCodeFromString("KEYCODE_" + name);
        if (code == KeyEvent.KEYCODE_UNKNOWN) {
            throw invalid("unknown key \"" + name + "\"");
        }
        return code;
    }

    /**
     * Describes a mistake in the configuration.
     *
     * @param problem what is wrong
     * @return the exception to throw
     */
    private static IllegalStateException invalid(final String problem) {
        return new IllegalStateException("assets/" + FILE + ": " + problem);
    }
}
