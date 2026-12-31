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

        // ---- pacing baru (Pins): satu klik pra-buka, jadwal jeda 150/250/500/1000, maks 5 klik, penahan 429 ----
        Tuning pn = new Tuning(150, 1, 5, 250, 150).withGapSchedule(150, 250, 500, 1000).withRateLimit(5000, 30000, 3);
        long po = 10_000, pc = 30_000;
        Snapshot pq = snap(po, pc, false, false, false, null, false);
        eq("jadwal: gapAfter klik ke-1", 150L, pn.gapAfter(1, true));
        eq("jadwal: gapAfter klik ke-2", 250L, pn.gapAfter(2, false));
        eq("jadwal: gapAfter klik ke-3", 500L, pn.gapAfter(3, false));
        eq("jadwal: gapAfter klik ke-4", 1000L, pn.gapAfter(4, false));
        eq("jadwal: gapAfter klik ke-9 memakai elemen terakhir", 1000L, pn.gapAfter(9, false));
        eq("jadwal: gapAfter klik ke-0 (belum ada klik) jatuh ke gap biasa", 150L, pn.gapAfter(0, true));
        eq("jadwal: tanpa jadwal tetap perilaku lama", 250L, new Tuning(150, 1, 5, 250, 150).gapAfter(3, false));
        eq("pacing: 151 ms sebelum buka -> WAIT", Verdict.WAIT, decide(pq, 9_849, pn, 0, 0));
        eq("pacing: 150 ms sebelum buka -> klik pra-buka", Verdict.ATTEMPT, decide(pq, 9_850, pn, 0, 0));
        eq("pacing: jatah pra-buka (1) habis -> tunggu buka", Verdict.WAIT, decide(pq, 9_900, pn, 1, 9_850));
        eq("pacing: tepat buka, 150 ms sejak klik pra-buka -> klik", Verdict.ATTEMPT, decide(pq, 10_000, pn, 1, 9_850));
        eq("pacing: tepat buka tapi klik pra-buka masih berjalan -> WAIT", Verdict.WAIT, decide(snap(po, pc, false, false, false, null, true), 10_000, pn, 1, 9_850));
        eq("pacing: klik ke-3 belum 250 ms -> WAIT", Verdict.WAIT, decide(pq, 10_249, pn, 2, 10_000));
        eq("pacing: klik ke-3 tepat 250 ms -> ATTEMPT", Verdict.ATTEMPT, decide(pq, 10_250, pn, 2, 10_000));
        eq("pacing: klik ke-4 belum 500 ms -> WAIT", Verdict.WAIT, decide(pq, 10_749, pn, 3, 10_250));
        eq("pacing: klik ke-4 tepat 500 ms -> ATTEMPT", Verdict.ATTEMPT, decide(pq, 10_750, pn, 3, 10_250));
        eq("pacing: klik ke-5 belum 1000 ms -> WAIT", Verdict.WAIT, decide(pq, 11_749, pn, 4, 10_750));
        eq("pacing: klik ke-5 tepat 1000 ms -> ATTEMPT", Verdict.ATTEMPT, decide(pq, 11_750, pn, 4, 10_750));
        eq("pacing: setelah 5 klik -> DONE_ATTEMPTS", Verdict.DONE_ATTEMPTS, decide(pq, 20_000, pn, 5, 11_750));
        eq("pacing: tidur sampai buka setelah klik pra-buka", 100L, nextDelayMs(pq, 9_900, pn, 1, 9_850, 10));
        eq("pacing: tidur sampai jeda ke-3 habis", 150L, nextDelayMs(pq, 10_100, pn, 2, 10_000, 10));

        // simulasi worker: balasan instan, langkah 1 ms -> waktu klik persis sesuai jadwal
        {
            StringBuilder times = new StringBuilder();
            int att = 0; long last = 0;
            for (long now = 9_000; now < 20_000; now++) {
                Verdict v = decide(pq, now, pn, att, last, NO_TIME, 0);
                if (v == Verdict.ATTEMPT) { att++; last = now; times.append(now).append(' '); }
                else if (v != Verdict.WAIT) break;
            }
            eq("simulasi: waktu klik", "9850 10000 10250 10750 11750 ", times.toString());
        }

        // penahan laju (429)
        eq("laju: ditahan -> WAIT", Verdict.WAIT, decide(pq, 10_300, pn, 2, 10_000, 12_000, 1));
        eq("laju: tepat habis -> ATTEMPT", Verdict.ATTEMPT, decide(pq, 12_000, pn, 2, 10_000, 12_000, 1));
        eq("laju: tidur sampai penahan habis", 1_700L, nextDelayMs(pq, 10_300, pn, 2, 10_000, 10, 12_000, 1));
        eq("laju: penahan lewat opensAt, belum buka -> tidur sampai penahan habis", 4_000L, nextDelayMs(pq, 9_000, pn, 0, 0, 10, 13_000, 1));
        eq("laju: 2 penolakan belum menyerah", Verdict.WAIT, decide(pq, 10_300, pn, 2, 10_000, 12_000, 2));
        eq("laju: 3 penolakan -> DONE_RATE_LIMITED", Verdict.DONE_RATE_LIMITED, decide(pq, 10_300, pn, 2, 10_000, 12_000, 3));
        eq("laju: sudah diklaim menang atas menyerah", Verdict.DONE_CLAIMED, decide(snap(po, pc, false, true, false, null, false), 10_300, pn, 2, 10_000, 12_000, 3));
        eq("laju: closed menang atas menyerah", Verdict.DONE_CLOSED, decide(pq, 30_000, pn, 2, 10_000, 12_000, 3));
        eq("laju: dibatasi closesAt", 500L, nextDelayMs(snap(po, 10_800, false, false, false, null, false), 10_300, pn, 2, 10_000, 10, 20_000, 1));
        eq("laju: Tuning lama tidak pernah menyerah", Verdict.ATTEMPT, decide(base, 1200, tn, 1, 0, NO_TIME, 1_000_000));
        eq("laju: decide 5 argumen sama dengan 7 argumen tanpa penahan", decide(base, 970, tn, 1, 850), decide(base, 970, tn, 1, 850, NO_TIME, 0));
        eq("laju: nextDelayMs lama sama dengan baru tanpa penahan", nextDelayMs(base, 900, tn, 1, 850, 10), nextDelayMs(base, 900, tn, 1, 850, 10, NO_TIME, 0));

        eq("backoff: tanpa Retry-After, penolakan ke-1", 5_000L, rateBackoffMs(null, 1, pn));
        eq("backoff: ke-2 berlipat dua", 10_000L, rateBackoffMs(null, 2, pn));
        eq("backoff: ke-3", 20_000L, rateBackoffMs(null, 3, pn));
        eq("backoff: ke-4 dibatasi 30 dtk", 30_000L, rateBackoffMs(null, 4, pn));
        eq("backoff: hits sangat besar tidak meluap", 30_000L, rateBackoffMs(null, 100, pn));
        eq("backoff: Retry-After dipakai apa adanya", 7_000L, rateBackoffMs(7, 1, pn));
        eq("backoff: Retry-After besar dibatasi", 30_000L, rateBackoffMs(120, 1, pn));
        eq("backoff: Retry-After 0 jatuh ke dasar", 5_000L, rateBackoffMs(0, 1, pn));
        eq("backoff: Retry-After negatif jatuh ke dasar", 5_000L, rateBackoffMs(-3, 1, pn));
        eq("backoff: hits 0 diperlakukan seperti 1", 5_000L, rateBackoffMs(null, 0, pn));

        // simulasi: klik ke-2 ditolak 429 (tanpa Retry-After); tidak ada klik sampai penahan habis, lalu lanjut
        {
            StringBuilder times = new StringBuilder();
            int att = 0, hits = 0; long last = 0, hold = NO_TIME;
            for (long now = 9_000; now < 40_000; now++) {
                Verdict v = decide(pq, now, pn, att, last, hold, hits);
                if (v == Verdict.ATTEMPT) {
                    att++; last = now; times.append(now).append(' ');
                    if (att == 2) { hits++; hold = now + rateBackoffMs(null, hits, pn); }   // 429 datang pada klik ke-2
                } else if (v != Verdict.WAIT) { times.append(v); break; }
            }
            eq("simulasi 429: klik ke-3 baru setelah penahan 5 dtk", "9850 10000 15000 15500 16500 DONE_ATTEMPTS", times.toString());
        }
        // simulasi: tiga 429 beruntun -> menyerah, tidak mengklik lagi
        {
            StringBuilder times = new StringBuilder();
            int att = 0, hits = 0; long last = 0, hold = NO_TIME;
            for (long now = 9_000; now < 80_000; now++) {
                Verdict v = decide(pq, now, pn, att, last, hold, hits);
                if (v == Verdict.ATTEMPT) {
                    att++; last = now; times.append(now).append(' ');
                    if (att >= 2) { hits++; hold = now + rateBackoffMs(null, hits, pn); }   // setiap klik sejak buka kena 429
                } else if (v != Verdict.WAIT) { times.append(v); break; }
            }
            eq("simulasi 429 beruntun: berhenti setelah 3 penolakan", "9850 10000 15000 25000 DONE_RATE_LIMITED", times.toString());
        }

        System.out.println((total - fails) + "/" + total + " lolos");
        if (fails > 0) System.exit(1);
    }
}
