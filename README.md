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
- **Cooldown setelah klaim giveaway berhasil** (bawaan 0 = mati; bisa diatur di menu modul. Catatan: nilai yang sudah pernah disimpan di menu menimpa bawaan, jadi set ulang ke 0): klaim GIVEAWAY ditahan total selama cooldown (kartu giveaway baru dicatat tapi tidak diklik; kalau cooldown habis sebelum jendelanya tutup, klaim dilanjutkan). Klaim AIRDROP tetap jalan seperti biasa selama cooldown. Scroll juga jalan terus tanpa jeda. Cooldown hanya dimulai oleh klaim giveaway yang dikirim modul ini sendiri (kartu riwayat yang sudah berstatus "diklaim" tidak memulainya). Berhasilnya airdrop TIDAK mengunci giveaway (asumsi, belum diverifikasi).
- **Menu** (buka ikon "Donghive Auto Claim"): auto scroll nyala/mati, auto klaim airdrop nyala/mati (bawaan nyala), berhenti-saat-klaim nyala/mati, menit cooldown. Dibaca Donghive tiap 2 detik lewat XSharedPreferences, tanpa tutup paksa. Modul harus sudah diaktifkan di LSPosed supaya file pengaturan bisa dibaca Donghive.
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

## Soal cooldown 10 menit dari aplikasi (hasil bongkar base.apk 6.0, sha256 114992cd...)
- Jeda 10 menit di modul ini adalah penahan buatan modul sendiri (`ClaimBus`/`Claimer.tick`), bukan jeda milik aplikasi. Sekarang bawaannya 0 (mati).
- Di aplikasi, jalur klaim giveaway (`dr1.s` komentar, `fv4.s` episode) hanya mengirim request ke server lewat `Ltq4`, lalu bila gagal menampilkan pesan dari server (`hb7`: message, code, retryAfterSeconds, errorCode). Kode galat yang ditangani khusus hanya `GIVEAWAY_CLOSED`, `GIVEAWAY_ALREADY_CLAIMED`, `GIVEAWAY_SLOTS_GONE`. Tidak ditemukan pemeriksaan timer 10 menit di sisi aplikasi.
- Artinya, kalau klaim kedua ditolak dalam 10 menit, penolakan itu datang dari server dan tidak bisa dilewati dengan mengubah aplikasi atau modul. Itu belum diverifikasi lewat log/lalu lintas nyata: cek log `[DonghiveClaim]` dan pesan snackbar aplikasi saat klaim kedua ditolak.

## Cooldown server: tahan lalu coba lagi (baru, belum dicoba di HP)
- Contoh pesan server dari tangkapan layar: "kamu baru menang giveaway, bisa ikut lagi dalam 1 menit". Teks ini TIDAK ada di kode aplikasi, jadi datang dari server. Modul tidak bisa melewatinya.
- Modul mengaitkan konstruktor `hb7` (pin `SERVER_ERROR`). Bila pesannya memuat "giveaway" dan "ikut lagi", klaim giveaway ditahan: sebesar `retryAfterSeconds` bila server mengirimnya, selain itu (N-1) satuan dari pesan; setelah itu dicoba tiap `SERVER_PROBE_MS` (5 dtk, belum dikalibrasi) sampai berhasil. Jendela dan batas percobaan giveaway yang menunggu diperpanjang supaya tidak habis duluan. Tiap percobaan yang ditolak memunculkan satu snackbar aplikasi.
- Belum diketahui: `errorCode` cooldown dari server, satuan selain "menit", dan apakah `retryAfterSeconds` terisi. Log `[DonghiveClaim] server menolak (cooldown): ...` memperlihatkan nilai aslinya.
- `python3 tools/verify_cooldown_pins.py base.apk` memeriksa pin `hb7`.

## Airdrop: klik mulai 3 detik sebelum buka (seperti giveaway) [DIGANTI oleh "Airdrop: pacing hemat + penahan 429" di bawah]
- `AIRDROP_LEAD_MS` 150 -> 3000, `AIRDROP_EARLY_MAX` 2 -> 70, `AIRDROP_MAX_ATTEMPTS` 200 -> 360. Klik pertama keluar 3 dtk sebelum `opensAt` menurut jam aplikasi, lalu tiap `AIRDROP_GAP_MS` (50 ms) sampai klaim masuk, hasil keluar, aplikasi menulis alasan penolakan, atau airdrop tutup.
- Alasan: log menunjukkan hasil airdrop keluar 237 ms SEBELUM `opensAt` menurut jam aplikasi (selisih jam aplikasi-lokal -1471 ms), dan modul berhenti dengan nol klik. Lead 3 dtk menutup selisih jam itu.
- Belum terbukti: apakah server menerima klik yang datang sebelum waktunya (bisa muncul snackbar "Airdrop belum dibuka" berulang), dan apakah 3 dtk cukup.

