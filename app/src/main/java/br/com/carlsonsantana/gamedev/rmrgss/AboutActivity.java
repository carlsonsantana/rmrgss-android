package br.com.carlsonsantana.gamedev.rmrgss;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.ListView;
import android.widget.SimpleAdapter;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The legal notices the GPL asks for (ADR 0052): copyright, no warranty, where
 * the source code is, and every project used with its license text. Opened from
 * the touch pad editor, and by a long press on the app's icon, which doesn't
 * start the game.
 */
public final class AboutActivity extends Activity {
    /** Row field: the project's name. */
    private static final String NAME = "name";
    /** Row field: the license's name. */
    private static final String LICENSE = "license";

    @Override
    protected void onCreate(final Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        List<Project> projects = Project.readAll(this);
        List<Map<String, String>> rows = new ArrayList<>();
        for (Project project : projects) {
            rows.add(row(project));
        }
        String source = projects.get(0).url();

        setContentView(R.layout.about);
        ListView list = findViewById(R.id.about_list);
        View header = getLayoutInflater().inflate(R.layout.about_header, list,
                false);
        TextView version = header.findViewById(R.id.about_version);
        version.setText(getString(R.string.about_version,
                getString(R.string.app_name), versionName()));
        TextView notice = header.findViewById(R.id.about_notice);
        notice.setText(getString(R.string.about_notice, source));
        header.findViewById(R.id.about_source).setOnClickListener(
                v -> browse(source));
        list.addHeaderView(header, null, false);
        list.setAdapter(new SimpleAdapter(this, rows,
                android.R.layout.simple_list_item_2,
                new String[] {NAME, LICENSE},
                new int[] {android.R.id.text1, android.R.id.text2}));
        // Lets a keyboard or a controller reach the button in the header.
        list.setItemsCanFocus(true);
        list.setOnItemClickListener((parent, view, position, id) ->
                show(projects.get(position - list.getHeaderViewsCount())));
    }

    /**
     * A project's row in the list.
     *
     * @param project the project
     * @return the row's fields
     */
    private static Map<String, String> row(final Project project) {
        Map<String, String> row = new HashMap<>();
        row.put(NAME, project.name());
        row.put(LICENSE, project.license());
        return row;
    }

    /**
     * Shows a project's details and license.
     *
     * @param project the project
     */
    private void show(final Project project) {
        new AlertDialog.Builder(this)
                .setTitle(project.name())
                .setMessage(project.details(this))
                .setNeutralButton(R.string.about_website,
                        (d, which) -> browse(project.url()))
                .setPositiveButton(R.string.about_close, null)
                .show();
    }

    /**
     * Opens a web page in the browser.
     *
     * @param url its address
     */
    private void browse(final String url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, getString(R.string.about_no_browser, url),
                    Toast.LENGTH_LONG).show();
        }
    }

    /**
     * This app's version.
     *
     * @return the version's name
     */
    private String versionName() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0)
                    .versionName;
        } catch (PackageManager.NameNotFoundException e) {
            throw new IllegalStateException("This app isn't installed", e);
        }
    }
}
