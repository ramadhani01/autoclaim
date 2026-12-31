package dev.wrench.donghiveclaim;

/**
 * Semua nilai yang bergantung pada build. Sumber: classes.dex dari base.apk di Donghive_6_0.apks
 * (sha256 base.apk 114992cd64008d4358b1e9a2f43a5f771a93145993f71efb3c78c6b9494c1d36).
 * Nama kelas hasil R8 -> hanya berlaku untuk build ini. Semuanya dicek verify_build.py (ada di proyek donghive-autoclaim).
 * Semua nama di sini adalah nama kelas/field Java saat runtime (bukan offset).
 */
final class Pins {
    private Pins() {}

    static final String PACKAGE = "com.anichin.donghub";
    static final String VERSION_NAME = "6.0";            // dari string pool AndroidManifest.xml; versionCode tidak diambil

    static final String VIEW_MODEL = "g3c";              // ViewModel; b() = clear()
    static final String VIEW_MODEL_CLEAR = "b";
    static final String STATE_FLOW = "pqa";              // getValue()
    static final String SCOPE_OF = "i3c";                // static a(g3c) -> viewModelScope
    static final String LAUNCH = "rud";                  // static T(n52, e52, q52, qi4, int)
    static final String LAUNCH_METHOD = "T";
    static final String CONTINUATION = "n32";
    static final String[] LAUNCH_PARAMS = {"n52", "e52", "q52", "qi4"};

    // kartu giveaway (data yang dirender composable): uo4
    static final String ITEM = "uo4";
    static final String ITEM_ID = "a";                   // long giveawayId (dipakai call site klaim Lnp2)
    static final String ITEM_CLAIM_OPENS_AT = "f";       // String ISO-8601 Instant, bisa null/kosong; sumber hitung mundur "Bisa diklaim dalam N dtk"
    // composable kartu: static e(uo4, gr4, boolean, boolean, ai4, ai4, xk4, int); arg0 = item, arg1 = state (nullable)
    static final String COMPOSABLE = "xnd";
    static final String COMPOSABLE_METHOD = "e";
    // jam aplikasi: static long a() = System.currentTimeMillis() + selisih waktu server
    static final String CLOCK = "k5a";
    static final String CLOCK_METHOD = "a";

    static final String GIVEAWAY_STATE = "gr4";          // GiveawayState
    static final String GS_ID = "a";                     // long giveawayId
    static final String GS_OPEN = "c";                   // boolean isOpen
    static final String GS_SLOTS_LEFT = "e";             // int slotsLeft
    static final String GS_CLAIMED_BY_ME = "f";          // boolean claimedByMe
    static final String GS_IS_MINE = "g";                // boolean isMine

    /** Satu per layar. claim = kelas coroutine klaim (konstruktor flag 1 = klaim, 0 = batalkan). */
    static final class Screen {
        final String label, vm, claim, state, stateFlowField, statesField, claimingField;
        Screen(String label, String vm, String claim, String state, String stateFlowField, String statesField, String claimingField) {
            this.label = label; this.vm = vm; this.claim = claim; this.state = state;
            this.stateFlowField = stateFlowField; this.statesField = statesField; this.claimingField = claimingField;
        }
    }
    static final Screen[] SCREENS = {
        new Screen("komentar", "or1", "dr1", "aq1", "m", "V", "U"),
        new Screen("episode",  "sv4", "fv4", "ev4", "p", "I", "J"),
    };

    // ---------- Airdrop EXP (chat global; GlobalChatUiState = ev4, view model = sv4) ----------
    // Kartu airdrop dirender composable ht0.a(h51, n51, k51, String, boolean, ai4, xk4, int) (kelas di classes.dex; ai4 di classes2.dex).
    // Pemetaan argumen (dibaca dari pemanggilnya vu4.k): h51 = embed pesan, n51 = airdropStates[id], k51 = airdropResults[id],
    // String = airdropNotes[id], boolean = id ada di claimingAirdropIds, ai4 = onClick tombol (ci(14, sv4, h51)).
    // ai4.a() = klik tombol: tidak berbuat apa-apa bila id sedang diklaim, selain itu meluncurkan klaim bawaan aplikasi (gv4 kasus 0).
    static final String AIRDROP_COMPOSABLE = "ht0";
    static final String AIRDROP_COMPOSABLE_METHOD = "a";
    static final String AIRDROP_COMPOSER = "xk4";
    static final String AIRDROP_CLICK = "ai4";           // interface; satu-satunya metode: Object a()
    static final String AIRDROP_CLICK_METHOD = "a";

