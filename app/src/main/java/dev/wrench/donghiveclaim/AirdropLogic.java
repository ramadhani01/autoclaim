package dev.wrench.donghiveclaim;

import java.time.OffsetDateTime;
import java.util.Objects;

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
        final long leadMs, gapMs, preGapMs;
        final int earlyMax, maxAttempts;
        /** gapMs = jeda antar klik sejak opensAt; preGapMs = jeda antar klik SEBELUM opensAt (lebih jarang, supaya tidak kena batas laju server). */
        Tuning(long leadMs, int earlyMax, int maxAttempts, long gapMs, long preGapMs) {
            this.leadMs = leadMs; this.earlyMax = earlyMax; this.maxAttempts = maxAttempts; this.gapMs = gapMs; this.preGapMs = preGapMs;
        }
        Tuning(long leadMs, int earlyMax, int maxAttempts, long gapMs) { this(leadMs, earlyMax, maxAttempts, gapMs, gapMs); }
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

        /** Sama untuk semua masukan yang dipakai decide(); dipakai untuk membangunkan worker hanya saat ada perubahan berarti. */
        boolean sameInputs(Snapshot o) {
            return o != null && opensMs == o.opensMs && closesMs == o.closesMs && statusClosed == o.statusClosed
                    && claimedByMe == o.claimedByMe && hasResult == o.hasResult && claiming == o.claiming
                    && Objects.equals(note, o.note);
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
        boolean pending = s.opensMs != NO_TIME && nowMs < s.opensMs;
        long gap = pending ? tn.preGapMs : tn.gapMs;                     // sebelum buka lebih jarang, sejak buka rapat
        if (attempts > 0 && nowMs - lastLaunchMs < gap) return Verdict.WAIT;   // jeda hanya berlaku setelah klik pertama
        return Verdict.ATTEMPT;
    }

    /**
     * Berapa ms lagi sampai decide() bisa berubah dari WAIT, supaya worker tidur tepat sampai saat itu
     * (bukan mengintip tiap beberapa ms). 0 = sudah ada yang harus dikerjakan sekarang (ATTEMPT atau DONE_*).
     * Saat menunggu status kartu (claiming) tidak ada waktu pasti; dikembalikan pollMs sebagai jaring pengaman,
     * pemicu utamanya adalah onCard yang membangunkan worker begitu kartu dirender ulang.
     */
    static long nextDelayMs(Snapshot s, long nowMs, Tuning tn, int attempts, long lastLaunchMs, long pollMs) {
        if (decide(s, nowMs, tn, attempts, lastLaunchMs) != Verdict.WAIT) return 0;
        boolean pending = s.opensMs != NO_TIME && nowMs < s.opensMs;
        long gap = pending ? tn.preGapMs : tn.gapMs;
        long d;
        if (pending && nowMs < s.opensMs - tn.leadMs) d = s.opensMs - tn.leadMs - nowMs;
        else if (pending && attempts >= tn.earlyMax) d = s.opensMs - nowMs;
        else if (s.claiming) d = pollMs;
        else d = lastLaunchMs + gap - nowMs;
        if (pending) d = Math.min(d, s.opensMs - nowMs);                 // bangun tepat saat buka supaya jeda berganti ke gapMs
        // WAIT berarti closesMs ada dan belum lewat
        return Math.max(1L, Math.min(d, s.closesMs - nowMs));
    }
}
