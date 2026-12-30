package dev.wrench.donghiveclaim;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Logika murni untuk penolakan cooldown dari SERVER Donghive ("kamu baru menang giveaway, bisa ikut lagi dalam N menit").
 * Modul tidak bisa melewati cooldown ini; yang dilakukan hanya berhenti menembak selama server menolak,
 * lalu mencoba lagi tepat setelah waktunya. Tanpa Android, tanpa Xposed.
 *
 * Sumber teks pesan: tangkapan layar dari pengguna (satu contoh, satuan "menit"). Satuan lain ("detik", "jam") adalah tebakan, belum pernah dilihat.
 */
final class ServerCooldown {
    private ServerCooldown() {}

    static final long NO_TIME = Long.MIN_VALUE;
    static final long MAX_HOLD_MS = 3 * 60 * 60 * 1000L;          // pesan yang menjanjikan > 3 jam dianggap tidak masuk akal
    private static final Pattern WAIT = Pattern.compile("dalam\\s+(\\d{1,6})\\s*(detik|menit|jam)");

    /**
     * @return -1 bila pesan BUKAN penolakan cooldown giveaway; selain itu batas BAWAH waktu tahan dalam ms (>= 0).
     * retryAfterSeconds dari server (bila ada dan > 0) dipakai apa adanya. Bila tidak ada, dipakai (N-1) satuan dari pesan,
     * karena pembulatan server (naik/turun) tidak diketahui; sisanya ditutup percobaan berkala (limited()).
     */
    static long holdMs(String message, Integer retryAfterSeconds) {
        if (message == null) return -1;
        String m = message.toLowerCase(Locale.ROOT);
        if (!m.contains("giveaway") || !m.contains("ikut lagi")) return -1;
        if (retryAfterSeconds != null && retryAfterSeconds > 0) return Math.min(retryAfterSeconds * 1000L, MAX_HOLD_MS);
        Matcher x = WAIT.matcher(m);
        if (!x.find()) return 0;
        long n = Long.parseLong(x.group(1));
        long unit = "detik".equals(x.group(2)) ? 1000L : "menit".equals(x.group(2)) ? 60_000L : 3_600_000L;
        return Math.min(Math.max(0, n - 1) * unit, MAX_HOLD_MS);
    }

    /** Klaim giveaway ditahan: masih dalam waktu tahan, atau penolakan terakhir kurang dari probeMs yang lalu. */
    static boolean limited(long nowMs, long holdUntilMs, long lastRejectMs, long probeMs) {
        if (holdUntilMs != NO_TIME && nowMs < holdUntilMs) return true;
        if (lastRejectMs == NO_TIME) return false;
        long since = nowMs - lastRejectMs;
        return since >= 0 && since < probeMs;
    }
}
