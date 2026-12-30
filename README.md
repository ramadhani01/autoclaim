# Donghive Auto Claim (modul LSPosed, Donghive 6.0)

Modul LSPosed untuk `com.anichin.donghub` versi 6.0. Setelah dipasang, modul jalan sendiri di dalam aplikasi Donghive.
Begitu kartu giveaway termuat dan terlihat bisa diklaim, modul memanggil fungsi klaim bawaan aplikasi (yang sama dengan tombol "Klaim Sekarang").
Tidak perlu laptop, kabel, atau frida. Aplikasi Donghive tidak diubah, jadi tanda tangannya tetap asli.

Modul punya tiga fitur yang dipasang terpisah (kalau satu menolak, yang lain tetap jalan):
- **Giveaway**: klaim kartu giveaway di komentar/episode (`Claimer`).
- **Airdrop EXP**: klaim kartu "Airdrop EXP turun!" di chat global (`AirdropClaimer`).
- **Auto scroll Chat Global**: menjaga chat tetap di pesan terbaru supaya kartu giveaway/airdrop selalu ter-render (`ChatDriver`, menu di ikon modul).

## Auto scroll Chat Global
Pengemudi menekan pil **"N pesan baru"** milik aplikasi (composable `d91.y`, callback `ai4` yang sama dengan sentuhan jari) begitu pil itu muncul dan `count > 0`.
- **Berhenti saat klaim**: sejak kartu giveaway/airdrop terlihat (termasuk saat masih menunggu timer "bisa diklaim N detik") sampai klaimnya selesai atau ditolak, pil tidak ditekan. Pengaman: satu rentetan jeda dibatasi `SCROLL_PAUSE_MAX_MS` (120 dtk, belum dikalibrasi), lalu scroll lanjut.
- **Cooldown setelah klaim giveaway berhasil** (bawaan 10 menit, bisa diatur; 0 = mati): klaim GIVEAWAY ditahan total selama cooldown (kartu giveaway baru dicatat tapi tidak diklik; kalau cooldown habis sebelum jendelanya tutup, klaim dilanjutkan). Klaim AIRDROP tetap jalan seperti biasa selama cooldown. Scroll juga jalan terus tanpa jeda. Cooldown hanya dimulai oleh klaim giveaway yang dikirim modul ini sendiri (kartu riwayat yang sudah berstatus "diklaim" tidak memulainya). Berhasilnya airdrop TIDAK mengunci giveaway (asumsi, belum diverifikasi).
- **Menu** (buka ikon "Donghive Auto Claim"): auto scroll nyala/mati, berhenti-saat-klaim nyala/mati, menit cooldown. Dibaca Donghive tiap 2 detik lewat XSharedPreferences, tanpa tutup paksa. Modul harus sudah diaktifkan di LSPosed supaya file pengaturan bisa dibaca Donghive.
- Syarat: layar menyala dan Donghive di foreground pada Chat Global (Compose tidak merender di background).
- Log berawalan `[DonghiveClaim] scroll:`: `terpasang`, `auto scroll MENYALA/MATI`, `scroll DIJEDA`, `scroll dilanjutkan`, `cooldown dimulai`, `pil pesan baru ditekan`, `MENOLAK auto scroll` (pin tidak cocok).

## Belum terbukti untuk auto scroll (perlu dicoba di HP)
- Pin scroll (`d91`, `d91.y`, `s17`, `nu4`, `j0`) dicek statis terhadap `base.apk` (sha256 `114992cd...`) dengan `tools/verify_scroll_pins.py`: semua cocok. Perilaku saat jalan belum pernah dilihat.
- Bahwa klik pil benar-benar menggulir ke pesan terbaru adalah dugaan dari struktur (`ru2` memanggil `ow5.f(0, ...)`); yang pasti hanya jalurnya.
- Belum diketahui apakah saat posisi sudah di bawah, aplikasi otomatis mengikuti pesan baru. Modul hanya menekan pil, tidak menggulir sendiri.
- Modul hanya berhenti MENEKAN pil. Bila aplikasi sendiri mengikuti pesan baru saat posisi sudah di bawah, itu tidak bisa dihentikan modul ini (belum ada pin untuk itu).
- Aturan "sibuk" (kapan scroll berhenti), `SCROLL_*` di `Pins.java`, dan cooldown 10 menit (dari kamu) belum terverifikasi di aplikasi.
- `SettingsActivity` dan `XSharedPreferences` belum pernah dijalankan; kode dikompilasi di sini hanya terhadap stub buatan sendiri.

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
- `python3 tools/verify_scroll_pins.py base.apk`   periksa pin auto scroll terhadap APK (jalankan ulang setiap Donghive diperbarui).
- `sh tools/check_logic.sh`   jalankan pemeriksaan logika murni airdrop dan scroll (butuh JDK 17+, tanpa Android).
