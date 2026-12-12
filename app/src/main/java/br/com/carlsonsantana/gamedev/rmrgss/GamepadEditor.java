package br.com.carlsonsantana.gamedev.rmrgss;

import static br.com.carlsonsantana.gamedev.rmrgss.GamepadConfig.BUTTON_COUNT;
import static br.com.carlsonsantana.gamedev.rmrgss.GamepadConfig.COUNT;
import static br.com.carlsonsantana.gamedev.rmrgss.GamepadConfig.DPAD;
import static br.com.carlsonsantana.gamedev.rmrgss.GamepadConfig.LABELS;
import static br.com.carlsonsantana.gamedev.rmrgss.GamepadConfig.SETTINGS;

import android.app.Activity;
import android.app.AlertDialog;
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
 * Touch pad layout editor (ADR 0022), opened by the gear button. While it is open the game is
 * paused (GameActivity) and the pad is in edit mode: drag a control to move it, tap it to
 * change its key or remove it. A small panel in the middle of the screen offers Add (only
 * controls not on screen: each exists once), Reset and Done. Back = Done.
 */
final class GamepadEditor implements TouchGamepadView.Listener {
    interface Host {
        void onEditorOpened();
        void onEditorClosed();
    }

    private static final int DIALOG_THEME = android.R.style.Theme_DeviceDefault_Dialog_Alert;

    private final Activity activity;
    private final TouchGamepadView pad;
    private final GamepadConfig config;
    private final Host host;
    private final View panel;

    GamepadEditor(Activity activity, FrameLayout overlay, TouchGamepadView pad,
                  GamepadConfig config, Host host) {
        this.activity = activity;
        this.pad = pad;
        this.config = config;
        this.host = host;
        panel = buildPanel();
        panel.setVisibility(View.GONE);
        overlay.addView(panel, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER));
        pad.setListener(this);
    }

    boolean isOpen() {
        return pad.isEditing();
    }

    void open() {
        if (isOpen()) return;
        pad.setEditing(true);
        panel.setVisibility(View.VISIBLE);
        host.onEditorOpened();
    }

    void close() {
        if (!isOpen()) return;
        pad.setEditing(false);
        panel.setVisibility(View.GONE);
        host.onEditorClosed();
    }

    // ---- TouchGamepadView.Listener -------------------------------------------------------

    @Override
    public void onSettingsTapped() {
        open();
    }

    @Override
    public void onControlTapped(int control) {
        if (control == SETTINGS) {
            dialog().setTitle("Settings button")
                    .setMessage("This button opens the editor, so it can't be removed. "
                            + "Drag it to move it.")
                    .setPositiveButton(android.R.string.ok, null)
                    .show();
            return;
        }
        if (control == DPAD) {
            dialog().setTitle("D-pad")
                    .setItems(new String[] {"Remove"}, (d, which) -> remove(control))
                    .setNegativeButton(android.R.string.cancel, null)
                    .show();
            return;
        }
        String title = "Button " + LABELS[control] + "  →  "
                + GamepadConfig.keyName(config.key(control));
        dialog().setTitle(title)
                .setItems(new String[] {"Change key…", "Remove"}, (d, which) -> {
                    if (which == 0) pickKey(control); else remove(control);
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    // ---- actions -------------------------------------------------------------------------

    private void pickKey(int button) {
        int current = -1;
        for (int i = 0; i < GamepadConfig.KEY_CHOICES.length; i++) {
            if (GamepadConfig.KEY_CHOICES[i] == config.key(button)) current = i;
        }
        int def = GamepadConfig.DEFAULT_KEYS[button];
        dialog().setTitle("Key for button " + LABELS[button])
                .setSingleChoiceItems(GamepadConfig.keyChoiceNames(), current, (d, which) -> {
                    config.setKey(button, GamepadConfig.KEY_CHOICES[which]);
                    pad.invalidate();
                    d.dismiss();
                })
                .setNeutralButton("Default (" + GamepadConfig.keyName(def) + ")", (d, w) -> {
                    config.setKey(button, def);
                    pad.invalidate();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void remove(int control) {
        config.setPresent(control, false);
        pad.invalidate();
    }

    private void add() {
        List<Integer> missing = new ArrayList<>();
        List<String> names = new ArrayList<>();
        for (int c = 0; c < COUNT; c++) {
            if (config.isPresent(c)) continue;
            missing.add(c);
            names.add(c < BUTTON_COUNT ? "Button " + LABELS[c] : LABELS[c]);
        }
        if (missing.isEmpty()) {
            dialog().setTitle("Add a button")
                    .setMessage("Every button is already on screen. Each button can only "
                            + "be added once.")
                    .setPositiveButton(android.R.string.ok, null)
                    .show();
            return;
        }
        dialog().setTitle("Add a button")
                .setItems(names.toArray(new String[0]), (d, which) -> {
                    config.setPresent(missing.get(which), true);
                    pad.invalidate();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void reset() {
        dialog().setTitle("Reset")
                .setItems(new String[] {"Default layout (all buttons, default places)",
                        "Default keys (VX Ace keys)"}, (d, which) -> {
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

    private AlertDialog.Builder dialog() {
        return new AlertDialog.Builder(activity, DIALOG_THEME);
    }

    // ---- panel ---------------------------------------------------------------------------

    private View buildPanel() {
        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        int pad = dp(12);
        box.setPadding(pad, pad, pad, pad);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xFF202020);
        bg.setCornerRadius(dp(12));
        box.setBackground(bg);

        TextView title = new TextView(activity);
        title.setText("Edit touch controls");
        title.setTextColor(0xFFFFFFFF);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        title.setGravity(Gravity.CENTER);
        box.addView(title);

        TextView hint = new TextView(activity);
        hint.setText("Drag a button to move it.\nTap it to change its key or remove it.");
        hint.setTextColor(0xFFCCCCCC);
        hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        hint.setGravity(Gravity.CENTER);
        hint.setPadding(0, dp(4), 0, dp(8));
        box.addView(hint);

        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.addView(button("Add", v -> add()));
        row.addView(button("Reset", v -> reset()));
        row.addView(button("Done", v -> close()));
        box.addView(row);
        // Touches on the panel must not reach the pad underneath.
        box.setClickable(true);
        return box;
    }

    private Button button(String label, View.OnClickListener l) {
        Button b = new Button(activity);
        b.setText(label);
        b.setAllCaps(false);
        b.setFocusable(false); // a physical keyboard's keys keep going to SDL
        b.setOnClickListener(l);
        return b;
    }

    private int dp(int v) {
        return Math.round(v * activity.getResources().getDisplayMetrics().density);
    }
}
