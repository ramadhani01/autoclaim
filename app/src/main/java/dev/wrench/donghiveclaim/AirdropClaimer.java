package dev.wrench.donghiveclaim;

import android.app.Application;
import android.content.pm.PackageInfo;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.Process;
import android.os.SystemClock;

import java.lang.reflect.InvocationTargetException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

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
    private static final int MAX_REPLY_LOGS = 60;
    private static final long REPLY_WINDOW_MS = 10_000;        // balasan galat dianggap milik klik terakhir bila klik itu < 10 dtk lalu

    private static final class Entry {
        final String id;
        volatile AirdropLogic.Snapshot snap;
        volatile Object onClaim;                 // ai4 terakhir yang diberikan composable
        volatile long lastSeen;
        volatile boolean done;
        volatile boolean announced;              // hanya airdrop yang memang akan dicoba yang dicatat di log (dibaca juga oleh busy())
        volatile boolean pendingAnnounce;        // kartu baru yang datang saat saklar airdrop MATI; diumumkan begitu saklar menyala
        volatile int attempts;                   // ditulis worker, dibaca onCard
        volatile long lastLaunch;
        volatile long lastTick;                  // putaran tick sebelumnya yang menyentuh entri ini (diagnosis)
        volatile long prevTick;
        final AtomicInteger replyLogs = new AtomicInteger();   // jumlah balasan server yang sudah dicatat (dibatasi MAX_REPLY_LOGS)
        volatile boolean notOpenEnded;                         // sudah dicatat balasan pertama yang BUKAN "belum dibuka"
        Entry(String id, long now) { this.id = id; this.lastSeen = now; }
    }

    private final AirdropResolved r;
    private final AirdropLogic.Tuning tuning = new AirdropLogic.Tuning(
            Pins.AIRDROP_LEAD_MS, Pins.AIRDROP_EARLY_MAX, Pins.AIRDROP_MAX_ATTEMPTS, Pins.AIRDROP_GAP_MS, Pins.AIRDROP_PRE_GAP_MS);
    private final ConcurrentHashMap<String, Entry> entries = new ConcurrentHashMap<String, Entry>();
    private final Handler main = new Handler(Looper.getMainLooper());
    private volatile Handler worker;
    private boolean started;
    private boolean versionChecked;
    private long lastPrune;
    private volatile boolean disabled;
    private volatile int enabledState = -1;                  // -1 belum diketahui, 0 saklar mati, 1 saklar nyala (hanya untuk log perubahan)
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
        // Diagnosis: setiap galat server yang datang tak lama setelah klik airdrop dicatat beserta waktunya terhadap opensAt.
        // hb7(code, retryAfterSeconds, message, errorCode, nextChangeAt). Tidak mengubah perilaku klik.
        XposedBridge.hookAllConstructors(r.errorCls, new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam param) {
                try {
                    Object[] a = param.args;
                    if (a == null || a.length != 5) return;
                    onServerReply(a[0], a[1], a[2], a[3]);
                } catch (Throwable t) {
                    logOnce("reply-err:" + t, "hook balasan server galat: " + t);
                }
            }
        });
        log("terpasang untuk " + Pins.PACKAGE + " " + Pins.VERSION_NAME);
    }

    private void onServerReply(Object code, Object retryAfter, Object message, Object errorCode) {
        long t = now();
        Entry best = null;
        for (Entry e : entries.values()) {
            if (e.attempts > 0 && t - e.lastLaunch < REPLY_WINDOW_MS && (best == null || e.lastLaunch > best.lastLaunch)) best = e;
        }
        if (best == null || best.replyLogs.get() >= MAX_REPLY_LOGS) return;
        best.replyLogs.incrementAndGet();
        AirdropLogic.Snapshot s = best.snap;
        String rel = s == null || s.opensMs == AirdropLogic.NO_TIME ? "opensAt kosong" : (t - s.opensMs) + " ms dari opensAt";
        String msg = message instanceof String ? (String) message : String.valueOf(message);
        log("balasan server airdropId=" + best.id + " (" + rel + ", klik terakhir ke-" + best.attempts + " " + (t - best.lastLaunch) + " ms lalu): pesan=\"" + msg
                + "\" code=" + code + " retryAfterSeconds=" + retryAfter + " errorCode=" + errorCode);
        boolean notOpen = msg.toLowerCase(java.util.Locale.ROOT).contains("belum dibuka");
        if (!notOpen && !best.notOpenEnded) {
            best.notOpenEnded = true;
            log("airdropId=" + best.id + ": balasan PERTAMA yang bukan 'belum dibuka' datang " + rel + " (bahan koreksi selisih jam)");
        }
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
        AirdropLogic.Snapshot prev = e.snap;
        boolean newCb = e.onClaim == null && onClaim != null && r.clickCls.isInstance(onClaim);
        e.snap = s;
        if (onClaim != null && r.clickCls.isInstance(onClaim)) e.onClaim = onClaim;
        e.lastSeen = t;
        if (prev != null && prev.claiming && !s.claiming && e.announced && e.attempts > 0) {
            log("airdropId=" + id + ": status 'sedang klaim' berakhir " + (t - e.lastLaunch) + " ms setelah klik terakhir dikirim (bahan kalibrasi)");
        }

        if (fresh) {
            AirdropLogic.Verdict v = AirdropLogic.decide(s, t, tuning, 0, 0L);
            if (v == AirdropLogic.Verdict.WAIT || v == AirdropLogic.Verdict.ATTEMPT) {
                if (airdropOn()) announce(e, s, t);
                else e.pendingAnnounce = true;               // saklar mati: kartu tetap dicatat (callback klik disimpan), tapi tidak diumumkan/diklik
            }
        }
        startOnce();
        // Bangunkan worker hanya saat ada yang berubah (kartu baru, callback baru, atau status kartu berubah),
        // supaya klik ulang tidak menunggu tidur worker habis.
        if (fresh || newCb || !s.sameInputs(prev)) wake();
    }

    /** Saklar airdrop dari menu modul. Dibaca lewat Settings (XSharedPreferences, dicek ulang tiap 2 detik). */
    private boolean airdropOn() {
        Settings.refresh(SystemClock.elapsedRealtime());
        return Settings.airdropClaim();
    }

    private void announce(Entry e, AirdropLogic.Snapshot s, long t) {
        e.announced = true;
        e.pendingAnnounce = false;
        String id = e.id;
        long opens = s.opensMs;
        if (opens != AirdropLogic.NO_TIME && opens > t) {
            log("dijadwalkan airdropId=" + id + ": dibuka " + ((opens - t) / 1000) + " dtk lagi, klik pertama " + Pins.AIRDROP_LEAD_MS + " ms sebelumnya"
                    + " (selisih jam aplikasi-lokal " + (t - System.currentTimeMillis()) + " ms, callback klik " + (e.onClaim != null ? "ada" : "BELUM ada") + ")");
        } else {
            log("airdropId=" + id + (opens == AirdropLogic.NO_TIME ? " tanpa jeda" : " sudah dibuka") + ", mulai mengklaim");
        }
        if (!s.eligible) log("airdropId=" + id + ": status eligible=false (server kemungkinan menolak), tetap dicoba");
    }

    private final Runnable tickTask = new Runnable() {
        @Override public void run() {
            long next = Pins.AIRDROP_IDLE_MS;
            try { next = tick(); } catch (Throwable e) { logOnce("tick:" + e, "tick error: " + e); }
            Handler w = worker;
            if (disabled || w == null) return;
            w.removeCallbacks(this);                         // hindari dua rantai tick bila wake() terjadi bersamaan
            w.postDelayed(this, next);
        }
    };

    private void wake() {
        Handler w = worker;
        if (w == null) return;
        w.removeCallbacks(tickTask);
        w.postAtFrontOfQueue(tickTask);
    }

    private synchronized void startOnce() {
        if (started) return;
        started = true;
        HandlerThread t = new HandlerThread("donghive-airdrop", Process.THREAD_PRIORITY_URGENT_DISPLAY);
        t.start();
        worker = new Handler(t.getLooper());
        worker.post(tickTask);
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

    /** Satu putaran keputusan. Mengembalikan berapa ms worker boleh tidur sebelum putaran berikutnya. */
    private long tick() {
        checkVersionOnce();
        if (disabled) return Pins.AIRDROP_IDLE_MS;
        boolean on = airdropOn();
        int state = on ? 1 : 0;
        if (state != enabledState) {
            enabledState = state;
            log(on ? "auto klaim airdrop MENYALA" : "auto klaim airdrop MATI (kartu tetap dicatat, tidak ada klik)");
        }
        if (!on) return Pins.AIRDROP_IDLE_MS;                // tidak ada klik sama sekali selama saklar mati
        long t = now();
        long next = Pins.AIRDROP_IDLE_MS;                    // batas tidur terpanjang; tidur panjang bisa molor bila HP sempat sleep
        for (Entry e : entries.values()) {
            if (e.done) continue;
            e.prevTick = e.lastTick; e.lastTick = t;
            AirdropLogic.Snapshot s = e.snap;
            AirdropLogic.Verdict v = AirdropLogic.decide(s, t, tuning, e.attempts, e.lastLaunch);
            if (e.pendingAnnounce && (v == AirdropLogic.Verdict.WAIT || v == AirdropLogic.Verdict.ATTEMPT)) announce(e, s, t);
            if (v == AirdropLogic.Verdict.ATTEMPT) {
                Object cb = e.onClaim;
                if (cb == null) {                            // kartu belum pernah memberi callback; onCard akan membangunkan
                    logOnce("nocb:" + e.id, "airdropId=" + e.id + ": saatnya klik tapi callback klik belum pernah diterima dari kartu");
                    next = Math.min(next, Pins.AIRDROP_POLL_MS);
                    continue;
                }
                e.attempts++; e.lastLaunch = t;
                launch(e.id, cb, e.attempts, s.opensMs == AirdropLogic.NO_TIME ? "tanpa opensAt" : (t - s.opensMs) + " ms dari opensAt");
            } else if (v != AirdropLogic.Verdict.WAIT) {
                finish(e, v, s);
                continue;
            }
            next = Math.min(next, AirdropLogic.nextDelayMs(s, t, tuning, e.attempts, e.lastLaunch, Pins.AIRDROP_POLL_MS));
        }
        if (t - lastPrune > 5000) {
            lastPrune = t;
            for (Entry e : entries.values()) if (t - e.lastSeen > Pins.AIRDROP_FORGET_MS) entries.remove(e.id);
        }
        return next;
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
        if (e.attempts == 0) {
            long t = now();
            log("airdropId=" + e.id + ": TIDAK ADA KLIK (diagnosis): callback " + (e.onClaim != null ? "ada" : "tidak ada")
                    + ", opensAt " + (s.opensMs == AirdropLogic.NO_TIME ? "kosong" : (s.opensMs - t) + " ms dari sekarang (negatif = sudah lewat)")
                    + ", tick sebelumnya " + (e.prevTick == 0 ? "belum ada" : (t - e.prevTick) + " ms lalu"));
        }
        if (v == AirdropLogic.Verdict.DONE_CLAIMED && e.attempts > 0) ClaimBus.success();   // hanya klaim yang kita kirim sendiri yang memulai cooldown
    }

    /** Ada airdrop yang belum selesai (menunggu dibuka atau sedang diklaim); dipakai pengemudi scroll untuk berhenti sementara. */
    boolean busy() {
        if (disabled || !Settings.airdropClaim()) return false;   // saklar mati: tidak ada yang ditunggu, scroll tidak perlu berhenti
        for (Entry e : entries.values()) {
            if (e.done || !e.announced) continue;
            if (e.snap != null) return true;                  // airdrop yang akan dicoba dan belum selesai, termasuk saat menunggu dibuka
        }
        return false;
    }

    private void launch(final String id, final Object cb, final int attempt, final String rel) {
        main.postAtFrontOfQueue(new Runnable() {             // di depan antrean main supaya tidak menunggu pekerjaan UI lain
            @Override public void run() {
                try {
                    r.click.invoke(cb);
                    if (attempt <= 3 || attempt % 10 == 0) log("klik klaim dikirim airdropId=" + id + " percobaan=" + attempt + " (diputuskan " + rel + ")");
                } catch (InvocationTargetException ex) {
                    log("klik klaim GAGAL airdropId=" + id + ": " + ex.getCause());
                } catch (Throwable ex) {
                    log("klik klaim GAGAL airdropId=" + id + ": " + ex);
                }
            }
        });
    }
}
