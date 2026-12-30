package dev.wrench.donghiveclaim;

import android.app.Application;
import android.content.pm.PackageInfo;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;

import java.lang.reflect.InvocationTargetException;
import java.util.concurrent.ConcurrentHashMap;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;

/**
 * Membaca setiap kartu airdrop EXP yang dirender aplikasi (composable ht0.a), mengetahui kapan airdrop dibuka
 * (opensAt) dan ditutup (closesAt), lalu menekan tombol kartu itu sendiri lewat callback onClick bawaan aplikasi
 * (jalur yang sama dengan menekan "Ambil"). Aplikasi sendiri tidak meluncurkan klaim kedua bila id itu masih berjalan.
 * Pengambilan keputusan ada di AirdropLogic (fungsi murni).
 */
final class AirdropClaimer {
    private static final String TAG = "[DonghiveClaim] airdrop: ";

    private static final class Entry {
        final String id;
        volatile AirdropLogic.Snapshot snap;
        volatile Object onClaim;                 // ai4 terakhir yang diberikan composable
        volatile long lastSeen;
        volatile boolean done;
        boolean announced;                       // hanya airdrop yang memang akan dicoba yang dicatat di log
        int attempts;
        long lastLaunch;
        Entry(String id, long now) { this.id = id; this.lastSeen = now; }
    }

    private final AirdropResolved r;
    private final AirdropLogic.Tuning tuning = new AirdropLogic.Tuning(
            Pins.AIRDROP_LEAD_MS, Pins.AIRDROP_EARLY_MAX, Pins.AIRDROP_MAX_ATTEMPTS, Pins.AIRDROP_GAP_MS);
    private final ConcurrentHashMap<String, Entry> entries = new ConcurrentHashMap<String, Entry>();
    private final Handler main = new Handler(Looper.getMainLooper());
    private Handler worker;
    private boolean started;
    private boolean versionChecked;
    private long lastPrune;
    private volatile boolean disabled;
    private final java.util.Set<String> logged = ConcurrentHashMap.newKeySet();

    AirdropClaimer(AirdropResolved r) { this.r = r; }

    private static void log(String s) { XposedBridge.log(TAG + s); }
    private void logOnce(String key, String s) { if (logged.add(key)) log(s); }

    void install() {
        XposedBridge.hookMethod(r.composable, new XC_MethodHook() {
            @Override protected void beforeHookedMethod(MethodHookParam param) {
                try {
                    Object[] a = param.args;
                    if (a == null || a.length < 6 || a[0] == null || !r.embedCls.isInstance(a[0])) return;
                    onCard(a[0], a[1], a[2], a[3], a[4], a[5]);
                } catch (Throwable t) {
                    logOnce("card:" + t, "onCard error: " + t);
                }
            }
        });
        log("terpasang untuk " + Pins.PACKAGE + " " + Pins.VERSION_NAME);
    }

    private long now() {
        try { return (Long) r.clock.invoke(null); } catch (Throwable t) { return System.currentTimeMillis(); }
    }

    private void onCard(Object embed, Object state, Object result, Object note, Object claiming, Object onClaim) throws Exception {
        String id = (String) r.embedId.get(embed);
        if (id == null || id.isEmpty()) return;
        long opens = AirdropLogic.parseOffsetMs((String) r.embedOpensAt.get(embed));
        long closes = AirdropLogic.parseOffsetMs((String) r.embedClosesAt.get(embed));
        boolean statusClosed = false, claimedByMe = false, eligible = true;
        int myExp = 0;
        if (state != null && r.stateCls.isInstance(state)) {
            statusClosed = Pins.AIRDROP_STATUS_CLOSED.equals(r.stateStatus.get(state));
            eligible = r.stateEligible.getBoolean(state);
            claimedByMe = r.stateClaimedByMe.getBoolean(state);
            myExp = r.stateMyExp.getInt(state);
        }
        AirdropLogic.Snapshot s = new AirdropLogic.Snapshot(opens, closes, statusClosed, claimedByMe, eligible, myExp,
                result != null, note instanceof String ? (String) note : null, Boolean.TRUE.equals(claiming));

        long t = now();
        Entry e = entries.get(id);
        boolean fresh = false;
        if (e == null) {
            Entry created = new Entry(id, t);
            Entry prev = entries.putIfAbsent(id, created);
            e = prev != null ? prev : created;
            fresh = prev == null;
        }
        e.snap = s;
        if (onClaim != null && r.clickCls.isInstance(onClaim)) e.onClaim = onClaim;
        e.lastSeen = t;

        if (fresh) {
            AirdropLogic.Verdict v = AirdropLogic.decide(s, t, tuning, 0, 0L);
            if (v == AirdropLogic.Verdict.WAIT || v == AirdropLogic.Verdict.ATTEMPT) {
                e.announced = true;
                if (opens != AirdropLogic.NO_TIME && opens > t) {
                    log("dijadwalkan airdropId=" + id + ": dibuka " + ((opens - t) / 1000) + " dtk lagi, klik pertama " + Pins.AIRDROP_LEAD_MS + " ms sebelumnya");
                } else {
                    log("airdropId=" + id + (opens == AirdropLogic.NO_TIME ? " tanpa jeda" : " sudah dibuka") + ", mulai mengklaim");
                }
                if (!eligible) log("airdropId=" + id + ": status eligible=false (server kemungkinan menolak), tetap dicoba");
            }
        }
        startOnce();
    }

