package agency.carpediem.tv.prototype;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.View;

/** Covers reactive state and remote focus in a disposable package with seeded update metadata. */
final class UpdateShortcutProbe {
    static void run(Instrumentation test, Bundle result) throws Exception {
        Context context = test.getTargetContext();
        if (!context.getPackageName().endsWith(".validation.publicpreview")) {
            throw new IllegalStateException("Use the disposable preview package");
        }
        SharedPreferences updates = UpdateManager.prefs(context);
        context.getSharedPreferences(MainActivity.class.getName(), 0).edit().putBoolean("welcome_seen", true).commit();
        updates.edit().clear().putLong("checkedAt", System.currentTimeMillis()).commit();
        MainActivity screen = (MainActivity) test.startActivitySync(new Intent(context, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
        try {
            int[][] rows = {
                    {R.id.nav_home, R.id.home_power, R.id.home_update, R.id.home_wifi},
                    {R.id.nav_apps, R.id.apps_power, R.id.apps_update, R.id.apps_wifi},
                    {R.id.nav_settings, R.id.settings_power, R.id.settings_update, R.id.settings_wifi}
            };
            for (int[] row : rows) {
                SettingsStructureProbe.main(test, () -> screen.findViewById(row[0]).requestFocus());
                SettingsStructureProbe.await(test, () -> active(screen, row[2]) != null, "Header did not open");
                SettingsStructureProbe.main(test, () -> {
                    require(active(screen, row[2]).getVisibility() == View.GONE, "Empty state showed the update shortcut");
                    setState(updates, "available", BuildConfig.VERSION_CODE + 1);
                    require(active(screen, row[2]).isShown(), "Newer update did not show the shortcut");
                    require(active(screen, row[1]).requestFocus(), "Power action could not receive focus");
                });
                key(test, KeyEvent.KEYCODE_DPAD_RIGHT);
                SettingsStructureProbe.main(test, () -> require(active(screen, row[2]).hasFocus(), "Right skipped the update shortcut"));
                key(test, KeyEvent.KEYCODE_DPAD_RIGHT);
                SettingsStructureProbe.main(test, () -> require(active(screen, row[3]).hasFocus(), "Right skipped Wi-Fi"));
                key(test, KeyEvent.KEYCODE_DPAD_LEFT);
                SettingsStructureProbe.main(test, () -> {
                    require(active(screen, row[2]).hasFocus(), "Left skipped the update shortcut");
                    setState(updates, "idle", BuildConfig.VERSION_CODE + 1);
                    require(active(screen, row[2]).getVisibility() == View.GONE, "Idle state retained the shortcut");
                    require(active(screen, row[1]).hasFocus(), "Removing update shortcut lost focus");
                    setState(updates, "ready", BuildConfig.VERSION_CODE);
                    require(active(screen, row[2]).getVisibility() == View.GONE, "Current version showed the shortcut");
                    setState(updates, "ready", BuildConfig.VERSION_CODE + 1);
                    require(active(screen, row[2]).isShown(), "Downloaded update did not show the shortcut");
                });
                Instrumentation.ActivityMonitor monitor = test.addMonitor(UpdatesActivity.class.getName(), null, false);
                try {
                    SettingsStructureProbe.main(test, () -> active(screen, row[2]).requestFocus());
                    key(test, KeyEvent.KEYCODE_DPAD_CENTER);
                    Activity opened = test.waitForMonitorWithTimeout(monitor, 5_000);
                    require(opened instanceof UpdatesActivity, "OK did not open Updates");
                    SettingsStructureProbe.main(test, opened::finish);
                    SettingsStructureProbe.await(test, screen::hasWindowFocus, "Could not return from Updates");
                } finally {
                    test.removeMonitor(monitor);
                }
                SettingsStructureProbe.main(test, () -> setState(updates, "idle", BuildConfig.VERSION_CODE));
            }
            result.putString("update_shortcut", "PASS: conditional icon, power/updates/Wi-Fi focus, removal and Updates action on all three pages");
        } finally {
            SettingsStructureProbe.main(test, screen::finish);
            updates.edit().clear().commit();
        }
    }

    private static View active(MainActivity screen, int id) {
        return screen.findViewById(id);
    }

    private static void setState(SharedPreferences preferences, String state, long version) {
        preferences.edit().putString("state", state)
                .putString("metadata", "{\"versionCode\":" + version + "}").commit();
    }

    private static void key(Instrumentation test, int code) {
        test.sendKeyDownUpSync(code);
        test.waitForIdleSync();
    }

    private static void require(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
}
