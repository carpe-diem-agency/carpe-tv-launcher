package agency.carpediem.tv.prototype;

import android.app.DownloadManager;
import android.app.Instrumentation;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.database.Cursor;
import android.os.Bundle;
import android.os.Environment;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.View;
import android.widget.TextView;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.json.JSONObject;

/** Real owned DM rows; synthetic verifier tests coordination, never APK authenticity or HTTP. */
final class UpdateCancelProbe {
    static void run(Instrumentation t, Bundle result) throws Exception {
        Context base=t.getTargetContext();
        require("agency.carpediem.tv.validation.publicpreview".equals(base.getPackageName()),"Isolated validation package required");
        UpdateManager.WORKER.submit(()->{}).get(15,TimeUnit.SECONDS);
        SharedPreferences prefs=UpdateManager.prefs(base);
        Map<String,?> saved=prefs.getAll();
        require(prefs.getLong("downloadId",-1)<0&&!UpdateManager.busy(base),"INPUT_UNVERIFIED: existing update operation");
        File external=base.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
        require(external!=null,"INPUT_UNVERIFIED: external fixture unavailable");
        File dir=new File(external,"cancel-probe-"+UUID.randomUUID());
        require(dir.mkdirs(),"Fixture creation failed");
        Context scoped=new ContextWrapper(base) {
            @Override public File getExternalFilesDir(String type){return dir;}
            @Override public Context getApplicationContext(){return this;}
        };
        DownloadManager dm=base.getSystemService(DownloadManager.class);
        OwnedDownloadFixture transport=new OwnedDownloadFixture(base,dir);
        ExecutorService workers=Executors.newSingleThreadExecutor();
        ArrayList<CountDownLatch> gates=new ArrayList<>();
        Throwable failure=null;
        try {
            for(boolean staleError:new boolean[]{false,true}) {
                long a=transport.completed();
                seed(prefs,a);
                CountDownLatch entered=new CountDownLatch(1),release=new CountDownLatch(1);
                gates.add(release);
                Future<?> old=workers.submit(()->UpdateManager.refreshNow(scoped,a,(c,file,metadata)->{
                    require(metadata.getLong("byteSize")==32,"Captured metadata mismatch");
                    entered.countDown();
                    if(!release.await(10,TimeUnit.SECONDS))throw new IOException("Verifier gate timeout");
                    if(staleError)throw new IOException("Owned stale verifier error");
                }));
                require(entered.await(8,TimeUnit.SECONDS),"INPUT_UNVERIFIED: owned completed row did not enter verifier");
                require("verifying".equals(UpdateManager.state(scoped)),"Expected verifying gate");
                UpdateManager.cancel(scoped);
                require(!exists(dm,a)&&"available".equals(UpdateManager.state(scoped)),"Cancel did not remove owned operation");
                long b=transport.completed();
                String identity=seed(prefs,b);
                File target=UpdateManager.target(scoped);write(target);
                AtomicInteger rejected=new AtomicInteger();
                UpdateManager.refreshNow(scoped,a,(c,f,m)->rejected.incrementAndGet());
                require(rejected.get()==0,"Old receiver ID reached verifier");
                unchanged(scoped,dm,b,identity,target,"downloading");
                // Adopt the retry token while A is still gated, using a separate synchronous seam.
                AtomicInteger verified=new AtomicInteger();
                UpdateManager.refreshNow(scoped,b,(c,f,m)->verified.incrementAndGet());
                require(verified.get()==1,"Retry verifier did not execute exactly once");
                unchanged(scoped,dm,b,identity,target,"ready");
                release.countDown();old.get(12,TimeUnit.SECONDS);
                unchanged(scoped,dm,b,identity,target,"ready");
                UpdateManager.cancel(scoped);
                require(!exists(dm,b),"Retry cleanup left owned row");
            }
            for(String state:new String[]{"checking","preparing"}) {
                require(prefs.edit().putString("state",state).putInt("operationPid",-1).commit(),"Recovery fixture commit failed");
                UpdateManager.recoverNow(scoped);
                require("idle".equals(UpdateManager.state(scoped)),"Interrupted preparation did not recover to idle");
            }
            verifyPausedUi(t, base, prefs, dm, external, result, false, null);
            result.putString("updatecancel","PASS: paused-download UI, stale success/error, retry token, old receiver expected-ID seam, interrupted preparation recovery");
            result.putString("updatecancelScope","Owned real DM rows, loopback HTTP and synthetic APK verification; no public network, broadcast delivery or installation claim");
        } catch(Throwable e){failure=e;}
        finally {
            for(CountDownLatch gate:gates)gate.countDown();
            workers.shutdown();
            try {
                if(!workers.awaitTermination(15,TimeUnit.SECONDS)){workers.shutdownNow();require(workers.awaitTermination(5,TimeUnit.SECONDS),"Verifier workers did not stop");}
                UpdateManager.WORKER.submit(()->{}).get(15,TimeUnit.SECONDS);
                transport.close();
                for(File f:dir.listFiles()==null?new File[0]:dir.listFiles())require(f.delete(),"Owned fixture file cleanup failed");
                require(dir.delete(),"Owned fixture directory cleanup failed");
                SettingsStructureProbe.restore(prefs,saved);
            }catch(Throwable cleanup){if(failure==null)failure=cleanup;else failure.addSuppressed(cleanup);}
        }
        if(failure instanceof Exception)throw (Exception)failure;
        if(failure instanceof Error)throw (Error)failure;
    }
    static void runResume(Instrumentation test, Bundle result, String fixtureHash) throws Exception {
        Context context = test.getTargetContext();
        require("agency.carpediem.tv.validation.publicpreview".equals(context.getPackageName()), "Isolated validation package required");
        UpdateManager.WORKER.submit(() -> {}).get(15, TimeUnit.SECONDS);
        SharedPreferences prefs = UpdateManager.prefs(context);
        require(prefs.getLong("downloadId", -1) < 0 && !UpdateManager.busy(context), "INPUT_UNVERIFIED: existing update operation");
        File external = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
        require(external != null, "INPUT_UNVERIFIED: external fixture unavailable");
        Map<String, ?> saved = prefs.getAll();
        try {
            verifyPausedUi(test, context, prefs, context.getSystemService(DownloadManager.class), external, result, true, fixtureHash);
        } finally {
            UpdateManager.WORKER.submit(() -> {}).get(15, TimeUnit.SECONDS);
            SettingsStructureProbe.restore(prefs, saved);
        }
    }

