package com.rpgmakerrunner.app;

import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.SparseArray;
import android.util.SparseLongArray;

import org.libsdl.app.SDLActivity;

/**
 * Feeds virtual key presses into SDL as if they came from a keyboard (ADR 0017).
 *
 * A key is either an Android keycode, which SDL maps to a scancode (DPAD_* -> arrows,
 * ESCAPE -> Escape), or {@link #scancode(int)}: an SDL scancode pushed straight into SDL's event
 * queue by librunnerinput, for keys Android has no keycode for (F13-F20, ADR 0019).
 *
 * mkxp-z samples key *state* once per frame, so a press released within the same frame is
 * never seen. Every press is therefore held for at least {@link #MIN_HOLD_MS}; a release that
 * comes sooner is deferred. UI thread only.
 */
final class KeyInjector {
    /** About 3 frames at 60 fps: survives frame-time jitter, short enough to feel instant. */
    static final long MIN_HOLD_MS = 50;

    /** Keys at or above this are SDL scancodes, not Android keycodes. */
    private static final int SCANCODE_BASE = 0x10000;

    /** The key id of an SDL scancode. */
    static int scancode(int sdlScancode) {
        return SCANCODE_BASE + sdlScancode;
    }

    /** librunnerinput.so (loaded by GameActivity): push an SDL key event. */
    private static native void nativeScancode(int scancode, boolean down);

    private static void send(int key, boolean down) {
        if (key >= SCANCODE_BASE) {
            nativeScancode(key - SCANCODE_BASE, down);
        } else if (down) {
            SDLActivity.onNativeKeyDown(key);
        } else {
            SDLActivity.onNativeKeyUp(key);
        }
    }

    private final Handler handler = new Handler(Looper.getMainLooper());
    /** Keys currently down in SDL -> uptime when pressed. */
    private final SparseLongArray downAt = new SparseLongArray();
    /** Deferred releases still waiting for their minimum hold time. */
    private final SparseArray<Runnable> pendingUp = new SparseArray<>();

    void down(int keyCode) {
        Runnable pending = pendingUp.get(keyCode);
        if (pending != null) {
            // Pressed again before the deferred release: just keep it held.
            handler.removeCallbacks(pending);
            pendingUp.remove(keyCode);
            downAt.put(keyCode, SystemClock.uptimeMillis());
            return;
        }
        if (downAt.indexOfKey(keyCode) >= 0) {
            return; // already down (e.g. key auto-repeat)
        }
        downAt.put(keyCode, SystemClock.uptimeMillis());
        send(keyCode, true);
    }

    void up(int keyCode) {
        int i = downAt.indexOfKey(keyCode);
        if (i < 0 || pendingUp.get(keyCode) != null) {
            return;
        }
        long held = SystemClock.uptimeMillis() - downAt.valueAt(i);
        if (held >= MIN_HOLD_MS) {
            release(keyCode);
            return;
        }
        Runnable r = () -> release(keyCode);
        pendingUp.put(keyCode, r);
        handler.postDelayed(r, MIN_HOLD_MS - held);
    }

    boolean isDown(int keyCode) {
        return downAt.indexOfKey(keyCode) >= 0 && pendingUp.get(keyCode) == null;
    }

    /** Release everything right now (focus loss, pause), so no key stays stuck. */
    void releaseAll() {
        while (downAt.size() > 0) {
            release(downAt.keyAt(0));
        }
    }

    private void release(int keyCode) {
        Runnable pending = pendingUp.get(keyCode);
        if (pending != null) {
            handler.removeCallbacks(pending);
            pendingUp.remove(keyCode);
        }
        if (downAt.indexOfKey(keyCode) >= 0) {
            downAt.delete(keyCode);
            send(keyCode, false);
        }
    }
}
