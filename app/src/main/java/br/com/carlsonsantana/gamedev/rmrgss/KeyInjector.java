package br.com.carlsonsantana.gamedev.rmrgss;

import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.SparseArray;
import android.util.SparseLongArray;

import org.libsdl.app.SDLActivity;

/**
 * Feeds virtual key presses into SDL as if they came from a keyboard
 * (ADR 0017).
 *
 * Keys are Android keycodes, which SDL maps to scancodes (DPAD_* -> arrows,
 * ESCAPE -> Escape).
 *
 * mkxp-z samples key *state* once per frame, so a press released within the
 * same frame is never seen. Every press is therefore held for at least
 * {@link #MIN_HOLD_MS}; a release that comes sooner is deferred. UI thread
 * only.
 */
final class KeyInjector {
    /**
     * About 3 frames at 60 fps: survives frame-time jitter, short enough to
     * feel instant.
     */
    static final long MIN_HOLD_MS = 50;

    /** Runs the deferred releases on the UI thread. */
    private final Handler handler = new Handler(Looper.getMainLooper());
    /** Keys currently down in SDL -> uptime when pressed. */
    private final SparseLongArray downAt = new SparseLongArray();
    /** Deferred releases still waiting for their minimum hold time. */
    private final SparseArray<Runnable> pendingUp = new SparseArray<>();

    /**
     * Sends one key event to SDL.
     *
     * @param keyCode the Android keycode
     * @param down true for a press, false for a release
     */
    private static void send(final int keyCode, final boolean down) {
        if (down) {
            SDLActivity.onNativeKeyDown(keyCode);
        } else {
            SDLActivity.onNativeKeyUp(keyCode);
        }
    }

    /**
     * Presses a key, unless it is already down.
     *
     * @param keyCode the Android keycode
     */
    void down(final int keyCode) {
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

    /**
     * Releases a key, later if it has not been held for
     * {@link #MIN_HOLD_MS} yet.
     *
     * @param keyCode the Android keycode
     */
    void up(final int keyCode) {
        int index = downAt.indexOfKey(keyCode);
        if (index < 0 || pendingUp.get(keyCode) != null) {
            return;
        }
        long held = SystemClock.uptimeMillis() - downAt.valueAt(index);
        if (held >= MIN_HOLD_MS) {
            release(keyCode);
            return;
        }
        Runnable deferred = () -> release(keyCode);
        pendingUp.put(keyCode, deferred);
        handler.postDelayed(deferred, MIN_HOLD_MS - held);
    }

    /**
     * Whether a key is held and no release is pending for it.
     *
     * @param keyCode the Android keycode
     * @return true if the key is down
     */
    boolean isDown(final int keyCode) {
        return downAt.indexOfKey(keyCode) >= 0
                && pendingUp.get(keyCode) == null;
    }

    /**
     * Release everything right now (focus loss, pause), so no key stays stuck.
     */
    void releaseAll() {
        while (downAt.size() > 0) {
            release(downAt.keyAt(0));
        }
    }

    /**
     * Releases a key now, dropping its deferred release if any.
     *
     * @param keyCode the Android keycode
     */
    private void release(final int keyCode) {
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
