package br.com.carlsonsantana.gamedev.rmrgss;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/**
 * A project this app is made of or credits, from assets/licenses.json
 * (ADR 0052). The build checks that file, and packs the license texts it names.
 */
final class Project {
    /** The list's name in the assets. */
    private static final String FILE = "licenses.json";
    /** The assets folder with the license texts. */
    private static final String TEXTS = "licenses/";

    /** The project's name. */
    private final String name;
    /** Its web page. */
    private final String url;
    /** Its license's name. */
    private final String license;
    /** What it does here. */
    private final String role;
    /** Its license texts, as paths from the repo's root. */
    private final List<String> files = new ArrayList<>();

    /**
     * Reads one project.
     *
     * @param json its entry in the list
     * @throws JSONException if the entry is incomplete
     */
    private Project(final JSONObject json) throws JSONException {
        name = json.getString("name");
        url = json.getString("url");
        license = json.getString("license");
        role = json.getString("role");
        JSONArray paths = json.getJSONArray("files");
        for (int i = 0; i < paths.length(); i++) {
            files.add(paths.getString(i));
        }
    }

    /**
     * Reads the list.
     *
     * @param context any context of the app
     * @return the projects, this app's own first
     */
    static List<Project> readAll(final Context context) {
        try {
            JSONArray list = new JSONArray(readAsset(context, FILE));
            List<Project> projects = new ArrayList<>();
            for (int i = 0; i < list.length(); i++) {
                projects.add(new Project(list.getJSONObject(i)));
            }
            return projects;
        } catch (IOException | JSONException e) {
            throw new IllegalStateException("Can't read assets/" + FILE, e);
        }
    }

    /**
     * The project's name.
     *
     * @return the name
     */
    String name() {
        return name;
    }

    /**
     * The project's web page.
     *
     * @return the address
     */
    String url() {
        return url;
    }

    /**
     * The project's license.
     *
     * @return the license's name
     */
    String license() {
        return license;
    }

    /**
     * Everything to show about the project: what it does here, its address,
     * its license's name and the full license texts.
     *
     * @param context any context of the app
     * @return the text
     */
    String details(final Context context) {
        StringBuilder text = new StringBuilder(role);
        text.append("\n\n").append(url).append("\n\n").append(license);
        for (String path : files) {
            try {
                text.append("\n\n").append(readAsset(context, TEXTS + path));
            } catch (IOException e) {
                throw new IllegalStateException("Can't read " + path, e);
            }
        }
        return text.toString();
    }

    /**
     * Reads a text file.
     *
     * @param context any context of the app
     * @param path its path in the assets
     * @return its text, with Unix line endings
     * @throws IOException if reading fails
     */
    private static String readAsset(final Context context, final String path)
            throws IOException {
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                context.getAssets().open(path), StandardCharsets.UTF_8))) {
            return reader.lines().collect(Collectors.joining("\n"));
        }
    }
}
