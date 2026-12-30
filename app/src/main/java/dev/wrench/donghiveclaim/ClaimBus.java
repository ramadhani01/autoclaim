package dev.wrench.donghiveclaim;

import android.os.SystemClock;

/** Titik temu antara pengklaim (giveaway/airdrop) dan pengemudi scroll: mencatat kapan klaim terakhir BERHASIL. */
final class ClaimBus {
    private ClaimBus() {}

    private static volatile long lastSuccess = ScrollLogic.NO_TIME;   // SystemClock.elapsedRealtime()

    static void success() { lastSuccess = SystemClock.elapsedRealtime(); }

    static long lastSuccess() { return lastSuccess; }
}
