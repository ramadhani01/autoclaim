package dev.wrench.donghiveclaim;

import java.time.OffsetDateTime;

/**
 * Logika murni untuk airdrop EXP: tanpa Android, tanpa Xposed, tanpa refleksi.
 * Bisa dites di JVM biasa (lihat app/src/test/.../AirdropLogicCheck.java).
 * Aturan fase meniru kelas aplikasi uv4.b(h51, boolean, long) di build 6.0.
 */
final class AirdropLogic {
    private AirdropLogic() {}

    /** "Tidak ada waktu". Sengaja bukan 0 supaya tidak tertukar dengan epoch 0. */
    static final long NO_TIME = Long.MIN_VALUE;

    enum Phase { PENDING, OPEN, CLOSED }

    enum Verdict {
        WAIT, ATTEMPT,
        DONE_CLAIMED, DONE_RESULT, DONE_NOTE, DONE_NO_CLOSE_TIME, DONE_CLOSED, DONE_ATTEMPTS
    }

    /** Penyetelan (nilainya dari Pins; belum dikalibrasi). */
    static final class Tuning {
        final long leadMs, gapMs;
        final int earlyMax, maxAttempts;
        Tuning(long leadMs, int earlyMax, int maxAttempts, long gapMs) {
            this.leadMs = leadMs; this.earlyMax = earlyMax; this.maxAttempts = maxAttempts; this.gapMs = gapMs;
        }
    }

    /** Potret satu kartu airdrop, diambil dari argumen composable pada saat dirender. */
    static final class Snapshot {
        final long opensMs, closesMs;
        final boolean statusClosed, claimedByMe, eligible, hasResult, claiming;
        final int myExp;
        final String note;
        Snapshot(long opensMs, long closesMs, boolean statusClosed, boolean claimedByMe, boolean eligible,
                 int myExp, boolean hasResult, String note, boolean claiming) {
            this.opensMs = opensMs; this.closesMs = closesMs; this.statusClosed = statusClosed;
            this.claimedByMe = claimedByMe; this.eligible = eligible; this.myExp = myExp;
            this.hasResult = hasResult; this.note = note; this.claiming = claiming;
        }
    }

    /** ISO-8601 dengan offset (sama seperti aplikasi: OffsetDateTime.parse) -> epoch ms; NO_TIME bila null/rusak. */
    static long parseOffsetMs(String iso) {
        if (iso == null || iso.isEmpty()) return NO_TIME;
        try {
            return OffsetDateTime.parse(iso).toInstant().toEpochMilli();
        } catch (RuntimeException e) {
            return NO_TIME;
        }
    }

    /** Salinan aturan aplikasi (uv4.b): tutup bila status "closed", tidak ada closesAt, atau sudah lewat closesAt. */
    static Phase phase(long opensMs, long closesMs, boolean statusClosed, long nowMs) {
        if (statusClosed || closesMs == NO_TIME || nowMs >= closesMs) return Phase.CLOSED;
        if (opensMs != NO_TIME && nowMs < opensMs) return Phase.PENDING;
        return Phase.OPEN;
    }

    /**
     * Keputusan untuk satu kartu pada waktu nowMs.
     * Berhenti permanen (DONE_*) bila sudah kamu klaim, hasil sudah keluar, aplikasi sudah menulis catatan alasan
     * (habis/sudah diambil/batas harian/tidak eligible), atau jendela tutup.
     * Catatan: aplikasi TIDAK menulis catatan untuk "not_open" dan "koneksi putus", jadi dua kasus itu tetap dicoba lagi.
     */
    static Verdict decide(Snapshot s, long nowMs, Tuning tn, int attempts, long lastLaunchMs) {
        if (s.claimedByMe) return Verdict.DONE_CLAIMED;
        if (s.hasResult) return Verdict.DONE_RESULT;
        if (s.note != null && !s.note.isEmpty()) return Verdict.DONE_NOTE;
        if (s.closesMs == NO_TIME) return Verdict.DONE_NO_CLOSE_TIME;
        if (s.statusClosed || nowMs >= s.closesMs) return Verdict.DONE_CLOSED;
        if (s.opensMs != NO_TIME && nowMs < s.opensMs) {
            if (nowMs < s.opensMs - tn.leadMs) return Verdict.WAIT;      // belum masuk jendela awal
            if (attempts >= tn.earlyMax) return Verdict.WAIT;            // jatah percobaan sebelum dibuka habis
        }
        if (s.claiming) return Verdict.WAIT;                             // permintaan sebelumnya masih berjalan
        if (attempts >= tn.maxAttempts) return Verdict.DONE_ATTEMPTS;
        if (attempts > 0 && nowMs - lastLaunchMs < tn.gapMs) return Verdict.WAIT;   // jeda hanya berlaku setelah klik pertama
        return Verdict.ATTEMPT;
    }
}
