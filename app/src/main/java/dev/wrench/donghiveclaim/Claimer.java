package dev.wrench.donghiveclaim;

import android.app.Application;
import android.content.pm.PackageInfo;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.Process;
import android.os.SystemClock;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;

/**
 * Membaca setiap kartu giveaway yang dirender aplikasi (composable xnd.e), mengetahui kapan klaim dibuka
 * (field "claimOpensAt"), menunggu, lalu mulai spam klaim LEAD_MS sebelum waktunya lewat coroutine klaim bawaan aplikasi.
 */
final class Claimer {
    private static final String TAG = "[DonghiveClaim] ";

    private static final class Entry {
        final long id;
        final long firstSeen;
        volatile long opensAtMs;
        volatile long windowStart, windowEnd, lastSeen;
        volatile Object gs;                 // gr4 terakhir yang diberikan composable (bisa null)
        volatile boolean done, retryable;
        int attempts;
        int attemptCap = Pins.MAX_ATTEMPTS;
        long lastLaunch;
        Resolved.Screen screen;
        Entry(long id, long firstSeen) { this.id = id; this.firstSeen = firstSeen; this.lastSeen = firstSeen; }
    }

    private final Resolved r;
    private final ConcurrentHashMap<Long, Entry> entries = new ConcurrentHashMap<>();
    private final Handler main = new Handler(Looper.getMainLooper());
    private Handler worker;
    private boolean started;
    private boolean versionChecked;
    private long lastPrune;
    private int seenRejectSeq;
    private volatile boolean disabled;
    private final Set<String> logged = ConcurrentHashMap.newKeySet();
    private static final Object NO_ITEM = new Object();
    private long lastScan;
    private boolean scanReported;
    private java.util.IdentityHashMap<Object, Object> scanCache = new java.util.IdentityHashMap<Object, Object>();   // pesan -> uo4/NO_ITEM; hanya dipakai worker

    Claimer(Resolved r) { this.r = r; }

    static void log(String s) { XposedBridge.log(TAG + s); }
    private void logOnce(String key, String s) { if (logged.add(key)) log(s); }

    // ---------- fungsi murni (bisa dites tanpa aplikasi) ----------

    /** ISO-8601 -> epoch ms; 0 bila null/kosong/rusak (artinya: tidak ada jeda klaim). */
    static long parseOpensAt(String iso) {
        if (iso == null || iso.trim().isEmpty()) return 0L;
        try { return Instant.parse(iso.trim()).toEpochMilli(); } catch (RuntimeException e) { return 0L; }
    }

    /** {mulai, akhir} jendela spam. opens<=0 = tanpa jeda: mulai saat pertama kali terlihat. */
    static long[] window(long opensAtMs, long firstSeenMs) {
        long start = (opensAtMs > 0 && opensAtMs - Pins.LEAD_MS > firstSeenMs) ? opensAtMs - Pins.LEAD_MS : firstSeenMs;
        long end = Math.max(start, opensAtMs) + Pins.SPAM_AFTER_MS;
        return new long[] {start, end};
    }

    /** ASUMSI (belum terbukti di aplikasi): bisa diklaim = terbuka, slot tersisa, belum diklaim saya, bukan giveaway saya. */
    static boolean isClaimable(boolean open, int slotsLeft, boolean claimedByMe, boolean isMine) {
        return open && slotsLeft > 0 && !claimedByMe && !isMine;
    }

    // ---------- pemasangan hook ----------

