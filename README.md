# Donghive Auto Claim (modul LSPosed, Donghive 6.0)

Modul LSPosed untuk `com.anichin.donghub` versi 6.0. Setelah dipasang, modul jalan sendiri di dalam aplikasi Donghive.
Begitu kartu giveaway termuat dan terlihat bisa diklaim, modul memanggil fungsi klaim bawaan aplikasi (yang sama dengan tombol "Klaim Sekarang").
Tidak perlu laptop, kabel, atau frida. Aplikasi Donghive tidak diubah, jadi tanda tangannya tetap asli.

## Cara membuat APK (sekali saja, lewat GitHub)
1. Buat akun GitHub, lalu buat repository baru (boleh private).
2. Upload SEMUA isi folder ini, termasuk folder tersembunyi `.github` (Add file -> Upload files).
3. Buka tab **Actions** -> pilih **build-apk** -> **Run workflow**. Tunggu sampai hijau.
4. Buka hasil run-nya -> bagian **Artifacts** -> unduh `donghive-claim-apk` -> ekstrak -> dapat `app-debug.apk`.

## Cara pasang
1. Install `app-debug.apk`.
2. Buka LSPosed -> Modul -> aktifkan **Donghive Auto Claim** -> centang aplikasi **Donghive**.
3. Tutup paksa Donghive, lalu buka lagi.
4. Cek di LSPosed -> Log -> Modul. Cari baris berawalan `[DonghiveClaim]`.

## Isi log yang normal
- `terpasang untuk com.anichin.donghub 6.0`   modul aktif.
- `view model komentar terdeteksi`   layar komentar dibuka.
- `klaim diluncurkan ... giveawayId=...`   klaim dikirim.
- `sudah diklaim giveawayId=...`   status aplikasi bilang sudah berhasil.
- `MENOLAK ...`   versi/struktur aplikasi tidak cocok, modul sengaja tidak jalan.

## Belum terbukti (perlu dicoba di HP)
- Build Gradle belum pernah dijalankan (AGP 8.5.2, Gradle 8.9, repo `https://api.xposed.info/`). Kalau gagal ambil `de.robv.android.xposed:api:82`, unduh `api-82.jar` dan ganti baris dependency jadi `compileOnly files('libs/api-82.jar')`.
- Kode Java sudah dikompilasi di sini terhadap stub buatan sendiri, bukan terhadap Android/LSPosed asli.
- Aturan "bisa diklaim" (terbuka, slot > 0, belum diklaim, bukan punya sendiri) adalah tebakan dari nama field.
- Hanya bereaksi setelah aplikasi memuat status kartu giveaway. Aplikasi tertutup = tidak ada yang jalan.
- Maksimal 3 percobaan per giveaway, jeda 5 detik.