    static final String AIRDROP_EMBED = "h51";           // ChatAirdropEmbed(airdropId, opensAt, closesAt)
    static final String AIRDROP_EMBED_ID = "a";          // String airdropId
    static final String AIRDROP_EMBED_OPENS_AT = "b";    // String ISO-8601 dengan offset (OffsetDateTime.parse), bisa null
    static final String AIRDROP_EMBED_CLOSES_AT = "c";   // String ISO-8601 dengan offset; null = aplikasi menganggap TUTUP

    static final String AIRDROP_STATE = "n51";           // ChatAirdropState(status, eligible, claimedByMe, myExp)
    static final String AIRDROP_STATE_STATUS = "a";      // String; satu-satunya nilai yang diketahui: "closed"
    static final String AIRDROP_STATE_ELIGIBLE = "b";    // boolean
    static final String AIRDROP_STATE_CLAIMED_BY_ME = "c"; // boolean
    static final String AIRDROP_STATE_MY_EXP = "d";      // int
    static final String AIRDROP_STATUS_CLOSED = "closed";

    static final String AIRDROP_RESULT = "k51";          // ChatAirdropResult(airdropId, poolExp, winners); non-null = hasil sudah keluar

    // penyetelan airdrop (BELUM DIKALIBRASI; nilai awal tebakan)
    static final long AIRDROP_POLL_MS = 10;      // jaring pengaman saat menunggu status kartu berubah (pemicu utamanya onCard)
    static final long AIRDROP_IDLE_MS = 250;     // tidur terpanjang worker; sisa waktu dihitung tepat oleh AirdropLogic.nextDelayMs
    // Pacing airdrop (BELUM DIKALIBRASI). Dasar pemikiran, dari log pengguna yang tercatat di README:
    //  - klik sebelum opensAt pasti ditolak server ("Airdrop belum dibuka") dan spam rapat memicu HTTP 429 -> layar "Terlalu Banyak Permintaan" (xa5.a).
    //  - 10 klik dalam sekitar 2,1 dtk pun masih memicu 429; hasil airdrop keluar sekitar 100 ms setelah opensAt. Jadi balapan ditentukan
    //    oleh KEDATANGAN klik pertama di sekitar opensAt, bukan oleh jumlah klik. Sedikit klik, tepat waktu, lalu menjauh.
    //  - selisih jam aplikasi-server dari dua log berkisar sekitar 100-240 ms; waktu bolak-balik permintaan 80-415 ms.
    static final long AIRDROP_LEAD_MS = 150;     // satu klik pra-buka 150 ms sebelum opensAt (jam aplikasi k5a.a()). Bila jam aplikasi sedikit terlambat, klik ini justru yang masuk tepat waktu.
    static final int AIRDROP_EARLY_MAX = 1;      // hanya SATU klik pra-buka; klik pra-buka yang masih berjalan menahan klik berikutnya (aplikasi tidak meluncurkan klaim kedua selama id masih berjalan)
    static final long AIRDROP_PRE_GAP_MS = 150;  // cadangan bila AIRDROP_GAP_SCHEDULE_MS kosong
    static final long AIRDROP_GAP_MS = 250;      // cadangan bila AIRDROP_GAP_SCHEDULE_MS kosong
    /** Jeda sesudah klik ke-1, ke-2, ...; angka terakhir berlaku seterusnya. Dengan lead 150: klik di -150, 0, +250, +750, +1750 ms. */
    static final long[] AIRDROP_GAP_SCHEDULE_MS = {150, 250, 500, 1000};
    static final int AIRDROP_MAX_ATTEMPTS = 5;   // batas keras klik per airdrop (sebelumnya 360)

    // Penolakan laju dari server (HTTP 429). Aplikasi (xa5.a) menampilkan layar "Terlalu Banyak Permintaan" untuk setiap 429
    // yang error_code-nya BUKAN berawalan "GIVEAWAY_" atau "SPEED_TEST_"; 429 dari endpoint airdrop jatuh ke kasus itu bila tidak membawa kode tsb (belum terlihat langsung).
    static final long AIRDROP_BACKOFF_BASE_MS = 5000;   // tahan klik setelah 429 pertama bila server tidak memberi Retry-After; berlipat dua tiap 429 berikutnya. BELUM DIKALIBRASI
    static final long AIRDROP_BACKOFF_MAX_MS = 30_000;
    static final int AIRDROP_RATE_HITS_MAX = 3;         // sesudah sekian penolakan laju, airdrop itu ditinggalkan
    static final long AIRDROP_RATE_DEDUP_MS = 1500;     // dua sinyal 429 (layar + galat) dalam jarak ini dihitung satu penolakan

