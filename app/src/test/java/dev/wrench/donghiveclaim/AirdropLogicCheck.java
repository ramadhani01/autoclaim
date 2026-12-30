package dev.wrench.donghiveclaim;

import static dev.wrench.donghiveclaim.AirdropLogic.*;

/** Pemeriksaan JVM biasa untuk AirdropLogic. Jalankan lewat tools/check_logic.sh (tanpa JUnit, tanpa Android). */
public final class AirdropLogicCheck {
    private static int fails = 0, total = 0;

    private static void eq(String name, Object want, Object got) {
        total++;
        if (want == null ? got != null : !want.equals(got)) { fails++; System.out.println("GAGAL " + name + ": harusnya " + want + ", dapat " + got); }
    }

    private static Snapshot snap(long opens, long closes, boolean statusClosed, boolean claimed, boolean hasResult, String note, boolean claiming) {
        return new Snapshot(opens, closes, statusClosed, claimed, true, 0, hasResult, note, claiming);
    }

    public static void main(String[] args) {
        // parse
        eq("parse Z", java.time.Instant.parse("2026-12-30T10:00:00Z").toEpochMilli(), parseOffsetMs("2026-12-30T10:00:00Z"));
        eq("parse +07:00", java.time.Instant.parse("2026-12-30T03:00:00Z").toEpochMilli(), parseOffsetMs("2026-12-30T10:00:00+07:00"));
        eq("parse pecahan detik", java.time.Instant.parse("2026-12-30T10:00:00.250Z").toEpochMilli(), parseOffsetMs("2026-12-30T10:00:00.250Z"));
        eq("parse null", NO_TIME, parseOffsetMs(null));
        eq("parse kosong", NO_TIME, parseOffsetMs(""));
        eq("parse sampah", NO_TIME, parseOffsetMs("kemarin sore"));
        eq("parse tanpa offset", NO_TIME, parseOffsetMs("2026-12-30T10:00:00"));

        // fase (meniru uv4.b)
        long o = 1000, c = 5000;
        eq("fase pending", Phase.PENDING, phase(o, c, false, 999));
        eq("fase open tepat buka", Phase.OPEN, phase(o, c, false, 1000));
        eq("fase open", Phase.OPEN, phase(o, c, false, 4999));
        eq("fase closed tepat tutup", Phase.CLOSED, phase(o, c, false, 5000));
        eq("fase closed status", Phase.CLOSED, phase(o, c, true, 2000));
        eq("fase closed tanpa closesAt", Phase.CLOSED, phase(o, NO_TIME, false, 2000));
        eq("fase open tanpa opensAt", Phase.OPEN, phase(NO_TIME, c, false, 10));

        // keputusan
        Tuning tn = new Tuning(150, 2, 100, 120);
        Snapshot base = snap(o, c, false, false, false, null, false);
        eq("tunggu jauh sebelum buka", Verdict.WAIT, decide(base, 500, tn, 0, 0));
        eq("tunggu tepat di luar lead", Verdict.WAIT, decide(base, 849, tn, 0, 0));
        eq("coba di dalam lead", Verdict.ATTEMPT, decide(base, 850, tn, 0, 0));
        eq("jeda antar percobaan", Verdict.WAIT, decide(base, 900, tn, 1, 850));
        eq("percobaan kedua sebelum buka", Verdict.ATTEMPT, decide(base, 970, tn, 1, 850));
        eq("jatah awal habis, tunggu buka", Verdict.WAIT, decide(base, 990, tn, 2, 970));
        eq("setelah buka lanjut", Verdict.ATTEMPT, decide(base, 1000, tn, 2, 870));
        eq("sedang berjalan -> tunggu", Verdict.WAIT, decide(snap(o, c, false, false, false, null, true), 1200, tn, 3, 0));
        eq("tanpa opensAt langsung coba", Verdict.ATTEMPT, decide(snap(NO_TIME, c, false, false, false, null, false), 10, tn, 0, 0));
        eq("sudah diklaim", Verdict.DONE_CLAIMED, decide(snap(o, c, false, true, false, null, false), 1200, tn, 1, 0));
        eq("hasil sudah keluar", Verdict.DONE_RESULT, decide(snap(o, c, false, false, true, null, false), 1200, tn, 0, 0));
        eq("catatan alasan -> berhenti", Verdict.DONE_NOTE, decide(snap(o, c, false, false, false, "Airdrop sudah habis diambil", false), 1200, tn, 1, 0));
        eq("catatan kosong tidak menghentikan", Verdict.ATTEMPT, decide(snap(o, c, false, false, false, "", false), 1200, tn, 1, 0));
        eq("tanpa closesAt", Verdict.DONE_NO_CLOSE_TIME, decide(snap(o, NO_TIME, false, false, false, null, false), 1200, tn, 0, 0));
        eq("lewat closesAt", Verdict.DONE_CLOSED, decide(base, 5000, tn, 0, 0));
        eq("status closed", Verdict.DONE_CLOSED, decide(snap(o, c, true, false, false, null, false), 1200, tn, 0, 0));
        eq("batas percobaan", Verdict.DONE_ATTEMPTS, decide(base, 3000, tn, 100, 0));
        eq("diklaim menang atas closed", Verdict.DONE_CLAIMED, decide(snap(o, c, true, true, false, null, false), 6000, tn, 1, 0));

        // jadwal tidur worker (poll = 10)
        eq("tidur sampai jendela awal", 850L, nextDelayMs(base, 0, tn, 0, 0, 10));
        eq("tidur 1 ms sebelum jendela", 1L, nextDelayMs(base, 849, tn, 0, 0, 10));
        eq("sudah waktunya coba -> 0", 0L, nextDelayMs(base, 850, tn, 0, 0, 10));
        eq("jatah awal habis, tidur sampai buka", 10L, nextDelayMs(base, 990, tn, 2, 970, 10));
        eq("tidur sampai jeda antar klik habis", 70L, nextDelayMs(base, 900, tn, 1, 850, 10));
        eq("sedang klaim -> poll", 10L, nextDelayMs(snap(o, c, false, false, false, null, true), 1200, tn, 3, 0, 10));
        eq("dibatasi closesAt", 500L, nextDelayMs(snap(o, 500, false, false, false, null, false), 0, tn, 0, 0, 10));
        eq("sudah diklaim -> 0", 0L, nextDelayMs(snap(o, c, false, true, false, null, false), 1200, tn, 1, 0, 10));
        eq("lewat closesAt -> 0", 0L, nextDelayMs(base, 5000, tn, 0, 0, 10));

        // pembanding potret
        eq("potret sama", true, base.sameInputs(snap(o, c, false, false, false, null, false)));
        eq("potret claiming berbeda", false, base.sameInputs(snap(o, c, false, false, false, null, true)));
        eq("potret catatan berbeda", false, base.sameInputs(snap(o, c, false, false, false, "habis", false)));
        eq("potret null", false, base.sameInputs(null));

        // dua tahap: sebelum buka jarang (preGap 250), sejak buka rapat (gap 50)
        Tuning tt = new Tuning(2000, 10, 360, 50, 250);
        long op = 10_000, cl = 30_000;
        Snapshot sp = snap(op, cl, false, false, false, null, false);
        eq("dua tahap: di luar jendela awal -> WAIT", Verdict.WAIT, decide(sp, 7_999, tt, 0, 0));
        eq("dua tahap: klik pertama di awal jendela", Verdict.ATTEMPT, decide(sp, 8_000, tt, 0, 0));
        eq("dua tahap: sebelum buka, 100 ms setelah klik -> WAIT", Verdict.WAIT, decide(sp, 8_100, tt, 1, 8_000));
        eq("dua tahap: sebelum buka, 250 ms setelah klik -> ATTEMPT", Verdict.ATTEMPT, decide(sp, 8_250, tt, 1, 8_000));
        eq("dua tahap: sejak buka, 50 ms setelah klik -> ATTEMPT", Verdict.ATTEMPT, decide(sp, 10_050, tt, 9, 10_000));
        eq("dua tahap: sejak buka, 49 ms setelah klik -> WAIT", Verdict.WAIT, decide(sp, 10_049, tt, 9, 10_000));
        eq("dua tahap: klik pra-buka terakhir 100 ms lalu, tepat buka -> klik", Verdict.ATTEMPT, decide(sp, 10_000, tt, 8, 9_900));
        eq("dua tahap: tidur sebelum buka pakai preGap", 150L, nextDelayMs(sp, 8_100, tt, 1, 8_000, 10));
        eq("dua tahap: tidur dibatasi saat buka", 30L, nextDelayMs(sp, 9_970, tt, 3, 9_900, 10));
        eq("dua tahap: sejak buka tidur pakai gap 50", 30L, nextDelayMs(sp, 10_020, tt, 9, 10_000, 10));
        eq("dua tahap: jatah awal habis -> tunggu buka", 500L, nextDelayMs(sp, 9_500, tt, 10, 9_400, 10));

        // seperti giveaway tapi 2 dtk: spam rapat (50 ms) dari 2000 ms sebelum buka, tanpa jatah awal terpisah
        Tuning tg = new Tuning(2000, 360, 360, 50, 50);
        eq("giveaway-like: 2001 ms sebelum buka -> WAIT", Verdict.WAIT, decide(sp, 7_999, tg, 0, 0));
        eq("giveaway-like: tepat 2000 ms sebelum buka -> klik pertama", Verdict.ATTEMPT, decide(sp, 8_000, tg, 0, 0));
        eq("giveaway-like: pra-buka, 49 ms setelah klik -> WAIT", Verdict.WAIT, decide(sp, 8_049, tg, 1, 8_000));
        eq("giveaway-like: pra-buka, 50 ms setelah klik -> ATTEMPT", Verdict.ATTEMPT, decide(sp, 8_050, tg, 1, 8_000));
        eq("giveaway-like: 40 klik pra-buka tidak menghabiskan jatah awal", Verdict.ATTEMPT, decide(sp, 9_950, tg, 39, 9_900));
        eq("giveaway-like: masih claiming -> WAIT", Verdict.WAIT, decide(snap(op, cl, false, false, false, null, true), 9_000, tg, 5, 8_900));
        eq("giveaway-like: tidur pra-buka pakai gap 50", 30L, nextDelayMs(sp, 8_020, tg, 1, 8_000, 10));

        System.out.println((total - fails) + "/" + total + " lolos");
        if (fails > 0) System.exit(1);
    }
}
