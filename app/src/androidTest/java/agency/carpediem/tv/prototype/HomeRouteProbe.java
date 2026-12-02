package agency.carpediem.tv.prototype;

import android.app.Instrumentation;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Bundle;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.View;
import android.view.inspector.WindowInspector;
import android.widget.TextView;
import java.lang.reflect.Field;
import java.util.concurrent.FutureTask;

/** Read-only check of Home role, resolver and the warning rendered in Device settings. */
final class HomeRouteProbe {
    static void run(Instrumentation test, Bundle result) throws Exception {
        if (!test.getTargetContext().getPackageName().endsWith(".publicpreview"))
            throw new IllegalStateException("Home route probe requires the isolated preview package");
        boolean selected = HomeChoice.isSelected(test.getTargetContext());
        boolean conflict = HomeChoice.hasResolverConflict(test.getTargetContext());
        result.putString("home_role_selected", String.valueOf(selected));
        result.putString("home_resolver_conflict", String.valueOf(conflict));
        SharedPreferences preferences = test.getTargetContext()
                .getSharedPreferences(MainActivity.class.getName(), 0);
        boolean welcomeWasSet = preferences.contains("welcome_seen");
        boolean previousWelcome = preferences.getBoolean("welcome_seen", false);
        if (!preferences.edit().putBoolean("welcome_seen", true).commit())
            throw new AssertionError("Could not prepare onboarding state");
        MainActivity screen = null;
        try {
            screen = (MainActivity) test.startActivitySync(
                    new Intent(test.getTargetContext(), MainActivity.class)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
            MainActivity activeScreen = screen;
            FutureTask<Void> openPanel = new FutureTask<>(() -> {
                try {
                    Field category = MainActivity.class.getDeclaredField("settingsCategory");
                    category.setAccessible(true);
                    category.set(activeScreen, "device");
                    activeScreen.findViewById(R.id.nav_settings).performClick();
                    if (!activeScreen.findViewById(R.id.device_home_actions).performClick())
                        throw new AssertionError("Could not open the Home settings panel");
                } catch (ReflectiveOperationException error) {
                    throw new AssertionError(error);
                }
                return null;
            });
            test.runOnMainSync(openPanel);
            openPanel.get();
            long deadline = SystemClock.uptimeMillis() + 3000;
            boolean verified = false;
            do {
                FutureTask<Boolean> checkPanel = new FutureTask<>(() -> {
                    View panel = WindowInspector.getGlobalWindowViews().stream()
                            .filter(root -> root != activeScreen.getWindow().getDecorView()
                                    && root.hasWindowFocus() && root.findViewById(R.id.home_status) != null)
                            .findFirst().orElse(null);
                    if (panel == null) return false;
                    verifyPanel(activeScreen, panel, selected, conflict, result);
                    return true;
                });
                test.runOnMainSync(checkPanel);
                verified = checkPanel.get();
                if (!verified) SystemClock.sleep(50);
            } while (!verified && SystemClock.uptimeMillis() < deadline);
            if (!verified) throw new AssertionError("Home settings panel did not receive window focus");
            result.putString("home_route", "PASS: Home panel names the resolved launcher and reflects the selected role");
        } finally {
            if (screen != null) test.runOnMainSync(screen::finish);
            SharedPreferences.Editor restore = preferences.edit();
            if (welcomeWasSet) restore.putBoolean("welcome_seen", previousWelcome);
            else restore.remove("welcome_seen");
            if (!restore.commit()) throw new AssertionError("Could not restore onboarding state");
        }
    }

    static void runConsent(Instrumentation test, Bundle result) throws Exception {
        var context = test.getTargetContext();
        if (!context.getPackageName().endsWith(".validation.publicpreview")) {
            throw new IllegalStateException("Use the disposable preview package");
        }
        SharedPreferences welcome = context.getSharedPreferences(MainActivity.class.getName(), 0);
        SharedPreferences consent = context.getSharedPreferences("home_choice", 0);
        if (!consent.getAll().isEmpty()) throw new IllegalStateException("Start with a clean consent store");
        boolean welcomeWasSet = welcome.contains("welcome_seen");
        boolean previousWelcome = welcome.getBoolean("welcome_seen", false);
        welcome.edit().putBoolean("welcome_seen", true).commit();
        MainActivity activity = (MainActivity) test.startActivitySync(new Intent(context, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
        Instrumentation.ActivityMonitor settings = test.addMonitor(
                new IntentFilter(Settings.ACTION_ACCESSIBILITY_SETTINGS), null, true);
        try {
            if (HomeChoice.supportsRemoteHome(context) || HomeChoice.hasRemoteHomeConsent(context))
                throw new AssertionError("Unexpected Home modification in the ordinary build");

            openDisclosure(test, activity, android.R.id.button2);
            SettingsStructureProbe.main(test, () -> {
                View cancel = dialogButton(activity, android.R.id.button2);
                if (!cancel.hasFocus()) throw new AssertionError("Initial focus must be on Cancel");
                cancel.performClick();
            });
            test.waitForIdleSync();
            if (HomeChoice.hasRemoteHomeConsent(context) || settings.getHits() != 0)
                throw new AssertionError("Cancellation changed consent or opened Android settings");

            openDisclosure(test, activity, android.R.id.button1);
            SettingsStructureProbe.main(test, () -> dialogButton(activity, android.R.id.button1).performClick());
            test.waitForIdleSync();
            if (!HomeChoice.hasRemoteHomeConsent(context) || settings.getHits() != 1)
                throw new AssertionError("Consent=" + HomeChoice.hasRemoteHomeConsent(context)
                        + ", Accessibility Settings launches=" + settings.getHits());

            openDisclosure(test, activity, android.R.id.button3);
            SettingsStructureProbe.main(test, () -> dialogButton(activity, android.R.id.button3).performClick());
            test.waitForIdleSync();
            if (HomeChoice.hasRemoteHomeConsent(context) || settings.getHits() != 1)
                throw new AssertionError("Revocation did not turn off Home handling");

            result.putString("home_consent", "PASS: Cancel has initial focus, consent opens system settings, revoke clears consent");
        } finally {
            test.removeMonitor(settings);
            SettingsStructureProbe.main(test, activity::finish);
            consent.edit().clear().commit();
            SharedPreferences.Editor restore = welcome.edit();
            if (welcomeWasSet) restore.putBoolean("welcome_seen", previousWelcome);
            else restore.remove("welcome_seen");
            restore.commit();
        }
    }

    private static void openDisclosure(Instrumentation test, MainActivity activity, int buttonId) throws Exception {
        SettingsStructureProbe.main(test, () -> HomeChoice.configureRemoteHome(activity));
        SettingsStructureProbe.await(test, () -> dialogButton(activity, buttonId) != null,
                "Home disclosure did not show the expected action");
    }

    private static View dialogButton(MainActivity activity, int buttonId) {
        for (View root : WindowInspector.getGlobalWindowViews()) {
            if (root == activity.getWindow().getDecorView() || !root.hasWindowFocus()) continue;
            View action = root.findViewById(buttonId);
            if (action != null && action.isShown()) return action;
        }
        return null;
    }

    private static void verifyPanel(MainActivity activeScreen, View panel, boolean selected, boolean conflict, Bundle result) {
        PackageManager packages = activeScreen.getPackageManager();
        ResolveInfo resolved = packages.resolveActivity(
                new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_DEFAULT_ONLY);
        boolean known = resolved != null && resolved.activityInfo != null
                && !"android".equals(resolved.activityInfo.packageName);
        CharSequence label = known ? resolved.loadLabel(packages) : activeScreen.getString(R.string.home_unknown);
        TextView status = panel.findViewById(R.id.home_status);
        if (!activeScreen.getString(R.string.home_route_status, label).contentEquals(status.getText()))
            throw new AssertionError("Home panel status does not show the resolved launcher");
        result.putString("home_resolved_package", known ? resolved.activityInfo.packageName : "unknown");
        TextView warning = panel.findViewById(R.id.home_remote_warning);
        if (warning == null) throw new AssertionError("Home warning is missing");
        if (selected) {
            int expected = conflict ? R.string.home_route_conflict : R.string.home_remote_check;
            if (!activeScreen.getString(expected).contentEquals(warning.getText()))
                throw new AssertionError("Device Home warning does not match platform routing");
        }
        if (warning.getVisibility() != (selected ? View.VISIBLE : View.GONE))
            throw new AssertionError("Device Home warning visibility is wrong");
    }
    private HomeRouteProbe() { }
}
