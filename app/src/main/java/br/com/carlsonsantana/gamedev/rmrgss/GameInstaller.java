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
 * Copies the game baked into the APK (assets/game/) to {@code <filesDir>/game}, where mkxp-z
 * runs it and writes saves (ADR 0008, 0016).
 *
 * - Runs only when the installed APK differs from the last extraction (stamp = versionCode +
 *   lastUpdateTime, so every reinstall, including dev builds with the same versionCode,
 *   re-extracts).
 * - Never deletes files it didn't install: saves ({@code Save*.rxdata}) and anything else the
 *   game writes survive. Files from the previous version that the new APK no longer ships
 *   (listed in the old manifest) are removed.
 * - Crash-safe: the stamp is written last, so an interrupted extraction is redone next launch.
 */
final class GameInstaller {
    private static final String TAG = "rmrgss";
    private static final String ASSET_ROOT = "game";
    /** Bookkeeping files live next to the game dir, not inside it, so the game can't see them. */
    private static final String STAMP = "game.stamp";
    private static final String MANIFEST = "game.manifest";

    private GameInstaller() {}

    static File gameDir(Context ctx) {
        return new File(ctx.getFilesDir(), ASSET_ROOT);
    }

    /** Ensures {@link #gameDir} holds the APK's game. Returns false if it could not. */
    static boolean ensureInstalled(Context ctx) {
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
                Log.e(TAG, "APK has no assets/" + ASSET_ROOT + "/ — nothing to install");
                return gameDir.isDirectory();
            }
            stampFile.delete();  // invalidate first: a crash below means "extract again"

            byte[] buf = new byte[1 << 16];
            long bytes = 0;
            for (String rel : shipped) {
                bytes += copyAsset(am, ASSET_ROOT + "/" + rel, new File(gameDir, rel), buf);
            }

            // Remove files the previous version installed but this one doesn't ship.
            Set<String> now = new HashSet<>(shipped);
            for (String old : readLines(manifestFile)) {
                if (!now.contains(old) && !old.contains("..") && new File(gameDir, old).delete()) {
                    Log.i(TAG, "removed stale " + old);
                }
            }

            writeLines(manifestFile, shipped);
            writeLines(stampFile, java.util.Collections.singletonList(stamp));
            Log.i(TAG, "installed game: " + shipped.size() + " files, " + bytes + " bytes in "
                    + (SystemClock.elapsedRealtime() - t0) + " ms (" + stamp + ")");
            return true;
        } catch (IOException e) {
            Log.e(TAG, "game install failed", e);
            return false;
        }
    }

    private static String apkStamp(Context ctx) {
        try {
            PackageInfo pi = ctx.getPackageManager().getPackageInfo(ctx.getPackageName(), 0);
            @SuppressWarnings("deprecation") long code = pi.versionCode;
            return code + ":" + pi.lastUpdateTime;
        } catch (PackageManager.NameNotFoundException e) {
            return "unknown";
        }
    }

    /** Recursively lists files under assets/{root}/{rel}. AssetManager has no "isDirectory":
     *  an entry with children is a directory; empty directories aren't packaged anyway. */
    private static void listAssets(AssetManager am, String root, String rel, List<String> out)
            throws IOException {
        String path = rel.isEmpty() ? root : root + "/" + rel;
        String[] children = am.list(path);
        if (children == null || children.length == 0) {
            if (!rel.isEmpty()) out.add(rel);
            return;
        }
        for (String c : children) {
            listAssets(am, root, rel.isEmpty() ? c : rel + "/" + c, out);
        }
    }

    private static long copyAsset(AssetManager am, String asset, File dst, byte[] buf)
            throws IOException {
        File parent = dst.getParentFile();
        if (parent != null && !parent.isDirectory() && !parent.mkdirs()) {
            throw new IOException("mkdirs failed: " + parent);
        }
        File tmp = new File(dst.getPath() + ".part");
        long n = 0;
        try (InputStream in = am.open(asset, AssetManager.ACCESS_STREAMING);
             OutputStream out = new FileOutputStream(tmp)) {
            int r;
            while ((r = in.read(buf)) > 0) {
                out.write(buf, 0, r);
                n += r;
            }
        }
        if (!tmp.renameTo(dst)) {
            throw new IOException("rename failed: " + tmp + " -> " + dst);
        }
        return n;
    }

    private static String readFirstLine(File f) {
        List<String> l = readLines(f);
        return l.isEmpty() ? null : l.get(0);
    }

    private static List<String> readLines(File f) {
        List<String> out = new ArrayList<>();
        if (!f.isFile()) return out;
        try (BufferedReader r = new BufferedReader(new FileReader(f))) {
            for (String s; (s = r.readLine()) != null; ) {
                if (!s.isEmpty()) out.add(s);
            }
        } catch (IOException e) {
            Log.w(TAG, "could not read " + f, e);
        }
        return out;
    }

    private static void writeLines(File f, List<String> lines) throws IOException {
        File tmp = new File(f.getPath() + ".tmp");
        try (Writer w = new FileWriter(tmp)) {
            for (String s : lines) w.write(s + "\n");
        }
        if (!tmp.renameTo(f)) throw new IOException("rename failed: " + tmp);
    }
}