    private static void verifyPausedUi(Instrumentation test, Context context, SharedPreferences prefs,
                                       DownloadManager manager, File external, Bundle result, boolean resume,
                                       String fixtureHash) throws Exception {
        String operation = UUID.randomUUID().toString();
        File target = new File(external, "carpe-update-" + operation + ".apk");
        byte[] body = new byte[OwnedDownloadFixture.BYTES];
        JSONObject metadata = new JSONObject();
        if (fixtureHash != null) {
            File fixture = new File(context.getFilesDir(), "update-resume-fixture.apk");
            require(fixture.isFile() && fixture.length() > 0 && fixture.length() <= 65_536, "Staged APK fixture has invalid size");
            body = Files.readAllBytes(fixture.toPath());
            require(fixtureHash.equals(sha256(body)), "Staged APK fixture hash mismatch");
            PackageInfo candidate = context.getPackageManager().getPackageArchiveInfo(fixture.getPath(), 0);
            require(candidate != null && context.getPackageName().equals(candidate.packageName), "Staged APK fixture identity mismatch");
            metadata.put("versionName", candidate.versionName).put("versionCode", candidate.versionCode);
        }
        metadata.put("byteSize", body.length);
        if (resume) metadata.put("sha256", sha256(body));
        try (OwnedDownloadFixture transport = new OwnedDownloadFixture(context, external)) {
            long id = resume ? transport.retryOnceAt(target, operation, body) : transport.retryingRedirectAt(target, operation);
            long deadline = SystemClock.uptimeMillis() + 15_000;
            boolean waiting = false;
            while (!waiting && SystemClock.uptimeMillis() < deadline) {
                try (Cursor row = manager.query(new DownloadManager.Query().setFilterById(id))) {
                    if (row != null && row.moveToFirst()) {
                        waiting = row.getInt(row.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)) == DownloadManager.STATUS_PAUSED
                                && row.getInt(row.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON)) == DownloadManager.PAUSED_WAITING_TO_RETRY;
                    }
                }
                if (!waiting) SystemClock.sleep(100);
            }
            require(waiting && transport.retryEndpointHit(), "INPUT_UNVERIFIED: loopback 503 did not pause the owned download");
            require(prefs.edit().putLong("downloadId", id).putLong("downloaded", 0)
                    .putString("downloadOperation", operation).putString("downloadFile", target.getName())
                    .putString("metadata", metadata.toString())
                    .putString("state", "downloading").putString("messageKey", "update_downloading")
                    .putString("messageSuffix", "").putInt("operationPid", android.os.Process.myPid()).commit(),
                    "Paused download fixture commit failed");

