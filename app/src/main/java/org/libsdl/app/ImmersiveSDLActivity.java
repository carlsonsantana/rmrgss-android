package org.libsdl.app;

/**
 * Keeps the game in immersive fullscreen (status and navigation bars hidden), ADR 0023.
 *
 * SDL leaves fullscreen whenever the window is "minimized", which on Android is every native
 * pause (Home, and our touch pad editor), and enters it again on resume. Each switch shows or
 * hides the system bars, which resizes the surface, and each resize makes SDL resume the engine,
 * so the editor's pause would undo itself. Asking for the non-fullscreen style is pointless on a
 * phone anyway, so every window style request becomes fullscreen.
 *
 * This lives in SDL's package because {@code sendCommand} is package-private; GameActivity
 * extends this class.
 */
public abstract class ImmersiveSDLActivity extends SDLActivity {
    @Override
    boolean sendCommand(int command, Object data) {
        if (command == COMMAND_CHANGE_WINDOW_STYLE) {
            data = 1;
        }
        return super.sendCommand(command, data);
    }
}
