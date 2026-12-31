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
        volatile long holdUntil = AirdropLogic.NO_TIME;   // klik ditahan sampai waktu ini setelah server menolak karena laju (HTTP 429)
        volatile int rateHits;                   // jumlah penolakan laju (setelah dedup)
        volatile long lastRateNote;              // kapan penolakan laju terakhir dicatat (jam aplikasi)
        volatile boolean viaScan;                // pertama kali terlihat dari pemindai daftar pesan (bukan dari kartu yang dirender)
        volatile long lastTick;                  // putaran tick sebelumnya yang menyentuh entri ini (diagnosis)
        volatile long prevTick;
        final AtomicInteger replyLogs = new AtomicInteger();   // jumlah balasan server yang sudah dicatat (dibatasi MAX_REPLY_LOGS)
        volatile boolean notOpenEnded;                         // sudah dicatat balasan pertama yang BUKAN "belum dibuka"
        Entry(String id, long now) { this.id = id; this.lastSeen = now; }
    }

    private final AirdropResolved r;
    private final AirdropLogic.Tuning tuning = new AirdropLogic.Tuning(
            Pins.AIRDROP_LEAD_MS, Pins.AIRDROP_EARLY_MAX, Pins.AIRDROP_MAX_ATTEMPTS, Pins.AIRDROP_GAP_MS, Pins.AIRDROP_PRE_GAP_MS)
            .withGapSchedule(Pins.AIRDROP_GAP_SCHEDULE_MS)
            .withRateLimit(Pins.AIRDROP_BACKOFF_BASE_MS, Pins.AIRDROP_BACKOFF_MAX_MS, Pins.AIRDROP_RATE_HITS_MAX);
    private final ConcurrentHashMap<String, Entry> entries = new ConcurrentHashMap<String, Entry>();
    private final Handler main = new Handler(Looper.getMainLooper());
    private volatile Handler worker;
    private boolean started;
    private boolean versionChecked;
    private long lastPrune;
    private volatile boolean disabled;
    private volatile int enabledState = -1;                  // -1 belum diketahui, 0 saklar mati, 1 saklar nyala (hanya untuk log perubahan)
    private final java.util.Set<String> logged = ConcurrentHashMap.newKeySet();
    private static final Object NO_EMBED = new Object();
    private volatile java.lang.ref.WeakReference<Object> vmRef;                 // view model chat global (sv4) terakhir yang dibuat
    private long lastScan;
    private boolean scanReported;
    private java.util.IdentityHashMap<Object, Object> scanCache = new java.util.IdentityHashMap<Object, Object>();   // pesan -> embed/NO_EMBED; hanya dipakai worker

    AirdropClaimer(AirdropResolved r) { this.r = r; }

    private static void log(String s) { XposedBridge.log(TAG + s); }
    private void logOnce(String key, String s) { if (logged.add(key)) log(s); }

    void install() {
        XposedBridge.hookMethod(r.composable, new XC_MethodHook() {
            @Override protected void beforeHookedMethod(MethodHookParam param) {
                try {
                    Object[] a = param.args;
                    if (a == null || a.length < 6 || a[0] == null || !r.embedCls.isInstance(a[0])) return;
                    onCard(a[0], a[1], a[2], a[3], a[4], a[5], false);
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
        // Penjaga layar "Terlalu Banyak Permintaan": layar itu adalah Lmx yang dikirim lewat vv4.b(tx). Bila ia muncul tak lama setelah
        // klik airdrop kita, layar ditahan (tidak dirender) dan klik ditahan sesuai back-off. 429 dari sebab lain dibiarkan.
        if (r.dialogBus != null) {
            XposedBridge.hookMethod(r.dialogBus, new XC_MethodHook() {
                @Override protected void beforeHookedMethod(MethodHookParam param) {
                    try {
                        Object[] a = param.args;
                        if (a == null || a.length != 1 || a[0] == null || !r.dialogCls.isInstance(a[0])) return;
                        Entry e = recentClicked(now());
                        if (e == null) {
                            logOnce("dialog-foreign", "layar penolakan laju muncul tanpa klik airdrop baru-baru ini; dibiarkan tampil");
                            return;
                        }
                        noteRateLimit(e, null, "layar 'Terlalu Banyak Permintaan'");
                        param.setResult(null);
                        logOnce("dialog-held:" + e.id + ":" + e.rateHits, "layar 'Terlalu Banyak Permintaan' ditahan airdropId=" + e.id);
                    } catch (Throwable t) {
                        logOnce("guard-err:" + t, "penjaga layar galat: " + t);
                    }
                }
            });
            log("penjaga layar penolakan laju terpasang (" + Pins.DIALOG_BUS + "." + Pins.DIALOG_BUS_METHOD + ")");
        } else {
            log("penjaga layar penolakan laju TIDAK terpasang (" + r.guardError + "); layar 429 tetap bisa muncul, back-off lewat galat server tetap jalan");
        }
        // Pemindai: airdrop dibaca dari daftar pesan di state view model chat global, jadi kartu tidak perlu tampil di layar.
        if (r.scan != null) {
            XposedBridge.hookAllConstructors(r.scan.vmCls, new XC_MethodHook() {
                @Override protected void afterHookedMethod(MethodHookParam param) {
                    try {
                        vmRef = new java.lang.ref.WeakReference<Object>(param.thisObject);
                        log("view model chat global dibuat; pemindai daftar pesan menunggu pesan pertama");
                        startOnce();
                        wake();
                    } catch (Throwable t) {
                        logOnce("vm-hook:" + t, "hook view model chat galat: " + t);
                    }
                }
            });
            log("pemindai daftar pesan terpasang (tanpa perlu kartu tampil), jeda " + Pins.AIRDROP_SCAN_MS + " ms");
        } else {
            log("pemindai daftar pesan TIDAK terpasang (" + r.scanError + "); airdrop hanya terdeteksi dari kartu yang tampil");
        }
        log("terpasang untuk " + Pins.PACKAGE + " " + Pins.VERSION_NAME);
    }

    /**
     * Satu pemindaian daftar pesan chat global: setiap pesan yang membawa embed airdrop (uv4.a) diberikan ke onCard dengan data status
     * yang SUDAH dimuat aplikasi sendiri (ev4.S/T/U/V), plus callback klik ci(14, sv4, embed) buatan kita. Dipanggil dari worker.
     */
    void scanOnce() {
        AirdropResolved.Scan sc = r.scan;
        if (sc == null) return;
        try {
            java.lang.ref.WeakReference<Object> ref = vmRef;
            Object vm = ref == null ? null : ref.get();
            if (vm == null) return;
            Object flow = sc.vmState.get(vm);
            if (flow == null) return;
            Object st = sc.flowGetValue.invoke(flow);
            if (st == null || !sc.stateCls.isInstance(st)) return;
            java.util.List<?> msgs = (java.util.List<?>) sc.messages.get(st);
            java.util.Map<?, ?> states = (java.util.Map<?, ?>) sc.states.get(st);
            java.util.Map<?, ?> results = (java.util.Map<?, ?>) sc.results.get(st);
            java.util.Map<?, ?> notes = (java.util.Map<?, ?>) sc.notes.get(st);
            java.util.Set<?> claiming = (java.util.Set<?>) sc.claiming.get(st);
            if (msgs == null || states == null || results == null || notes == null || claiming == null) return;
            int n = msgs.size();
            if (!scanReported) {
                scanReported = true;
                log("pemindai daftar pesan aktif: " + n + " pesan di daftar");
            }
            java.util.IdentityHashMap<Object, Object> cache = new java.util.IdentityHashMap<Object, Object>();
            int half = Pins.AIRDROP_SCAN_MAX / 2, idx = 0;
            for (Object m : msgs) {
                int i = idx++;
                if (n > Pins.AIRDROP_SCAN_MAX && i >= half && i < n - half) continue;   // daftar panjang: hanya kedua ujungnya
                if (m == null) continue;
                Object emb = scanCache.get(m);
                if (emb == null) {
                    Object x = null;
                    try { x = sc.extract.invoke(null, m); } catch (Throwable t) { logOnce("extract:" + t, "uv4.a galat pada satu pesan, dilewati: " + t); }
                    emb = x == null ? NO_EMBED : x;
                }
                cache.put(m, emb);
                if (emb == NO_EMBED) continue;
                String id = (String) r.embedId.get(emb);
                if (id == null || id.isEmpty()) continue;
                Entry e = entries.get(id);
                Object cb = e != null ? e.onClaim : null;
                if (cb == null) cb = sc.click.newInstance(Pins.AIRDROP_CLICK_CASE, vm, emb);
                onCard(emb, states.get(id), results.get(id), notes.get(id), claiming.contains(id), cb, true);
            }
            scanCache = cache;
        } catch (Throwable t) {
            logOnce("scan:" + t, "pemindaian daftar pesan galat: " + t);
        }
    }

    /** Entri dengan klik terakhir paling baru, bila klik itu belum REPLY_WINDOW_MS lalu; selain itu null. */
    private Entry recentClicked(long t) {
        Entry best = null;
        for (Entry e : entries.values()) {
            if (e.attempts > 0 && t - e.lastLaunch < REPLY_WINDOW_MS && (best == null || e.lastLaunch > best.lastLaunch)) best = e;
        }
        return best;
    }

    /**
     * Server menolak karena laju. Dua sinyal bisa datang untuk satu penolakan (layar dan galat hb7); yang kedua dalam
     * AIRDROP_RATE_DEDUP_MS tidak dihitung lagi, hanya boleh memperpanjang penahan bila membawa Retry-After.
     */
    private void noteRateLimit(Entry e, Integer retryAfterSeconds, String via) {
        long t = now();
        long until;
        int hits;
        boolean counted;
        synchronized (e) {
            counted = e.lastRateNote == 0 || t - e.lastRateNote >= Pins.AIRDROP_RATE_DEDUP_MS;
            if (counted) { e.rateHits++; e.lastRateNote = t; }
            hits = e.rateHits;
            until = t + AirdropLogic.rateBackoffMs(retryAfterSeconds, Math.max(1, hits), tuning);
            if (e.holdUntil == AirdropLogic.NO_TIME || until > e.holdUntil) e.holdUntil = until;
            until = e.holdUntil;
        }
        log("airdropId=" + e.id + ": server menolak karena laju via " + via + " (penolakan ke-" + hits + ", retryAfterSeconds=" + retryAfterSeconds
                + "), klik ditahan " + Math.max(0, until - t) + " ms" + (counted ? "" : " [sinyal ganda, tidak dihitung ulang]"));
        wake();
    }

    private void onServerReply(Object code, Object retryAfter, Object message, Object errorCode) {
        long t = now();
        Entry best = recentClicked(t);
        if (best == null) return;
        String msg = message instanceof String ? (String) message : String.valueOf(message);
        // Penolakan laju: kode 429, atau teks bawaan aplikasi. Belum terlihat langsung mana yang dipakai server; log di bawah memperlihatkan nilainya.
        boolean rateLimited = (code instanceof Integer && ((Integer) code) == 429)
                || msg.toLowerCase(java.util.Locale.ROOT).contains("terlalu banyak permintaan");
        if (rateLimited) noteRateLimit(best, retryAfter instanceof Integer ? (Integer) retryAfter : null, "galat server");
        if (best.replyLogs.get() >= MAX_REPLY_LOGS) return;
        best.replyLogs.incrementAndGet();
        AirdropLogic.Snapshot s = best.snap;
        String rel = s == null || s.opensMs == AirdropLogic.NO_TIME ? "opensAt kosong" : (t - s.opensMs) + " ms dari opensAt";
        log("balasan server airdropId=" + best.id + " (" + rel + ", klik terakhir ke-" + best.attempts + " " + (t - best.lastLaunch) + " ms lalu): pesan=\"" + msg
                + "\" code=" + code + " retryAfterSeconds=" + retryAfter + " errorCode=" + errorCode);
        boolean notOpen = msg.toLowerCase(java.util.Locale.ROOT).contains("belum dibuka");
        if (!notOpen && !rateLimited && !best.notOpenEnded) {
            best.notOpenEnded = true;
            log("airdropId=" + best.id + ": balasan PERTAMA yang bukan 'belum dibuka' datang " + rel + " (bahan koreksi selisih jam)");
        }
    }

    private long now() {
        try { return (Long) r.clock.invoke(null); } catch (Throwable t) { return System.currentTimeMillis(); }
    }

    private void onCard(Object embed, Object state, Object result, Object note, Object claiming, Object onClaim, boolean fromScan) throws Exception {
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
            if (fresh) e.viaScan = fromScan;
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
            log("dijadwalkan airdropId=" + id + " [" + (e.viaScan ? "dari daftar pesan" : "dari kartu tampil") + "]: dibuka " + ((opens - t) / 1000) + " dtk lagi, klik pertama " + Pins.AIRDROP_LEAD_MS + " ms sebelumnya"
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
        long ts = now();
        if (r.scan != null && vmRef != null && ts - lastScan >= Pins.AIRDROP_SCAN_MS) {   // dicatat juga saat saklar mati, seperti kartu
            lastScan = ts;
            scanOnce();
        }
        boolean on = airdropOn();
        int state = on ? 1 : 0;
        if (state != enabledState) {
            enabledState = state;
            log(on ? "auto klaim airdrop MENYALA" : "auto klaim airdrop MATI (kartu tetap dicatat, tidak ada klik)");
        }
        if (!on) return Pins.AIRDROP_IDLE_MS;                // tidak ada klik sama sekali selama saklar mati
        long t = now();
        long next = Math.min(Pins.AIRDROP_IDLE_MS, r.scan != null && vmRef != null ? Pins.AIRDROP_SCAN_MS : Long.MAX_VALUE);   // batas tidur terpanjang; tidur panjang bisa molor bila HP sempat sleep
        for (Entry e : entries.values()) {
            if (e.done) continue;
            e.prevTick = e.lastTick; e.lastTick = t;
            AirdropLogic.Snapshot s = e.snap;
            AirdropLogic.Verdict v = AirdropLogic.decide(s, t, tuning, e.attempts, e.lastLaunch, e.holdUntil, e.rateHits);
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
            next = Math.min(next, AirdropLogic.nextDelayMs(s, t, tuning, e.attempts, e.lastLaunch, Pins.AIRDROP_POLL_MS, e.holdUntil, e.rateHits));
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
            case DONE_RATE_LIMITED: why = "server menolak karena laju " + e.rateHits + " kali, airdrop ini ditinggalkan"; break;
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
