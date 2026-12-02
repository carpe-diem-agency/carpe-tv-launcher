package agency.carpediem.tv.prototype;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;

/** Reuses the user's paired, local-only connection to start the installed service. */
final class ShizukuStartup {
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final String AUTO_START = "start_on_open";
    private static final List<IntConsumer> callbacks = new ArrayList<>();
    private static boolean starting;
    private static long nextAutomaticAttempt;

    static SharedPreferences preferences(Context context) {
        return context.getSharedPreferences("system_setup", Context.MODE_PRIVATE);
    }

    static boolean isAutomatic(Context context) {
        return preferences(context).getBoolean(AUTO_START, false);
    }

    static void setAutomatic(Context context, boolean enabled) {
        preferences(context).edit().putBoolean(AUTO_START, enabled).apply();
        if (enabled) nextAutomaticAttempt = 0;
    }

    static boolean isStarting() { return starting; }

    static void maybeStart(Context context) {
        if (!isAutomatic(context) || SystemClock.elapsedRealtime() < nextAutomaticAttempt) return;
        if (Settings.Global.getInt(context.getContentResolver(), "adb_wifi_enabled", 0) != 1) return;
        start(context, ignored -> { });
    }

    static void start(Context context, IntConsumer completed) {
        if (SystemAccess.running()) { completed.accept(R.string.setup_started); return; }
        if (Build.VERSION.SDK_INT < 30) { completed.accept(R.string.setup_android11); return; }
        if (!preferences(context).getBoolean("paired", false)) { completed.accept(R.string.setup_pair_first); return; }
        callbacks.add(completed);
        if (starting) return;

        starting = true;
        nextAutomaticAttempt = SystemClock.elapsedRealtime() + 60_000;
        Context app = context.getApplicationContext();
        new LocalAdbDiscovery(app).start(false, new LocalAdbDiscovery.Result() {
            @Override public void failed() { finish(R.string.setup_no_connection); }

            @Override public void found(int port) {
                new Thread(() -> {
                    try (LocalAdbAccess adb = new LocalAdbAccess(app)) {
                        adb.startShizuku(app, port);
                    } catch (Exception | LinkageError error) {
                        MAIN.post(() -> finish(R.string.setup_start_failed));
                        return;
                    }
                    MAIN.post(() -> waitForBinder(SystemClock.uptimeMillis() + 4_000));
                }, "carpe-shizuku-start").start();
            }
        });
    }

    private static void waitForBinder(long deadline) {
        if (SystemAccess.running()) {
            finish(R.string.setup_started);
        } else if (SystemClock.uptimeMillis() >= deadline) {
            finish(R.string.setup_start_failed);
        } else {
            MAIN.postDelayed(() -> waitForBinder(deadline), 200);
        }
    }

    private static void finish(int message) {
        starting = false;
        List<IntConsumer> completed = new ArrayList<>(callbacks);
        callbacks.clear();
        for (IntConsumer callback : completed) callback.accept(message);
    }
}
