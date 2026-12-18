package org.libsdl.app;

/**
 * Keeps the game in immersive fullscreen (status and navigation bars hidden),
 * ADR 0023.
 *
 * SDL leaves fullscreen whenever the window is "minimized", which on Android is
 * every native pause (Home, and our touch pad editor), and enters it again on
 * resume. Each switch shows or hides the system bars, which resizes the
 * surface, and each resize makes SDL resume the engine, so the editor's pause
 * would undo itself. Asking for the non-fullscreen style is pointless on a
 * phone anyway, so every window style request becomes fullscreen.
 *
 * This lives in SDL's package because {@code sendCommand} is package-private;
 * GameActivity extends this class.
 */
public abstract class ImmersiveSDLActivity extends SDLActivity {
    /** SDL's argument of COMMAND_CHANGE_WINDOW_STYLE for fullscreen. */
    private static final int STYLE_FULLSCREEN = 1;

    /**
     * Turns every window style change into fullscreen; other commands go to
     * SDL unchanged.
     *
     * @param command the SDL command
     * @param data the command's argument
     * @return whether SDL handled the command
     */
    @Override
    final boolean sendCommand(final int command, final Object data) {
        Object arg = data;
        if (command == COMMAND_CHANGE_WINDOW_STYLE) {
            arg = STYLE_FULLSCREEN;
        }
        return super.sendCommand(command, arg);
    }
}