    private synchronized void startOnce() {
        if (started) return;
        started = true;
        HandlerThread t = new HandlerThread("donghive-airdrop");
        t.start();
        worker = new Handler(t.getLooper());
        worker.post(new Runnable() {
            @Override public void run() {
                try { tick(); } catch (Throwable e) { logOnce("tick:" + e, "tick error: " + e); }
                if (!disabled) worker.postDelayed(this, Pins.AIRDROP_POLL_MS);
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
            }
        } catch (Throwable e) {
            versionChecked = true;
            log("versi tidak bisa dicek (" + e + "); lanjut karena struktur kelas lolos validasi");
        }
    }

    private void tick() {
        checkVersionOnce();
        if (disabled) return;
        long t = now();
        for (Entry e : entries.values()) {
            if (e.done) continue;
            AirdropLogic.Snapshot s = e.snap;
            AirdropLogic.Verdict v = AirdropLogic.decide(s, t, tuning, e.attempts, e.lastLaunch);
            if (v == AirdropLogic.Verdict.WAIT) continue;
            if (v == AirdropLogic.Verdict.ATTEMPT) {
                Object cb = e.onClaim;
                if (cb == null) continue;                    // kartu belum pernah memberi callback
                e.attempts++; e.lastLaunch = t;
                launch(e.id, cb, e.attempts);
                continue;
            }
            finish(e, v, s);
        }
        if (t - lastPrune > 5000) {
            lastPrune = t;
            for (Entry e : entries.values()) if (t - e.lastSeen > Pins.AIRDROP_FORGET_MS) entries.remove(e.id);
        }
    }

    private void finish(Entry e, AirdropLogic.Verdict v, AirdropLogic.Snapshot s) {
        e.done = true;
        if (!e.announced) return;                            // kartu lama/riwayat: diam saja
        String why;
        switch (v) {
            case DONE_CLAIMED: why = "BERHASIL: status menunjukkan sudah kamu klaim, myExp=" + s.myExp; break;
            case DONE_RESULT: why = "hasil airdrop sudah keluar"; break;
            case DONE_NOTE: why = "aplikasi melaporkan: " + s.note; break;
            case DONE_NO_CLOSE_TIME: why = "closesAt kosong/tak terbaca, aplikasi menganggap tutup"; break;
            case DONE_CLOSED: why = "airdrop sudah ditutup"; break;
            case DONE_ATTEMPTS: why = "batas " + Pins.AIRDROP_MAX_ATTEMPTS + " klik tercapai"; break;
            default: why = String.valueOf(v);
        }
        log("airdropId=" + e.id + ": " + why + " (klik=" + e.attempts + ")");
    }

    private void launch(final String id, final Object cb, final int attempt) {
        main.post(new Runnable() {
            @Override public void run() {
                try {
                    r.click.invoke(cb);
                    if (attempt <= 3 || attempt % 10 == 0) log("klik klaim dikirim airdropId=" + id + " percobaan=" + attempt);
                } catch (InvocationTargetException ex) {
                    log("klik klaim GAGAL airdropId=" + id + ": " + ex.getCause());
                } catch (Throwable ex) {
                    log("klik klaim GAGAL airdropId=" + id + ": " + ex);
                }
            }
        });
    }
}