## Airdrop dua tahap (menggantikan catatan 3 detik di atas) [DIGANTI oleh "Airdrop: pacing hemat + penahan 429" di bawah]
- Log airdrop sebelumnya: klik rapat 3 dtk sebelum buka memicu layar "Terlalu Banyak Permintaan" dan snackbar "Airdrop belum dibuka" (klik pra-buka pasti ditolak server). Klik ke-40 jatuh 462 ms setelah `opensAt`; tiap permintaan butuh sekitar 105-415 ms.
- Sekarang: `AIRDROP_LEAD_MS` 2000, klik pra-buka tiap `AIRDROP_PRE_GAP_MS` 250 ms (maks `AIRDROP_EARLY_MAX` 10), lalu sejak `opensAt` tiap `AIRDROP_GAP_MS` 50 ms. Semua belum dikalibrasi; belum diketahui ambang batas laju server.

## Airdrop: klik pra-buka dikurangi + log balasan server (menggantikan catatan dua tahap) [DIGANTI oleh "Airdrop: pacing hemat + penahan 429" di bawah]
- Log 05:35: hanya 10 klik dalam sekitar 2,1 dtk (klik pertama di -2000 ms, tiap 250 ms; klik ke-10 di +83 ms), tapi layar "Terlalu Banyak Permintaan" tetap muncul, dan hasil airdrop keluar sekitar 100 ms setelah `opensAt` dengan 2 pemenang. Waktu bolak-balik permintaan sekitar 80-170 ms (`sedang klaim berakhir`).
- Sekarang: `AIRDROP_LEAD_MS` 800, `AIRDROP_PRE_GAP_MS` 400, `AIRDROP_EARLY_MAX` 3, lalu `AIRDROP_GAP_MS` 50 sejak `opensAt`. Semua belum dikalibrasi.
- Baru: setiap galat server (`hb7`) yang datang < 10 dtk setelah klik airdrop dicatat: `balasan server airdropId=... (X ms dari opensAt, ...): pesan=... code=... retryAfterSeconds=... errorCode=...` (maks 60 per airdrop), dan sekali per airdrop `balasan PERTAMA yang bukan 'belum dibuka' datang X ms dari opensAt`. Angka itu bahan mengukur selisih jam aplikasi-server dan melihat apa yang memicu "Terlalu Banyak Permintaan". Tidak mengubah perilaku klik.

## Saklar auto klaim airdrop
- Menu modul punya saklar "Auto klaim airdrop EXP" (`SettingsKeys.AIRDROP_CLAIM`, bawaan `Pins.DEFAULT_AIRDROP_CLAIM` = true). Mati: `AirdropClaimer` tidak mengirim klik sama sekali dan tidak dihitung sibuk oleh auto scroll; kartu tetap dicatat supaya airdrop yang masih terbuka langsung diklaim begitu saklar dinyalakan lagi.
- Perubahan dibaca dalam beberapa detik (XSharedPreferences, tiap 2 dtk). Klik yang sudah terkirim sebelum saklar dimatikan tidak bisa ditarik kembali.
- Log: `[DonghiveClaim] airdrop: auto klaim airdrop MENYALA` / `MATI`.
- Belum dicoba di HP; kode ini belum dikompilasi di sini (hanya `sh tools/check_logic.sh` untuk logika murni yang lolos).

## Airdrop: spam seperti giveaway, mulai 2 detik sebelum buka (menggantikan catatan klik pra-buka dikurangi) [DIGANTI oleh "Airdrop: pacing hemat + penahan 429" di bawah]
- `AIRDROP_LEAD_MS` 800 -> 2000, `AIRDROP_PRE_GAP_MS` 400 -> 50, `AIRDROP_EARLY_MAX` 3 -> 360 (tidak lagi membatasi; hanya `AIRDROP_MAX_ATTEMPTS` 360). Pola sekarang sama dengan giveaway (spam tiap 50 ms, tiap klik menunggu klik sebelumnya selesai), hanya mulainya 2 dtk sebelum `opensAt` (giveaway 3 dtk).
- Belum terbukti: log lama menunjukkan klik pra-buka yang rapat memicu layar "Terlalu Banyak Permintaan" dan snackbar "Airdrop belum dibuka" (airdrop tidak punya penahan cooldown server seperti giveaway). Kalau muncul lagi, naikkan `AIRDROP_PRE_GAP_MS` atau turunkan `AIRDROP_LEAD_MS`.

