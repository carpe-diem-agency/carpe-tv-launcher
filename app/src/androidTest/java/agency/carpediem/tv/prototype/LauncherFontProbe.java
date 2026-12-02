package agency.carpediem.tv.prototype;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Rect;
import android.os.Bundle;
import android.text.Layout;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

final class LauncherFontProbe {
    static void run(Instrumentation test, Bundle result, boolean projectorPreview, String query) throws Exception {
        Context context = test.getTargetContext();
        require("agency.carpediem.tv.validation.publicpreview".equals(context.getPackageName()),
                "Disposable validation package required");
        SharedPreferences main = context.getSharedPreferences(MainActivity.class.getName(), 0);
        SharedPreferences language = context.getSharedPreferences("MainActivity", 0);
        Map<String, ?> savedMain = new HashMap<>(main.getAll());
        Map<String, ?> savedLanguage = new HashMap<>(language.getAll());
        Locale savedLocale = Locale.getDefault();
        try {
            require(main.edit().putBoolean("welcome_seen", true).putBoolean("animations", false)
                            .remove("last_opened_package").commit(),
                    "Could not prepare launcher preferences");
            test.setInTouchMode(false);
            if (projectorPreview) {
                require(language.edit().putString("language", "uk").commit(), "Could not set app locale");
                verify(test, context, "uk", 2f, false, true, "");
                result.putString("launcherfontprojector", "PASS: opened app-local large-font library and allowed a 60-second review");
            } else {
                for (String locale : new String[]{"en", "uk"}) {
                    require(language.edit().putString("language", locale).commit(), "Could not set app locale");
                    for (float scale : new float[]{1f, 2f}) {
                        verify(test, context, locale, scale, true, false, "");
                    }
                    result.putString("launcherfont_full_" + locale, verify(test, context, locale, 2f, false, false, query));
                }
                result.putString("launcherfont",
                        "PASS: live Home and Apps headers and search focus at EN/UK scale 1/2 in compact bounds; full-window scale 2 tiles and last row");
            }
        } finally {
            SettingsStructureProbe.restore(main, savedMain);
            SettingsStructureProbe.restore(language, savedLanguage);
            Locale.setDefault(savedLocale);
        }
    }

