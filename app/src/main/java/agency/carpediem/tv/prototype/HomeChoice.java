package agency.carpediem.tv.prototype;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.role.RoleManager;
import android.content.ComponentName;
import android.content.Intent;
import android.content.Context;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Build;
import android.provider.Settings;
import android.widget.Toast;

/** Only user-mediated platform actions. Does not disable another launcher or service. */
final class HomeChoice {
    private static final String REMOTE_CONSENT = "xiaomi_home_key_consent";

    static boolean supportsRemoteHome(Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R || !"MiTV-AFMU1".equals(Build.MODEL)) return false;
        ComponentName service = new ComponentName(context, HomeChoice.class.getPackage().getName() + ".XiaomiHomeKeyService");
        try {
            return context.getPackageManager().getServiceInfo(service, 0).enabled;
        } catch (PackageManager.NameNotFoundException absent) {
            return false;
        }
    }

    static boolean hasRemoteHomeConsent(Context context) {
        return context.getSharedPreferences("home_choice", Context.MODE_PRIVATE).getBoolean(REMOTE_CONSENT, false);
    }

    private static void setRemoteHomeConsent(Context context, boolean allowed) {
        context.getSharedPreferences("home_choice", Context.MODE_PRIVATE).edit().putBoolean(REMOTE_CONSENT, allowed).apply();
    }

    static AlertDialog configureRemoteHome(Activity activity) {
        AlertDialog.Builder builder = new AlertDialog.Builder(activity)
                .setTitle(R.string.home_remote_setup)
                .setMessage(R.string.home_remote_disclosure)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.home_remote_open_accessibility, (dialog, which) -> {
                    try {
                        activity.startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
                        setRemoteHomeConsent(activity, true);
                    } catch (RuntimeException unavailable) {
                        Toast.makeText(activity, R.string.settings_unavailable, Toast.LENGTH_LONG).show();
                    }
                });
        if (hasRemoteHomeConsent(activity)) {
            builder.setNeutralButton(R.string.home_remote_revoke, (dialog, which) -> setRemoteHomeConsent(activity, false));
        }
        AlertDialog dialog = builder.show();
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).requestFocus();
        return dialog;
    }

    static void request(Activity activity) {
        ComponentName entry = new ComponentName(activity, MainActivity.class.getPackage().getName() + ".HomeEntry");
        activity.getPackageManager().setComponentEnabledSetting(entry,
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP);
        if (Build.VERSION.SDK_INT >= 29) {
            RoleManager roles = activity.getSystemService(RoleManager.class);
            if (roles != null && roles.isRoleAvailable(RoleManager.ROLE_HOME)) {
                if (roles.isRoleHeld(RoleManager.ROLE_HOME)) {
                    int message = hasResolverConflict(activity) ? R.string.home_route_conflict_short : R.string.home_already;
                    Toast.makeText(activity, AppLanguage.text(activity, message), Toast.LENGTH_LONG).show(); return;
                }
                try { activity.startActivityForResult(roles.createRequestRoleIntent(RoleManager.ROLE_HOME), 401); return; }
                catch (RuntimeException ignored) { }
            }
        }
        chooseOther(activity);
    }
    static void chooseOther(Activity activity) {
        for (String action : new String[]{Settings.ACTION_HOME_SETTINGS, Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS}) {
            try { activity.startActivity(new Intent(action)); return; }
            catch (RuntimeException ignored) { }
        }
        new android.app.AlertDialog.Builder(activity).setTitle(AppLanguage.text(activity, R.string.home_picker_title))
                .setMessage(AppLanguage.text(activity, R.string.home_picker_help))
                .setPositiveButton(AppLanguage.text(activity, R.string.understood), null).show();
    }
    static String status(Activity activity) {
        ResolveInfo info = resolveHome(activity);
        CharSequence label = info == null ? activity.getString(R.string.home_unknown)
                : info.loadLabel(activity.getPackageManager());
        return activity.getString(R.string.home_route_status, label);
    }
    static boolean needsRemoteHomeCheck(Context context) {
        if (!isSelected(context)) return false;
        // The Home role and resolveActivity can both report this launcher while
        // an OEM remote still opens its own Home. Only the physical key proves
        // the routing, so keep the reminder visible after selection.
        return true;
    }
    static boolean hasResolverConflict(Context context) {
        if (!isSelected(context)) return false;
        ResolveInfo info = resolveHome(context);
        return info != null && !context.getPackageName().equals(info.activityInfo.packageName);
    }
    static int homeWarning(Context context) {
        return hasResolverConflict(context) ? R.string.home_route_conflict : R.string.home_remote_check;
    }
    static boolean isSelected(Context context) {
        if (Build.VERSION.SDK_INT >= 29) {
            RoleManager roles = context.getSystemService(RoleManager.class);
            if (roles != null && roles.isRoleAvailable(RoleManager.ROLE_HOME)) return roles.isRoleHeld(RoleManager.ROLE_HOME);
        }
        ResolveInfo info = resolveHome(context);
        return info != null && context.getPackageName().equals(info.activityInfo.packageName);
    }

    private static ResolveInfo resolveHome(Context context) {
        ResolveInfo info = context.getPackageManager().resolveActivity(
                new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_DEFAULT_ONLY);
        // Android can return its own chooser when there is no default launcher.
        return info == null || info.activityInfo == null || "android".equals(info.activityInfo.packageName)
                ? null : info;
    }
}
