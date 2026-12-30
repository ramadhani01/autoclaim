package dev.wrench.donghiveclaim;

import android.app.Activity;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.ViewGroup;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

/** Menu modul (ikon "Donghive Auto Claim"): atur auto scroll Chat Global. Disimpan sebagai SharedPreferences yang dibaca hook lewat XSharedPreferences. */
public final class SettingsActivity extends Activity {
    private SharedPreferences prefs;

    @SuppressWarnings("deprecation")
    private SharedPreferences open() {
        try {
            return getSharedPreferences(SettingsKeys.PREFS_NAME, MODE_WORLD_READABLE);   // diizinkan LSPosed (meta xposedsharedprefs)
        } catch (SecurityException e) {
            return null;
        }
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = open();
        boolean worldReadable = prefs != null;
        if (prefs == null) prefs = getSharedPreferences(SettingsKeys.PREFS_NAME, MODE_PRIVATE);

        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, pad, pad, pad);

        TextView title = new TextView(this);
        title.setText("Donghive Auto Claim");
        title.setTextSize(22);
        root.addView(title);

        TextView note = new TextView(this);
        note.setText(worldReadable
                ? "Perubahan dibaca Donghive dalam beberapa detik (tidak perlu tutup paksa)."
                : "PERINGATAN: pengaturan tidak bisa dibuat terbaca oleh Donghive. Aktifkan modul ini di LSPosed dulu, lalu buka menu ini lagi.");
        note.setPadding(0, pad / 2, 0, pad);
        root.addView(note);

        root.addView(toggle("Auto scroll Chat Global (tekan \"pesan baru\" otomatis)", SettingsKeys.AUTOSCROLL, Pins.DEFAULT_AUTOSCROLL));
        root.addView(toggle("Auto klaim airdrop EXP", SettingsKeys.AIRDROP_CLAIM, Pins.DEFAULT_AIRDROP_CLAIM));
        root.addView(toggle("Berhenti scroll saat giveaway/airdrop sedang diklaim", SettingsKeys.PAUSE_ON_CLAIM, Pins.DEFAULT_PAUSE_ON_CLAIM));

        TextView cdLabel = new TextView(this);
        cdLabel.setText("Cooldown setelah klaim giveaway berhasil (menit). Selama cooldown: giveaway TIDAK diklaim, airdrop tetap diklaim (bila saklar auto klaim airdrop menyala), scroll jalan terus tanpa berhenti. 0 = tanpa cooldown.");
        cdLabel.setPadding(0, pad, 0, 0);
        root.addView(cdLabel);

        final EditText cd = new EditText(this);
        cd.setInputType(InputType.TYPE_CLASS_NUMBER);
        cd.setText(String.valueOf(prefs.getInt(SettingsKeys.COOLDOWN_MIN, Pins.DEFAULT_COOLDOWN_MIN)));
        cd.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int c, int d) {}
            @Override public void onTextChanged(CharSequence s, int a, int c, int d) {}
            @Override public void afterTextChanged(Editable e) {
                int v;
                try { v = Integer.parseInt(e.toString().trim()); } catch (NumberFormatException ex) { return; }
                prefs.edit().putInt(SettingsKeys.COOLDOWN_MIN, Math.max(0, Math.min(v, Pins.MAX_COOLDOWN_MIN))).apply();
            }
        });
        root.addView(cd);

        ScrollView sv = new ScrollView(this);
        sv.addView(root, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        setContentView(sv);
    }

    private Switch toggle(String label, final String key, boolean def) {
        Switch s = new Switch(this);
        s.setText(label);
        s.setChecked(prefs.getBoolean(key, def));
        s.setPadding(0, 24, 0, 24);
        s.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(CompoundButton v, boolean on) { prefs.edit().putBoolean(key, on).apply(); }
        });
        return s;
    }
}