    // ---------- Pemindai daftar pesan (airdrop terdeteksi tanpa kartu harus tampil di layar) ----------
    // Dibongkar dari base.apk 6.0 (sha256 114992cd...), dicek tools/verify_scan_pins.py:
    //  - sv4 = view model chat global; sv4.p (pqa) = StateFlow<ev4>; pqa.getValue() = state saat ini.
    //  - ev4.a = daftar pesan (List<i81>); ev4.S = airdropStates, T = airdropResults, U = airdropNotes (Map kunci id String), V = claimingAirdropIds (Set).
    //  - uv4.a(i81) static -> h51 (embed airdrop) atau null: membaca lampiran "chat_airdrop" di i81.k.
    //  - aplikasi sendiri memuat status SETIAP id airdrop di daftar pesan (kv4.g: id dikurangi kunci ev4.S -> gv4 mode 4), tanpa menunggu kartu dirender.
    //  - ci(14, sv4, h51) = ai4 yang sama dengan klik tombol kartu: membaca h51.a, kembali bila id ada di ev4.V, selain itu meluncurkan klaim (gv4 kasus 0).
    static final String CHAT_VM = "sv4";
    static final String CHAT_VM_STATE = "p";             // field StateFlow di sv4
    static final String CHAT_STATE_FLOW = "pqa";         // getValue()
    static final String CHAT_STATE = "ev4";
    static final String CS_MESSAGES = "a";               // List<i81>
    static final String CS_AIRDROP_STATES = "S";         // Map<String, n51>
    static final String CS_AIRDROP_RESULTS = "T";        // Map<String, k51>
    static final String CS_AIRDROP_NOTES = "U";          // Map<String, String>
    static final String CS_CLAIMING = "V";               // Set<String>
    static final String MESSAGE = "i81";
    static final String AIRDROP_EXTRACTOR = "uv4";       // static h51 a(i81)
    static final String AIRDROP_EXTRACTOR_METHOD = "a";
    static final String AIRDROP_CLICK_IMPL = "ci";       // ci(int, Object, Object) implements ai4
    static final int AIRDROP_CLICK_CASE = 14;            // kasus klaim airdrop di ci.a()
    static final long AIRDROP_SCAN_MS = 500;             // jeda antar pemindaian daftar pesan. BELUM DIKALIBRASI
    static final int AIRDROP_SCAN_MAX = 1000;            // batas pesan yang dipindai per putaran (setengah dari tiap ujung bila daftar lebih panjang)

    // Pemindai giveaway di chat global (layar "episode" = view model sv4): uv4.d(i81) static -> uo4 (lampiran "giveaway", id > 0) atau null.
    // Status giveaway (ev4.I, Map<Long, gr4>) dimuat aplikasi sendiri untuk setiap id di daftar pesan (g11.g -> kv4.g), seperti airdrop. Dicek verify_scan_pins.py.
    static final String GIVEAWAY_EXTRACTOR = "uv4";
    static final String GIVEAWAY_EXTRACTOR_METHOD = "d";
    static final String GIVEAWAY_SCAN_SCREEN = "episode";
    static final String GS_MESSAGES = "a";               // ev4.a = List<i81>, sama dengan CS_MESSAGES
    static final long GIVEAWAY_SCAN_MS = 500;            // BELUM DIKALIBRASI

    // Layar penolakan laju: Lmx (turunan Ltx) dikirim lewat Lvv4.b(Ltx) lalu dirender aplikasi. Dicek verify_ratelimit_pins.py terhadap base.apk.
    static final String DIALOG_BUS = "vv4";
    static final String DIALOG_BUS_METHOD = "b";
    static final String DIALOG_BASE = "tx";
    static final String RATE_LIMIT_DIALOG = "mx";
    static final long AIRDROP_FORGET_MS = 30 * 60 * 1000L;

