package dev.wrench.donghiveclaim;

import de.robv.android.xposed.XSharedPreferences;
import de.robv.android.xposed.XposedBridge;

/** Sisi hook dari menu: membaca pengaturan modul lewat XSharedPreferences, dicek ulang tiap 2 detik. */
final class Settings {
    private Settings() {}

    private static final long CHECK_MS = 2000;
    private static XSharedPreferences prefs;
    private static long lastCheck = Long.MIN_VALUE;
    private static boolean reportedFile;

    static synchronized void refresh(long elapsedNowMs) {
        if (lastCheck != Long.MIN_VALUE && elapsedNowMs - lastCheck < CHECK_MS) return;
        lastCheck = elapsedNowMs;
        try {
            if (prefs == null) {
                prefs = new XSharedPreferences(SettingsKeys.MODULE_PACKAGE, SettingsKeys.PREFS_NAME);
            } else if (prefs.hasFileChanged()) {
                prefs.reload();
            }
            if (!reportedFile) {
                reportedFile = true;
                XposedBridge.log("[DonghiveClaim] pengaturan: " + (prefs.getFile().canRead()
                        ? "terbaca dari " + prefs.getFile()
                        : "BELUM terbaca (" + prefs.getFile() + "); pakai nilai bawaan sampai menu modul dibuka dan disimpan"));
            }
        } catch (Throwable t) {
            XposedBridge.log("[DonghiveClaim] pengaturan gagal dibaca, pakai nilai terakhir/bawaan: " + t);
        }
    }

    static synchronized boolean autoScroll() {
        return prefs == null ? Pins.DEFAULT_AUTOSCROLL : prefs.getBoolean(SettingsKeys.AUTOSCROLL, Pins.DEFAULT_AUTOSCROLL);
    }

    static synchronized boolean pauseOnClaim() {
        return prefs == null ? Pins.DEFAULT_PAUSE_ON_CLAIM : prefs.getBoolean(SettingsKeys.PAUSE_ON_CLAIM, Pins.DEFAULT_PAUSE_ON_CLAIM);
    }

    static synchronized boolean airdropClaim() {
        return prefs == null ? Pins.DEFAULT_AIRDROP_CLAIM : prefs.getBoolean(SettingsKeys.AIRDROP_CLAIM, Pins.DEFAULT_AIRDROP_CLAIM);
    }

    static synchronized long cooldownMs() {
        int min = prefs == null ? Pins.DEFAULT_COOLDOWN_MIN : prefs.getInt(SettingsKeys.COOLDOWN_MIN, Pins.DEFAULT_COOLDOWN_MIN);
        return ScrollLogic.cooldownMs(min, Pins.MAX_COOLDOWN_MIN);
    }
}