            test.setInTouchMode(false);
            UpdatesActivity screen = (UpdatesActivity) test.startActivitySync(new Intent(context, UpdatesActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            try {
                View back = screen.findViewById(R.id.update_back);
                View cancel = screen.findViewById(R.id.update_cancel);
                View download = screen.findViewById(R.id.update_download);
                TextView status = screen.findViewById(R.id.update_status);
                SettingsStructureProbe.await(test, () -> screen.hasWindowFocus() && cancel.isShown() && cancel.isEnabled()
                        && screen.getText(R.string.update_waiting_retry).toString().contentEquals(status.getText()),
                        "Paused row did not show the retry message and Cancel");
                require("downloading".equals(UpdateManager.state(context)) && prefs.getLong("downloadId", -1) == id,
                        "Paused status replaced the tracked download");
                SettingsStructureProbe.main(test, () -> require(back.requestFocus(), "Back did not take focus"));
                test.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_DOWN);
                SettingsStructureProbe.await(test, () -> screen.getCurrentFocus() == cancel, "Down did not reach Cancel");
                if (resume) {
                    long pausedAt = SystemClock.uptimeMillis();
                    require(transport.awaitRetry(), "INPUT_UNVERIFIED: DownloadManager did not retry within the window");
                    result.putLong("updateresume_wait_ms", SystemClock.uptimeMillis() - pausedAt);
                    SettingsStructureProbe.await(test, () -> cancel.isShown()
                            && screen.getText(R.string.update_downloading).toString().contentEquals(status.getText()),
                            "Retry did not restore the active download status");
                    require(prefs.getLong("downloadId", -1) == id && operation.equals(prefs.getString("downloadOperation", null)),
                            "Retry replaced the tracked download");
                    transport.sendRetryBody();
                    if (fixtureHash != null) {
                        View install = screen.findViewById(R.id.update_install);
                        SettingsStructureProbe.await(test, () -> "ready".equals(UpdateManager.state(context))
                                && install.isShown() && install.isEnabled() && screen.getCurrentFocus() == install
                                && screen.getText(R.string.update_ready).toString().contentEquals(status.getText()),
                                "Retried APK did not become ready and focus its action");
                        require(prefs.getLong("downloadId", -1) == id && exists(manager, id)
                                && target.isFile() && fixtureHash.equals(sha256(Files.readAllBytes(target.toPath()))),
                                "Ready did not preserve the verified download");
                        test.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK);
                        SettingsStructureProbe.await(test, screen::isDestroyed, "Back did not close the ready screen");
                        UpdateManager.cancel(context);
                        require(!exists(manager, id) && !target.exists(), "Ready fixture cleanup failed");
                        result.putString("updateresume_ready", "PASS: the same download retried, verified APK and focused the install action");
                        result.putString("updateresume", "PASS: automatic retry reached ready");
                        return;
                    }
                    SettingsStructureProbe.await(test, () -> screen.getText(R.string.update_apk_wrong_app).toString().contentEquals(status.getText()),
                            "Retried response did not reach APK verification");
                    require(!exists(manager, id) && !target.exists(), "Verification left the owned row or file");
                    result.putString("updateresume", "PASS: the same download retried, restored active status and reached APK verification");
                    return;
                }
                test.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER);
                SettingsStructureProbe.await(test, () -> "available".equals(UpdateManager.state(context))
                        && screen.getCurrentFocus() == download && !cancel.isShown(),
                        "Cancel did not restore the Download action and focus");
                require(!exists(manager, id) && !target.exists(), "Cancel left the owned paused row or file");
            } finally {
                if (!screen.isDestroyed()) {
                    SettingsStructureProbe.main(test, screen::finish);
                    SettingsStructureProbe.await(test, screen::isDestroyed, "Updates screen did not finish");
                }
                UpdateManager.WORKER.submit(() -> {}).get(15, TimeUnit.SECONDS);
            }
        } finally {
            require(!target.exists() || target.delete(), "Owned paused download target cleanup failed");
        }
        result.putString("updatecancel_paused", "PASS: real loopback 503 pause, retry status, D-pad Cancel and restored Download focus");
    }
    private static String sha256(byte[] body) throws Exception {
        StringBuilder result = new StringBuilder();
        for (byte value : MessageDigest.getInstance("SHA-256").digest(body)) {
            result.append(String.format(Locale.ROOT, "%02x", value & 255));
        }
        return result.toString();
    }
    private static String seed(SharedPreferences p,long id)throws Exception {
        String identity=UUID.randomUUID().toString();
        require(p.edit().putString("metadata",new JSONObject().put("byteSize",32).toString()).putString("downloadOperation",identity).putLong("downloadId",id).putString("state","downloading").putInt("operationPid",android.os.Process.myPid()).commit(),"Operation fixture commit failed");
        return identity;
    }
    private static void write(File f)throws Exception {try(FileOutputStream out=new FileOutputStream(f)){out.write(new byte[32]);}}
    private static boolean exists(DownloadManager dm,long id){try(Cursor c=dm.query(new DownloadManager.Query().setFilterById(id))){return c!=null&&c.moveToFirst();}}
    private static void unchanged(Context c,DownloadManager dm,long id,String identity,File target,String state){
        SharedPreferences p=UpdateManager.prefs(c);
        require(state.equals(UpdateManager.state(c))&&p.getLong("downloadId",-1)==id&&identity.equals(p.getString("downloadOperation",null))&&target.isFile()&&target.length()==32&&exists(dm,id),"Stale operation changed retry state, row or file");
    }
    private static void require(boolean value,String message){if(!value)throw new AssertionError(message);}
}
