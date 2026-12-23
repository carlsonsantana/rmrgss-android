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
 * App entry point: a thin subclass of SDL's SDLActivity (ADR 0007). SDL loads
 * the libraries below in order, then calls SDL_main() in the last one (mkxp-z).
 * The engine reads the game baked into assets/game/ from the APK and runs in
 * <filesDir>/game, prepared before it starts (ADR 0016, 0048). A touch gamepad
 * overlay makes it playable without a keyboard (ADR 0009, 0017); its gear
 * button opens a layout / key mapping editor that pauses the game (ADR 0022).
 */
public final class GameActivity extends ImmersiveSDLActivity {
    /** Logcat tag. */
    private static final String TAG = "rmrgss";

    /** Holds every virtual key press long enough for mkxp-z (ADR 0017). */
    private final KeyInjector keys = new KeyInjector();
    /** The touch gamepad overlay; null if the native libraries failed. */
    private TouchGamepadView gamepad;
    /** The touch pad editor; null if the native libraries failed. */
    private GamepadEditor editor;

    @Override
    protected void onCreate(final Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        // mLayout is null if the native libraries failed to load.
        if (mLayout != null) {
            // mkxp-z reads the game directory from $SRCDIR (on __linux__, which
            // includes Android) before falling back to SDL_GetBasePath(), which
            // SDL2 doesn't support on Android. The game lives in
            // <filesDir>/game (ADR 0008); it must be set before SDL_main runs
            // (SDL thread, after onCreate). Set through SDL's JNI, not
            // android.system.Os.setenv: the variable must land in the
            // environment of the libc the native libs use. Under ARM
            // translation (native bridge) that is a separate guest libc
            // (ADR 0024).
            String gameDir = GameInstaller.gameDir(this).getAbsolutePath();
            SDLActivity.nativeSetenv("SRCDIR", gameDir);
            Log.i(TAG, "SRCDIR=" + gameDir);
            // The engine reads the game from the APK itself, a zip whose path
            // changes on every update (ADR 0048).
            SDLActivity.nativeSetenv("GAME_APK", getPackageCodePath());

            // Touch gamepad above the SDL surface.
            FrameLayout overlay = new FrameLayout(this);
            gamepad = new TouchGamepadView(this, keys,
                    new GamepadConfig(this));
            overlay.addView(gamepad, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT));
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
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT));
        }
    }

    /**
     * The game is frozen while the editor is open: the same SDL pause as going
     * to Home (SDL blocks the engine's event loop until resumed). ADR 0022.
     */
    private void pauseGameForEditor() {
        releaseVirtualKeys();
        SDLActivity.mNextNativeState = SDLActivity.NativeState.PAUSED;
        SDLActivity.handleNativeState();
    }

    /**
     * SDL resumes the engine on every surface change (e.g. a rotation). While
     * the editor is open the game must stay paused: SDL only resumes with
     * window focus, so hide it from SDL for that call. The surface still gets
     * its new size. ADR 0023.
     *
     * @param context the activity
     * @return SDL's surface, with the editor-aware surfaceChanged
     */
    @Override
    protected SDLSurface createSDLSurface(final Context context) {
        return new SDLSurface(context) {
            @Override
            public void surfaceChanged(final SurfaceHolder holder,
                    final int format, final int width, final int height) {
                boolean editing = editor != null && editor.isOpen();
                boolean focus = SDLActivity.mHasFocus;
                if (editing) {
                    SDLActivity.mHasFocus = false;
                }
                try {
                    super.surfaceChanged(holder, format, width, height);
                } finally {
                    if (editing) {
                        SDLActivity.mHasFocus = focus;
                    }
                }
            }
        };
    }

    /**
     * SDL's own focus-gained path: resumes the engine (if we are resumed and
     * focused).
     */
    private void resumeGameAfterEditor() {
        super.onWindowFocusChanged(hasWindowFocus());
    }

    /**
     * Back = Esc = Input::B (cancel / open the menu), as RPG Maker games
     * expect; leaving the game is the game's own Quit, or Home. The press goes
     * through the KeyInjector so even an instant DOWN+UP (gesture navigation,
     * `input keyevent BACK`) is held long enough for mkxp-z to see it.
     * ADR 0017.
     *
     * @param event the key event
     * @return true if the event was consumed
     */
    @Override
    public boolean dispatchKeyEvent(final KeyEvent event) {
        if (mBrokenLibraries) {
            return super.dispatchKeyEvent(event);
        }
        int code = event.getKeyCode();
        if (editor != null && editor.isOpen()) {
            // Game paused: Back = Done; other keys must not queue up in SDL
            // meanwhile.
            if (isVolumeKey(code)) {
                return super.dispatchKeyEvent(event);
            }
            if (code == KeyEvent.KEYCODE_BACK
                    && event.getAction() == KeyEvent.ACTION_UP) {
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
        // A real keyboard / gamepad is in use: hide the overlay until the next
        // touch.
        int physical = InputDevice.SOURCE_KEYBOARD
                | InputDevice.SOURCE_GAMEPAD | InputDevice.SOURCE_DPAD;
        if (gamepad != null
                && event.getDeviceId() != KeyCharacterMap.VIRTUAL_KEYBOARD
                && (event.getSource() & physical) != 0
                && !isVolumeKey(code)) {
            gamepad.hideForPhysicalInput();
        }
        return super.dispatchKeyEvent(event);
    }

    /**
     * Volume keys always go to the system.
     *
     * @param code an Android keycode
     * @return true for volume up and volume down
     */
    private static boolean isVolumeKey(final int code) {
        return code == KeyEvent.KEYCODE_VOLUME_UP
                || code == KeyEvent.KEYCODE_VOLUME_DOWN;
    }

    /**
     * No key may stay held while we are not in front (SDL also drops its own
     * key state).
     *
     * @param hasFocus whether the window gained focus
     */
    @Override
    public void onWindowFocusChanged(final boolean hasFocus) {
        if (hasFocus && editor != null && editor.isOpen()) {
            // Back from an editor dialog (or Home): stay paused; Done resumes.
            // ADR 0022.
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

    /** Releases every virtual key and touch pad press. */
    private void releaseVirtualKeys() {
        keys.releaseAll();
        if (gamepad != null) {
            gamepad.reset();
        }
    }

    /**
     * SDL calls this on the SDL thread right before SDL_main(): the ideal hook
     * to install the game: off the UI thread (no ANR for big games) and
     * guaranteed to finish before mkxp-z reads anything. ADR 0016.
     *
     * @return SDL's arguments for SDL_main()
     */
    @Override
    protected String[] getArguments() {
        if (!GameInstaller.ensureInstalled(this)) {
            Log.e(TAG, "game not installed; mkxp-z will report the missing"
                    + " files");
        }
        return super.getArguments();
    }

    /**
     * mkxp-z is one-shot per process: PhysFS, the Ruby VM (no re-init after
     * ruby_cleanup) and engine statics can't be started twice. Android keeps
     * the process cached after the game quits, and a relaunch would re-run
     * SDL_main in it → SIGSEGV in PHYSFS_init. So end the process once SDL has
     * shut down (super.onDestroy() joins the SDL thread). ADR 0015.
     */
    @Override
    protected void onDestroy() {
        super.onDestroy();
        Log.i(TAG, "engine finished; ending process so the next launch"
                + " starts fresh");
        System.exit(0);
    }

    @Override
    protected String[] getLibraries() {
        // One library: mkxp-z with SDL2, SDL_image/ttf/sound, OpenAL and Ruby
        // linked in statically (ADR 0035). SDL runs SDL_main() from the last
        // (here, only) entry.
        return new String[] {"main"};
    }
}
