package dev.wrench.donghiveclaim;

import android.app.Application;
import android.content.pm.PackageInfo;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;

/** Memantau view model layar komentar/episode dan meluncurkan coroutine klaim milik aplikasi. */
final class Claimer {
    private static final String TAG = "[DonghiveClaim] ";

    private static final class Rec { int n; long last; boolean done; }

    private final Resolved r;
    private final Map<String, Rec> attempts = new HashMap<>();   // hanya diakses dari thread poll
    private final Handler main = new Handler(Looper.getMainLooper());
    private Handler worker;
    private boolean started;
    private boolean versionChecked;
    private volatile boolean disabled;

    Claimer(Resolved r) { this.r = r; }

    static void log(String s) { XposedBridge.log(TAG + s); }

    /** ASUMSI (belum terbukti di aplikasi): bisa diklaim = terbuka, slot tersisa, belum diklaim saya, bukan giveaway saya. */
    static boolean isClaimable(boolean open, int slotsLeft, boolean claimedByMe, boolean isMine) {
        return open && slotsLeft > 0 && !claimedByMe && !isMine;
    }

    void install() {
        for (final Resolved.Screen s : r.screens) {
            XposedBridge.hookAllConstructors(s.vmCls, new XC_MethodHook() {
                @Override protected void afterHookedMethod(MethodHookParam param) {
                    s.vm = param.thisObject;
                    log("view model " + s.label + " terdeteksi");
                    startOnce();
                }
            });
        }
        // g3c.b() = ViewModel.clear(): lepas referensi supaya tidak mengklaim lewat view model yang sudah mati
        XposedBridge.hookAllMethods(r.viewModel, Pins.VIEW_MODEL_CLEAR, new XC_MethodHook() {
            @Override protected void beforeHookedMethod(MethodHookParam param) {
                for (Resolved.Screen s : r.screens) if (s.vm == param.thisObject) s.vm = null;
            }
        });
        log("terpasang untuk " + Pins.PACKAGE + " " + Pins.VERSION_NAME);
    }

    private synchronized void startOnce() {
        if (started) return;
        started = true;
        HandlerThread t = new HandlerThread("donghive-autoclaim");
        t.start();
        worker = new Handler(t.getLooper());
        worker.post(new Runnable() {
            @Override public void run() {
                try { tick(); } catch (Throwable e) { log("tick error: " + e); }
                if (!disabled) worker.postDelayed(this, Pins.POLL_MS);
            }
        });
    }

    private void checkVersionOnce() {
        if (versionChecked) return;
        try {
            Object app = XposedHelpers.callStaticMethod(XposedHelpers.findClass("android.app.ActivityThread", null), "currentApplication");
            if (app == null) return;                          // belum siap, coba lagi tick berikutnya
            Application a = (Application) app;
            PackageInfo pi = a.getPackageManager().getPackageInfo(a.getPackageName(), 0);
            versionChecked = true;
            if (!Pins.VERSION_NAME.equals(pi.versionName)) {
                log("MENOLAK: versi terpasang " + pi.versionName + ", modul dipin ke " + Pins.VERSION_NAME);
                disabled = true;
            } else {
                log("versi cocok: " + pi.versionName);
            }
        } catch (Throwable e) {
            versionChecked = true;
            log("versi tidak bisa dicek (" + e + "); lanjut karena struktur kelas lolos validasi");
        }
    }

    private void tick() throws Exception {
        checkVersionOnce();
        if (disabled) return;
        long now = System.currentTimeMillis();
        for (Resolved.Screen s : r.screens) {
            Object vm = s.vm;
            if (vm == null) continue;
            Object flow = s.stateFlowField.get(vm);
            if (flow == null) continue;
            Object state = r.flowGetValue.invoke(flow);
            if (state == null) continue;
            Map<?, ?> states = (Map<?, ?>) s.statesField.get(state);
            Set<?> claiming = (Set<?>) s.claimingField.get(state);
            if (states == null || claiming == null) continue;
            ArrayList<Object> vals;
            try { vals = new ArrayList<Object>(states.values()); }
            catch (RuntimeException e) { continue; }          // map berubah saat disalin; ulangi di tick berikutnya
            int n = Math.min(vals.size(), Pins.MAX_STATES_SCANNED);
            for (int i = 0; i < n; i++) {
                Object gs = vals.get(i);
                if (gs == null || !r.giveawayState.isInstance(gs)) continue;
                long id = r.gsId.getLong(gs);
                boolean byMe = r.gsClaimedByMe.getBoolean(gs);
                String key = s.label + ":" + id;
                Rec rec = attempts.get(key);
                if (rec == null) { rec = new Rec(); attempts.put(key, rec); }
                if (byMe && !rec.done) { rec.done = true; log("sudah diklaim giveawayId=" + id + " (state: claimedByMe)"); }
                if (rec.done) continue;
                if (!isClaimable(r.gsOpen.getBoolean(gs), r.gsSlots.getInt(gs), byMe, r.gsIsMine.getBoolean(gs))) continue;
                if (rec.n >= Pins.MAX_ATTEMPTS) continue;
                if (now - rec.last < Pins.RETRY_COOLDOWN_MS) continue;
                if (claiming.contains(Long.valueOf(id))) continue;   // aplikasi sedang memproses
                rec.n++; rec.last = now;
                launch(s, vm, id, rec.n);
            }
        }
    }

    private void launch(final Resolved.Screen s, final Object vm, final long id, final int attempt) {
        main.post(new Runnable() {
            @Override public void run() {
                try {
                    Object scope = r.scopeOf.invoke(null, vm);
                    Object task = s.claimCtor.newInstance(vm, id, null, Pins.CLAIM_FLAG);
                    r.launch.invoke(null, scope, null, null, task, Pins.LAUNCH_MASK);
                    log("klaim diluncurkan layar=" + s.label + " giveawayId=" + id + " percobaan=" + attempt);
                } catch (Throwable e) {
                    log("klaim GAGAL diluncurkan layar=" + s.label + " giveawayId=" + id + ": " + e);
                }
            }
        });
    }
}
