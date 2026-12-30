package dev.wrench.donghiveclaim;

/**
 * Logika murni auto scroll Chat Global: tanpa Android, tanpa Xposed, tanpa refleksi.
 * Bisa dites di JVM biasa (lihat app/src/test/.../ScrollLogicCheck.java).
 * Semua waktu dalam ms dari jam yang sama (dipasok pemanggil).
 */
final class ScrollLogic {
    private ScrollLogic() {}

    /** "Tidak ada waktu". Sengaja bukan 0 supaya tidak tertukar dengan waktu nol. */
    static final long NO_TIME = Long.MIN_VALUE;

    enum Verdict { CLICK, WAIT, IDLE }

    static final class Tuning {
        final long clickDelayMs, gapMs, idleMs;
        final int maxClicks;
        Tuning(long clickDelayMs, long gapMs, int maxClicks, long idleMs) {
            this.clickDelayMs = clickDelayMs; this.gapMs = gapMs; this.maxClicks = maxClicks; this.idleMs = idleMs;
        }
    }

    /** Menit dari menu -> ms, dibatasi 0..maxMinutes. */
    static long cooldownMs(int minutes, int maxMinutes) {
        int m = Math.max(0, Math.min(minutes, maxMinutes));
        return m * 60_000L;
    }

    /** Cooldown aktif bila klaim berhasil terakhir kurang dari cooldownMs yang lalu. Jam mundur = tidak aktif. */
    static boolean cooldownActive(long nowMs, long lastSuccessMs, long cooldownMs) {
        if (lastSuccessMs == NO_TIME || cooldownMs <= 0) return false;
        long elapsed = nowMs - lastSuccessMs;
        return elapsed >= 0 && elapsed < cooldownMs;
    }

    /** Pengaman: rentetan "sibuk" yang lebih lama dari maxMs tidak lagi dianggap sibuk (supaya scroll tidak berhenti selamanya). */
    static boolean busyEffective(boolean busy, long busySinceMs, long nowMs, long maxMs) {
        if (!busy) return false;
        if (busySinceMs == NO_TIME) return true;
        long elapsed = nowMs - busySinceMs;
        return elapsed < 0 || elapsed < maxMs;
    }

    /** Scroll berhenti hanya bila: "jeda saat klaim" menyala, ada klaim yang sedang berjalan, dan BUKAN masa cooldown. */
    static boolean paused(boolean pauseOnClaim, boolean claimBusy, boolean inCooldown) {
        return pauseOnClaim && claimBusy && !inCooldown;
    }

    static Verdict decide(boolean enabled, boolean paused, boolean pillVisible, int pillCount,
                          long nowMs, long visibleSinceMs, long lastClickMs, int clicks, Tuning t) {
        if (!enabled || !pillVisible || pillCount <= 0) return Verdict.IDLE;
        if (clicks >= t.maxClicks) return Verdict.IDLE;
        if (paused) return Verdict.WAIT;
        if (visibleSinceMs == NO_TIME || nowMs - visibleSinceMs < t.clickDelayMs) return Verdict.WAIT;
        if (lastClickMs != NO_TIME && nowMs - lastClickMs < t.gapMs) return Verdict.WAIT;
        return Verdict.CLICK;
    }

    /** Berapa ms worker boleh tidur sebelum putaran berikutnya (selalu 1..idleMs). */
    static long nextDelayMs(boolean enabled, boolean paused, boolean pillVisible, int pillCount,
                            long nowMs, long visibleSinceMs, long lastClickMs, int clicks, Tuning t) {
        Verdict v = decide(enabled, paused, pillVisible, pillCount, nowMs, visibleSinceMs, lastClickMs, clicks, t);
        if (v != Verdict.WAIT || paused) return t.idleMs;
        long remain = 1;
        if (visibleSinceMs != NO_TIME) remain = Math.max(remain, t.clickDelayMs - (nowMs - visibleSinceMs));
        if (lastClickMs != NO_TIME) remain = Math.max(remain, t.gapMs - (nowMs - lastClickMs));
        return Math.min(remain, t.idleMs);
    }
}
