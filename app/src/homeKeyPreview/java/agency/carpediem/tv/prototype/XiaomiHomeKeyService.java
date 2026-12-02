package agency.carpediem.tv.prototype;

import android.accessibilityservice.AccessibilityService;
import android.content.Intent;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.KeyEvent;
import android.view.ViewConfiguration;
import android.view.accessibility.AccessibilityEvent;

/** Opt-in remote Home handling for the validated Xiaomi stick and key layout. */
public final class XiaomiHomeKeyService extends AccessibilityService {
    private static final String TAG = "CarpeTvHomeKey";
    private static final int PHYSICAL_HOME_SCAN_CODE = 172;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable openPanel = this::openSystemPanel;
    private long handledDownTime = -1;
    private int handledDeviceId;
    private boolean longPressHandled;

    @Override protected boolean onKeyEvent(KeyEvent event) {
        if (!"MiTV-AFMU1".equals(Build.MODEL) || event.getKeyCode() != KeyEvent.KEYCODE_HOME
                || event.getScanCode() != PHYSICAL_HOME_SCAN_CODE) return false;

        if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
            clearPress();
            if (!canRouteHome() || !canOpenSystemPanel()) return false;
            handledDownTime = event.getDownTime();
            handledDeviceId = event.getDeviceId();
            handler.postAtTime(openPanel, handledDownTime + ViewConfiguration.getLongPressTimeout());
        }
        if (handledDownTime != event.getDownTime() || handledDeviceId != event.getDeviceId()) return false;
        if (event.getAction() == KeyEvent.ACTION_UP) {
            handler.removeCallbacks(openPanel);
            if (!event.isCanceled() && canRouteHome()) {
                if (event.getEventTime() - handledDownTime >= ViewConfiguration.getLongPressTimeout()) {
                    openSystemPanel();
                } else if (!longPressHandled) {
                    openLauncher();
                }
            }
            clearPress();
        }
        return true;
    }

    private boolean canOpenSystemPanel() {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && getSystemActions().stream()
                .anyMatch(action -> action.getId() == GLOBAL_ACTION_NOTIFICATIONS);
    }

    private boolean canRouteHome() {
        return HomeChoice.hasRemoteHomeConsent(this) && HomeChoice.isSelected(this);
    }

    private void openSystemPanel() {
        if (handledDownTime == -1 || longPressHandled) return;
        longPressHandled = true;
        if (canRouteHome() && !performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS)) {
            Log.w(TAG, "Could not open the system panel from a Home hold");
        }
    }

    private void openLauncher() {
        try {
            startActivity(new Intent(this, MainActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    .putExtra("from_home", true));
        } catch (RuntimeException error) {
            Log.w(TAG, "Could not open Carpe TV from Home", error);
            performGlobalAction(GLOBAL_ACTION_HOME);
        }
    }

    private void clearPress() {
        handler.removeCallbacks(openPanel);
        handledDownTime = -1;
        longPressHandled = false;
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent event) { }
    @Override public void onInterrupt() { clearPress(); }
    @Override public void onDestroy() {
        clearPress();
        super.onDestroy();
    }
}
