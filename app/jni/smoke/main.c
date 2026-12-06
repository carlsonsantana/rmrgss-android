/*
 * Smoke test libmain.so (replaced by mkxp-z at M4). Logs to logcat tag "SDL/APP".
 *  M2: SDL window + renderer + input (bouncing square).
 *  M3: runs deps_check (every cross-compiled library, incl. a Ruby VM) first;
 *      background is GREEN if all checks pass, RED if any failed.
 */
#include "SDL.h"
#include "deps_check.h"

int main(int argc, char *argv[])
{
    (void)argc; (void)argv;
    SDL_version v;
    SDL_GetVersion(&v);
    SDL_Log("M2 smoke: SDL_main started, SDL %d.%d.%d, platform %s",
            v.major, v.minor, v.patch, SDL_GetPlatform());

    if (SDL_Init(SDL_INIT_VIDEO | SDL_INIT_EVENTS | SDL_INIT_AUDIO) != 0) {
        SDL_Log("M2 smoke: SDL_Init failed: %s", SDL_GetError());
        return 1;
    }

    SDL_Window *win = SDL_CreateWindow("M2 smoke", SDL_WINDOWPOS_UNDEFINED,
                                       SDL_WINDOWPOS_UNDEFINED, 0, 0,
                                       SDL_WINDOW_FULLSCREEN | SDL_WINDOW_SHOWN);
    if (!win) {
        SDL_Log("M2 smoke: SDL_CreateWindow failed: %s", SDL_GetError());
        SDL_Quit();
        return 1;
    }
    SDL_Renderer *ren = SDL_CreateRenderer(win, -1, SDL_RENDERER_ACCELERATED | SDL_RENDERER_PRESENTVSYNC);
    if (!ren) {
        SDL_Log("M2 smoke: SDL_CreateRenderer failed: %s", SDL_GetError());
        SDL_DestroyWindow(win);
        SDL_Quit();
        return 1;
    }

    SDL_RendererInfo info;
    SDL_GetRendererInfo(ren, &info);
    int w = 0, h = 0;
    SDL_GetRendererOutputSize(ren, &w, &h);
    SDL_Log("M2 smoke: renderer=%s output=%dx%d", info.name, w, h);

    const int deps_ok = deps_check_run();

    int x = 0, y = 0, dx = 7, dy = 5;
    const int size = (w < h ? w : h) / 6;
    Uint32 frame = 0;
    SDL_bool running = SDL_TRUE;

    while (running) {
        SDL_Event e;
        while (SDL_PollEvent(&e)) {
            switch (e.type) {
            case SDL_QUIT:
                running = SDL_FALSE;
                break;
            case SDL_KEYDOWN:
                SDL_Log("M2 smoke: key %s", SDL_GetKeyName(e.key.keysym.sym));
                if (e.key.keysym.sym == SDLK_AC_BACK) running = SDL_FALSE;
                break;
            case SDL_FINGERDOWN:
                SDL_Log("M2 smoke: touch at %.2f,%.2f", e.tfinger.x, e.tfinger.y);
                break;
            }
        }

        /* Pulsing green (all deps OK) or red (a dep check failed). */
        Uint8 pulse = (Uint8)(96 + (frame * 2) % 128);
        if (deps_ok) SDL_SetRenderDrawColor(ren, 0, pulse, 0, 255);
        else         SDL_SetRenderDrawColor(ren, pulse, 0, 0, 255);
        SDL_RenderClear(ren);

        x += dx; y += dy;
        if (x < 0 || x + size > w) { dx = -dx; x += 2 * dx; }
        if (y < 0 || y + size > h) { dy = -dy; y += 2 * dy; }
        SDL_Rect rect = { x, y, size, size };
        SDL_SetRenderDrawColor(ren, 255, 255, 255, 255);
        SDL_RenderFillRect(ren, &rect);
        SDL_RenderPresent(ren);

        if (frame % 120 == 0) SDL_Log("M2 smoke: frame %u", frame);
        frame++;
    }

    SDL_Log("M2 smoke: exiting after %u frames", frame);
    SDL_DestroyRenderer(ren);
    SDL_DestroyWindow(win);
    SDL_Quit();
    return 0;
}
