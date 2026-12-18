package br.com.carlsonsantana.gamedev.rmrgss;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.res.AssetManager;
import android.os.SystemClock;
import android.util.Log;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.Writer;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Copies the game baked into the APK (assets/game/) to {@code <filesDir>/game},
 * where mkxp-z runs it and writes saves (ADR 0008, 0016).
 *
 * - Runs only when the installed APK differs from the last extraction (stamp =
 *   versionCode + lastUpdateTime, so every reinstall, including dev builds with
 *   the same versionCode, re-extracts).
 * - Never deletes files it didn't install: saves ({@code Save*.rxdata}) and
 *   anything else the game writes survive. Files from the previous version that
 *   the new APK no longer ships (listed in the old manifest) are removed.
 * - Crash-safe: the stamp is written last, so an interrupted extraction is
 *   redone next launch.
 */
final class GameInstaller {
    /** Logcat tag. */
    private static final String TAG = "rmrgss";
    /** The game's folder, both in the APK's assets and in filesDir. */
    private static final String ASSET_ROOT = "game";
    /**
     * Bookkeeping files live next to the game dir, not inside it, so the game
     * can't see them. This one holds the APK stamp of the last extraction.
     */
    private static final String STAMP = "game.stamp";
    /** The files the last extraction installed, one path per line. */
    private static final String MANIFEST = "game.manifest";
    /** Copy buffer size: 64 KiB. */
    private static final int BUFFER_SIZE = 1 << 16;

    private GameInstaller() { }

    /**
     * Where the game is installed and runs.
     *
     * @param ctx any context of the app
     * @return {@code <filesDir>/game}
     */
    static File gameDir(final Context ctx) {
        return new File(ctx.getFilesDir(), ASSET_ROOT);
    }

    /**
     * Ensures {@link #gameDir} holds the APK's game.
     *
     * @param ctx any context of the app
     * @return false if it could not
     */
    static boolean ensureInstalled(final Context ctx) {
        File files = ctx.getFilesDir();
        File gameDir = gameDir(ctx);
        File stampFile = new File(files, STAMP);
        File manifestFile = new File(files, MANIFEST);
        String stamp = apkStamp(ctx);

        if (stamp.equals(readFirstLine(stampFile)) && gameDir.isDirectory()) {
            Log.i(TAG, "game up to date (" + stamp + ")");
            return true;
        }

        long t0 = SystemClock.elapsedRealtime();
        AssetManager am = ctx.getAssets();
        List<String> shipped = new ArrayList<>();
        try {
            listAssets(am, ASSET_ROOT, "", shipped);
            if (shipped.isEmpty()) {
                Log.e(TAG, "APK has no assets/" + ASSET_ROOT
                        + "/ — nothing to install");
                return gameDir.isDirectory();
            }
            // Invalidate first: a crash below means "extract again".
            stampFile.delete();

            byte[] buf = new byte[BUFFER_SIZE];
            long bytes = 0;
            for (String rel : shipped) {
                bytes += copyAsset(am, ASSET_ROOT + "/" + rel,
                        new File(gameDir, rel), buf);
            }

            // Remove files the previous version installed but this one doesn't
            // ship.
            Set<String> now = new HashSet<>(shipped);
            for (String old : readLines(manifestFile)) {
                if (!now.contains(old) && !old.contains("..")
                        && new File(gameDir, old).delete()) {
                    Log.i(TAG, "removed stale " + old);
                }
            }

            writeLines(manifestFile, shipped);
            writeLines(stampFile, java.util.Collections.singletonList(stamp));
            Log.i(TAG, "installed game: " + shipped.size() + " files, "
                    + bytes + " bytes in "
                    + (SystemClock.elapsedRealtime() - t0) + " ms ("
                    + stamp + ")");
            return true;
        } catch (IOException e) {
            Log.e(TAG, "game install failed", e);
            return false;
        }
    }