## Airdrop: pacing hemat + penahan 429 (menggantikan semua catatan pacing airdrop di atas)
**Penyebab layar "Terlalu Banyak Permintaan"** (dibongkar dari base.apk 6.0, sha256 114992cd...; `python3 tools/verify_ratelimit_pins.py base.apk`):
- Interceptor HTTP aplikasi `xa5.a` menampilkan layar itu (`mx`, dikirim lewat `vv4.b`) untuk setiap balasan HTTP 429 yang `error_code`-nya BUKAN berawalan `GIVEAWAY_` atau `SPEED_TEST_`. Jalur `api/v1/chat/global/airdrop/{id}/claim` tidak ada di daftar pengecualian aplikasi (`xa5.c`, `xa5.e`). Aplikasi juga membaca header `CF-RAY`; Ray ID di tangkapan layar (berakhiran `-SIN`) berbentuk Cloudflare, jadi penolakan laju kemungkinan berasal dari Cloudflare/server di depan aplikasi (kesimpulan dari bentuk ID, belum diverifikasi lalu lintasnya).
- Jadi spam klik airdrop (sampai 360 klik tiap 50 ms) yang memicu 429, bukan bug di jalur klaim.

**Perubahan**
1. Pacing (`Pins.java`, semua BELUM DIKALIBRASI): satu klik pra-buka 150 ms sebelum `opensAt`, lalu jadwal jeda 150/250/500/1000 ms, maksimal 5 klik per airdrop (klik di -150, 0, +250, +750, +1750 ms bila balasan instan). Alasan dari log yang kamu catat: klik pra-buka pasti ditolak ("belum dibuka"), 10 klik dalam ~2,1 dtk pun masih memicu 429, dan hasil airdrop keluar ~100 ms setelah `opensAt`, jadi yang menentukan adalah kedatangan klik pertama di sekitar buka, bukan jumlah klik.
2. Penahan 429 (`AirdropLogic.decide` dengan `holdUntilMs`/`rateHits`): begitu server menolak karena laju, klik ditahan `Retry-After` (bila `hb7.retryAfterSeconds` terisi) atau 5 dtk x 2^(n-1), maksimal 30 dtk; setelah 3 penolakan airdrop itu ditinggalkan (log `server menolak karena laju ... ditinggalkan`).
3. Penjaga layar (`AirdropClaimer.install`): bila layar `mx` muncul dalam 10 dtk sesudah klik airdrop kita, ia tidak dirender (hook `vv4.b`) dan dihitung sebagai penolakan laju. 429 dari sebab lain dibiarkan menampilkan layarnya. Bila pin `vv4`/`mx` tidak cocok, penjaga tidak dipasang dan dicatat; airdrop dan penahan lewat galat `hb7` tetap jalan.

**Belum terbukti (perlu dicoba di HP)**
- Ambang batas laju server tidak diketahui; 150/250/500/1000 ms, maks 5 klik, dan 5 dtk dasar penahan adalah tebakan beralasan, bukan hasil ukur. Bila 429 masih muncul, kecilkan `AIRDROP_MAX_ATTEMPTS` atau perbesar `AIRDROP_GAP_SCHEDULE_MS`.
- Mengurangi klik TIDAK menjamin menang: airdrop dibagi cepat (log: ~100 ms setelah buka, 2 pemenang). Setelah 429, airdrop itu kemungkinan besar sudah habis; penahan hanya mencegah layar terkunci dan eskalasi.
- Belum diketahui apakah `hb7.code` memang kode HTTP dan apakah 429 airdrop membawa `Retry-After`; log `balasan server ... code=... retryAfterSeconds=...` memperlihatkannya. Sinyal layar `mx` tidak membawa `Retry-After`.
- Hook `vv4.b` belum pernah dijalankan di perangkat. Dicek statis: ada, instance, `(Ltx;)V`.
- Gradle belum dijalankan; semua kelas selain `SettingsActivity` dikompilasi dengan javac terhadap stub android/xposed buatan sendiri, dan `sh tools/check_logic.sh` lolos (109 pemeriksaan airdrop).
- Log baru: `penjaga layar penolakan laju terpasang`, `server menolak karena laju via ... (penolakan ke-N, retryAfterSeconds=...), klik ditahan N ms`, `layar 'Terlalu Banyak Permintaan' ditahan`, `layar penolakan laju muncul tanpa klik airdrop baru-baru ini; dibiarkan tampil`.

