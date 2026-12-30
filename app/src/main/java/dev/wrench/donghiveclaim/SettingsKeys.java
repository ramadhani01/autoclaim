package dev.wrench.donghiveclaim;

/** Kunci dan lokasi pengaturan. Dipakai bersama oleh menu (SettingsActivity) dan sisi hook (Settings). */
final class SettingsKeys {
    private SettingsKeys() {}

    static final String MODULE_PACKAGE = "dev.wrench.donghiveclaim";
    static final String PREFS_NAME = "settings";

    static final String AUTOSCROLL = "autoscroll";
    static final String PAUSE_ON_CLAIM = "pause_on_claim";
    static final String AIRDROP_CLAIM = "airdrop_claim";
    static final String COOLDOWN_MIN = "cooldown_min";
}