    void install() {
        for (final Resolved.Screen s : r.screens) {
            XposedBridge.hookAllConstructors(s.vmCls, new XC_MethodHook() {
                @Override protected void afterHookedMethod(MethodHookParam param) {
                    s.vm = param.thisObject;
                    s.vmSince = System.nanoTime();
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
        // composable kartu giveaway: arg0 = item (uo4), arg1 = state (gr4 atau null)
        XposedBridge.hookAllMethods(r.composableCls, Pins.COMPOSABLE_METHOD, new XC_MethodHook() {
            @Override protected void beforeHookedMethod(MethodHookParam param) {
                try {
                    Object[] a = param.args;
                    if (a == null || a.length < 2 || a[0] == null || !r.itemCls.isInstance(a[0])) return;
                    onCard(a[0], r.giveawayState.isInstance(a[1]) ? a[1] : null);
                } catch (Throwable t) {
                    logOnce("card:" + t, "onCard error: " + t);
                }
            }
        });
        // penolakan cooldown dari server: hb7(code, retryAfterSeconds, message, errorCode, nextChangeAt)
        XposedBridge.hookAllConstructors(r.serverError, new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam param) {
                try {
                    Object[] a = param.args;
                    if (a == null || a.length != 5) return;
                    String msg = a[2] instanceof String ? (String) a[2] : null;
                    Integer retry = a[1] instanceof Integer ? (Integer) a[1] : null;
                    long hold = ServerCooldown.holdMs(msg, retry);
                    if (hold < 0) return;
                    ClaimBus.serverReject(hold);
                    logOnce("srv:" + msg, "server menolak (cooldown): \"" + msg + "\" retryAfterSeconds=" + retry + " -> klaim giveaway ditahan minimal " + (hold / 1000) + " dtk, lalu dicoba tiap " + (Pins.SERVER_PROBE_MS / 1000) + " dtk");
                } catch (Throwable t) {
                    logOnce("srv-err:" + t, "hook galat server error: " + t);
                }
            }
        });
        if (r.scan != null) log("pemindai daftar pesan giveaway terpasang (layar " + r.scan.screen.label + "), jeda " + Pins.GIVEAWAY_SCAN_MS + " ms");
        else log("pemindai daftar pesan giveaway TIDAK terpasang (" + r.scanError + "); giveaway hanya terdeteksi dari kartu yang tampil");
        log("terpasang untuk " + Pins.PACKAGE + " " + Pins.VERSION_NAME);
    }

    /**
     * Satu pemindaian daftar pesan chat global untuk giveaway. Hanya giveaway yang statusnya SUDAH dimuat aplikasi dan masih bisa diklaim
     * (terbuka, slot > 0, bukan punya sendiri, belum kamu klaim) yang didaftarkan, supaya riwayat lama tidak memicu klaim buta dan log banjir.
     * Entri yang sudah ada selalu diperbarui statusnya. Dipanggil dari worker.
     */
    void scanOnce() {
        Resolved.Scan sc = r.scan;
        if (sc == null) return;
        try {
            Object vm = sc.screen.vm;
            if (vm == null) return;
            Object flow = sc.screen.stateFlowField.get(vm);
            Object state = flow == null ? null : r.flowGetValue.invoke(flow);
            if (state == null) return;
            java.util.List<?> msgs = (java.util.List<?>) sc.messages.get(state);
            Map<?, ?> states = (Map<?, ?>) sc.screen.statesField.get(state);
            if (msgs == null || states == null) return;
            int n = msgs.size();
            if (!scanReported) {
                scanReported = true;
                log("pemindai daftar pesan giveaway aktif: " + n + " pesan di daftar");
            }
            java.util.IdentityHashMap<Object, Object> cache = new java.util.IdentityHashMap<Object, Object>();
            int half = Pins.AIRDROP_SCAN_MAX / 2, idx = 0;
            for (Object m : msgs) {
                int i = idx++;
                if (n > Pins.AIRDROP_SCAN_MAX && i >= half && i < n - half) continue;   // daftar panjang: hanya kedua ujungnya
                if (m == null) continue;
                Object item = scanCache.get(m);
                if (item == null) {
                    Object x = null;
                    try { x = sc.extract.invoke(null, m); } catch (Throwable t) { logOnce("gextract:" + t, "uv4.d galat pada satu pesan, dilewati: " + t); }
                    item = x == null ? NO_ITEM : x;
                }
                cache.put(m, item);
                if (item == NO_ITEM) continue;
                long id = r.itemId.getLong(item);
                Object g = states.get(Long.valueOf(id));
                Object gs = g != null && r.giveawayState.isInstance(g) ? g : null;
                if (!entries.containsKey(id)) {
                    if (gs == null) continue;   // status belum dimuat aplikasi: tunggu, jangan klaim buta dari riwayat
                    if (!isClaimable(r.gsOpen.getBoolean(gs), r.gsSlots.getInt(gs), r.gsClaimedByMe.getBoolean(gs), r.gsIsMine.getBoolean(gs))) continue;
                    logOnce("gscan:" + id, "giveawayId=" + id + " terdeteksi dari daftar pesan (kartu tidak perlu tampil)");
                }
                onCard(item, gs);
            }
            scanCache = cache;
        } catch (Throwable t) {
            logOnce("gscan:" + t, "pemindaian giveaway galat: " + t);
        }
    }

    /** Server menolak karena cooldown: beri semua giveaway yang masih menunggu jendela baru, supaya tidak habis sebelum cooldown selesai. */
    private void extendWindows(long t, long holdMs) {
        for (Entry e : entries.values()) {
            if (e.done) continue;
            e.windowEnd = Math.max(e.windowEnd, t + holdMs + Pins.SPAM_AFTER_MS + Pins.SERVER_PROBE_MS);
            e.attemptCap = e.attempts + Pins.MAX_ATTEMPTS;
        }
    }

    private long now() {
        try { return (Long) r.clock.invoke(null); } catch (Throwable t) { return System.currentTimeMillis(); }
    }

    private void onCard(Object item, Object gs) throws Exception {
        long id = r.itemId.getLong(item);
        long opens = parseOpensAt((String) r.itemClaimOpensAt.get(item));
        long t = now();
        Entry e = entries.get(id);
        boolean fresh = false;
        if (e == null) { e = new Entry(id, t); entries.put(id, e); fresh = true; }
        if (gs != null) e.gs = gs;
        boolean changed = fresh || opens != e.opensAtMs;
        if (!fresh && e.done && e.retryable && t - e.lastSeen > Pins.REARM_GAP_MS) {   // kartu muncul lagi setelah lama
            e.done = false; e.attempts = 0; e.opensAtMs = -1; changed = true;
        }
        e.lastSeen = t;
        if (changed && !e.done) {
            e.opensAtMs = opens;
            long base = fresh ? e.firstSeen : t;
            long[] w = window(opens, base);
            e.windowStart = w[0]; e.windowEnd = w[1];
            if (opens > 0 && opens > t) {
                log("dijadwalkan giveawayId=" + id + ": klaim dibuka " + ((opens - t) / 1000) + " dtk lagi, spam mulai " + (Pins.LEAD_MS / 1000) + " dtk sebelumnya");
            } else {
                log("giveawayId=" + id + (opens > 0 ? " sudah dibuka" : " tanpa jeda") + ", mulai mengklaim");
            }
        }
        startOnce();
    }

    private synchronized void startOnce() {
        if (started) return;
        started = true;
        HandlerThread t = new HandlerThread("donghive-autoclaim", Process.THREAD_PRIORITY_URGENT_DISPLAY);
        t.start();
        worker = new Handler(t.getLooper());
        worker.post(new Runnable() {
            @Override public void run() {
                try { tick(); } catch (Throwable e) { logOnce("tick:" + e, "tick error: " + e); }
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

    // ---------- loop utama ----------

    private void tick() throws Exception {
        checkVersionOnce();
        if (disabled) return;
        long t = now();
        long el = SystemClock.elapsedRealtime();
        if (r.scan != null && el - lastScan >= Pins.GIVEAWAY_SCAN_MS) {
            lastScan = el;
            scanOnce();
        }
        Settings.refresh(el);
        long cooldownMs = Settings.cooldownMs();
        boolean moduleCooling = ClaimBus.giveawayCooling(el, cooldownMs);
        int rejectSeq = ClaimBus.serverRejectSeq();
        if (rejectSeq != seenRejectSeq) { seenRejectSeq = rejectSeq; extendWindows(t, ClaimBus.serverHoldRemainingMs(el)); }
        boolean serverLimited = ClaimBus.serverLimited(el, Pins.SERVER_PROBE_MS);
        boolean cooling = moduleCooling || serverLimited;      // giveaway baru berhasil diklaim: tahan klaim giveaway (airdrop tidak terpengaruh)
        for (Entry e : entries.values()) {
            if (e.done) continue;
            if (t < e.windowStart) continue;
            if (t > e.windowEnd) { finish(e, true, "jendela mencoba habis"); continue; }
            Object gs = e.gs;
            if (gs != null) {
                if (r.gsClaimedByMe.getBoolean(gs)) {
                    finish(e, false, "BERHASIL: status menunjukkan sudah kamu klaim");
                    if (e.attempts >= 1) {                      // kartu riwayat yang tidak pernah kita klaim tidak memulai cooldown
                        ClaimBus.giveawaySuccess();
                        if (cooldownMs > 0) log("klaim giveaway BERHASIL: klaim giveaway ditahan " + (cooldownMs / 60000) + " menit, airdrop tetap aktif");
                    }
                    continue;
                }
                if (r.gsIsMine.getBoolean(gs)) { finish(e, false, "giveaway milik sendiri, dilewati"); continue; }
                if (!r.gsOpen.getBoolean(gs)) { finish(e, true, "giveaway sudah ditutup"); continue; }
                if (r.gsSlots.getInt(gs) <= 0) { finish(e, true, "slot habis"); continue; }
            } else if (e.attempts >= 1 && t - e.firstSeen < Pins.BLIND_PATIENCE_MS) {
                continue;                                    // 1 percobaan sudah keluar tanpa status; tunggu status dimuat sebelum lanjut
            }
            if (cooling) {
                if (moduleCooling) logOnce("cool:" + e.id, "giveawayId=" + e.id + ": ditahan, cooldown modul aktif (sisa " + (ClaimBus.giveawayRemainingMs(el, cooldownMs) / 1000) + " dtk); dicoba lagi bila cooldown habis sebelum jendela tertutup");
                continue;
            }
            if (e.attempts >= e.attemptCap) { finish(e, true, "batas " + e.attemptCap + " percobaan tercapai"); continue; }
            if (t - e.lastLaunch < Pins.SPAM_GAP_MS) continue;
            Resolved.Screen s = pickScreen(e);
            if (s == null) continue;                         // belum ada view model hidup
            Object vm = s.vm;
            if (vm == null || inFlight(s, vm, e.id)) continue;
            e.attempts++; e.lastLaunch = t;
            launch(s, vm, e.id, e.attempts);
        }
        if (t - lastPrune > 5000) {
            lastPrune = t;
            for (Entry e : entries.values()) if (t - e.lastSeen > Pins.FORGET_MS) entries.remove(e.id);
        }
    }

    /** Ada giveaway yang belum selesai (menunggu timer atau sedang diklaim); dipakai pengemudi scroll untuk berhenti sementara. */
    boolean busy() {
        if (disabled) return false;
        long el = SystemClock.elapsedRealtime();
        if (ClaimBus.giveawayCooling(el, Settings.cooldownMs()) || ClaimBus.serverLimited(el, Pins.SERVER_PROBE_MS)) return false;   // sedang ditahan, tidak ada yang perlu ditunggu
        long t = now();
        for (Entry e : entries.values()) {
            if (!e.done && t <= e.windowEnd) return true;      // sejak kartu terlihat (termasuk menunggu timer) sampai selesai/jendela habis
        }
        return false;
    }

    private void finish(Entry e, boolean retryable, String why) {
        e.done = true; e.retryable = retryable;
        log("giveawayId=" + e.id + ": " + why + " (percobaan=" + e.attempts + ")");
    }

    private Resolved.Screen pickScreen(Entry e) {
        if (e.screen != null && e.screen.vm != null) return e.screen;
        Resolved.Screen best = null;
        for (Resolved.Screen s : r.screens) {
            Object vm = s.vm;
            if (vm == null) continue;
            if (best == null || s.vmSince > best.vmSince) best = s;                 // cadangan: view model paling baru
            try {
                Object flow = s.stateFlowField.get(vm);
                Object state = flow == null ? null : r.flowGetValue.invoke(flow);
                Map<?, ?> states = state == null ? null : (Map<?, ?>) s.statesField.get(state);
                if (states == null) continue;
                ArrayList<Object> vals = new ArrayList<Object>(states.values());
                for (int i = 0, n = Math.min(vals.size(), Pins.MAX_STATES_SCANNED); i < n; i++) {
                    Object g = vals.get(i);
                    if (g != null && r.giveawayState.isInstance(g) && r.gsId.getLong(g) == e.id) { e.screen = s; return s; }
                }
            } catch (RuntimeException ex) { /* map berubah saat disalin; coba lagi nanti */ }
            catch (Exception ex) { /* refleksi gagal; pakai cadangan */ }
        }
        return best;
    }

    private boolean inFlight(Resolved.Screen s, Object vm, long id) {
        try {
            Object flow = s.stateFlowField.get(vm);
            Object state = flow == null ? null : r.flowGetValue.invoke(flow);
            Set<?> claiming = state == null ? null : (Set<?>) s.claimingField.get(state);
            return claiming != null && claiming.contains(Long.valueOf(id));
        } catch (Throwable t) { return false; }
    }

    private void launch(final Resolved.Screen s, final Object vm, final long id, final int attempt) {
        main.postAtFrontOfQueue(new Runnable() {             // di depan antrean main supaya tidak menunggu pekerjaan UI lain
            @Override public void run() {
                try {
                    Object scope = r.scopeOf.invoke(null, vm);
                    Object task = s.claimCtor.newInstance(vm, id, null, Pins.CLAIM_FLAG);
                    r.launch.invoke(null, scope, null, null, task, Pins.LAUNCH_MASK);
                    if (attempt <= 3 || attempt % 10 == 0) log("klaim diluncurkan layar=" + s.label + " giveawayId=" + id + " percobaan=" + attempt);
                } catch (Throwable e) {
                    log("klaim GAGAL diluncurkan layar=" + s.label + " giveawayId=" + id + ": " + e);
                }
            }
        });
    }
}
