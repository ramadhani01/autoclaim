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

    // penyetelan (bukan data game)
    static final long POLL_MS = 25;
    static final long LEAD_MS = 3000;            // mulai spam sekian ms SEBELUM waktu klaim dibuka
    static final long SPAM_GAP_MS = 150;         // jeda minimum antar permintaan per giveaway
    static final long SPAM_AFTER_MS = 15000;     // terus mencoba sekian ms SETELAH waktu klaim dibuka
    static final int MAX_ATTEMPTS = 120;         // batas keras permintaan per jendela
    static final int MAX_STATES_SCANNED = 500;
    static final long BLIND_PATIENCE_MS = 2000;  // klaim PERTAMA langsung dikirim walau status kartu belum ada; percobaan berikutnya menunggu status (maks segini)
    static final long REARM_GAP_MS = 20000;      // kartu muncul lagi setelah selama ini -> jendela baru
    static final long FORGET_MS = 30 * 60 * 1000L;
    static final int LAUNCH_MASK = 3;            // konteks default + start default (sama dengan call site aplikasi di Lhr3)
    static final int CLAIM_FLAG = 1;             // flag konstruktor coroutine: 1 = klaim, 0 = batalkan
}
