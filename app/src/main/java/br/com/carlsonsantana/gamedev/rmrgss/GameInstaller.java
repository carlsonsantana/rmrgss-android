package br.com.carlsonsantana.gamedev.rmrgss;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.os.SystemClock;
import android.util.Log;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Prepares {@code <filesDir>/game}, where mkxp-z runs the game and writes
 * saves. The game itself stays in the APK, where the engine reads it (ADR
 * 0048); only what Ruby needs as real files is copied:
 *
 * - Ruby's standard library, assets/ruby/ to {@code <filesDir>/ruby};
 * - the game's own .rb files, for {@code require};
 * - the game's folders, empty, so that scripts can write into them.
 *
 * It runs only when the installed APK differs from the last time (stamp =
 * versionCode + lastUpdateTime, so every reinstall counts, including dev builds
 * with the same versionCode). It never deletes what it didn't install: saves
 * and anything else the game writes survive. What the previous version
 * installed and the new one doesn't ship (listed in the manifest) is removed.
 * The stamp is written last, so an interrupted run is redone next launch
 * (ADR 0016).
 */
final class GameInstaller {
    /** Logcat tag. */
    private static final String TAG = "rmrgss";
    /** Where the APK keeps assets. */
    private static final String ASSETS = "assets/";
    /** The game's folder, both in the APK's assets and in filesDir. */
    private static final String GAME = "game";
    /** Ruby's standard library, both in the assets and in filesDir. */
    private static final String RUBY = "ruby";
    /**
     * Bookkeeping files live next to the game dir, not inside it, so the game
     * can't see them. This one holds the APK stamp of the last run.
     */
    private static final String STAMP = "game.stamp";
    /** What the last run installed, one path (relative to filesDir) a line. */
    private static final String MANIFEST = "game.manifest";
    /** Copy buffer size: 64 KiB. */
    private static final int BUFFER_SIZE = 1 << 16;

    private GameInstaller() { }

    /**
     * Where the game runs and writes its saves.
     *
     * @param ctx any context of the app
     * @return {@code <filesDir>/game}
     */
    static File gameDir(final Context ctx) {
        return new File(ctx.getFilesDir(), GAME);
    }

