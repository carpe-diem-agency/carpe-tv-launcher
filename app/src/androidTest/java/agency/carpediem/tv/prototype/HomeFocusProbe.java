package agency.carpediem.tv.prototype;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Rect;
import android.os.Bundle;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Regression: favorite tiles must enter the toolbar, never the focus-activated sidebar Settings. */
final class HomeFocusProbe {
    static void runFilteredHome(Instrumentation test, Bundle result) throws Exception {
        require("agency.carpediem.tv.validation.publicpreview".equals(test.getTargetContext().getPackageName()),
                "Disposable validation package required");
        SharedPreferences prefs = MainActivity.preferences(test.getTargetContext());
        Map<String, ?> saved = new HashMap<>(prefs.getAll());
        MainActivity screen = null;
        try {
            require(prefs.edit().putBoolean("welcome_seen", true).putBoolean("animations", false)
                    .putString("favorite_order", "[]").remove("last_opened_package").commit(), "Prepare Apps fixture");
            test.setInTouchMode(false);
            screen = (MainActivity) test.startActivitySync(new Intent(test.getTargetContext(), MainActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
            MainActivity launcher = screen;
            SettingsStructureProbe.main(test, () -> launcher.findViewById(R.id.nav_apps).requestFocus());
            SettingsStructureProbe.await(test, () -> launcher.findViewById(R.id.app_name) != null
                    && launcher.hasWindowFocus(), "Apps catalog did not load");
            String[] lastPackage = {null};
            SettingsStructureProbe.main(test, () -> {
                List<View> tiles = new ArrayList<>();
                collect(launcher.findViewById(R.id.apps_grid), tiles);
                require(tiles.size() >= 16, "INPUT_UNVERIFIED: need an installed catalog that extends beyond the viewport");
                View tile = tiles.get(tiles.size() - 1);
                String target = (String) tile.getTag();
                lastPackage[0] = target;
                String title = ((TextView) tile.findViewById(R.id.app_name)).getText().toString();
                EditText search = launcher.findViewById(R.id.apps_search);
                Intent home = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
                require(prefs.edit().putString("last_opened_package", target).commit(), "Seed last opened app");

                search.setText(title);
                launcher.onNewIntent(home);
                View matchingFocus = launcher.getCurrentFocus();
                require(title.contentEquals(search.getText()) && matchingFocus != null && target.equals(matchingFocus.getTag()),
                        "HOME did not keep a compatible filter and its selected tile");

                require(search.requestFocus(), "Could not return to the search field");
                // This empty filter still has a queued scroll reset when HOME clears the next query.
                search.setText("");
                search.setText("___carpe-home-excluded___");
                require(launcher.findViewById(R.id.app_name) == null, "Fixture filter did not hide the target");
                launcher.onNewIntent(home);
                require(search.length() == 0, "HOME did not clear the filter hiding the last opened app");
            });
            SettingsStructureProbe.await(test, () -> {
                ScrollView scroll = launcher.findViewById(R.id.apps_scroll);
                View focused = launcher.getCurrentFocus();
                if (scroll.getScrollY() <= 0 || focused == null || !lastPackage[0].equals(focused.getTag())) return false;
                View name = focused.findViewById(R.id.app_name);
                Rect bounds = new Rect();
                return name != null && name.getGlobalVisibleRect(bounds)
                        && bounds.height() == name.getHeight() && bounds.width() == name.getWidth();
            }, "Restored target was not visible in the scrolled library");
            result.putString("home_filter", "PASS: HOME kept a matching query and cleared an excluding query, restoring focus and scrolling to the last row");
        } finally {
            if (screen != null) {
                SettingsStructureProbe.finish(test, screen);
                SettingsStructureProbe.quiescent(test, screen);
            }
            SettingsStructureProbe.restore(prefs, saved);
        }
    }

    static void run(Instrumentation test,Bundle result) throws Exception {
        test.setInTouchMode(false);
        // This probe tests navigation after setup, so skip the fresh-install
        // welcome dialog in its isolated test package.
        test.getTargetContext().getSharedPreferences(MainActivity.class.getName(),0)
                .edit().putBoolean("welcome_seen",true).commit();
        MainActivity screen=(MainActivity)test.startActivitySync(new Intent(test.getTargetContext(),MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TASK));
        SystemClock.sleep(1500);
        List<View> tiles=new ArrayList<>();test.runOnMainSync(() -> collect((ViewGroup)screen.findViewById(R.id.content),tiles));
        require(tiles.size()>=2,"At least two favorites needed");
        for(int i=0;i<Math.min(5,tiles.size());i++) {
            View tile=tiles.get(i);test.runOnMainSync(tile::requestFocus);
            int header = i == 0 ? R.id.home_power : i < 3 ? R.id.home_wifi
                    : i == 3 ? R.id.home_bluetooth : R.id.home_timer;
            key(test,KeyEvent.KEYCODE_DPAD_UP);focus(test,screen,header);
            key(test,KeyEvent.KEYCODE_DPAD_UP);focus(test,screen,header);
            key(test,KeyEvent.KEYCODE_DPAD_DOWN);focus(test,screen,tile.getId());
        }
        String homeTile = (String) tiles.get(Math.min(4, tiles.size() - 1)).getTag();
        test.runOnMainSync(() -> screen.findViewById(R.id.nav_apps).requestFocus());
        SystemClock.sleep(300);
        test.runOnMainSync(screen::onBackPressed);
        SystemClock.sleep(300);
        test.runOnMainSync(() -> require(screen.getCurrentFocus() != null
                && homeTile.equals(screen.getCurrentFocus().getTag()),
                "Back from library must return to the last Home tile"));
        View artwork=tiles.get(0).findViewById(R.id.app_artwork);
        boolean[] animated={false},reduced={false};test.runOnMainSync(() -> {
            animated[0]=AppLaunchMotion.options(artwork,true)!=null;
            reduced[0]=AppLaunchMotion.options(artwork,false)==null && AppLaunchMotion.options(null,true)==null;
        });
        require(animated[0]&&reduced[0],"Visible launch origin and reduced-motion fallback");
        String previous=screen.getPreferences(0).getString("last_opened_package",null);
        try {
            String last=(String)tiles.get(0).getTag();
            screen.getPreferences(0).edit().putString("last_opened_package",last).commit();
            test.runOnMainSync(()->screen.onNewIntent(new Intent(screen,MainActivity.class).putExtra("from_home",true)));
            SystemClock.sleep(350);
            test.runOnMainSync(()->require(screen.getCurrentFocus()!=null && last.equals(screen.getCurrentFocus().getTag()),"Home restores last opened tile"));
            // Exercise the real pause/resume path through another Android app.
            // The public preview is not the device's Home role, so this checks
            // lifecycle return; physical Home routing is a separate release gate.
            test.runOnMainSync(() -> {
                try {
                    java.lang.reflect.Field awaiting=MainActivity.class.getDeclaredField("launchedAppAwaitingReturn");
                    awaiting.setAccessible(true); awaiting.set(screen,last);
                    screen.startActivity(new Intent(Settings.ACTION_SETTINGS));
                } catch (ReflectiveOperationException error) { throw new AssertionError(error); }
            });
            SystemClock.sleep(700);
            key(test,KeyEvent.KEYCODE_BACK);
            SystemClock.sleep(700);
            test.runOnMainSync(() -> require(screen.hasWindowFocus() && screen.getCurrentFocus()!=null
                    && last.equals(screen.getCurrentFocus().getTag()),
                    "Returning from Android Settings must restore the last opened tile"));
            // A background app-list refresh can land just after Home and must not
            // override the restored tile with the old rail focus.
            test.runOnMainSync(() -> {
                try {
                    java.lang.reflect.Field pending=MainActivity.class.getDeclaredField("pendingHomePackage");pending.setAccessible(true);pending.set(screen,last);
                    java.lang.reflect.Field displayed=MainActivity.class.getDeclaredField("displayedApps");displayed.setAccessible(true);displayed.set(screen,null);
                    java.lang.reflect.Field all=MainActivity.class.getDeclaredField("allApps");all.setAccessible(true);
                    screen.findViewById(R.id.nav_home).requestFocus();
                    java.lang.reflect.Method refresh=MainActivity.class.getDeclaredMethod("showApps",List.class);refresh.setAccessible(true);
                    refresh.invoke(screen,all.get(screen));
                    require(screen.getCurrentFocus()!=null && last.equals(screen.getCurrentFocus().getTag()),"Refresh must retain last opened tile");
                } catch (ReflectiveOperationException error) { throw new AssertionError(error); }
            });
            // A package update must keep the currently focused tile, not jump
            // to the first favorite or to the sidebar.
            test.runOnMainSync(() -> {
                try {
                    List<View> currentTiles = new ArrayList<>();
                    collect((ViewGroup) screen.findViewById(R.id.content), currentTiles);
                    View second = currentTiles.get(1);
                    String focused = (String) second.getTag();
                    second.requestFocus();
                    java.lang.reflect.Field displayed = MainActivity.class.getDeclaredField("displayedApps");
                    displayed.setAccessible(true); displayed.set(screen, null);
                    java.lang.reflect.Field all = MainActivity.class.getDeclaredField("allApps");
                    all.setAccessible(true);
                    java.lang.reflect.Method refresh = MainActivity.class.getDeclaredMethod("showApps", List.class);
                    refresh.setAccessible(true); refresh.invoke(screen, all.get(screen));
                    require(screen.getCurrentFocus() != null && focused.equals(screen.getCurrentFocus().getTag()),
                            "App-list refresh must retain the focused tile");
                } catch (ReflectiveOperationException error) { throw new AssertionError(error); }
            });
            // A package broadcast also rebuilds the current page while a
            // toolbar action, rather than an app tile, owns remote focus.
            checkRefreshKeepsToolbar(test, screen, R.id.home_bluetooth);
            test.runOnMainSync(() -> screen.findViewById(R.id.nav_apps).requestFocus());
            checkRefreshKeepsToolbar(test, screen, R.id.apps_wifi);
            test.runOnMainSync(()->screen.findViewById(R.id.nav_settings).requestFocus());
            SystemClock.sleep(350);
            test.runOnMainSync(()->screen.findViewById(R.id.settings_power).performClick());
            SystemClock.sleep(350);
            // On devices where system access is ready, Power opens a modal
            // confirmation. Close it before testing toolbar D-pad routing.
            if (!screen.hasWindowFocus()) key(test,KeyEvent.KEYCODE_BACK);
            focus(test,screen,R.id.nav_home);
            test.runOnMainSync(() -> {
                View activeSettings = screen.findViewById(R.id.content).findViewById(R.id.settings_detail);
                View cachedSettings = screen.findViewById(R.id.settings_detail);
                require(activeSettings == null && (cachedSettings == null || !cachedSettings.isShown()),
                        "Settings content must be hidden when Power is activated");
            });
            checkToolbar(test, screen, R.id.nav_home, R.id.home_power, R.id.home_wifi,
                    R.id.home_bluetooth, R.id.home_timer);
            checkToolbar(test, screen, R.id.nav_apps, R.id.apps_power, R.id.apps_wifi,
                    R.id.apps_bluetooth, R.id.apps_timer);
            checkToolbar(test, screen, R.id.nav_settings, R.id.settings_power, R.id.settings_wifi,
                    R.id.settings_bluetooth, R.id.settings_timer);
        } finally {
            if(previous==null)screen.getPreferences(0).edit().remove("last_opened_package").commit();
            else screen.getPreferences(0).edit().putString("last_opened_package",previous).commit();
        }
        result.putString("home_focus","PASS: toolbar order, Back/Home and external-app return retain tile focus, app and toolbar refresh, Power and launch motion valid");
    }
    private static void checkRefreshKeepsToolbar(Instrumentation test, MainActivity screen, int id) {
        test.runOnMainSync(() -> {
            try {
                View button=screen.findViewById(id);
                require(button!=null && button.requestFocus(),"Could not focus toolbar action " + id);
                java.lang.reflect.Field displayed=MainActivity.class.getDeclaredField("displayedApps");
                displayed.setAccessible(true); displayed.set(screen,null);
                java.lang.reflect.Field all=MainActivity.class.getDeclaredField("allApps");
                all.setAccessible(true);
                java.lang.reflect.Method refresh=MainActivity.class.getDeclaredMethod("showApps",List.class);
                refresh.setAccessible(true); refresh.invoke(screen,all.get(screen));
                require(screen.getCurrentFocus()!=null && screen.getCurrentFocus().getId()==id,
                        "App-list refresh moved toolbar focus " + id);
            } catch (ReflectiveOperationException error) { throw new AssertionError(error); }
        });
    }
    private static void checkToolbar(Instrumentation test, MainActivity screen, int page, int power,
                                     int wifi, int bluetooth, int timer) {
        test.runOnMainSync(() -> screen.findViewById(page).requestFocus());
        SystemClock.sleep(250);
        test.runOnMainSync(() -> screen.findViewById(power).requestFocus());
        for (int expected : new int[]{wifi, bluetooth, timer}) {
            key(test, KeyEvent.KEYCODE_DPAD_RIGHT);
            int[] actual={View.NO_ID};
            test.runOnMainSync(() -> {
                View focused=screen.getCurrentFocus();
                if (focused != null) actual[0]=focused.getId();
            });
            require(actual[0] == expected, "Toolbar focus " + actual[0] + " expected " + expected);
        }
    }
    private static void collect(ViewGroup group,List<View> tiles) {
        for(int i=0;i<group.getChildCount();i++) {
            View child=group.getChildAt(i);
            if(child.isFocusable() && child.getTag() instanceof String && child.findViewById(R.id.app_artwork)!=null) tiles.add(child);
            else if(child instanceof ViewGroup) collect((ViewGroup)child,tiles);
        }
    }
    private static void key(Instrumentation test,int key) {test.sendKeyDownUpSync(key);SystemClock.sleep(150);}
    private static void focus(Instrumentation test,Activity screen,int id) {
        int[] actual={View.NO_ID};boolean[] home={false};test.runOnMainSync(() -> {if(screen.getCurrentFocus()!=null)actual[0]=screen.getCurrentFocus().getId();View heading=screen.findViewById(R.id.home_time);home[0]=heading!=null&&heading.isShown();});
        require(actual[0]==id && home[0],"Unexpected focus "+actual[0]+" expected "+id+"; home="+home[0]);
    }
    private static void require(boolean condition,String message) {if(!condition)throw new AssertionError(message);}
}
