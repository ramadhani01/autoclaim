package dev.wrench.donghiveclaim;

import android.os.SystemClock;

/**
 * Titik temu antara pengklaim (giveaway/airdrop) dan pengemudi scroll.
 * - lastSuccess: klaim APA PUN yang berhasil (giveaway atau airdrop); dipakai scroll untuk masa "scroll jalan terus".
 * - lastGiveawaySuccess: hanya klaim giveaway yang berhasil; mengunci klaim giveaway selama cooldown. Airdrop tidak ikut terkunci.
 * Semua waktu dari SystemClock.elapsedRealtime().
 */
final class ClaimBus {
    private ClaimBus() {}

    private static volatile long lastSuccess = ScrollLogic.NO_TIME;
    private static volatile long lastGiveawaySuccess = ScrollLogic.NO_TIME;

    static void success() { lastSuccess = SystemClock.elapsedRealtime(); }

    static void giveawaySuccess() {
        long t = SystemClock.elapsedRealtime();
        lastSuccess = t;
        lastGiveawaySuccess = t;
    }

    static long lastSuccess() { return lastSuccess; }

    /** Klaim giveaway sedang dikunci karena giveaway sebelumnya baru berhasil diklaim. */
    static boolean giveawayCooling(long nowElapsedMs, long cooldownMs) {
        return ScrollLogic.cooldownActive(nowElapsedMs, lastGiveawaySuccess, cooldownMs);
    }

    static long giveawayRemainingMs(long nowElapsedMs, long cooldownMs) {
        if (!giveawayCooling(nowElapsedMs, cooldownMs)) return 0;
        return cooldownMs - (nowElapsedMs - lastGiveawaySuccess);
    }
}