    /**
     * Ensures the files of the installed APK that must be on disk are there.
     *
     * @param ctx any context of the app
     * @return false if it could not
     */
    static boolean ensureInstalled(final Context ctx) {
        File files = ctx.getFilesDir();
        File stampFile = new File(files, STAMP);
        File manifestFile = new File(files, MANIFEST);
        String stamp = apkStamp(ctx);

        if (stamp.equals(readFirstLine(stampFile))
                && gameDir(ctx).isDirectory()) {
            Log.i(TAG, "game up to date (" + stamp + ")");
            return true;
        }

        long start = SystemClock.elapsedRealtime();
        try (ZipFile apk = new ZipFile(ctx.getPackageCodePath())) {
            SortedMap<String, ZipEntry> wanted = wanted(apk);
            if (!wanted.containsKey(GAME + "/")) {
                Log.e(TAG, "APK has no " + ASSETS + GAME + "/");
                return false;
            }
            // Invalidate first: a crash below means "do it again".
            stampFile.delete();

            byte[] buf = new byte[BUFFER_SIZE];
            for (Map.Entry<String, ZipEntry> e : wanted.entrySet()) {
                File dst = new File(files, e.getKey());
                if (e.getValue() != null) {
                    copy(apk, e.getValue(), dst, buf);
                } else if (!dst.isDirectory() && !dst.mkdirs()) {
                    throw new IOException("mkdirs failed: " + dst);
                }
            }

            // Remove what only the previous version installed; a folder after
            // its files, and only if the game left nothing in it.
            List<String> old = readLines(manifestFile);
            Collections.sort(old, Collections.reverseOrder());
            for (String path : old) {
                if (!wanted.containsKey(path) && !path.contains("..")
                        && new File(files, path).delete()) {
                    Log.i(TAG, "removed stale " + path);
                }
            }

            writeLines(manifestFile, wanted.keySet());
            writeLines(stampFile, Collections.singletonList(stamp));
            Log.i(TAG, "installed game: " + wanted.size()
                    + " files and folders in "
                    + (SystemClock.elapsedRealtime() - start) + " ms ("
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
            PackageInfo info = ctx.getPackageManager()
                    .getPackageInfo(ctx.getPackageName(), 0);
            @SuppressWarnings("deprecation") long code = info.versionCode;
            return code + ":" + info.lastUpdateTime;
        } catch (PackageManager.NameNotFoundException e) {
            return "unknown";
        }
    }

    /**
     * What must be on disk: Ruby's standard library, the game's .rb files and
     * every folder of the game, empty.
     *
     * @param apk the installed APK
     * @return path relative to filesDir (folders end in "/") to the APK entry
     *         to copy, or to null for a folder; parents come first
     */
    private static SortedMap<String, ZipEntry> wanted(final ZipFile apk) {
        SortedMap<String, ZipEntry> out = new TreeMap<>();
        Enumeration<? extends ZipEntry> entries = apk.entries();
        while (entries.hasMoreElements()) {
            ZipEntry entry = entries.nextElement();
            String name = entry.getName();
            if (entry.isDirectory() || !name.startsWith(ASSETS)) {
                continue;
            }
            String path = name.substring(ASSETS.length());
            boolean ofGame = path.startsWith(GAME + "/");
            if (!ofGame && !path.startsWith(RUBY + "/")) {
                continue;
            }
            int slash = path.lastIndexOf('/');
            while (slash > 0) {
                out.put(path.substring(0, slash + 1), null);
                slash = path.lastIndexOf('/', slash - 1);
            }
            if (path.toLowerCase(Locale.ROOT).endsWith(".rb")) {
                out.put(path, entry);
            }
        }
        return out;
    }

    /**
     * Copies one file out of the APK, through a temporary file so a crash
     * never leaves a truncated file under the real name.
     *
     * @param apk the installed APK
     * @param entry the file in it
     * @param dst the file to write
     * @param buf the copy buffer
     * @throws IOException if reading or writing fails
     */
    private static void copy(final ZipFile apk, final ZipEntry entry,
            final File dst, final byte[] buf) throws IOException {
        File tmp = new File(dst.getPath() + ".part");
        try (InputStream input = apk.getInputStream(entry);
             OutputStream out = new FileOutputStream(tmp)) {
            int count = input.read(buf);
            while (count > 0) {
                out.write(buf, 0, count);
                count = input.read(buf);
            }
        }
        if (!tmp.renameTo(dst)) {
            throw new IOException("rename failed: " + tmp + " -> " + dst);
        }
    }

    /**
     * Reads the first non-empty line of a file.
     *
     * @param file the file
     * @return the line, or null if the file is missing or empty
     */
    private static String readFirstLine(final File file) {
        List<String> lines = readLines(file);
        return lines.isEmpty() ? null : lines.get(0);
    }

    /**
     * Reads the non-empty lines of a file.
     *
     * @param file the file
     * @return the lines; empty if the file is missing or unreadable
     */
    private static List<String> readLines(final File file) {
        List<String> out = new ArrayList<>();
        if (!file.isFile()) {
            return out;
        }
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                new FileInputStream(file), StandardCharsets.UTF_8))) {
            String line = reader.readLine();
            while (line != null) {
                if (!line.isEmpty()) {
                    out.add(line);
                }
                line = reader.readLine();
            }
        } catch (IOException e) {
            Log.w(TAG, "could not read " + file, e);
        }
        return out;
    }

    /**
     * Replaces a file with the given lines, through a temporary file.
     *
     * @param file the file
     * @param lines the lines to write
     * @throws IOException if writing fails
     */
    private static void writeLines(final File file,
            final Collection<String> lines) throws IOException {
        File tmp = new File(file.getPath() + ".tmp");
        try (Writer writer = new OutputStreamWriter(
                new FileOutputStream(tmp), StandardCharsets.UTF_8)) {
            for (String line : lines) {
                writer.write(line + "\n");
            }
        }
        if (!tmp.renameTo(file)) {
            throw new IOException("rename failed: " + tmp);
        }
    }
}
