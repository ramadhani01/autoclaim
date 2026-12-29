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
    static final long POLL_MS = 150;
    static final int MAX_ATTEMPTS = 3;
    static final long RETRY_COOLDOWN_MS = 5000;
    static final int MAX_STATES_SCANNED = 500;
    static final int LAUNCH_MASK = 3;                    // konteks default + start default (sama dengan call site aplikasi di Lhr3)
    static final int CLAIM_FLAG = 1;
}
