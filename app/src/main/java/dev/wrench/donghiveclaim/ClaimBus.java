package dev.wrench.donghiveclaim;

import android.os.SystemClock;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * Titik temu antara pengklaim (giveaway/airdrop) dan pengemudi scroll.
 * - lastSuccess: klaim APA PUN yang berhasil (giveaway atau airdrop); dipakai scroll untuk masa "scroll jalan terus".
 * - lastGiveawaySuccess: hanya klaim giveaway yang berhasil; mengunci klaim giveaway selama cooldown MODUL (bawaan 0 = mati). Airdrop tidak ikut terkunci.
 * - serverHoldUntil / lastServerReject: penolakan cooldown dari SERVER (lihat ServerCooldown). Klaim giveaway berhenti menembak sampai waktunya.
 * Semua waktu dari SystemClock.elapsedRealtime().
 */
final class ClaimBus {
    private ClaimBus() {}

    private static volatile long lastSuccess = ScrollLogic.NO_TIME;
    private static volatile long lastGiveawaySuccess = ScrollLogic.NO_TIME;
    private static volatile long serverHoldUntil = ServerCooldown.NO_TIME;
    private static volatile long lastServerReject = ServerCooldown.NO_TIME;
    private static final AtomicInteger serverRejectSeq = new AtomicInteger();

    static void success() { lastSuccess = SystemClock.elapsedRealtime(); }

    static void giveawaySuccess() {
        long t = SystemClock.elapsedRealtime();
        lastSuccess = t;
        lastGiveawaySuccess = t;
        serverHoldUntil = ServerCooldown.NO_TIME;       // klaim baru masuk: penolakan lama tidak relevan lagi
        lastServerReject = ServerCooldown.NO_TIME;
    }

    static long lastSuccess() { return lastSuccess; }

    /** Server baru saja menolak klaim giveaway karena cooldown; holdMs = batas bawah waktu tahan. */
    static void serverReject(long holdMs) {
        long t = SystemClock.elapsedRealtime();
        serverHoldUntil = t + Math.max(0, holdMs);
        lastServerReject = t;
        serverRejectSeq.incrementAndGet();
    }

    static int serverRejectSeq() { return serverRejectSeq.get(); }

    static boolean serverLimited(long nowElapsedMs, long probeMs) {
        return ServerCooldown.limited(nowElapsedMs, serverHoldUntil, lastServerReject, probeMs);
    }

    static long serverHoldRemainingMs(long nowElapsedMs) {
        long u = serverHoldUntil;
        return u == ServerCooldown.NO_TIME ? 0 : Math.max(0, u - nowElapsedMs);
    }

    /** Klaim giveaway sedang dikunci karena giveaway sebelumnya baru berhasil diklaim (cooldown modul). */
    static boolean giveawayCooling(long nowElapsedMs, long cooldownMs) {
        return ScrollLogic.cooldownActive(nowElapsedMs, lastGiveawaySuccess, cooldownMs);
    }

    static long giveawayRemainingMs(long nowElapsedMs, long cooldownMs) {
        if (!giveawayCooling(nowElapsedMs, cooldownMs)) return 0;
        return cooldownMs - (nowElapsedMs - lastGiveawaySuccess);
    }
}