    // penyetelan (bukan data game)
    static final long POLL_MS = 10;              // sebelumnya 25; menentukan seberapa cepat klaim ulang keluar setelah permintaan sebelumnya selesai
    static final long LEAD_MS = 3000;            // mulai spam sekian ms SEBELUM waktu klaim dibuka
    static final long SPAM_GAP_MS = 50;          // jeda minimum antar permintaan per giveaway (sebelumnya 150; belum dikalibrasi). Permintaan baru tetap menunggu bila id masih ada di himpunan "claiming" aplikasi
    static final long SPAM_AFTER_MS = 15000;     // terus mencoba sekian ms SETELAH waktu klaim dibuka
    static final int MAX_ATTEMPTS = 360;         // batas keras permintaan per jendela (sebelumnya 120; dinaikkan agar jendela waktunya tetap sekitar 18 dtk)
    static final int MAX_STATES_SCANNED = 500;
    static final long BLIND_PATIENCE_MS = 2000;  // klaim PERTAMA langsung dikirim walau status kartu belum ada; percobaan berikutnya menunggu status (maks segini)
    static final long REARM_GAP_MS = 20000;      // kartu muncul lagi setelah selama ini -> jendela baru
    static final long FORGET_MS = 30 * 60 * 1000L;
    static final int LAUNCH_MASK = 3;            // konteks default + start default (sama dengan call site aplikasi di Lhr3)
    static final int CLAIM_FLAG = 1;             // flag konstruktor coroutine: 1 = klaim, 0 = batalkan

    // ---------- Auto scroll Chat Global (layar d91, view model sv4) ----------
    // Pil "N pesan baru" = composable static d91.y(boolean visible, int count, long color, ai4 onClick, s17 modifier, xk4 composer, int changed).
    // Dibaca dari call site di d91.q: visible = (c08.j() > 0 && !ev4.z), count = c08.j(), onClick = Lj0 (kasus 27) -> launch ru2(ow5) lalu c08.k(0).
    // Konstruktor lambda isi pil nu4(long, ai4 onClick, is4, int count) memuat string "Pesan baru" dan " pesan baru" (jangkar).
    // Statis: kasus 27 j0.a() dipastikan memetakan ke blok launch rud.T(..., ru2(ow5)) + c08.k(0); ru2 memanggil ow5.f(0, ...) / ow5.m(ow5, 0, ...) (indeks 0).
    // BELUM terbukti di perangkat: bahwa itu menggulir daftar ke pesan terbaru (dugaan: ow5 = LazyListState, daftar terbalik, indeks 0 = terbaru).
    static final String SCROLL_SCREEN = "d91";
    static final String SCROLL_SCREEN_VM = "sv4";        // parameter pertama d91.q; sama dengan view model chat global
    static final String SCROLL_SCREEN_METHOD = "q";
    static final String PILL_COMPOSABLE_METHOD = "y";
    static final String MODIFIER = "s17";
    static final int PILL_ARG_VISIBLE = 0;
    static final int PILL_ARG_COUNT = 1;
    static final int PILL_ARG_CLICK = 3;

    // penyetelan scroll (BELUM DIKALIBRASI; nilai awal tebakan)
    static final long SCROLL_IDLE_MS = 250;              // tidur terpanjang worker scroll
    static final long SCROLL_CLICK_DELAY_MS = 150;       // tunggu sekian ms setelah pil muncul supaya komposisi tenang sebelum diklik
    static final long SCROLL_GAP_MS = 400;               // jeda minimum antar klik pil
    static final int SCROLL_MAX_CLICKS = 5;              // batas klik per kemunculan pil (pil bisa basi bila layar ditinggalkan)
    static final long SCROLL_PAUSE_MAX_MS = 120_000;     // batas jeda scroll per rentetan "sibuk" (pengaman supaya tidak berhenti selamanya); belum dikalibrasi

    // nilai bawaan menu (kunci di SettingsKeys)
    static final boolean DEFAULT_AUTOSCROLL = true;
    static final boolean DEFAULT_PAUSE_ON_CLAIM = true;
    static final boolean DEFAULT_AIRDROP_CLAIM = true;   // true = perilaku lama (airdrop diklaim); saklar di menu modul
    // ---------- Penolakan cooldown dari server ----------
    // hb7 = hasil galat generik aplikasi: Error(message, code, retryAfterSeconds, errorCode, nextChangeAt); toString memuat "retryAfterSeconds=".
    // Konstruktor utama: hb7(Integer code, Integer retryAfterSeconds, String message, String errorCode, String nextChangeAt).
    // errorCode untuk cooldown giveaway TIDAK DIKETAHUI (hanya teks pesan dari tangkapan layar pengguna), jadi dikenali lewat teks pesan.
    static final String SERVER_ERROR = "hb7";
    static final long SERVER_PROBE_MS = 5000;            // BELUM DIKALIBRASI: jeda antar percobaan selama server menolak (tiap tolak = satu snackbar aplikasi)

    static final int DEFAULT_COOLDOWN_MIN = 0;           // 0 = modul TIDAK menahan klaim giveaway setelah berhasil. Ini hanya jeda buatan modul; penolakan cooldown dari server tidak bisa dilewati dari klien (lihat README)
    static final int MAX_COOLDOWN_MIN = 180;
}
