package br.com.carlsonsantana.gamedev.rmrgss;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/**
 * Touch pad layout editor (ADR 0022), opened by the gear button. While it is
 * open the game is paused (GameActivity) and the pad is in edit mode: drag a
 * control to move it, tap it to change its key or remove it. A small panel in
 * the middle of the screen offers Add (only controls not on screen: each exists
 * once), Reset and Done, and the licenses screen (ADR 0052). Back = Done.
 */
final class GamepadEditor implements TouchGamepadView.Listener {
    /** Theme of the editor's dialogs. */
    private static final int DIALOG_THEME =
            android.R.style.Theme_DeviceDefault_Dialog_Alert;
    /** Panel padding and corner radius, in dp. */
    private static final int PANEL_PADDING_DP = 12;
    /** Panel background: opaque dark grey. */
    private static final int PANEL_COLOR = 0xFF202020;
    /** Panel title colour: white. */
    private static final int TITLE_COLOR = 0xFFFFFFFF;
    /** Panel title size, in sp. */
    private static final int TITLE_SIZE_SP = 18;
    /** Hint text colour: light grey. */
    private static final int HINT_COLOR = 0xFFCCCCCC;
    /** Hint text size, in sp. */
    private static final int HINT_SIZE_SP = 13;
    /** Space above the hint, in dp. */
    private static final int HINT_TOP_DP = 4;
    /** Space below the hint, in dp. */
    private static final int HINT_BOTTOM_DP = 8;

    /** The game's activity. */
    private final Activity activity;
    /** The touch pad being edited. */
    private final TouchGamepadView pad;
    /** The pad's saved setup. */
    private final GamepadConfig config;
    /** Pauses and resumes the game. */
    private final Host host;
    /** The layout above the SDL surface: shows the panel. */
    private final FrameLayout overlay;
    /** The Add / Reset / Done panel, while editing. */
    private View panel;

    /**
     * Builds the editor, closed.
     *
     * @param act the game's activity
     * @param layout the layout above the SDL surface
     * @param padView the touch pad to edit
     * @param cfg the pad's saved setup
     * @param editorHost pauses and resumes the game
     */
    GamepadEditor(final Activity act, final FrameLayout layout,
            final TouchGamepadView padView, final GamepadConfig cfg,
            final Host editorHost) {
        this.activity = act;
        this.pad = padView;
        this.config = cfg;
        this.host = editorHost;
        this.overlay = layout;
        pad.setListener(this);
    }

    /**
     * Whether the editor is open.
     *
     * @return true while editing
     */
    boolean isOpen() {
        return pad.isEditing();
    }

