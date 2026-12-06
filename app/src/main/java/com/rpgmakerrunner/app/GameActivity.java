package com.rpgmakerrunner.app;

import android.os.Bundle;
import android.system.ErrnoException;
import android.system.Os;
import android.util.Log;
import android.view.InputDevice;
import android.view.KeyCharacterMap;
import android.view.KeyEvent;
import android.view.ViewGroup;

import java.io.File;

import org.libsdl.app.SDLActivity;

/**
 * App entry point: a thin subclass of SDL's SDLActivity (ADR 0007).
 * SDL loads the libraries below in order, then calls SDL_main() in the last one (mkxp-z).
 * The game baked into assets/game/ is extracted to <filesDir>/game before the engine starts
 * (ADR 0008, 0016). A touch gamepad overlay makes it playable without a keyboard (ADR 0009, 0017).
 */
public class GameActivity extends SDLActivity {
    private static final String TAG = "RPGRunner";

    private final KeyInjector keys = new KeyInjector();
    private TouchGamepadView gamepad;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        // mkxp-z reads the game directory from $SRCDIR (on __linux__, which includes Android)
        // before falling back to SDL_GetBasePath(), which SDL2 doesn't support on Android.
        // The game lives in <filesDir>/game (ADR 0008); it must be set before SDL_main runs.
        File gameDir = GameInstaller.gameDir(this);
        try {
            Os.setenv("SRCDIR", gameDir.getAbsolutePath(), true);
        } catch (ErrnoException e) {
            Log.e(TAG, "setenv SRCDIR failed", e);
        }
        Log.i(TAG, "SRCDIR=" + gameDir.getAbsolutePath());
        super.onCreate(savedInstanceState);

        // Touch gamepad above the SDL surface (mLayout is null if the libraries failed to load).
        if (mLayout != null) {
            gamepad = new TouchGamepadView(this, keys);
            mLayout.addView(gamepad, new ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }
    }

    /**
     * Back = Esc = Input::B (cancel / open the menu), as RPG Maker games expect; leaving the
     * game is the game's own Quit, or Home. The press goes through the KeyInjector so even an
     * instant DOWN+UP (gesture navigation, `input keyevent BACK`) is held long enough for
     * mkxp-z to see it. ADR 0017.
     */
    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (mBrokenLibraries) {
            return super.dispatchKeyEvent(event);
        }
        int code = event.getKeyCode();
        if (code == KeyEvent.KEYCODE_BACK) {
            if (event.getAction() == KeyEvent.ACTION_DOWN) {
                keys.down(KeyEvent.KEYCODE_ESCAPE);
            } else if (event.getAction() == KeyEvent.ACTION_UP) {
                keys.up(KeyEvent.KEYCODE_ESCAPE);
            }
            return true;
        }
        // A real keyboard / gamepad is in use: hide the overlay until the next touch.
        if (gamepad != null && event.getDeviceId() != KeyCharacterMap.VIRTUAL_KEYBOARD
                && (event.getSource() & (InputDevice.SOURCE_KEYBOARD | InputDevice.SOURCE_GAMEPAD
                        | InputDevice.SOURCE_DPAD)) != 0
                && code != KeyEvent.KEYCODE_VOLUME_UP && code != KeyEvent.KEYCODE_VOLUME_DOWN) {
            gamepad.hideForPhysicalInput();
        }
        return super.dispatchKeyEvent(event);
    }

    /** No key may stay held while we are not in front (SDL also drops its own key state). */
    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (!hasFocus) {
            releaseVirtualKeys();
        }
    }

    @Override
    protected void onPause() {
        releaseVirtualKeys();
        super.onPause();
    }

    private void releaseVirtualKeys() {
        keys.releaseAll();
        if (gamepad != null) {
            gamepad.reset();
        }
    }

    /**
     * SDL calls this on the SDL thread right before SDL_main(): the ideal hook to install the
     * game: off the UI thread (no ANR for big games) and guaranteed to finish before mkxp-z
     * reads anything. ADR 0016.
     */
    @Override
    protected String[] getArguments() {
        if (!GameInstaller.ensureInstalled(this)) {
            Log.e(TAG, "game not installed; mkxp-z will report the missing files");
        }
        return super.getArguments();
    }

    /**
     * mkxp-z is one-shot per process: PhysFS, the Ruby VM (no re-init after ruby_cleanup) and
     * engine statics can't be started twice. Android keeps the process cached after the game
     * quits, and a relaunch would re-run SDL_main in it → SIGSEGV in PHYSFS_init. So end the
     * process once SDL has shut down (super.onDestroy() joins the SDL thread). ADR 0015.
     */
    @Override
    protected void onDestroy() {
        super.onDestroy();
        Log.i(TAG, "engine finished; ending process so the next launch starts fresh");
        System.exit(0);
    }

    @Override
    protected String[] getLibraries() {
        return new String[] {
            "SDL2",
            "SDL2_image",
            "SDL2_ttf",
            "SDL2_sound",
            "openal",
            "ruby",
            "runnerinput", // touch pad: F13-F20 key events (ADR 0019)
            "main",   // mkxp-z; must be last: SDL runs SDL_main() from it
        };
    }
}