    private static String verify(Instrumentation test, Context context, String language, float scale,
                                 boolean compact, boolean projectorPreview, String query)
            throws Exception {
        MainActivity screen = (MainActivity) test.startActivitySync(new Intent(context, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK)
                .putExtra("probe_locale", language)
                .putExtra("probe_font_scale", scale));
        String configuration = language + "/" + scale + (compact ? " compact" : " full window");
        try {
            SettingsStructureProbe.await(test, () -> screen.hasWindowFocus()
                    && screen.findViewById(R.id.home_time) != null, "Home did not open: " + configuration);
            require(screen.getResources().getConfiguration().fontScale == scale
                            && screen.getResources().getConfiguration().getLocales().get(0).getLanguage().equals(language),
                    "App-local resource configuration did not reach MainActivity: " + configuration
                            + " actual=" + screen.getResources().getConfiguration().getLocales()
                            + "/" + screen.getResources().getConfiguration().fontScale);
            ViewGroup content = screen.findViewById(android.R.id.content);
            View shell = content.getChildAt(0);
            if (compact) {
                SettingsStructureProbe.main(test, () -> {
                    float density = screen.getResources().getDisplayMetrics().density;
                    ViewGroup.LayoutParams bounds = shell.getLayoutParams();
                    bounds.width = Math.min(content.getWidth(), Math.round(820 * density));
                    bounds.height = Math.min(content.getHeight(), Math.round(400 * density));
                    shell.setLayoutParams(bounds);
                });
                SettingsStructureProbe.await(test, () -> shell.getWidth() == shell.getLayoutParams().width
                        && shell.getHeight() == shell.getLayoutParams().height, "Compact launcher was not laid out");
            }
            SettingsStructureProbe.main(test, () -> {
                for (int id : new int[]{R.id.home_time, R.id.home_date, R.id.home_greeting, R.id.home_timer}) {
                    assertText(screen, shell, id, configuration);
                }
                assertControls(screen, shell, R.id.home_power, R.id.home_wifi, R.id.home_bluetooth, R.id.home_timer);
                Rect toolbar = new Rect();
                View power = screen.findViewById(R.id.home_power);
                require(((View) power.getParent()).getGlobalVisibleRect(toolbar), "Home toolbar not visible");
                for (int id : new int[]{R.id.home_time, R.id.home_date, R.id.home_greeting}) {
                    Rect text = new Rect();
                    require(screen.findViewById(id).getGlobalVisibleRect(text) && !Rect.intersects(toolbar, text),
                            "Home header text overlaps actions: " + configuration);
                }
                require(screen.findViewById(R.id.nav_home).requestFocus(), "Cannot place focus on Home rail");
            });
            test.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_DOWN);
            SettingsStructureProbe.await(test, () -> screen.getCurrentFocus() == screen.findViewById(R.id.nav_apps)
                    && screen.findViewById(R.id.apps_search) != null, "Down did not open Apps from Home rail");
            SettingsStructureProbe.await(test, () -> screen.findViewById(R.id.app_name) != null
                    && screen.findViewById(R.id.apps_title).isLaidOut()
                    && !screen.findViewById(R.id.apps_title).isLayoutRequested(),
                    "Library and header did not finish layout");
            SettingsStructureProbe.main(test, () -> {
                for (int id : new int[]{R.id.apps_title, R.id.apps_search, R.id.apps_clock, R.id.apps_timer}) {
                    assertText(screen, shell, id, configuration);
                }
                assertControls(screen, shell, R.id.apps_power, R.id.apps_wifi, R.id.apps_bluetooth, R.id.apps_timer);
            });
            test.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_RIGHT);
            SettingsStructureProbe.await(test, () -> screen.getCurrentFocus() != null
                    && screen.getCurrentFocus().findViewById(R.id.app_name) != null,
                    "Right from Apps rail did not focus a tile");
            test.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_UP);
            EditText search = screen.findViewById(R.id.apps_search);
            SettingsStructureProbe.await(test, () -> screen.getCurrentFocus() == search, "Up did not reach search");
            if (!query.isEmpty()) {
                List<String> expected = new ArrayList<>();
                SettingsStructureProbe.main(test, () -> {
                    ViewGroup grid = screen.findViewById(R.id.apps_grid);
                    expected.addAll(packages(grid, query));
                    require(!expected.isEmpty() && expected.size() < packages(grid, "").size(),
                            "Test query must produce a nonempty subset of installed apps: " + query);
                    search.setText(query);
                });
                SettingsStructureProbe.await(test, () -> expected.equals(packages(screen.findViewById(R.id.apps_grid), "")),
                        "Filtered library did not show the expected apps: " + configuration);
            }
            test.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_DOWN);
            SettingsStructureProbe.await(test, () -> screen.getCurrentFocus() != null
                    && screen.getCurrentFocus().findViewById(R.id.app_name) != null,
                    "Down did not restore tile focus from search");
            if (projectorPreview) {
                android.os.SystemClock.sleep(60_000);
            } else if (!compact) {
                return verifyRows(test, screen, shell, configuration);
            }
            return configuration;
        } finally {
            SettingsStructureProbe.finish(test, screen);
            SettingsStructureProbe.quiescent(test, screen);
        }
    }

    private static String verifyRows(Instrumentation test, MainActivity screen, View shell, String configuration)
            throws Exception {
        ViewGroup grid = screen.findViewById(R.id.apps_grid);
        int rows = grid.getChildCount();
        require(rows > 1, "Multiple rows required for the full-window route");
        for (int row = 0; row < rows; row++) {
            View tile = screen.getCurrentFocus();
            require(tile != null && tile.getParent() == grid.getChildAt(row), "Unexpected row: " + configuration);
            TextView name = tile.findViewById(R.id.app_name);
            SettingsStructureProbe.await(test, () -> inside(shell, name), "Focused tile label is clipped by the viewport");
            SettingsStructureProbe.main(test, () -> {
                Layout layout = name.getLayout();
                int available = name.getHeight() - name.getCompoundPaddingTop() - name.getCompoundPaddingBottom();
                require(layout != null && layout.getHeight() <= available + 1, "Focused tile label is clipped: " + configuration
                        + " layout=" + (layout == null ? 0 : layout.getHeight()) + " available=" + available);
                require(name.getText().toString().contentEquals(tile.getContentDescription()), "Accessible app name changed");
                require(tile.findViewById(R.id.focus_outline).getAlpha() == 1f, "Focused tile outline did not appear");
            });
            View expected = screen.findViewById(tile.getNextFocusDownId());
            require(expected != null && (row < rows - 1 ? expected != tile : expected == tile), "Incorrect Down boundary");
            test.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_DOWN);
            SettingsStructureProbe.await(test, () -> screen.getCurrentFocus() == expected, "Down lost expected tile focus");
        }
        String viewport = shell.getWidth() + "x" + shell.getHeight();
        String query = ((EditText) screen.findViewById(R.id.apps_search)).getText().toString();
        int restoredScroll = verifyRecreatedLibrary(test, screen, configuration);
        return "PASS: " + viewport + " px, " + rows + " rows, font scale 2, restored scroll " + restoredScroll
                + " px, query " + (query.isEmpty() ? "(empty)" : query);
    }

    private static int verifyRecreatedLibrary(Instrumentation test, MainActivity screen, String configuration)
            throws Exception {
        String[] packageName = {null};
        String[] query = {null};
        List<String> visiblePackages = new ArrayList<>();
        int[] scrollY = {0};
        Rect labelBounds = new Rect();
        SettingsStructureProbe.main(test, () -> {
            View tile = screen.getCurrentFocus();
            require(tile != null && tile.getTag() instanceof String, "Final tile lost focus");
            packageName[0] = (String) tile.getTag();
            query[0] = ((EditText) screen.findViewById(R.id.apps_search)).getText().toString();
            visiblePackages.addAll(packages(screen.findViewById(R.id.apps_grid), ""));
            scrollY[0] = screen.findViewById(R.id.apps_scroll).getScrollY();
            require(scrollY[0] > 0, "The full-window route must scroll to check restoration");
            require(tile.findViewById(R.id.app_name).getGlobalVisibleRect(labelBounds), "Final tile label is hidden");
        });

        Instrumentation.ActivityMonitor monitor = test.addMonitor(MainActivity.class.getName(), null, false);
        Activity opened = null;
        try {
            SettingsStructureProbe.main(test, screen::recreate);
            opened = monitor.waitForActivityWithTimeout(8000);
            require(opened instanceof MainActivity && opened != screen, "Activity did not recreate: " + configuration);
            MainActivity replacement = (MainActivity) opened;
            SettingsStructureProbe.await(test, () -> {
                View tile = replacement.getCurrentFocus();
                View scroll = replacement.findViewById(R.id.apps_scroll);
                EditText search = replacement.findViewById(R.id.apps_search);
                return replacement.hasWindowFocus() && tile != null && packageName[0].equals(tile.getTag())
                        && scroll != null && scroll.getScrollY() == scrollY[0] && search != null
                        && query[0].contentEquals(search.getText())
                        && visiblePackages.equals(packages(replacement.findViewById(R.id.apps_grid), ""));
            }, "Recreation did not restore query, results, focused tile and scroll: " + configuration);
            SettingsStructureProbe.main(test, () -> {
                require(replacement.getResources().getConfiguration().fontScale == 2f, "Font scale changed after recreation");
                Rect restored = new Rect();
                require(replacement.getCurrentFocus().findViewById(R.id.app_name).getGlobalVisibleRect(restored)
                        && labelBounds.equals(restored), "Recreated tile label moved in the viewport: " + configuration);
            });
            return scrollY[0];
        } finally {
            if (opened == null) opened = monitor.getLastActivity();
            test.removeMonitor(monitor);
            if (opened instanceof MainActivity && opened != screen) {
                SettingsStructureProbe.finish(test, (MainActivity) opened);
            }
        }
    }

    private static List<String> packages(ViewGroup grid, String query) {
        List<String> packages = new ArrayList<>();
        if (grid == null) return packages;
        String normalized = query.toLowerCase(Locale.ROOT);
        for (int r = 0; r < grid.getChildCount(); r++) {
            if (!(grid.getChildAt(r) instanceof ViewGroup row)) continue;
            for (int t = 0; t < row.getChildCount(); t++) {
                View tile = row.getChildAt(t);
                TextView label = tile.findViewById(R.id.app_name);
                if (label != null && tile.getTag() instanceof String pkg
                        && label.getText().toString().toLowerCase(Locale.ROOT).contains(normalized)) {
                    packages.add(pkg);
                }
            }
        }
        return packages;
    }

    private static void assertText(MainActivity screen, View shell, int id, String configuration) {
        TextView text = screen.findViewById(id);
        String label = screen.getResources().getResourceEntryName(id) + " " + configuration;
        require(text != null && inside(shell, text), "Text outside launcher viewport: " + label);
        Layout layout = text.getLayout();
        int space = text.getHeight() - text.getCompoundPaddingTop() - text.getCompoundPaddingBottom();
        require(layout != null && layout.getHeight() <= space + 1,
                "Clipped text height: " + label + " layout=" + (layout == null ? 0 : layout.getHeight())
                        + " available=" + space);
        for (int line = 0; line < layout.getLineCount(); line++) {
            require(layout.getEllipsisCount(line) == 0, "Ellipsized header text: " + label);
        }
    }

    private static void assertControls(MainActivity screen, View shell, int... ids) {
        int previousRight = -1;
        for (int id : ids) {
            View control = screen.findViewById(id);
            Rect rect = new Rect();
            require(control != null && inside(shell, control) && control.getGlobalVisibleRect(rect)
                    && rect.left >= previousRight && control.isFocusable(), "Top-row control clipped or overlapping");
            previousRight = rect.right;
        }
    }

    private static boolean inside(View shell, View view) {
        Rect bounds = new Rect();
        Rect visible = new Rect();
        return shell.getGlobalVisibleRect(bounds) && view.getGlobalVisibleRect(visible)
                && visible.width() == view.getWidth() && visible.height() == view.getHeight()
                && bounds.contains(visible);
    }

    private static void require(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
}
