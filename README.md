# Donghive Auto Claim (modul LSPosed, Donghive 6.0)

Modul LSPosed untuk `com.anichin.donghub` versi 6.0. Setelah dipasang, modul jalan sendiri di dalam aplikasi Donghive.
Begitu kartu giveaway termuat dan terlihat bisa diklaim, modul memanggil fungsi klaim bawaan aplikasi (yang sama dengan tombol "Klaim Sekarang").
Tidak perlu laptop, kabel, atau frida. Aplikasi Donghive tidak diubah, jadi tanda tangannya tetap asli.

Modul punya dua fitur yang dipasang terpisah (kalau satu menolak, yang lain tetap jalan):
- **Giveaway**: klaim kartu giveaway di komentar/episode (`Claimer`).
- **Airdrop EXP**: klaim kartu "Airdrop EXP turun!" di chat global (`AirdropClaimer`).

## Cara kerja airdrop EXP
Modul membaca setiap kartu airdrop yang dirender aplikasi (composable `ht0.a`): id, `opensAt`, `closesAt`, status, catatan, dan callback tombolnya.
Pada waktu buka dikurangi `AIRDROP_LEAD_MS`, modul menekan callback tombol itu (sama dengan menekan tombol "Ambil" di kartu), lalu mengulang dengan jeda `AIRDROP_GAP_MS` sampai:
- status kartu menunjukkan sudah kamu klaim, atau hasil airdrop sudah keluar, atau
- aplikasi menulis alasan penolakan di kartu (habis, sudah diambil, batas harian, tidak eligible), atau
- airdrop ditutup (`closesAt` lewat atau status `closed`), atau `AIRDROP_MAX_ATTEMPTS` klik tercapai.

Aplikasi sendiri tidak meluncurkan klaim kedua selama id yang sama masih berjalan. Kartu lama di riwayat chat diabaikan tanpa log.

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

Log airdrop (semua berawalan `[DonghiveClaim] airdrop:`):
- `terpasang untuk com.anichin.donghub 6.0`   fitur airdrop aktif.
- `dijadwalkan airdropId=...`   kartu terlihat, klik pertama akan dikirim menjelang dibuka.
- `klik klaim dikirim airdropId=... percobaan=N`   callback tombol dipanggil.
- `BERHASIL: status menunjukkan sudah kamu klaim, myExp=...`   klaim masuk.
- `aplikasi melaporkan: ...`   aplikasi menolak dengan alasan (teks aslinya dari aplikasi).
- `MENOLAK airdrop (build tidak cocok dengan pin)`   pin airdrop tidak cocok dengan aplikasi terpasang; giveaway tetap jalan.

## Belum terbukti (perlu dicoba di HP)
- Build Gradle belum pernah dijalankan (AGP 8.5.2, Gradle 8.9, repo `https://api.xposed.info/`). Kalau gagal ambil `de.robv.android.xposed:api:82`, unduh `api-82.jar` dan ganti baris dependency jadi `compileOnly files('libs/api-82.jar')`.
- Kode Java sudah dikompilasi di sini terhadap stub buatan sendiri, bukan terhadap Android/LSPosed asli.
- Aturan "bisa diklaim" (terbuka, slot > 0, belum diklaim, bukan punya sendiri) adalah tebakan dari nama field.
- Hanya bereaksi setelah aplikasi memuat status kartu giveaway. Aplikasi tertutup = tidak ada yang jalan.
- Maksimal 3 percobaan per giveaway, jeda 5 detik.

## Belum terbukti untuk airdrop (perlu dicoba di HP)
- Pin airdrop (`ht0`, `h51`, `n51`, `k51`, `ai4`, `xk4`) dicek terhadap `base.apk` (sha256 `114992cd...`) dengan `tools/verify_airdrop_pins.py`: semua cocok. Itu pemeriksaan statis; perilaku saat dijalankan belum pernah dilihat.
- Belum diketahui apakah hook pada `ht0.a` benar-benar terpanggil di perangkat (misalnya bila ART meng-inline composable itu ke pemanggilnya).
- Modul hanya melihat airdrop yang kartunya pernah dirender di layar chat. Kartu yang tidak pernah tampil tidak diklaim.
- `AIRDROP_LEAD_MS`, `AIRDROP_EARLY_MAX`, `AIRDROP_GAP_MS`, `AIRDROP_MAX_ATTEMPTS` adalah tebakan awal, belum dikalibrasi. Setiap klik yang ditolak "belum dibuka" memunculkan snackbar milik aplikasi; jumlahnya dibatasi `AIRDROP_EARLY_MAX`.
- Nilai `status` selain `closed` tidak diketahui. Hanya `closed` yang dipakai.
- Kode Java dikompilasi di sini hanya terhadap stub buatan sendiri, bukan Android/LSPosed asli.

## Alat bantu (`tools/`)
- `python3 tools/verify_airdrop_pins.py base.apk`   periksa pin airdrop terhadap APK. Jalankan ulang setiap Donghive diperbarui; kalau ada yang GAGAL, nama R8-nya berubah dan `Pins.java` harus diturunkan ulang.
- `sh tools/check_logic.sh`   jalankan pemeriksaan logika murni airdrop (butuh JDK 17+, tanpa Android).