    /**
     * Identifies the installed APK: changes on every install or update.
     *
     * @param ctx any context of the app
     * @return {@code versionCode:lastUpdateTime}
     */
    private static String apkStamp(final Context ctx) {
        try {
            PackageInfo pi = ctx.getPackageManager()
                    .getPackageInfo(ctx.getPackageName(), 0);
            @SuppressWarnings("deprecation") long code = pi.versionCode;
            return code + ":" + pi.lastUpdateTime;
        } catch (PackageManager.NameNotFoundException e) {
            return "unknown";
        }
    }

    /**
     * Recursively lists files under assets/{root}/{rel}. AssetManager has no
     * "isDirectory": an entry with children is a directory; empty directories
     * aren't packaged anyway.
     *
     * @param am the APK's assets
     * @param root the top folder in the assets
     * @param rel the folder to list, relative to root ("" for root itself)
     * @param out receives the file paths, relative to root
     * @throws IOException if the assets can't be read
     */
    private static void listAssets(final AssetManager am, final String root,
            final String rel, final List<String> out) throws IOException {
        String path = rel.isEmpty() ? root : root + "/" + rel;
        String[] children = am.list(path);
        if (children == null || children.length == 0) {
            if (!rel.isEmpty()) {
                out.add(rel);
            }
            return;
        }
        for (String c : children) {
            listAssets(am, root, rel.isEmpty() ? c : rel + "/" + c, out);
        }
    }

    /**
     * Copies one asset to a file, through a temporary file so a crash never
     * leaves a truncated file under the real name.
     *
     * @param am the APK's assets
     * @param asset the asset's path
     * @param dst the file to write
     * @param buf the copy buffer
     * @return the number of bytes copied
     * @throws IOException if reading or writing fails
     */
    private static long copyAsset(final AssetManager am, final String asset,
            final File dst, final byte[] buf) throws IOException {
        File parent = dst.getParentFile();
        if (parent != null && !parent.isDirectory() && !parent.mkdirs()) {
            throw new IOException("mkdirs failed: " + parent);
        }
        File tmp = new File(dst.getPath() + ".part");
        long n = 0;
        try (InputStream in = am.open(asset, AssetManager.ACCESS_STREAMING);
             OutputStream out = new FileOutputStream(tmp)) {
            int r = in.read(buf);
            while (r > 0) {
                out.write(buf, 0, r);
                n += r;
                r = in.read(buf);
            }
        }
        if (!tmp.renameTo(dst)) {
            throw new IOException("rename failed: " + tmp + " -> " + dst);
        }
        return n;
    }

    /**
     * Reads the first non-empty line of a file.
     *
     * @param f the file
     * @return the line, or null if the file is missing or empty
     */
    private static String readFirstLine(final File f) {
        List<String> l = readLines(f);
        return l.isEmpty() ? null : l.get(0);
    }

    /**
     * Reads the non-empty lines of a file.
     *
     * @param f the file
     * @return the lines; empty if the file is missing or unreadable
     */
    private static List<String> readLines(final File f) {
        List<String> out = new ArrayList<>();
        if (!f.isFile()) {
            return out;
        }
        try (BufferedReader r = new BufferedReader(new FileReader(f))) {
            String s = r.readLine();
            while (s != null) {
                if (!s.isEmpty()) {
                    out.add(s);
                }
                s = r.readLine();
            }
        } catch (IOException e) {
            Log.w(TAG, "could not read " + f, e);
        }
        return out;
    }

    /**
     * Replaces a file with the given lines, through a temporary file.
     *
     * @param f the file
     * @param lines the lines to write
     * @throws IOException if writing fails
     */
    private static void writeLines(final File f, final List<String> lines)
            throws IOException {
        File tmp = new File(f.getPath() + ".tmp");
        try (Writer w = new FileWriter(tmp)) {
            for (String s : lines) {
                w.write(s + "\n");
            }
        }
        if (!tmp.renameTo(f)) {
            throw new IOException("rename failed: " + tmp);
        }
    }
}
