package dev.wrench.donghiveclaim;

import android.app.Application;
import android.content.pm.PackageInfo;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.Process;
import android.os.SystemClock;

import java.lang.reflect.InvocationTargetException;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;

/**
 * Pengemudi Chat Global: menjaga daftar chat tetap di pesan terbaru dengan menekan pil "N pesan baru" milik aplikasi
 * (callback onClick bawaan, sama dengan menekan pilnya). Berhenti selama giveaway/airdrop sedang diklaim, kecuali dalam
 * masa cooldown setelah klaim berhasil (di masa itu scroll jalan terus; pengklaim tetap aktif seperti biasa).
 * Keputusan ada di ScrollLogic (fungsi murni). Pengaturan dari menu modul lewat Settings.
 */
final class ChatDriver {
    private static final String TAG = "[DonghiveClaim] scroll: ";

    private final ChatDriverResolved r;
    private final Claimer giveaway;           // boleh null (pin giveaway menolak)
    private final AirdropClaimer airdrop;     // boleh null (pin airdrop menolak)
    private final ScrollLogic.Tuning tuning = new ScrollLogic.Tuning(
            Pins.SCROLL_CLICK_DELAY_MS, Pins.SCROLL_GAP_MS, Pins.SCROLL_MAX_CLICKS, Pins.SCROLL_IDLE_MS);
    private final Handler main = new Handler(Looper.getMainLooper());
    private volatile Handler worker;
    private boolean started;
    private boolean versionChecked;
    private volatile boolean disabled;

    // keadaan pil; dilindungi synchronized(this)
    private boolean pillVisible;
    private int pillCount;
    private Object pillClick;
    private long pillSince = ScrollLogic.NO_TIME;
    private long lastClick = ScrollLogic.NO_TIME;
    private int clicks;

    // pencatat perubahan keadaan (hanya worker yang menyentuh)
    private Boolean lastEnabled, lastPaused, lastCooldown;
    private long busySince = ScrollLogic.NO_TIME;
    private boolean capLogged;

    ChatDriver(ChatDriverResolved r, Claimer giveaway, AirdropClaimer airdrop) {
        this.r = r; this.giveaway = giveaway; this.airdrop = airdrop;
    }

    private static void log(String s) { XposedBridge.log(TAG + s); }

    void install() {
        XposedBridge.hookMethod(r.pill, new XC_MethodHook() {
            @Override protected void beforeHookedMethod(MethodHookParam param) {
                try {
                    Object[] a = param.args;
                    if (a == null || a.length <= Pins.PILL_ARG_CLICK) return;
                    boolean visible = Boolean.TRUE.equals(a[Pins.PILL_ARG_VISIBLE]);
                    int count = a[Pins.PILL_ARG_COUNT] instanceof Integer ? (Integer) a[Pins.PILL_ARG_COUNT] : 0;
                    Object cb = a[Pins.PILL_ARG_CLICK];
                    setPill(visible, count, cb != null && r.clickCls.isInstance(cb) ? cb : null, SystemClock.elapsedRealtime());
                    startOnce();
                    wake();
                } catch (Throwable t) {
                    log("onPill error: " + t);
                }
            }
        });
        log("terpasang untuk " + Pins.PACKAGE + " " + Pins.VERSION_NAME);
    }

    private synchronized void setPill(boolean visible, int count, Object cb, long t) {
        if (visible && count > 0 && cb != null) {
            if (!pillVisible) { pillVisible = true; pillSince = t; clicks = 0; lastClick = ScrollLogic.NO_TIME; }
            pillCount = count; pillClick = cb;
        } else {
            pillVisible = false; pillCount = 0; pillClick = null; pillSince = ScrollLogic.NO_TIME;
        }
    }

