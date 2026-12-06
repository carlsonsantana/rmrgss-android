/*
 * Touch pad -> SDL keyboard events for scancodes Android has no keycode for (ADR 0019).
 *
 * SDLActivity.onNativeKeyDown() only takes Android keycodes, and Android has nothing that SDL
 * translates to F13-F24. The touch pad's RPG Maker buttons use F13-F20 precisely because no
 * real keyboard, gamepad or game binding produces them; compat.rb maps them to game actions.
 *
 * mkxp-z's event thread keeps its own key state from SDL_KEYDOWN/UP (only the scancode is
 * read), so a pushed event is all it needs. SDL_PushEvent is thread-safe; before SDL_Init the
 * push simply fails, which is harmless.
 */
#include <jni.h>
#include "SDL.h"

JNIEXPORT void JNICALL
Java_com_rpgmakerrunner_app_KeyInjector_nativeScancode(JNIEnv *env, jclass cls,
                                                        jint scancode, jboolean down)
{
    (void)env; (void)cls;
    if (scancode <= SDL_SCANCODE_UNKNOWN || scancode >= SDL_NUM_SCANCODES)
        return;
    SDL_Event ev;
    SDL_zero(ev);
    ev.type = down ? SDL_KEYDOWN : SDL_KEYUP;
    ev.key.timestamp = SDL_GetTicks();
    ev.key.state = down ? SDL_PRESSED : SDL_RELEASED;
    ev.key.keysym.scancode = (SDL_Scancode)scancode;
    ev.key.keysym.sym = SDL_GetKeyFromScancode((SDL_Scancode)scancode);
    SDL_PushEvent(&ev);
}
