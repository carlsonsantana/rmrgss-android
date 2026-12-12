package br.com.carlsonsantana.gamedev.rmrgss;

import android.content.Context;
import android.os.Bundle;
import android.util.Log;
import android.view.InputDevice;
import android.view.KeyCharacterMap;
import android.view.KeyEvent;
import android.view.SurfaceHolder;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import org.libsdl.app.ImmersiveSDLActivity;
import org.libsdl.app.SDLActivity;
import org.libsdl.app.SDLSurface;

/**
 * App entry point: a thin subclass of SDL's SDLActivity (ADR 0007).
 * SDL loads the libraries below in order, then calls SDL_main() in the last one (mkxp-z).
 * The game baked into assets/game/ is extracted to <filesDir>/game before the engine starts
 * (ADR 0008, 0016). A touch gamepad overlay makes it playable without a keyboard (ADR 0009, 0017);
 * its gear button opens a layout / key mapping editor that pauses the game (ADR 0022).
 */
public class GameActivity extends ImmersiveSDLActivity {
    private static final String TAG = "rmrgss";

    private final KeyInjector keys = new KeyInjector();
    private TouchGamepadView gamepad;
    private GamepadEditor editor;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        // mLayout is null if the native libraries failed to load.
        if (mLayout != null) {
            // mkxp-z reads the game directory from $SRCDIR (on __linux__, which includes Android)
            // before falling back to SDL_GetBasePath(), which SDL2 doesn't support on Android.
            // The game lives in <filesDir>/game (ADR 0008); it must be set before SDL_main runs
            // (SDL thread, after onCreate). Set through SDL's JNI, not android.system.Os.setenv:
            // the variable must land in the environment of the libc the native libs use. Under
            // ARM translation (native bridge) that is a separate guest libc (ADR 0024).
            String gameDir = GameInstaller.gameDir(this).getAbsolutePath();
            SDLActivity.nativeSetenv("SRCDIR", gameDir);
            Log.i(TAG, "SRCDIR=" + gameDir);

            // Touch gamepad above the SDL surface.
            FrameLayout overlay = new FrameLayout(this);
            gamepad = new TouchGamepadView(this, keys, new GamepadConfig(this));
            overlay.addView(gamepad, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            editor = new GamepadEditor(this, overlay, gamepad, gamepad.config(),
                    new GamepadEditor.Host() {
                        @Override
                        public void onEditorOpened() {
                            pauseGameForEditor();
                        }

                        @Override
                        public void onEditorClosed() {
                            resumeGameAfterEditor();
                        }
                    });
            mLayout.addView(overlay, new ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }
    }

    /**
     * The game is frozen while the editor is open: the same SDL pause as going to Home
     * (SDL blocks the engine's event loop until resumed). ADR 0022.
     */
    private void pauseGameForEditor() {
        releaseVirtualKeys();
        SDLActivity.mNextNativeState = SDLActivity.NativeState.PAUSED;
        SDLActivity.handleNativeState();
    }

    /**
     * SDL resumes the engine on every surface change (e.g. a rotation). While the editor is
     * open the game must stay paused: SDL only resumes with window focus, so hide it from SDL
     * for that call. The surface still gets its new size. ADR 0023.
     */
    @Override
    protected SDLSurface createSDLSurface(Context context) {
        return new SDLSurface(context) {
            @Override
            public void surfaceChanged(SurfaceHolder holder, int format, int width, int height) {
                boolean editing = editor != null && editor.isOpen();
                boolean focus = SDLActivity.mHasFocus;
                if (editing) SDLActivity.mHasFocus = false;
                try {
                    super.surfaceChanged(holder, format, width, height);
                } finally {
                    if (editing) SDLActivity.mHasFocus = focus;
                }
            }
        };
    }

    /** SDL's own focus-gained path: resumes the engine (if we are resumed and focused). */
    private void resumeGameAfterEditor() {
        super.onWindowFocusChanged(hasWindowFocus());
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
        if (editor != null && editor.isOpen()) {
            // Game paused: Back = Done; other keys must not queue up in SDL meanwhile.
            if (code == KeyEvent.KEYCODE_VOLUME_UP || code == KeyEvent.KEYCODE_VOLUME_DOWN) {
                return super.dispatchKeyEvent(event);
            }
            if (code == KeyEvent.KEYCODE_BACK && event.getAction() == KeyEvent.ACTION_UP) {
                editor.close();
            }
            return true;
        }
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
        if (hasFocus && editor != null && editor.isOpen()) {
            // Back from an editor dialog (or Home): stay paused; Done resumes. ADR 0022.
            return;
        }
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
            "main",   // mkxp-z; must be last: SDL runs SDL_main() from it
        };
    }
}