    private final Runnable tickTask = new Runnable() {
        @Override public void run() {
            long next = Pins.SCROLL_IDLE_MS;
            try { next = tick(); } catch (Throwable e) { log("tick error: " + e); }
            Handler w = worker;
            if (disabled || w == null) return;
            w.removeCallbacks(this);
            w.postDelayed(this, Math.max(1, next));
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
        HandlerThread t = new HandlerThread("donghive-scroll", Process.THREAD_PRIORITY_DEFAULT);
        t.start();
        worker = new Handler(t.getLooper());
        worker.post(tickTask);
    }

    private void checkVersionOnce() {
        if (versionChecked) return;
        try {
            Object app = XposedHelpers.callStaticMethod(XposedHelpers.findClass("android.app.ActivityThread", null), "currentApplication");
            if (app == null) return;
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

    private boolean claimBusy() {
        try {
            if (giveaway != null && giveaway.busy()) return true;
            if (airdrop != null && airdrop.busy()) return true;
        } catch (Throwable t) {
            log("busy() gagal, dianggap tidak sibuk: " + t);
        }
        return false;
    }

    private long tick() {
        checkVersionOnce();
        if (disabled) return Pins.SCROLL_IDLE_MS;
        long t = SystemClock.elapsedRealtime();
        Settings.refresh(t);
        boolean enabled = Settings.autoScroll();
        boolean pauseOnClaim = Settings.pauseOnClaim();
        boolean cooldown = ScrollLogic.cooldownActive(t, ClaimBus.lastSuccess(), Settings.cooldownMs());
        boolean busyRaw = claimBusy();
        if (!busyRaw) { busySince = ScrollLogic.NO_TIME; capLogged = false; }
        else if (busySince == ScrollLogic.NO_TIME) busySince = t;
        boolean busy = ScrollLogic.busyEffective(busyRaw, busySince, t, Pins.SCROLL_PAUSE_MAX_MS);
        if (busyRaw && !busy && !capLogged) { capLogged = true; log("jeda scroll mencapai batas " + (Pins.SCROLL_PAUSE_MAX_MS / 1000) + " dtk, scroll dilanjutkan walau klaim belum selesai"); }
        boolean paused = ScrollLogic.paused(pauseOnClaim, busy, cooldown);

        if (lastEnabled == null || lastEnabled != enabled) log("auto scroll " + (enabled ? "MENYALA" : "MATI") + " (menu modul)");
        if (lastCooldown == null || lastCooldown != cooldown) {
            if (cooldown || lastCooldown != null) log(cooldown ? "cooldown dimulai setelah klaim berhasil: scroll jalan terus tanpa jeda (klaim giveaway ditahan, airdrop tetap aktif)" : "cooldown selesai");
        }
        if (lastPaused == null || lastPaused != paused) {
            if (paused || lastPaused != null) log(paused ? "scroll DIJEDA: ada klaim yang sedang berjalan" : "scroll dilanjutkan");
        }
        lastEnabled = enabled; lastCooldown = cooldown; lastPaused = paused;

        boolean visible; int count; Object cb; long since, last; int n;
        synchronized (this) {
            visible = pillVisible; count = pillCount; cb = pillClick; since = pillSince; last = lastClick; n = clicks;
        }
        ScrollLogic.Verdict v = ScrollLogic.decide(enabled, paused, visible, count, t, since, last, n, tuning);
        if (v == ScrollLogic.Verdict.CLICK && cb != null) {
            int attempt;
            synchronized (this) { clicks++; lastClick = t; attempt = clicks; }
            click(cb, count, attempt);
            return Math.min(tuning.gapMs, Pins.SCROLL_IDLE_MS);
        }
        return ScrollLogic.nextDelayMs(enabled, paused, visible, count, t, since, last, n, tuning);
    }

    private void click(final Object cb, final int count, final int attempt) {
        main.postAtFrontOfQueue(new Runnable() {
            @Override public void run() {
                try {
                    r.click.invoke(cb);
                    if (attempt <= 3 || attempt % 10 == 0) log("pil pesan baru ditekan (" + count + " pesan, percobaan " + attempt + ")");
                } catch (InvocationTargetException ex) {
                    log("klik pil GAGAL: " + ex.getCause());
                } catch (Throwable ex) {
                    log("klik pil GAGAL: " + ex);
                }
            }
        });
    }
}
