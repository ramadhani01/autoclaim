package dev.wrench.donghiveclaim;

import static dev.wrench.donghiveclaim.ServerCooldown.*;

/** Pemeriksaan JVM biasa untuk ServerCooldown. Jalankan lewat tools/check_logic.sh. */
public final class ServerCooldownCheck {
    private static int fails = 0, total = 0;

    private static void eq(String name, Object want, Object got) {
        total++;
        if (want == null ? got != null : !want.equals(got)) { fails++; System.out.println("GAGAL " + name + ": harusnya " + want + ", dapat " + got); }
    }

    public static void main(String[] args) {
        String m1 = "kamu baru menang giveaway, bisa ikut lagi dalam 1 menit";
        eq("contoh layar: 1 menit -> batas bawah 0", 0L, holdMs(m1, null));
        eq("10 menit -> 9 menit", 9 * 60_000L, holdMs("kamu baru menang giveaway, bisa ikut lagi dalam 10 menit", null));
        eq("detik", 29_000L, holdMs("Kamu baru menang giveaway, bisa ikut lagi dalam 30 detik", null));
        eq("jam", 3_600_000L, holdMs("kamu baru menang giveaway, bisa ikut lagi dalam 2 jam", null));
        eq("retryAfter dipakai apa adanya", 42_000L, holdMs(m1, 42));
        eq("retryAfter 0 diabaikan", 0L, holdMs(m1, 0));
        eq("tanpa angka -> 0 (hanya probe)", 0L, holdMs("kamu baru menang giveaway, bisa ikut lagi nanti", null));
        eq("dibatasi 3 jam", MAX_HOLD_MS, holdMs("kamu baru menang giveaway, bisa ikut lagi dalam 99999 jam", null));
        eq("pesan lain -> -1", -1L, holdMs("Slot habis", null));
        eq("galat lain dengan retryAfter -> -1", -1L, holdMs("Terlalu banyak permintaan", 30));
        eq("null -> -1", -1L, holdMs(null, 5));

        eq("limited: belum pernah ditolak", false, limited(1000, NO_TIME, NO_TIME, 5000));
        eq("limited: dalam waktu tahan", true, limited(1000, 5000, 900, 1));
        eq("limited: tepat habis, di luar probe", false, limited(5000, 5000, 100, 1000));
        eq("limited: habis tapi probe belum lewat", true, limited(5500, 5000, 5000, 5000));
        eq("limited: probe lewat", false, limited(10_000, 5000, 5000, 5000));
        eq("limited: jam mundur tidak menahan", false, limited(100, NO_TIME, 5000, 5000));

        System.out.println(fails == 0 ? "ServerCooldown " + total + "/" + total + " lolos" : fails + " dari " + total + " GAGAL");
        if (fails != 0) System.exit(1);
    }
}