    /** Opens the editor and pauses the game. */
    void open() {
        if (isOpen()) {
            return;
        }
        pad.setEditing(true);
        // Built each time: the language may have changed since (ADR 0053).
        panel = buildPanel();
        overlay.addView(panel, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        host.onEditorOpened();
    }

    /** Closes the editor and resumes the game. */
    void close() {
        if (!isOpen()) {
            return;
        }
        pad.setEditing(false);
        overlay.removeView(panel);
        host.onEditorClosed();
    }

    // ---- TouchGamepadView.Listener ------------------------------------------

    @Override
    public void onSettingsTapped() {
        open();
    }

    @Override
    public void onControlTapped(final GamepadControl control) {
        if (control == GamepadControl.SETTINGS) {
            dialog().setTitle(R.string.editor_settings_title)
                    .setMessage(R.string.editor_settings_message)
                    .setPositiveButton(android.R.string.ok, null)
                    .show();
            return;
        }
        if (control == GamepadControl.DPAD) {
            dialog().setTitle(R.string.editor_dpad_title)
                    .setItems(new String[] {
                        activity.getString(R.string.editor_remove),
                    },
                            (d, which) -> remove(control))
                    .setNegativeButton(android.R.string.cancel, null)
                    .show();
            return;
        }
        String title = activity.getString(R.string.editor_button_title,
                control.label(), GamepadConfig.keyName(
                        activity.getResources(), config.key(control)));
        dialog().setTitle(title)
                .setItems(new String[] {
                    activity.getString(R.string.editor_change_key),
                    activity.getString(R.string.editor_remove),
                },
                        (d, which) -> {
                    if (which == 0) {
                        pickKey(control);
                    } else {
                        remove(control);
                    }
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    // ---- actions ------------------------------------------------------------

    /**
     * Lets the player choose the key a button presses.
     *
     * @param button a button, A to R
     */
    private void pickKey(final GamepadControl button) {
        int current = -1;
        for (int i = 0; i < GamepadConfig.KEY_CHOICES.length; i++) {
            if (GamepadConfig.KEY_CHOICES[i] == config.key(button)) {
                current = i;
            }
        }
        int def = config.defaultKey(button);
        dialog().setTitle(activity.getString(R.string.editor_key_title,
                        button.label()))
                .setSingleChoiceItems(GamepadConfig.keyChoiceNames(
                        activity.getResources()), current,
                        (d, which) -> {
                    config.setKey(button, GamepadConfig.KEY_CHOICES[which]);
                    pad.invalidate();
                    d.dismiss();
                })
                .setNeutralButton(activity.getString(
                        R.string.editor_key_default,
                        GamepadConfig.keyName(activity.getResources(),
                                def)), (d, w) -> {
                    config.setKey(button, def);
                    pad.invalidate();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    /**
     * Takes a control off the screen.
     *
     * @param control a control
     */
    private void remove(final GamepadControl control) {
        config.setPresent(control, false);
        pad.invalidate();
    }

    /** Lets the player add a control that is not on screen. */
    private void add() {
        List<GamepadControl> missing = new ArrayList<>();
        List<String> names = new ArrayList<>();
        for (GamepadControl control : GamepadControl.values()) {
            if (config.isPresent(control)) {
                continue;
            }
            missing.add(control);
            names.add(control.isButton()
                    ? activity.getString(R.string.editor_button_name,
                            control.label())
                    : activity.getString(R.string.editor_dpad_title));
        }
        if (missing.isEmpty()) {
            dialog().setTitle(R.string.editor_add_title)
                    .setMessage(R.string.editor_add_none)
                    .setPositiveButton(android.R.string.ok, null)
                    .show();
            return;
        }
        dialog().setTitle(R.string.editor_add_title)
                .setItems(names.toArray(new String[0]), (d, which) -> {
                    config.setPresent(missing.get(which), true);
                    pad.invalidate();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    /** Lets the player restore the default layout or the default keys. */
    private void reset() {
        dialog().setTitle(R.string.editor_reset_title)
                .setItems(new String[] {
                    activity.getString(R.string.editor_reset_layout),
                    activity.getString(R.string.editor_reset_keys),
                }, (d, which) -> {
                    if (which == 0) {
                        config.resetLayout();
                        pad.layoutControls();
                    } else {
                        config.resetKeys();
                        pad.invalidate();
                    }
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    /**
     * A builder for the editor's dialogs.
     *
     * @return a new builder with the editor's theme
     */
    private AlertDialog.Builder dialog() {
        return new AlertDialog.Builder(activity, DIALOG_THEME);
    }

    // ---- panel --------------------------------------------------------------

    /**
     * Builds the panel: a title, a hint, the Add / Reset / Done buttons and
     * the licenses button.
     *
     * @return the panel
     */
    private View buildPanel() {
        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        int padding = dp(PANEL_PADDING_DP);
        box.setPadding(padding, padding, padding, padding);
        GradientDrawable background = new GradientDrawable();
        background.setColor(PANEL_COLOR);
        background.setCornerRadius(dp(PANEL_PADDING_DP));
        box.setBackground(background);

        TextView title = new TextView(activity);
        title.setText(R.string.editor_title);
        title.setTextColor(TITLE_COLOR);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, TITLE_SIZE_SP);
        title.setGravity(Gravity.CENTER);
        box.addView(title);

        TextView hint = new TextView(activity);
        hint.setText(R.string.editor_hint);
        hint.setTextColor(HINT_COLOR);
        hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, HINT_SIZE_SP);
        hint.setGravity(Gravity.CENTER);
        hint.setPadding(0, dp(HINT_TOP_DP), 0, dp(HINT_BOTTOM_DP));
        box.addView(hint);

        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        // The row is as wide as the panel, which long translations widen.
        row.setGravity(Gravity.CENTER_HORIZONTAL);
        row.addView(button(R.string.editor_add, v -> add()));
        row.addView(button(R.string.editor_reset, v -> reset()));
        row.addView(button(R.string.editor_done, v -> close()));
        box.addView(row);
        box.addView(button(R.string.about_title, v -> activity.startActivity(
                new Intent(activity, AboutActivity.class))));
        // Touches on the panel must not reach the pad underneath.
        box.setClickable(true);
        return box;
    }

    /**
     * A panel button.
     *
     * @param label the button's text, a string resource
     * @param onTap what a tap does
     * @return the button
     */
    private Button button(final int label, final View.OnClickListener onTap) {
        Button button = new Button(activity);
        button.setText(label);
        button.setAllCaps(false);
        // A physical keyboard's keys keep going to SDL.
        button.setFocusable(false);
        button.setOnClickListener(onTap);
        return button;
    }

    /**
     * Converts dp to pixels.
     *
     * @param length a length in dp
     * @return the length in pixels, rounded
     */
    private int dp(final int length) {
        return Math.round(
                length * activity.getResources().getDisplayMetrics().density);
    }

    /** What the editor tells its activity. */
    interface Host {
        /** The editor opened: pause the game. */
        void onEditorOpened();

        /** The editor closed: resume the game. */
        void onEditorClosed();
    }
}