## Auto deteksi tanpa kartu tampil: pemindai daftar pesan (airdrop dan giveaway)
Sebelumnya modul hanya melihat kartu yang sedang dirender (composable), jadi kartu di luar layar tidak diklaim. Sekarang modul juga membaca **daftar pesan di state view model chat global** (`sv4`), jadi giveaway/airdrop yang masuk tetap terdeteksi walau layar tidak tepat di posisinya. Dibongkar dari base.apk 6.0 (sha256 114992cd...), dicek `python3 tools/verify_scan_pins.py base.apk`:
- `sv4.p` (`pqa`) -> `getValue()` = state `ev4`; `ev4.a` = daftar pesan `List<i81>`.
- Airdrop: `uv4.a(i81)` -> embed `h51` (lampiran `chat_airdrop`). Status yang sudah dimuat aplikasi: `ev4.S` (states), `T` (results), `U` (notes), `V` (id yang sedang diklaim). Klaim lewat `ci(14, sv4, h51)`, yaitu `ai4` yang sama dengan tombol kartu (membaca id, kembali bila id ada di `ev4.V`, selain itu meluncurkan klaim bawaan).
- Giveaway: `uv4.d(i81)` -> item `uo4` (lampiran `giveaway`); status di `ev4.I`. Klaim memakai jalur lama (`Claimer.launch`), yang memang tidak butuh kartu.
- Aplikasi sendiri memuat status SETIAP id di daftar pesan tanpa menunggu kartu dirender (`g11.g` mengumpulkan id lewat `uv4.a`/`uv4.d`, `kv4.g` memuat id yang belum ada di `ev4.S` lewat `gv4` mode 4). Jadi data status sudah ada untuk kartu yang tidak tampil.
- Pemindaian tiap 500 ms (`AIRDROP_SCAN_MS`, `GIVEAWAY_SCAN_MS`), maks 1000 pesan per putaran (kedua ujung daftar bila lebih), hasil ekstraksi di-cache per pesan.
- Giveaway hanya didaftarkan bila statusnya SUDAH dimuat dan masih bisa diklaim (terbuka, slot > 0, bukan punya sendiri, belum kamu klaim); riwayat lama diabaikan, tidak ada klaim buta. Entri yang sudah ada selalu diperbarui statusnya.
- Log baru: `pemindai daftar pesan terpasang`, `view model chat global dibuat`, `pemindai daftar pesan aktif: N pesan`, `dijadwalkan airdropId=... [dari daftar pesan]`, `giveawayId=... terdeteksi dari daftar pesan`. Bila pin tidak cocok: `pemindai ... TIDAK terpasang (alasan)` dan modul kembali ke deteksi lewat kartu.

**Belum terbukti (perlu dicoba di HP)**
- Perilaku saat jalan: apakah `ev4.a` terisi pesan baru dan status ikut dimuat saat layar chat tidak di posisi kartu, dan apakah klaim lewat `ci(14, ...)` benar-benar jalan tanpa kartu (secara statis jalurnya tidak memakai UI).
- Pemindai butuh view model chat global (`sv4`) masih hidup. Dugaan: hidup selama kamu masih di layar Chat Global (boleh scroll ke atas); bila keluar dari layar chat, view model bisa hilang dan tidak ada yang mendeteksi. Layar harus menyala dan aplikasi di foreground; jalur websocket di background belum diperiksa.
- Giveaway di layar komentar/episode (`or1`) TIDAK dipindai; hanya chat global (`sv4`). Itu butuh pin lain.
- Pengemudi auto scroll masih berhenti sementara saat ada airdrop/giveaway menunggu (aturan lama agar kartu tetap dirender). Dengan pemindai itu tidak lagi perlu, tapi belum diubah.
- Diuji hanya dengan kelas palsu berbentuk sama (`javac` + harness 27 pemeriksaan), bukan dengan aplikasi asli.

