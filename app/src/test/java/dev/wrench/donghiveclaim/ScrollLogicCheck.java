package dev.wrench.donghiveclaim;

import static dev.wrench.donghiveclaim.ScrollLogic.*;

/** Pemeriksaan JVM biasa untuk ScrollLogic. Jalankan lewat tools/check_logic.sh (tanpa JUnit, tanpa Android). */
public final class ScrollLogicCheck {
    private static int fails = 0, total = 0;

    private static void eq(String name, Object want, Object got) {
        total++;
        if (want == null ? got != null : !want.equals(got)) { fails++; System.out.println("GAGAL " + name + ": harusnya " + want + ", dapat " + got); }
    }

    public static void main(String[] args) {
        Tuning t = new Tuning(150, 400, 5, 250);

        // cooldown
        long min10 = cooldownMs(10, 180);
        eq("menit->ms", 600_000L, min10);
        eq("menit dibatasi atas", 180 * 60_000L, cooldownMs(9999, 180));
        eq("menit negatif -> 0", 0L, cooldownMs(-5, 180));
        eq("cooldown belum pernah berhasil", false, cooldownActive(1000, NO_TIME, min10));
        eq("cooldown aktif tepat setelah klaim", true, cooldownActive(1000, 1000, min10));
        eq("cooldown aktif 1 ms sebelum habis", true, cooldownActive(1000 + min10 - 1, 1000, min10));
        eq("cooldown habis tepat 10 menit", false, cooldownActive(1000 + min10, 1000, min10));
        eq("cooldown 0 menit = mati", false, cooldownActive(1000, 1000, 0));
        eq("jam mundur = tidak aktif", false, cooldownActive(500, 1000, min10));

        // jeda
        eq("jeda: sibuk & menyala & bukan cooldown", true, paused(true, true, false));
        eq("jeda: sibuk tapi cooldown -> terus scroll", false, paused(true, true, true));
        eq("jeda: tidak sibuk", false, paused(true, false, false));
        eq("jeda: fitur jeda dimatikan", false, paused(false, true, false));

        // pengaman jeda
        eq("busyEffective: tidak sibuk", false, busyEffective(false, 1000, 2000, 120_000));
        eq("busyEffective: baru mulai", true, busyEffective(true, 1000, 1000, 120_000));
        eq("busyEffective: 1 ms sebelum batas", true, busyEffective(true, 1000, 1000 + 120_000 - 1, 120_000));
        eq("busyEffective: tepat batas -> tidak lagi", false, busyEffective(true, 1000, 1000 + 120_000, 120_000));
        eq("busyEffective: awal tak diketahui", true, busyEffective(true, NO_TIME, 5000, 120_000));

        // keputusan
        long s = 10_000;
        eq("menu mati -> idle", Verdict.IDLE, decide(false, false, true, 3, s + 1000, s, NO_TIME, 0, t));
        eq("pil tidak terlihat -> idle", Verdict.IDLE, decide(true, false, false, 3, s + 1000, s, NO_TIME, 0, t));
        eq("pil count 0 -> idle", Verdict.IDLE, decide(true, false, true, 0, s + 1000, s, NO_TIME, 0, t));
        eq("tunggu komposisi tenang", Verdict.WAIT, decide(true, false, true, 3, s + 149, s, NO_TIME, 0, t));
        eq("klik setelah delay", Verdict.CLICK, decide(true, false, true, 3, s + 150, s, NO_TIME, 0, t));
        eq("jeda gap antar klik", Verdict.WAIT, decide(true, false, true, 3, s + 1000, s, s + 800, 1, t));
        eq("klik lagi setelah gap", Verdict.CLICK, decide(true, false, true, 3, s + 1200, s, s + 800, 1, t));
        eq("batas klik tercapai -> idle", Verdict.IDLE, decide(true, false, true, 3, s + 99999, s, s + 90000, 5, t));
        eq("dijeda klaim -> wait", Verdict.WAIT, decide(true, true, true, 3, s + 1000, s, NO_TIME, 0, t));
        eq("dijeda tapi menu mati -> idle", Verdict.IDLE, decide(false, true, true, 3, s + 1000, s, NO_TIME, 0, t));
        eq("visibleSince tak diketahui -> wait", Verdict.WAIT, decide(true, false, true, 3, s + 1000, NO_TIME, NO_TIME, 0, t));

        // jeda tidur worker
        eq("tidur idle saat tak ada pil", 250L, nextDelayMs(true, false, false, 0, s, NO_TIME, NO_TIME, 0, t));
        eq("tidur pas sisa delay", 100L, nextDelayMs(true, false, true, 3, s + 50, s, NO_TIME, 0, t));
        eq("tidur pas sisa gap", 200L, nextDelayMs(true, false, true, 3, s + 1000, s, s + 800, 1, t));
        eq("tidur dibatasi idle", 250L, nextDelayMs(true, false, true, 3, s + 1000, s, s + 1000, 1, new Tuning(150, 5000, 5, 250)));
        eq("tidur saat dijeda = idle", 250L, nextDelayMs(true, true, true, 3, s + 1000, s, NO_TIME, 0, t));

        System.out.println(fails == 0 ? "SEMUA " + total + " PEMERIKSAAN LOLOS" : fails + " dari " + total + " GAGAL");
        System.exit(fails == 0 ? 0 : 1);
    }
}
